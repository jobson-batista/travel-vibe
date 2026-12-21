package br.dev.jobson.tv.push;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.RateLimiter;
import br.dev.jobson.tv.config.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Turns notifications on and off for the device in use. Each call only touches the signed-in user's devices. */
@RestController
public class PushController {

    static final int MAX_CHANGES = 30;
    private static final String BASE64URL = "^[A-Za-z0-9_-]+={0,2}$";

    /** The browser's PushSubscription, as {@code subscription.toJSON()} gives it. */
    public record Keys(@NotBlank @Size(max = 100) @Pattern(regexp = BASE64URL) String p256dh,
                       @NotBlank @Size(max = 40) @Pattern(regexp = BASE64URL) String auth) {}

    public record SubscriptionRequest(@NotBlank @Size(max = 1000) String endpoint, @NotNull @Valid Keys keys) {}

    public record EndpointRequest(@NotBlank @Size(max = 1000) String endpoint) {}

    private final VapidKeys keys;
    private final PushEndpoints endpoints;
    private final PushSubscriptionStore store;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public PushController(VapidKeys keys, PushEndpoints endpoints, PushSubscriptionStore store, RateLimiter rateLimiter,
                          Clock clock) {
        this.keys = keys;
        this.endpoints = endpoints;
        this.store = store;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /** The server's public key; {@code null} when the server has notifications turned off. */
    @GetMapping("/api/push/key")
    public Map<String, String> key() {
        Map<String, String> out = new HashMap<>();
        out.put("publicKey", keys.publicKey());
        return out;
    }

    @PutMapping("/api/push/subscription")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subscribe(@AuthenticationPrincipal CurrentUser me, @Valid @RequestBody SubscriptionRequest request) {
        limit(me);
        if (!keys.enabled()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "As notificações não estão disponíveis agora.");
        }
        if (endpoints.parse(request.endpoint()).isEmpty() || !WebPushCrypto.isValidPublicKey(request.keys().p256dh())
                || !isAuthSecret(request.keys().auth())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Este navegador não pode receber notificações do app.");
        }
        store.save(me.id(), request.endpoint(), request.keys().p256dh(), request.keys().auth(), clock.instant());
    }

    /** POST with a body (not DELETE): some proxies drop the body of a DELETE. Idempotent. */
    @PostMapping("/api/push/unsubscribe")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@AuthenticationPrincipal CurrentUser me, @Valid @RequestBody EndpointRequest request) {
        limit(me);
        store.delete(me.id(), request.endpoint());
    }

    private void limit(CurrentUser me) {
        String key = "push:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas seguidas. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_CHANGES);
    }

    private static boolean isAuthSecret(String auth) {
        try {
            return WebPushCrypto.decode(auth).length == 16;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
