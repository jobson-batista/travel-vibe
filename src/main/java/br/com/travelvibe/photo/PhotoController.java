package br.com.travelvibe.photo;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class PhotoController {

    private final PhotoService service;

    public PhotoController(PhotoService service) {
        this.service = service;
    }

    @PutMapping(path = "/api/places/{placeId}/photos/{photoId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> upload(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID placeId,
                                       @PathVariable UUID photoId, @RequestPart("file") MultipartFile file)
            throws IOException {
        boolean created = service.save(me.id(), placeId, photoId, file.getBytes());
        return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK).build();
    }

    @GetMapping("/api/photos/{photoId}")
    public ResponseEntity<InputStreamResource> get(@AuthenticationPrincipal CurrentUser me,
                                                   @PathVariable UUID photoId) {
        PhotoService.StoredFile f = service.open(me.id(), photoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .contentLength(f.sizeBytes())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePrivate())
                .header("Content-Disposition", "inline")
                .body(new InputStreamResource(f.content()));
    }

    @DeleteMapping("/api/photos/{photoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID photoId) {
        service.delete(me.id(), photoId);
    }
}
