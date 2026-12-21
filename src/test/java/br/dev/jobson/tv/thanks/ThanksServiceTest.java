package br.dev.jobson.tv.thanks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.push.PushNotifier;
import br.dev.jobson.tv.thanks.ThanksStore.Pending;
import br.dev.jobson.tv.thanks.ThanksStore.Reason;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ThanksServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-21T22:00:00Z");
    private final ThanksStore store = mock(ThanksStore.class);
    private final PushNotifier push = mock(PushNotifier.class);
    private final ThanksService service = new ThanksService(store, push, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID me = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final UUID place = UUID.randomUUID();

    @Test
    void theSummaryNamesOneThankOrCountsMany() {
        assertThat(ThanksService.message(new Pending(owner, 1, 1, "Bia", "Cantina")).body())
                .isEqualTo("Bia agradeceu sua dica de Cantina.");
        assertThat(ThanksService.message(new Pending(owner, 3, 1, "Bia", "Cantina")).body())
                .isEqualTo("Bia agradeceu 3 dicas suas.");
        var many = ThanksService.message(new Pending(owner, 4, 3, "Bia", "Cantina"));
        assertThat(many).isEqualTo(new PushNotifier.Message("Valeu a dica!", "3 amigos agradeceram suas dicas.",
                "/account", "thanks"));
    }

    @Test
    void sendsOneSummaryPerOwnerAndMarksItSent() {
        UUID other = UUID.randomUUID();
        when(store.pending()).thenReturn(List.of(new Pending(owner, 2, 2, "Bia", "Bar"),
                new Pending(other, 1, 1, "Caio", "Café")));
        service.sendDailySummary();
        verify(store).markNotified(owner, NOW);
        verify(store).markNotified(other, NOW);
        verify(push).notify(List.of(owner), new PushNotifier.Message("Valeu a dica!", "2 amigos agradeceram suas dicas.",
                "/account", "thanks"));
    }

    @Test
    void thanksOnlyAfterUsingTheTipOfAFriend() {
        when(store.friendOwner(place, me)).thenReturn(Optional.empty());
        assertThat(service.state(me, place)).isEqualTo(new ThanksService.State(false, false));
        assertThatThrownBy(() -> service.thank(me, place)).isInstanceOf(br.dev.jobson.tv.common.NotFoundException.class);

        when(store.friendOwner(place, me)).thenReturn(Optional.of(owner));
        when(store.reason(place, me)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.thank(me, place))
                .hasMessage("Agradeça depois de salvar, recomendar ou ir por indicação.");
        verify(store, never()).add(place, me, owner, Reason.SAVED, NOW);

        when(store.reason(place, me)).thenReturn(Optional.of(Reason.SAVED));
        assertThat(service.state(me, place)).isEqualTo(new ThanksService.State(true, false));
        service.thank(me, place);
        verify(store).add(place, me, owner, Reason.SAVED, NOW);
        service.markSeen(me);
        verify(store).markSeen(me, NOW);
        service.received(me);
        verify(store).received(me, ThanksService.LIST_LIMIT);
    }
}
