package br.dev.jobson.tv.trip;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.RateLimiter;
import br.dev.jobson.tv.config.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Trip planner endpoints. Each answers with the whole trip. */
@RestController
public class TripStopController {

    private static final int MAX_CHANGES = 300;
    private static final int MAX_ROUTES = 30;

    public record OrderRequest(@NotNull @Size(max = TripStopService.MAX_STOPS) List<@NotNull UUID> ids) {}

    private final TripStopService service;
    private final RateLimiter rateLimiter;

    public TripStopController(TripStopService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/api/trips/{id}/stops")
    @ResponseStatus(HttpStatus.CREATED)
    public TripResponse add(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                            @Valid @RequestBody TripStopRequest request) {
        limit("trip-stop:" + me.id(), MAX_CHANGES);
        return service.add(me.id(), id, request);
    }

    @PutMapping("/api/trips/{id}/stops/{stopId}")
    public TripResponse update(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                               @PathVariable UUID stopId, @Valid @RequestBody TripStopUpdate request) {
        limit("trip-stop:" + me.id(), MAX_CHANGES);
        return service.update(me.id(), id, stopId, request);
    }

    @DeleteMapping("/api/trips/{id}/stops/{stopId}")
    public TripResponse delete(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                               @PathVariable UUID stopId) {
        return service.delete(me.id(), id, stopId);
    }

    @PutMapping("/api/trips/{id}/stops")
    public TripResponse reorder(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                                @Valid @RequestBody OrderRequest request) {
        limit("trip-stop:" + me.id(), MAX_CHANGES);
        return service.reorder(me.id(), id, request.ids());
    }

    @PostMapping("/api/trips/{id}/route")
    public TripResponse route(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        limit("trip-route:" + me.id(), MAX_ROUTES);
        return service.route(me.id(), id);
    }

    private void limit(String key, int max) {
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas alterações agora. Aguarde alguns minutos.");
        }
        rateLimiter.record(key, max);
    }
}
