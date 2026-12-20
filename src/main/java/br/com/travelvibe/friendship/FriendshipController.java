package br.com.travelvibe.friendship;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
public class FriendshipController {

    private static final int MAX_REQUESTS = 30;

    public record FriendRequest(@NotBlank @Email @Size(max = 254) String email) {}

    private final FriendshipService service;
    private final RateLimiter rateLimiter;

    public FriendshipController(FriendshipService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/api/friendships")
    public FriendshipService.Friendships list(@AuthenticationPrincipal CurrentUser me) {
        return service.list(me.id());
    }

    @PostMapping("/api/friendships")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, String> request(@AuthenticationPrincipal CurrentUser me,
                                       @Valid @RequestBody FriendRequest request) {
        String key = "friendship:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitos pedidos. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_REQUESTS);
        service.request(me.id(), request.email());
        return Map.of("message", "Se esse e-mail tiver conta, a pessoa vai receber seu pedido.");
    }

    @PostMapping("/api/friendships/{id}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.accept(me.id(), id);
    }

    @DeleteMapping("/api/friendships/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.remove(me.id(), id);
    }
}
