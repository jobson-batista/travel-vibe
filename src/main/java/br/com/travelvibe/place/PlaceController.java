package br.com.travelvibe.place;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlaceController {

    private static final int MAX_COMMENTS = 60;

    public record CommentRequest(@NotBlank @Size(max = 500) String text) {}

    private final PlaceService service;
    private final RateLimiter rateLimiter;

    public PlaceController(PlaceService service, RateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/api/places")
    public List<PlaceResponse> mine(@AuthenticationPrincipal CurrentUser me) {
        return service.mine(me.id());
    }

    @GetMapping("/api/places/{id}")
    public PlaceResponse get(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        return service.get(me.id(), id);
    }

    @PutMapping("/api/places/{id}")
    public ResponseEntity<PlaceResponse> save(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                                              @Valid @RequestBody PlaceRequest request) {
        PlaceService.SaveResult result = service.save(me.id(), id, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.place());
    }

    @DeleteMapping("/api/places/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.delete(me.id(), id);
    }

    @GetMapping("/api/feed")
    public List<PlaceResponse> feed(@AuthenticationPrincipal CurrentUser me,
                                    @RequestParam(required = false) Instant before,
                                    @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
        return service.feed(me.id(), before == null ? Instant.now() : before, limit);
    }

    @GetMapping("/api/friends/places")
    public List<PlaceResponse> friendsPlaces(@AuthenticationPrincipal CurrentUser me) {
        return service.friendsPlaces(me.id());
    }

    @GetMapping("/api/saved")
    public List<PlaceResponse> saved(@AuthenticationPrincipal CurrentUser me) {
        return service.saved(me.id());
    }

    @PutMapping("/api/saved/{placeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void savePlace(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID placeId) {
        service.savePlace(me.id(), placeId);
    }

    @DeleteMapping("/api/saved/{placeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsavePlace(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID placeId) {
        service.unsavePlace(me.id(), placeId);
    }

    @GetMapping("/api/places/{id}/comments")
    public List<PlaceService.CommentResponse> comments(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        return service.comments(me.id(), id);
    }

    @PostMapping("/api/places/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public PlaceService.CommentResponse addComment(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                                                   @Valid @RequestBody CommentRequest request) {
        String key = "comment:" + me.id();
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitos comentários seguidos. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_COMMENTS);
        return service.addComment(me.id(), id, request.text());
    }

    @DeleteMapping("/api/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        service.deleteComment(me.id(), id);
    }
}
