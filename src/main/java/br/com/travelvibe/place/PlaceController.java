package br.com.travelvibe.place;

import br.com.travelvibe.config.CurrentUser;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlaceController {

    private final PlaceService service;

    public PlaceController(PlaceService service) {
        this.service = service;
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
}
