package br.dev.jobson.tv.route;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * openrouteservice (HeiGIT) client for car routes. The host is fixed in configuration (no user-supplied URL:
 * prevents SSRF), the key goes only in the Authorization header, and a daily counter keeps the server under the free
 * plan's quota. Coordinates are never logged.
 */
@Component
public class OrsRouter implements Router {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(List<RouteItem> routes) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteItem(String geometry, List<Segment> segments, @JsonProperty("way_points") List<Integer> wayPoints) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Segment(double distance, double duration) {}

    private static final Logger log = LoggerFactory.getLogger(OrsRouter.class);

    private final RestClient http;
    private final boolean enabled;
    private final int dailyLimit;
    private final Clock clock;
    private LocalDate day;
    private int usedToday;

    @Autowired // the other constructor is for tests only
    public OrsRouter(RoutingProperties props, Clock clock) {
        this(RestClient.builder()
                .baseUrl(props.orsUrl())
                .requestFactory(requestFactory())
                .defaultHeader("Authorization", props.orsApiKey() == null ? "" : props.orsApiKey()),
                props.enabled(), props.dailyLimit(), clock);
    }

    OrsRouter(RestClient.Builder builder, boolean enabled, int dailyLimit, Clock clock) {
        this.http = builder.build();
        this.enabled = enabled;
        this.dailyLimit = dailyLimit;
        this.clock = clock;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public Route route(List<Point> points) {
        if (!enabled) {
            throw new RouteException(RouteException.Reason.DISABLED);
        }
        if (points.size() < 2) {
            throw new IllegalArgumentException("a route needs two points");
        }
        takeQuota();
        List<double[]> coordinates = points.stream().map(p -> new double[] {p.longitude(), p.latitude()}).toList();
        Response body;
        try {
            body = http.post()
                    .uri("/v2/directions/driving-car")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    // Instructions on: only then the answer carries one segment (distance, duration) per leg.
                    .body(Map.of("coordinates", coordinates, "instructions", true, "units", "m"))
                    .retrieve()
                    .body(Response.class);
        } catch (HttpStatusCodeException e) {
            throw new RouteException(reasonFor(e.getStatusCode()));
        } catch (RestClientException e) {
            log.warn("Routing service call failed: {}", e.getClass().getSimpleName());
            throw new RouteException(RouteException.Reason.UNAVAILABLE);
        }
        if (body == null || body.routes() == null || body.routes().isEmpty() || body.routes().getFirst().geometry() == null) {
            throw new RouteException(RouteException.Reason.UNAVAILABLE);
        }
        return convert(body.routes().getFirst(), points.size() - 1);
    }

    private static RouteException.Reason reasonFor(HttpStatusCode status) {
        int code = status.value();
        if (code == 403 || code == 429) {
            log.warn("Routing service refused the request: status={}", code);
            return RouteException.Reason.QUOTA;
        }
        if (code == 400 || code == 404) {
            return RouteException.Reason.UNROUTABLE; // a point far from any road, or a route too long
        }
        log.warn("Routing service error: status={}", code);
        return RouteException.Reason.UNAVAILABLE;
    }

    private synchronized void takeQuota() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (!today.equals(day)) {
            day = today;
            usedToday = 0;
        }
        if (usedToday >= dailyLimit) {
            throw new RouteException(RouteException.Reason.QUOTA);
        }
        usedToday++;
    }

    /** Uses the service's legs; if they are missing, splits the totals by the way points along the line. */
    static Route convert(RouteItem item, int legs) {
        int[] meters = new int[legs];
        int[] seconds = new int[legs];
        if (item.segments() != null && item.segments().size() == legs) {
            for (int i = 0; i < legs; i++) {
                meters[i] = (int) Math.round(item.segments().get(i).distance());
                seconds[i] = (int) Math.round(item.segments().get(i).duration());
            }
            return new Route(item.geometry(), meters, seconds);
        }
        List<double[]> line = Polyline.decode(item.geometry());
        List<Integer> marks = item.wayPoints();
        if (marks == null || marks.size() != legs + 1) {
            throw new RouteException(RouteException.Reason.UNAVAILABLE);
        }
        for (int i = 0; i < legs; i++) {
            double m = 0;
            for (int j = marks.get(i); j < marks.get(i + 1) && j + 1 < line.size(); j++) {
                m += Polyline.meters(line.get(j), line.get(j + 1));
            }
            meters[i] = (int) Math.round(m);
            seconds[i] = (int) Math.round(m / (70_000 / 3600.0)); // no duration: 70 km/h
        }
        return new Route(item.geometry(), meters, seconds);
    }

    /** Encoded polyline (precision 5), as Google and openrouteservice use it. */
    static final class Polyline {
        private Polyline() {}

        static List<double[]> decode(String encoded) {
            List<double[]> out = new ArrayList<>();
            int index = 0;
            int lat = 0;
            int lon = 0;
            while (index < encoded.length()) {
                int[] r = next(encoded, index);
                lat += r[0];
                r = next(encoded, r[1]);
                lon += r[0];
                index = r[1];
                out.add(new double[] {lat / 1e5, lon / 1e5});
            }
            return out;
        }

        private static int[] next(String s, int index) {
            int result = 0;
            int shift = 0;
            int b;
            do {
                if (index >= s.length()) {
                    throw new RouteException(RouteException.Reason.UNAVAILABLE);
                }
                b = s.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            return new int[] {(result & 1) != 0 ? ~(result >> 1) : result >> 1, index};
        }

        static double meters(double[] a, double[] b) {
            double r = 6_371_000;
            double dLat = Math.toRadians(b[0] - a[0]);
            double dLon = Math.toRadians(b[1] - a[1]);
            double h = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(a[0]))
                    * Math.cos(Math.toRadians(b[0])) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
            return 2 * r * Math.asin(Math.sqrt(h));
        }
    }
}
