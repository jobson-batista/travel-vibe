package br.dev.jobson.tv.challenge;

import br.dev.jobson.tv.achievement.AchievementCalculator;
import br.dev.jobson.tv.challenge.ChallengeStore.Member;
import br.dev.jobson.tv.challenge.ChallengeStore.Row;
import br.dev.jobson.tv.challenge.ChallengeStore.Status;
import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.common.RateLimiter;
import br.dev.jobson.tv.push.PushNotifier;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Group challenges: one shared goal and one progress bar. Cooperative by design: nobody's own count is ever shown,
 * there is no ranking and no individual prize. Only members see a challenge.
 */
@Service
public class ChallengeService {

    static final ZoneId ZONE = ZoneId.of("America/Fortaleza");
    static final int MAX_PEOPLE = 20;
    static final int MAX_OPEN = 10;
    static final int MAX_DAYS = 366;
    static final int MAX_CREATES = 20;

    public enum State { UPCOMING, ACTIVE, ENDED, COMPLETED }

    public record MemberView(String name, String username, UUID avatarId, boolean joined) {}

    /** {@code progress}: places the group registered that count, never more than the goal. */
    public record ChallengeView(UUID id, String title, int target, int progress, LocalDate startsOn, LocalDate endsOn,
                                State state, Instant completedAt, String createdBy, boolean createdByMe,
                                boolean joined, List<MemberView> members) {}

    private final ChallengeStore store;
    private final PushNotifier push;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public ChallengeService(ChallengeStore store, PushNotifier push, RateLimiter rateLimiter, Clock clock) {
        this.store = store;
        this.push = push;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    @Transactional
    public ChallengeView create(UUID me, ChallengeRequest r) {
        String key = "challenge:" + me;
        if (rateLimiter.isBlocked(key)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas seguidas. Tente mais tarde.");
        }
        rateLimiter.record(key, MAX_CREATES);
        String title = r.title().strip();
        LocalDate today = today();
        if (r.endsOn().isBefore(r.startsOn())) {
            throw bad("O fim precisa ser depois do início.");
        }
        if (r.endsOn().isBefore(today)) {
            throw bad("Escolha um período que ainda não acabou.");
        }
        if (ChronoUnit.DAYS.between(r.startsOn(), r.endsOn()) >= MAX_DAYS || r.startsOn().isAfter(today.plusDays(MAX_DAYS))) {
            throw bad("O desafio pode durar até um ano e começar em até um ano.");
        }
        Set<UUID> people = new LinkedHashSet<>(r.people() == null ? List.of() : r.people());
        if (r.tripId() != null) {
            List<UUID> trip = store.tripPeople(r.tripId(), me);
            if (trip.isEmpty()) {
                throw new NotFoundException();
            }
            people.addAll(trip);
        }
        people.remove(me);
        if (people.isEmpty()) {
            throw bad("Chame pelo menos uma pessoa: o desafio é do grupo.");
        }
        if (people.size() >= MAX_PEOPLE) {
            throw bad("Um desafio pode ter até 20 pessoas.");
        }
        // Same answer for someone who is not a friend and for an id that does not exist.
        if (!store.invitable(me).containsAll(people)) {
            throw bad("Só dá para chamar amigos ou pessoas das suas viagens.");
        }
        if (store.openCount(me, today) >= MAX_OPEN) {
            throw bad("Você já está em 10 desafios em andamento.");
        }
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        store.create(id, me, title, r.target(), r.startsOn(), r.endsOn(), people, now);
        ChallengeView view = view(store.find(id).orElseThrow(), me);
        push.notify(people, new PushNotifier.Message(view.createdBy() + " chamou você para um desafio",
                PushNotifier.shorten(title + ": " + r.target() + " lugares até " + r.endsOn().getDayOfMonth() + "/"
                        + r.endsOn().getMonthValue(), 140), "/challenges/" + id, "challenge-" + id));
        evaluate(id);
        return view(store.find(id).orElseThrow(), me);
    }

    @Transactional
    public List<ChallengeView> list(UUID me) {
        return store.of(me).stream().map(c -> view(evaluated(c), me)).toList();
    }

    @Transactional
    public ChallengeView get(UUID me, UUID id) {
        return view(evaluated(visible(me, id)), me);
    }

    @Transactional
    public ChallengeView join(UUID me, UUID id) {
        Row c = store.find(id).orElseThrow(NotFoundException::new);
        Status s = store.status(id, me).orElseThrow(NotFoundException::new);
        if (s != Status.JOINED) {
            if (c.endsOn().isBefore(today())) {
                throw bad("Este desafio já terminou.");
            }
            store.join(id, me);
        }
        return view(evaluated(c), me);
    }

    @Transactional
    public void decline(UUID me, UUID id) {
        if (store.status(id, me).orElse(null) != Status.INVITED) {
            throw new NotFoundException();
        }
        store.decline(id, me);
    }

    /** What the user registered while taking part keeps counting for the group. */
    @Transactional
    public void leave(UUID me, UUID id) {
        if (store.status(id, me).orElse(null) != Status.JOINED) {
            throw new NotFoundException();
        }
        store.leave(id, me, clock.instant());
    }

    /** After the user saves a place: it may complete one of their challenges. */
    @Transactional
    public void evaluateFor(UUID userId) {
        for (UUID id : store.openJoined(userId)) {
            evaluate(id);
        }
    }

    private Row visible(UUID me, UUID id) {
        Status s = store.status(id, me).orElse(null);
        if (s == null || s == Status.LEFT) {
            throw new NotFoundException();
        }
        return store.find(id).orElseThrow(NotFoundException::new);
    }

    private Row evaluated(Row c) {
        return c.completedAt() == null && evaluate(c.id()) ? store.find(c.id()).orElseThrow() : c;
    }

    /** Marks the goal as reached the first time the group gets there, and tells the members once. */
    private boolean evaluate(UUID id) {
        Row c = store.find(id).orElseThrow();
        int count = progress(c);
        if (count < c.target() || !store.complete(id, clock.instant())) {
            return false;
        }
        List<UUID> joined = store.members(id).stream().filter(m -> m.status() == Status.JOINED)
                .map(Member::userId).toList();
        push.notify(joined, new PushNotifier.Message("Meta batida: " + PushNotifier.shorten(c.title(), 60),
                "O grupo chegou a " + c.target() + " lugares.", "/challenges/" + id,
                "challenge-" + id));
        return true;
    }

    private int progress(Row c) {
        return AchievementCalculator.counted(store.contributions(c.id(), c.startsOn(), c.endsOn())).size();
    }

    private ChallengeView view(Row c, UUID me) {
        LocalDate today = today();
        State state = c.completedAt() != null ? State.COMPLETED
                : today.isBefore(c.startsOn()) ? State.UPCOMING
                : today.isAfter(c.endsOn()) ? State.ENDED : State.ACTIVE;
        List<Member> members = store.members(c.id());
        List<MemberView> visible = members.stream().filter(m -> m.status() != Status.LEFT)
                .map(m -> new MemberView(m.name(), m.username(), m.avatarId(), m.status() == Status.JOINED)).toList();
        boolean joined = members.stream().anyMatch(m -> m.userId().equals(me) && m.status() == Status.JOINED);
        return new ChallengeView(c.id(), c.title(), c.target(), Math.min(progress(c), c.target()), c.startsOn(),
                c.endsOn(), state, c.completedAt(), c.creatorName(), me.equals(c.creatorId()), joined, visible);
    }

    private static BusinessException bad(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, message);
    }
}
