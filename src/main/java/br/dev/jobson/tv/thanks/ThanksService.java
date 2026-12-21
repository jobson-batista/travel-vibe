package br.dev.jobson.tv.thanks;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.push.PushNotifier;
import br.dev.jobson.tv.thanks.ThanksStore.Pending;
import br.dev.jobson.tv.thanks.ThanksStore.Received;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Valeu a dica": private recognition, one tap from a friend who used the tip. No public like, no counter. The owner
 * gets at most one notification a day, a summary sent in the evening.
 */
@Service
public class ThanksService {

    static final int LIST_LIMIT = 30;

    /** {@code canThank}: the user saved, recommended or went because of this place and has not thanked yet. */
    public record State(boolean canThank, boolean thanked) {}

    private final ThanksStore store;
    private final PushNotifier push;
    private final Clock clock;

    public ThanksService(ThanksStore store, PushNotifier push, Clock clock) {
        this.store = store;
        this.push = push;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public State state(UUID me, UUID placeId) {
        if (store.friendOwner(placeId, me).isEmpty()) {
            return new State(false, false);
        }
        boolean thanked = store.thanked(placeId, me);
        return new State(!thanked && store.reason(placeId, me).isPresent(), thanked);
    }

    /** Only a friend of the owner, and only after using the tip. Thanking twice is the same as once. */
    @Transactional
    public void thank(UUID me, UUID placeId) {
        UUID owner = store.friendOwner(placeId, me).orElseThrow(NotFoundException::new);
        ThanksStore.Reason reason = store.reason(placeId, me).orElseThrow(() -> new BusinessException(
                HttpStatus.BAD_REQUEST, "Agradeça depois de salvar, recomendar ou ir por indicação."));
        store.add(placeId, me, owner, reason, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<Received> received(UUID me) {
        return store.received(me, LIST_LIMIT);
    }

    @Transactional
    public void markSeen(UUID me) {
        store.markSeen(me, clock.instant());
    }

    /** Once a day, in the evening in Fortaleza: one summary per owner with new thanks. */
    @Scheduled(cron = "0 0 19 * * *", zone = "America/Fortaleza")
    @Transactional
    public void sendDailySummary() {
        Instant now = clock.instant();
        for (Pending p : store.pending()) {
            store.markNotified(p.ownerId(), now);
            push.notify(List.of(p.ownerId()), message(p));
        }
    }

    static PushNotifier.Message message(Pending p) {
        String body = p.count() == 1
                ? p.lastGiver() + " agradeceu sua dica de " + p.lastPlace() + "."
                : p.givers() == 1
                        ? p.lastGiver() + " agradeceu " + p.count() + " dicas suas."
                        : p.givers() + " amigos agradeceram suas dicas.";
        return new PushNotifier.Message("Valeu a dica!", PushNotifier.shorten(body, 140), "/account", "thanks");
    }
}
