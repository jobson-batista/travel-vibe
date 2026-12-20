package br.com.travelvibe.user;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class AvatarController {

    private static final int MAX_CHANGES = 20;

    private final AvatarService service;
    private final RateLimiter rateLimiter;

    public AvatarController(AvatarService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    @PutMapping(path = "/api/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AuthController.MeResponse change(@AuthenticationPrincipal CurrentUser me,
                                            @RequestPart("file") MultipartFile file) throws IOException {
        String key = "avatar:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas trocas de foto. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_CHANGES);
        if (file.getSize() > AvatarService.MAX_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "A foto de perfil deve ter no máximo 2 MB.");
        }
        return AuthController.MeResponse.of(service.change(me.id(), file.getBytes()));
    }

    @DeleteMapping("/api/me/avatar")
    public AuthController.MeResponse remove(@AuthenticationPrincipal CurrentUser me) {
        return AuthController.MeResponse.of(service.remove(me.id()));
    }

    @GetMapping("/api/avatars/{avatarId}")
    public ResponseEntity<InputStreamResource> get(@AuthenticationPrincipal CurrentUser me,
                                                   @PathVariable UUID avatarId) {
        AvatarService.Image img = service.open(me.id(), avatarId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable())
                .header("Content-Disposition", "inline")
                .body(new InputStreamResource(img.content()));
    }
}
