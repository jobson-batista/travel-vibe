package br.dev.jobson.tv.achievement;

import br.dev.jobson.tv.config.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's own progress. There is no endpoint for someone else's achievements. */
@RestController
public class AchievementController {

    private final AchievementService service;

    public AchievementController(AchievementService service) {
        this.service = service;
    }

    @GetMapping("/api/me/progress")
    public AchievementService.Progress progress(@AuthenticationPrincipal CurrentUser me) {
        return service.progress(me.id());
    }

    /** The app showed the new achievements: the celebration does not come back. */
    @PutMapping("/api/me/achievements/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@AuthenticationPrincipal CurrentUser me) {
        service.markSeen(me.id());
    }
}
