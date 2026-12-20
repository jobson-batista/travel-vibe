package br.com.travelvibe.trip;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TripController {

    private static final int MAX_CREATED = 30;

    private final TripService service;
    private final RateLimiter rateLimiter;

    public TripController(TripService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/api/trips")
    public List<TripResponse> mine(@AuthenticationPrincipal CurrentUser me) {
        return service.mine(me.id());
    }

    @GetMapping("/api/trips/{id}")
    public TripResponse get(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        return service.get(me.id(), id);
    }

    @PostMapping("/api/trips")
    @ResponseStatus(HttpStatus.CREATED)
    public TripResponse create(@AuthenticationPrincipal CurrentUser me, @Valid @RequestBody TripRequest request) {
        String key = "trip:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas viagens criadas agora. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_CREATED);
        return service.create(me.id(), request);
    }

    @PutMapping("/api/trips/{id}")
    public TripResponse update(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                               @Valid @RequestBody TripRequest request) {
        return service.update(me.id(), id, request);
    }

    @DeleteMapping("/api/trips/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.delete(me.id(), id);
    }
}
