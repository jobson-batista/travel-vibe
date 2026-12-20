package br.dev.jobson.tv.user;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.config.CurrentUser;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

/** The welcome screens: the app shows them until the user finishes or skips them once, on any device. */
@RestController
public class OnboardingController {

    private final UserRepository users;
    private final Clock clock;

    public OnboardingController(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @PutMapping("/api/me/onboarding")
    @Transactional
    public AuthController.MeResponse finish(@AuthenticationPrincipal CurrentUser me) {
        User u = users.findById(me.id())
                .orElseThrow(() -> new BusinessException(HttpStatus.UNAUTHORIZED, "Faça login para continuar."));
        u.markOnboarded(clock.instant());
        return AuthController.MeResponse.of(u);
    }
}
