package br.com.travelvibe.geo;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

/** Address search through the backend, with a cache and a per-user limit. */
@RestController
public class GeoController {

    private static final Logger log = LoggerFactory.getLogger(GeoController.class);
    private static final int MAX_LOOKUPS = 60;
    private static final int CACHE_SIZE = 500;

    private final Geocoder geocoder;
    private final RateLimiter rateLimiter;
    private final Map<String, List<GeoResult>> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<GeoResult>> eldest) {
                    return size() > CACHE_SIZE;
                }
            });

    public GeoController(Geocoder geocoder, RateLimiter rateLimiter) {
        this.geocoder = geocoder;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/api/geo/search")
    public List<GeoResult> search(@AuthenticationPrincipal CurrentUser me,
                                  @RequestParam @NotBlank @Size(min = 3, max = 200) String q) {
        String key = q.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        List<GeoResult> cached = cache.get("s:" + key);
        if (cached != null) {
            return cached;
        }
        checkLimit(me);
        List<GeoResult> result = call(() -> geocoder.search(key));
        cache.put("s:" + key, result);
        return result;
    }

    @GetMapping("/api/geo/reverse")
    public GeoResult reverse(@AuthenticationPrincipal CurrentUser me,
                             @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
                             @RequestParam @DecimalMin("-180") @DecimalMax("180") double lon) {
        // ~11 m precision in the cache key
        String key = String.format(Locale.ROOT, "r:%.4f,%.4f", lat, lon);
        List<GeoResult> cached = cache.get(key);
        if (cached == null) {
            checkLimit(me);
            cached = call(() -> geocoder.reverse(lat, lon).map(List::of).orElse(List.of()));
            cache.put(key, cached);
        }
        if (cached.isEmpty()) {
            throw new NotFoundException();
        }
        return cached.getFirst();
    }

    private void checkLimit(CurrentUser me) {
        String key = "geo:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas buscas. Aguarde alguns minutos.");
        }
        rateLimiter.record(key, MAX_LOOKUPS);
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException e) {
            log.warn("Address service lookup failed: {}", e.getClass().getSimpleName());
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "Busca de endereço indisponível. Tente de novo.");
        }
    }
}
