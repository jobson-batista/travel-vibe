package br.dev.jobson.tv.thanks;

import br.dev.jobson.tv.config.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ThanksController {

    private final ThanksService service;

    public ThanksController(ThanksService service) {
        this.service = service;
    }

    @GetMapping("/api/places/{id}/thanks")
    public ThanksService.State state(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        return service.state(me.id(), id);
    }

    @PostMapping("/api/places/{id}/thanks")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void thank(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.thank(me.id(), id);
    }

    /** Thanks the signed-in user received. Nobody else can read them. */
    @GetMapping("/api/me/thanks")
    public List<ThanksStore.Received> received(@AuthenticationPrincipal CurrentUser me) {
        return service.received(me.id());
    }

    @PutMapping("/api/me/thanks/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@AuthenticationPrincipal CurrentUser me) {
        service.markSeen(me.id());
    }
}
