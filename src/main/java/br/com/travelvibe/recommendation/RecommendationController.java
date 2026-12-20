package br.com.travelvibe.recommendation;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RecommendationController {

    private static final int MAX_SENDS = 30;

    public record SendRequest(
            @NotNull UUID placeId,
            @NotEmpty @Size(max = 20) List<@NotNull UUID> recipientIds,
            @Size(max = 300) String message) {}

    private final RecommendationService service;
    private final RateLimiter rateLimiter;

    public RecommendationController(RecommendationService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/api/places/{id}/recipients")
    public List<RecommendationService.Recipient> recipients(@AuthenticationPrincipal CurrentUser me,
                                                            @PathVariable UUID id) {
        return service.recipients(me.id(), id);
    }

    @GetMapping("/api/recommendations")
    public List<RecommendationService.RecommendationResponse> inbox(@AuthenticationPrincipal CurrentUser me) {
        return service.inbox(me.id());
    }

    @PostMapping("/api/recommendations")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Integer> send(@AuthenticationPrincipal CurrentUser me, @Valid @RequestBody SendRequest request) {
        String key = "recommend:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas recomendações seguidas. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_SENDS);
        return Map.of("sent", service.send(me.id(), request.placeId(), request.recipientIds(), request.message()));
    }

    @DeleteMapping("/api/recommendations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.delete(me.id(), id);
    }
}
