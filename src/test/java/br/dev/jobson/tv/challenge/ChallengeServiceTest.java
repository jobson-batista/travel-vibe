package br.dev.jobson.tv.challenge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.achievement.AchievementCalculator.PlaceFact;
import br.dev.jobson.tv.challenge.ChallengeStore.Member;
import br.dev.jobson.tv.challenge.ChallengeStore.Row;
import br.dev.jobson.tv.challenge.ChallengeStore.Status;
import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.common.RateLimiter;
import br.dev.jobson.tv.place.PlaceType;
import br.dev.jobson.tv.push.PushNotifier;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ChallengeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private final ChallengeStore store = mock(ChallengeStore.class);
    private final PushNotifier push = mock(PushNotifier.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final RateLimiter limiter = new RateLimiter(Duration.ofMinutes(15), clock);
    private final ChallengeService service = new ChallengeService(store, push, limiter, clock);
    private final UUID me = UUID.randomUUID();
    private final UUID friend = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(store.invitable(me)).thenReturn(Set.of(friend));
    }

    private ChallengeRequest request(LocalDate starts, LocalDate ends, List<UUID> people, UUID trip) {
        return new ChallengeRequest(" Janeiro ", 3, starts, ends, people, trip);
    }

    private Row row(LocalDate ends, Instant completed) {
        return new Row(id, me, "Ana", "Janeiro", 2, TODAY.minusDays(5), ends, completed);
    }

    private static List<PlaceFact> places(int n) {
        return IntStream.range(0, n).mapToObj(i -> new PlaceFact(UUID.randomUUID(), PlaceType.BAR, -8 - i, -35, "Recife",
                null, TODAY, NOW, false, 0)).toList();
    }

    private void assertBad(ChallengeRequest r, String message) {
        assertThatThrownBy(() -> service.create(me, r)).isInstanceOf(BusinessException.class).hasMessage(message);
    }

    @Test
    void refusesPeriodsAndPeopleThatDoNotMakeAGroupChallenge() {
        assertBad(request(TODAY, TODAY.minusDays(1), List.of(friend), null), "O fim precisa ser depois do início.");
        assertBad(request(TODAY.minusDays(9), TODAY.minusDays(1), List.of(friend), null),
                "Escolha um período que ainda não acabou.");
        assertBad(request(TODAY, TODAY.plusDays(400), List.of(friend), null),
                "O desafio pode durar até um ano e começar em até um ano.");
        assertBad(request(TODAY.plusDays(367), TODAY.plusDays(370), List.of(friend), null),
                "O desafio pode durar até um ano e começar em até um ano.");
        assertBad(request(TODAY, TODAY, List.of(me), null), "Chame pelo menos uma pessoa: o desafio é do grupo.");
        assertBad(request(TODAY, TODAY, null, null), "Chame pelo menos uma pessoa: o desafio é do grupo.");
        List<UUID> crowd = new ArrayList<>(IntStream.range(0, 20).mapToObj(i -> UUID.randomUUID()).toList());
        assertBad(request(TODAY, TODAY, crowd, null), "Um desafio pode ter até 20 pessoas.");
        assertBad(request(TODAY, TODAY, List.of(UUID.randomUUID()), null),
                "Só dá para chamar amigos ou pessoas das suas viagens.");
        when(store.openCount(me, TODAY)).thenReturn(10);
        assertBad(request(TODAY, TODAY, List.of(friend), null), "Você já está em 10 desafios em andamento.");
        UUID trip = UUID.randomUUID();
        when(store.tripPeople(trip, me)).thenReturn(List.of());
        assertThatThrownBy(() -> service.create(me, request(TODAY, TODAY, null, trip)))
                .isInstanceOf(NotFoundException.class);
        verify(store, never()).create(any(), any(), anyString(), anyInt(), any(), any(), anyCollection(), any());
    }

    @Test
    void createsWithTheTripCompanionsAndInvitesThem() {
        UUID trip = UUID.randomUUID();
        when(store.tripPeople(trip, me)).thenReturn(List.of(me, friend));
        when(store.find(any())).thenAnswer(a -> Optional.of(new Row(a.getArgument(0), me, "Ana", "Janeiro", 3, TODAY,
                TODAY.plusDays(10), null)));
        var view = service.create(me, request(TODAY, TODAY.plusDays(10), null, trip));
        verify(store).create(eq(view.id()), eq(me), eq("Janeiro"), eq(3), eq(TODAY), eq(TODAY.plusDays(10)),
                eq(Set.of(friend)), eq(NOW));
        verify(push).notify(Set.of(friend), new PushNotifier.Message("Ana chamou você para um desafio",
                "Janeiro: 3 lugares até 31/12", "/challenges/" + view.id(), "challenge-" + view.id()));
        assertThat(view.createdByMe()).isTrue();
        assertThat(view.state()).isEqualTo(ChallengeService.State.ACTIVE);
    }

    @Test
    void tooManyCreationsAreBlocked() {
        for (int i = 0; i < ChallengeService.MAX_CREATES; i++) {
            limiter.record("challenge:" + me, ChallengeService.MAX_CREATES);
        }
        assertThatThrownBy(() -> service.create(me, request(TODAY, TODAY, List.of(friend), null)))
                .hasMessage("Muitas tentativas seguidas. Tente mais tarde.");
    }

    @Test
    void theGoalIsCelebratedOnlyByWhoeverMarksItFirst() {
        when(store.find(id)).thenReturn(Optional.of(row(TODAY.plusDays(3), null)));
        when(store.openJoined(me)).thenReturn(List.of(id));
        when(store.contributions(eq(id), any(), any())).thenReturn(places(2));
        UUID left = UUID.randomUUID();
        when(store.members(id)).thenReturn(List.of(new Member(me, "Ana", "ana", null, Status.JOINED),
                new Member(left, "Beto", "beto", null, Status.LEFT)));
        when(store.complete(id, NOW)).thenReturn(true, false);
        service.evaluateFor(me);
        service.evaluateFor(me);
        verify(push).notify(List.of(me), new PushNotifier.Message("Meta batida: Janeiro", "O grupo chegou a 2 lugares.",
                "/challenges/" + id, "challenge-" + id));

        when(store.contributions(eq(id), any(), any())).thenReturn(places(1));
        when(store.complete(id, NOW)).thenReturn(true);
        service.evaluateFor(me);
        verify(push, org.mockito.Mockito.times(1)).notify(any(), any());
    }

    @Test
    void statesAndMembershipRules() {
        when(store.members(id)).thenReturn(List.of());
        when(store.contributions(eq(id), any(), any())).thenReturn(places(0));
        when(store.find(id)).thenReturn(Optional.of(row(TODAY.minusDays(1), null)));
        when(store.status(id, me)).thenReturn(Optional.of(Status.INVITED));
        assertThat(service.get(me, id).state()).isEqualTo(ChallengeService.State.ENDED);
        assertThatThrownBy(() -> service.join(me, id)).hasMessage("Este desafio já terminou.");
        assertThatThrownBy(() -> service.leave(me, id)).isInstanceOf(NotFoundException.class);
        service.decline(me, id);
        verify(store).decline(id, me);

        when(store.find(id)).thenReturn(Optional.of(new Row(id, null, null, "Janeiro", 2, TODAY.plusDays(1),
                TODAY.plusDays(9), null)));
        when(store.status(id, me)).thenReturn(Optional.of(Status.JOINED));
        var upcoming = service.join(me, id);
        assertThat(upcoming.state()).isEqualTo(ChallengeService.State.UPCOMING);
        assertThat(upcoming.createdByMe()).isFalse();
        verify(store, never()).join(id, me);
        assertThatThrownBy(() -> service.decline(me, id)).isInstanceOf(NotFoundException.class);
        service.leave(me, id);
        verify(store).leave(id, me, NOW);

        when(store.status(id, me)).thenReturn(Optional.of(Status.LEFT));
        assertThatThrownBy(() -> service.get(me, id)).isInstanceOf(NotFoundException.class);
        when(store.status(id, me)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(me, id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.join(me, id)).isInstanceOf(NotFoundException.class);

        when(store.of(me)).thenReturn(List.of(row(TODAY.plusDays(1), NOW)));
        assertThat(service.list(me)).singleElement().extracting(ChallengeService.ChallengeView::state)
                .isEqualTo(ChallengeService.State.COMPLETED);
    }
}
