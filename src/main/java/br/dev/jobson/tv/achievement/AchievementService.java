package br.dev.jobson.tv.achievement;

import br.dev.jobson.tv.achievement.AchievementCalculator.Counts;
import br.dev.jobson.tv.achievement.AchievementCalculator.Referral;
import br.dev.jobson.tv.achievement.AchievementCalculator.Result;
import br.dev.jobson.tv.push.PushNotifier;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Achievements are worked out from the user's own data every time (also for old places) and recorded once when
 * unlocked: recalculating never duplicates nor takes one back. Only the owner sees them and is notified.
 */
@Service
public class AchievementService {

    public record CollectionStats(int places, int cities, int types, int typesTotal, int trips, int photos) {}

    /** {@code fresh}: unlocked and not seen in the app yet. {@code remaining}: e.g. "Faltam 2 tipos", when locked. */
    public record AchievementView(String code, String track, String title, String description, boolean unlocked,
                                  Instant unlockedAt, boolean fresh, int progress, int target, String remaining) {}

    public record Progress(CollectionStats collection, List<AchievementView> achievements) {}

    private final AchievementStore store;
    private final PushNotifier push;
    private final Clock clock;

    public AchievementService(AchievementStore store, PushNotifier push, Clock clock) {
        this.store = store;
        this.push = push;
        this.clock = clock;
    }

    /**
     * Recalculates and records new unlocks. The first check of an account records what was already earned as seen,
     * without notifications; after that, each new unlock notifies the owner once.
     */
    @Transactional
    public Counts evaluate(UUID userId) {
        Instant now = clock.instant();
        Result result = AchievementCalculator.calculate(store.places(userId), store.savedFromFriends(userId),
                store.referralPlaces(userId));
        for (Referral r : result.newReferrals()) {
            store.addReferral(userId, r, now);
        }
        boolean first = store.markFirstCheck(userId, now);
        List<Achievement> fresh = new ArrayList<>();
        for (Achievement a : Achievement.values()) {
            if (a.reached(result.counts()) && store.unlock(userId, a, now, first)) {
                fresh.add(a);
            }
        }
        if (!first && !fresh.isEmpty()) {
            String title = fresh.size() == 1 ? "Conquista nova: " + fresh.getFirst().title()
                    : fresh.size() + " conquistas novas";
            String body = fresh.size() == 1 ? fresh.getFirst().description()
                    : String.join(", ", fresh.stream().map(Achievement::title).toList());
            push.notify(List.of(userId), new PushNotifier.Message(title, PushNotifier.shorten(body, 140),
                    "/account/achievements", "achievements"));
        }
        return result.counts();
    }

    @Transactional
    public Progress progress(UUID userId) {
        Counts c = evaluate(userId);
        Map<String, AchievementStore.Unlocked> unlocked = store.unlocked(userId);
        List<AchievementView> views = Arrays.stream(Achievement.values()).map(a -> {
            AchievementStore.Unlocked u = unlocked.get(a.name());
            return new AchievementView(a.name(), a.track(), a.title(), a.description(), u != null,
                    u == null ? null : u.unlockedAt(), u != null && u.seenAt() == null,
                    u != null ? a.target() : a.progress(c), a.target(), u != null ? null : a.remaining(c));
        }).toList();
        return new Progress(new CollectionStats(c.places(), c.cities(), c.types(),
                br.dev.jobson.tv.place.PlaceType.values().length, c.trips(), c.photos()), views);
    }

    @Transactional
    public void markSeen(UUID userId) {
        store.markSeen(userId, clock.instant());
    }
}
