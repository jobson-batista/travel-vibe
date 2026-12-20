package br.dev.jobson.tv.support;

import br.dev.jobson.tv.config.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The "Fale com a gente" form of the Help screen. */
@RestController
public class SupportController {

    /** Sizes are checked loosely here; {@link SupportService} checks the text after trimming it. */
    public record SupportRequest(
            @NotNull SupportCategory category,
            @Size(max = 4000) String message,
            @Size(max = 100) String appVersion) {}

    public record SupportResponse(String id) {}

    private final SupportService service;

    public SupportController(SupportService service) {
        this.service = service;
    }

    @PostMapping("/api/support-messages")
    @ResponseStatus(HttpStatus.CREATED)
    public SupportResponse send(@AuthenticationPrincipal CurrentUser me, @Valid @RequestBody SupportRequest request) {
        return new SupportResponse(service.send(me.id(), request.category(), request.message(),
                request.appVersion()).getId().toString());
    }
}
