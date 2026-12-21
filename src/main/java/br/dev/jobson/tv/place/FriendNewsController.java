package br.dev.jobson.tv.place;

import br.dev.jobson.tv.config.CurrentUser;
import br.dev.jobson.tv.place.FriendNewsStore.FriendNews;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** News for the "Amigos" tab: always about the signed-in user, never someone else's. */
@RestController
public class FriendNewsController {

    /** {@code until}: creation time of the newest place on the screen, so one published meanwhile still counts. */
    public record FeedSeenRequest(@NotNull Instant until) {}

    private final FriendNewsStore store;
    private final Clock clock;

    public FriendNewsController(FriendNewsStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @GetMapping("/api/friends/news")
    public FriendNews news(@AuthenticationPrincipal CurrentUser me) {
        return store.count(me.id());
    }

    @PutMapping("/api/feed/seen")
    public FriendNews seen(@AuthenticationPrincipal CurrentUser me, @Valid @RequestBody FeedSeenRequest request) {
        Instant now = clock.instant();
        // A date in the future would hide places not published yet.
        store.markFeedSeen(me.id(), request.until().isAfter(now) ? now : request.until());
        return store.count(me.id());
    }
}
