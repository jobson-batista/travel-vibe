package br.dev.jobson.tv.recap;

import br.dev.jobson.tv.config.CurrentUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's own year. There is no way to read someone else's. */
@RestController
public class RecapController {

    private final RecapService service;

    public RecapController(RecapService service) {
        this.service = service;
    }

    @GetMapping("/api/me/recap")
    public RecapCalculator.Recap recap(@AuthenticationPrincipal CurrentUser me,
                                       @RequestParam(required = false) Integer year) {
        return service.recap(me.id(), year);
    }
}
