package br.dev.jobson.tv.recap;

import static org.assertj.core.api.Assertions.assertThat;

import br.dev.jobson.tv.place.PlaceType;
import br.dev.jobson.tv.recap.RecapCalculator.Companion;
import br.dev.jobson.tv.recap.RecapCalculator.PlaceFact;
import br.dev.jobson.tv.recap.RecapCalculator.UnlockFact;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecapCalculatorTest {

    private static PlaceFact place(String name, String city, PlaceType type, int rating, String day, UUID trip,
                                   UUID photo) {
        return new PlaceFact(UUID.randomUUID(), name, city, type, rating, LocalDate.parse(day), trip, photo);
    }

    @Test
    void aYearWithoutPlacesIsNotReadyAndHasNothingMadeUp() {
        var r = RecapCalculator.calculate(2026, List.of(), Map.of(), List.of(), List.of());
        assertThat(r.ready()).isFalse();
        assertThat(r.places()).isZero();
        assertThat(r.topCities()).isEmpty();
        assertThat(r.favoriteType()).isNull();
        assertThat(r.bestPlace()).isNull();
        assertThat(r.travelFriend()).isNull();
        assertThat(r.achievements()).isEmpty();
    }

    @Test
    void placesBelongToTheYearOfTheirVisitDay() {
        UUID trip = UUID.randomUUID();
        UUID photo = UUID.randomUUID();
        var newYearsEve = place("Réveillon", "São Paulo", PlaceType.BAR, 4, "2026-12-31", trip, null);
        var january = place("Ressaca", "Sao Paulo", PlaceType.CAFE, 5, "2027-01-01", trip, null);
        var lastYear = place("Velho", "Natal", PlaceType.BEACH, 5, "2025-12-31", null, null);
        var cafe = place("Café", "sao paulo", PlaceType.CAFE, 4, "2026-03-02", null, photo);
        var bar = place("Bar", "Olinda", PlaceType.BAR, 3, "2026-05-10", trip, null);
        var r = RecapCalculator.calculate(2026, List.of(newYearsEve, january, lastYear, cafe, bar),
                Map.of(cafe.id(), 2, january.id(), 5), List.of(), List.of());
        assertThat(r.places()).isEqualTo(3);
        assertThat(r.ready()).isTrue();
        assertThat(r.cities()).isEqualTo(2);
        assertThat(r.topCities()).extracting(RecapCalculator.CityCount::name).containsExactly("sao paulo", "Olinda");
        assertThat(r.topCities().getFirst().places()).isEqualTo(2);
        assertThat(r.trips()).isEqualTo(1);
        assertThat(r.photos()).isEqualTo(2);
        // BAR has 2 places, CAFE 1.
        assertThat(r.favoriteType()).isEqualTo(new RecapCalculator.FavoriteType(PlaceType.BAR, 2));
        // Two places rated 4: the one with a photo wins.
        assertThat(r.bestPlace().id()).isEqualTo(cafe.id());
        assertThat(r.bestPlace().photoId()).isEqualTo(photo);
    }

    @Test
    void favoriteTypeAndBestPlaceTiesAreStable() {
        var cafe = place("Café", "Recife", PlaceType.CAFE, 5, "2026-02-01", null, null);
        var bar = place("Bar", "Recife", PlaceType.BAR, 5, "2026-04-01", null, null);
        var r = RecapCalculator.calculate(2026, List.of(bar, cafe), Map.of(), List.of(), List.of());
        assertThat(r.favoriteType().type()).isEqualTo(PlaceType.CAFE); // first visited in the year
        assertThat(r.bestPlace().name()).isEqualTo("Bar"); // same rating, no photos: most recent visit
    }

    @Test
    void travelFriendIsTheOneOnMostTripsAndTiesGoToTheMostRecentTrip() {
        UUID t1 = UUID.randomUUID();
        UUID t2 = UUID.randomUUID();
        UUID t3 = UUID.randomUUID();
        UUID oldTrip = UUID.randomUUID();
        var places = List.of(
                place("A", "Recife", PlaceType.BAR, 4, "2026-01-10", t1, null),
                place("B", "Recife", PlaceType.BAR, 4, "2026-06-10", t2, null),
                place("C", "Recife", PlaceType.BAR, 4, "2026-09-10", t3, null),
                place("D", "Recife", PlaceType.BAR, 4, "2025-09-10", oldTrip, null));
        UUID bia = UUID.randomUUID();
        UUID caio = UUID.randomUUID();
        UUID dora = UUID.randomUUID();
        var companions = List.of(
                new Companion(t1, bia, "Bia", "bia", null), new Companion(t2, caio, "Caio", "caio", null),
                new Companion(t3, bia, "Bia", "bia", null), new Companion(t3, caio, "Caio", "caio", null),
                // Last year's trips do not count.
                new Companion(oldTrip, dora, "Dora", "dora", null), new Companion(oldTrip, caio, "Caio", "caio", null));
        var friend = RecapCalculator.calculate(2026, places, Map.of(), companions, List.of()).travelFriend();
        // Bia and Caio: 2 trips each, both on t3 (the most recent): the name decides.
        assertThat(friend).isEqualTo(new RecapCalculator.TravelFriend("Bia", "bia", null, 2));

        var withoutT3 = companions.subList(0, 2);
        // Bia (t1, January) and Caio (t2, June), 1 trip each: Caio was on the most recent one.
        assertThat(RecapCalculator.calculate(2026, places, Map.of(), withoutT3, List.of()).travelFriend().name())
                .isEqualTo("Caio");
    }

    @Test
    void achievementsCountInTheYearOfTheirUnlockInFortaleza() {
        var unlocks = List.of(
                // 23:30 on 31 Dec in Fortaleza (UTC-3), already 2027 in UTC.
                new UnlockFact("CAFE_10", Instant.parse("2027-01-01T02:30:00Z")),
                // 00:30 on 1 Jan 2027 in Fortaleza.
                new UnlockFact("BEACH_5", Instant.parse("2027-01-01T03:30:00Z")),
                new UnlockFact("FIRST_PLACE", Instant.parse("2026-03-01T12:00:00Z")),
                new UnlockFact("REMOVED_FROM_CATALOG", Instant.parse("2026-03-01T12:00:00Z")));
        var r = RecapCalculator.calculate(2026, List.of(), Map.of(), List.of(), unlocks);
        assertThat(r.achievements()).extracting(RecapCalculator.AchievementItem::title)
                .containsExactly("Primeira parada", "Caçador de café");
    }
}
