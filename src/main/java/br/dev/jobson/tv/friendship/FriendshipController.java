package br.dev.jobson.tv.friendship;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.RateLimiter;
import br.dev.jobson.tv.config.CurrentUser;
import jakarta.validation.Valid;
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

    /**
     * {@code login}: the friend's email or username. {@code email} is the older field, still sent by app copies cached
     * on phones before this change.
     */
    public record FriendRequest(@Size(max = 254) String login, @Size(max = 254) String email) {
        String target() {
            return login != null && !login.isBlank() ? login : email;
        }
    }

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
        String target = request.target();
        if (target == null || target.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Informe o e-mail ou o nome de usuário do amigo.");
        }
        String key = "friendship:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitos pedidos. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_REQUESTS);
        service.request(me.id(), target);
        return Map.of("message", "Se existir uma conta com esse e-mail ou nome de usuário, a pessoa vai receber seu pedido.");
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
