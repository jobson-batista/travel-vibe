package br.com.travelvibe.geo;

import br.com.travelvibe.config.TravelProperties;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Nominatim (OpenStreetMap) client. The host is fixed in configuration (no user-supplied URL: prevents SSRF)
 * and calls respect the usage policy's limit of 1 per second.
 */
@Component
public class NominatimClient implements Geocoder {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(String lat, String lon, String name, @JsonProperty("display_name") String displayName,
                Map<String, Object> address, String error) {}

    private static final long MIN_INTERVAL_MS = 1100;
    private static final List<String> CITY_KEYS = List.of("city", "town", "village", "municipality", "county");

    private final RestClient http;
    private final long minIntervalMs;
    private long lastCall;

    @Autowired // the other constructor is for tests only
    public NominatimClient(TravelProperties props) {
        this(RestClient.builder()
                .baseUrl(props.nominatimUrl())
                .requestFactory(requestFactory())
                .defaultHeader("User-Agent", props.nominatimUserAgent())
                .defaultHeader("Accept-Language", "pt-BR,pt;q=0.9"), MIN_INTERVAL_MS);
    }

    /** For tests: a prepared builder (e.g. bound to a mock server) and the pause between calls. */
    NominatimClient(RestClient.Builder builder, long minIntervalMs) {
        this.http = builder.build();
        this.minIntervalMs = minIntervalMs;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(8));
        return factory;
    }

    @Override
    public List<GeoResult> search(String text) {
        waitTurn();
        Item[] items = http.get()
                .uri(u -> u.path("/search").queryParam("format", "jsonv2").queryParam("addressdetails", "1")
                        .queryParam("limit", "6").queryParam("q", text).build())
                .retrieve().body(Item[].class);
        return items == null ? List.of() : Arrays.stream(items).map(NominatimClient::convert).toList();
    }

    @Override
    public Optional<GeoResult> reverse(double latitude, double longitude) {
        waitTurn();
        Item item = http.get()
                .uri(u -> u.path("/reverse").queryParam("format", "jsonv2").queryParam("addressdetails", "1")
                        .queryParam("zoom", "18").queryParam("lat", latitude).queryParam("lon", longitude).build())
                .retrieve().body(Item.class);
        if (item == null || item.error() != null || item.lat() == null) {
            return Optional.empty();
        }
        return Optional.of(convert(item));
    }

    private synchronized void waitTurn() {
        long wait = lastCall + minIntervalMs - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for Nominatim", e);
            }
        }
        lastCall = System.currentTimeMillis();
    }

    private static GeoResult convert(Item i) {
        String city = null;
        if (i.address() != null) {
            city = CITY_KEYS.stream().map(i.address()::get).filter(v -> v instanceof String)
                    .map(String.class::cast).findFirst().orElse(null);
        }
        String name = i.name() != null && !i.name().isBlank() ? i.name() : firstPart(i.displayName());
        return new GeoResult(truncate(name, 120), truncate(i.displayName(), 300), truncate(city, 100),
                Double.parseDouble(i.lat()), Double.parseDouble(i.lon()));
    }

    private static String firstPart(String s) {
        return s == null ? null : s.split(",")[0].trim();
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
