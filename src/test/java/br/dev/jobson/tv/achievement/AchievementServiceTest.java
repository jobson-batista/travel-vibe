package br.dev.jobson.tv.achievement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.achievement.AchievementCalculator.PlaceFact;
import br.dev.jobson.tv.place.PlaceType;
import br.dev.jobson.tv.push.PushNotifier;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AchievementServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
    private final AchievementStore store = mock(AchievementStore.class);
    private final PushNotifier push = mock(PushNotifier.class);
    private final AchievementService service = new AchievementService(store, push, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID me = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        List<PlaceFact> places = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            places.add(new PlaceFact(UUID.randomUUID(), PlaceType.CAFE, -29.0 - i * 0.01, -50.0, "Gramado", null,
                    LocalDate.of(2026, 12, 1 + i), NOW.minusSeconds(1000 - i), false, 0));
        }
        when(store.places(me)).thenReturn(places);
        when(store.savedFromFriends(me)).thenReturn(List.of());
        when(store.referralPlaces(me)).thenReturn(Set.of());
    }

    @Test
    void severalNewAchievementsGoInOneNotification() {
        when(store.unlock(eq(me), any(), eq(NOW), eq(false))).thenReturn(true);
        service.evaluate(me);
        verify(push).notify(List.of(me), new PushNotifier.Message("3 conquistas novas",
                "Primeira parada, Pé na estrada, Caçador de café", "/account/achievements", "achievements"));
    }

    @Test
    void oneNewAchievementNamesItAndTheFirstCheckIsSilent() {
        when(store.unlock(eq(me), eq(Achievement.CAFE_10), eq(NOW), anyBoolean())).thenReturn(true);
        service.evaluate(me);
        verify(push).notify(List.of(me), new PushNotifier.Message("Conquista nova: Caçador de café",
                "Registre 10 cafés.", "/account/achievements", "achievements"));

        when(store.markFirstCheck(me, NOW)).thenReturn(true);
        service.evaluate(me);
        verify(store).unlock(me, Achievement.FIRST_PLACE, NOW, true);
        verify(push, org.mockito.Mockito.times(1)).notify(any(), any());
    }

    @Test
    void nothingNewNotifiesNobodyAndProgressShowsWhatIsLeft() {
        when(store.unlocked(me)).thenReturn(Map.of("FIRST_PLACE", new AchievementStore.Unlocked(NOW, null)));
        var progress = service.progress(me);
        verify(push, never()).notify(any(), any());
        assertThat(progress.collection().places()).isEqualTo(10);
        var first = progress.achievements().getFirst();
        assertThat(first.fresh()).isTrue();
        assertThat(first.remaining()).isNull();
        var cities = progress.achievements().stream().filter(a -> a.code().equals("CITIES_5")).findFirst().orElseThrow();
        assertThat(cities.unlocked()).isFalse();
        assertThat(cities.remaining()).isEqualTo("Faltam 4 cidades");
        service.markSeen(me);
        verify(store).markSeen(me, NOW);
    }
}
