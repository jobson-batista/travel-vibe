package br.dev.jobson.tv.challenge;

import br.dev.jobson.tv.config.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Group challenges. Anyone who is not a member gets 404, as if the challenge did not exist. */
@RestController
public class ChallengeController {

    private final ChallengeService service;

    public ChallengeController(ChallengeService service) {
        this.service = service;
    }

    @GetMapping("/api/challenges")
    public List<ChallengeService.ChallengeView> list(@AuthenticationPrincipal CurrentUser me) {
        return service.list(me.id());
    }

    @PostMapping("/api/challenges")
    @ResponseStatus(HttpStatus.CREATED)
    public ChallengeService.ChallengeView create(@AuthenticationPrincipal CurrentUser me,
                                                 @Valid @RequestBody ChallengeRequest r) {
        return service.create(me.id(), r);
    }

    @GetMapping("/api/challenges/{id}")
    public ChallengeService.ChallengeView get(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        return service.get(me.id(), id);
    }

    @PostMapping("/api/challenges/{id}/join")
    public ChallengeService.ChallengeView join(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        return service.join(me.id(), id);
    }

    @PostMapping("/api/challenges/{id}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.decline(me.id(), id);
    }

    @PostMapping("/api/challenges/{id}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.leave(me.id(), id);
    }
}
