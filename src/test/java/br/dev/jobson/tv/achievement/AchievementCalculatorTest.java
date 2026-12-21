package br.dev.jobson.tv.achievement;

import static org.assertj.core.api.Assertions.assertThat;

import br.dev.jobson.tv.achievement.AchievementCalculator.Counts;
import br.dev.jobson.tv.achievement.AchievementCalculator.PlaceFact;
import br.dev.jobson.tv.achievement.AchievementCalculator.SavedFact;
import br.dev.jobson.tv.place.PlaceType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AchievementCalculatorTest {

    private static final Instant T0 = Instant.parse("2026-12-01T12:00:00Z");
    /** About 1.1 km per 0.01 degree of latitude: far enough to be another spot. */
    private static final double STEP = 0.01;

    private int n;

    private PlaceFact place(PlaceType type, double lat, String city, UUID trip, boolean tip, int photos) {
        n++;
        return new PlaceFact(UUID.randomUUID(), type, lat, -50.0, city, trip, LocalDate.of(2026, 12, 1 + n % 20),
                T0.plusSeconds(n * 60L), tip, photos);
    }

    private static Counts counts(List<PlaceFact> places) {
        return AchievementCalculator.calculate(places, List.of(), Set.of()).counts();
    }

    @Test
    void aUserWithoutPlacesHasNothing() {
        Counts c = counts(List.of());
        assertThat(c).isEqualTo(new Counts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        assertThat(Achievement.FIRST_PLACE.reached(c)).isFalse();
        assertThat(Achievement.FIRST_PLACE.remaining(c)).isEqualTo("Falta 1 lugar");
        assertThat(Achievement.TYPES_8.remaining(c)).isEqualTo("Faltam 8 tipos");
    }

    @Test
    void countsVarietyCitiesTypesTipsAndPhotos() {
        UUID trip = UUID.randomUUID();
        var places = List.of(
                place(PlaceType.CAFE, -29.0, "Gramado", trip, true, 2),
                place(PlaceType.BEACH, -29.0 - STEP, "  são paulo ", trip, false, 1),
                place(PlaceType.BAR, -29.0 - 2 * STEP, "SAO PAULO", trip, true, 0),
                place(PlaceType.CAFE, -29.0 - 3 * STEP, null, null, false, 0),
                place(PlaceType.PARK, -29.0 - 4 * STEP, "Canela", trip, false, 5));
        Counts c = counts(places);
        assertThat(c.places()).isEqualTo(5);
        assertThat(c.cities()).isEqualTo(3); // Gramado, São Paulo (same city written three ways), Canela
        assertThat(c.types()).isEqualTo(4);
        assertThat(c.cafes()).isEqualTo(2);
        assertThat(c.beaches()).isEqualTo(1);
        assertThat(c.placesWithTips()).isEqualTo(2);
        assertThat(c.photos()).isEqualTo(8);
        assertThat(c.trips()).isEqualTo(1);
        assertThat(c.bestTripPlaces()).isEqualTo(4);
        assertThat(c.bestTripCities()).isEqualTo(3);
        assertThat(Achievement.TRIP_LONG.reached(c)).isTrue();
        assertThat(Achievement.TRIP_COMPLETE.reached(c)).isFalse();
    }

    @Test
    void theSameSpotAndTypeDoesNotCountTwiceButAnotherTypeThereDoes() {
        var first = place(PlaceType.CAFE, -29.0, "Gramado", null, false, 0);
        var again = place(PlaceType.CAFE, -29.0005, "Gramado", null, true, 3); // ~55 m away
        var barNextDoor = place(PlaceType.BAR, -29.0005, "Gramado", null, false, 0);
        var cafeAcrossTown = place(PlaceType.CAFE, -29.0 - STEP, "Gramado", null, false, 0);
        Counts c = counts(List.of(again, barNextDoor, first, cafeAcrossTown));
        assertThat(c.places()).isEqualTo(3);
        assertThat(c.cafes()).isEqualTo(2);
        assertThat(c.photos()).isZero(); // the repeat brings nothing, not even its photos
        assertThat(c.placesWithTips()).isZero();
    }

    @Test
    void atMostTenPlacesCountPerTripOrPerVisitDay() {
        UUID trip = UUID.randomUUID();
        List<PlaceFact> places = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            places.add(place(PlaceType.values()[i % 10], -29.0 - i * STEP, "Cidade " + i, trip, false, 0));
        }
        for (int i = 0; i < 12; i++) {
            places.add(new PlaceFact(UUID.randomUUID(), PlaceType.OTHER, -10.0 - i * STEP, -40.0, "Outra", null,
                    LocalDate.of(2026, 11, 5), T0.plusSeconds(10_000 + i), false, 0));
        }
        Counts c = counts(places);
        assertThat(c.places()).isEqualTo(20);
        assertThat(c.bestTripPlaces()).isEqualTo(10);
        assertThat(c.cities()).isEqualTo(11);
    }

    @Test
    void fuiPorIndicacaoNeedsAFriendsSavedPlaceWithin200mSavedBefore() {
        UUID friend = UUID.randomUUID();
        var near = place(PlaceType.RESTAURANT, -29.0, "Gramado", null, false, 0);
        var saved = new SavedFact(UUID.randomUUID(), friend, -29.0015, -50.0, T0); // ~167 m
        var tooFar = new SavedFact(UUID.randomUUID(), friend, -29.0025, -50.0, T0); // ~278 m
        var savedLater = new SavedFact(UUID.randomUUID(), friend, -29.0, -50.0, near.createdAt().plusSeconds(1));

        var r = AchievementCalculator.calculate(List.of(near), List.of(tooFar, savedLater, saved), Set.of());
        assertThat(r.counts().referrals()).isEqualTo(1);
        assertThat(r.newReferrals()).singleElement()
                .isEqualTo(new AchievementCalculator.Referral(near.id(), saved.placeId(), friend));

        assertThat(AchievementCalculator.calculate(List.of(near), List.of(tooFar, savedLater), Set.of())
                .counts().referrals()).isZero();
        // Already recorded: keeps counting with nothing on "Quero ir" anymore, and is not recorded again.
        var known = AchievementCalculator.calculate(List.of(near), List.of(), Set.of(near.id()));
        assertThat(known.counts().referrals()).isEqualTo(1);
        assertThat(known.newReferrals()).isEmpty();
    }

    @Test
    void distanceAndCityHelpers() {
        assertThat(AchievementCalculator.meters(-29.0, -50.0, -29.0, -50.0)).isZero();
        assertThat(AchievementCalculator.meters(0, 0, 1, 0)).isBetween(111_000.0, 111_400.0);
        assertThat(AchievementCalculator.normalizeCity(" ")).isNull();
        assertThat(AchievementCalculator.normalizeCity("Florianópolis")).isEqualTo("florianopolis");
    }
}
