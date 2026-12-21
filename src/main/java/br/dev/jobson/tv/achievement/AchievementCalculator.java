package br.dev.jobson.tv.achievement;

import br.dev.jobson.tv.place.PlaceType;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Works out the counters behind the achievements from the user's places. Pure: no database, easy to test.
 *
 * <p>Anti-farm: the collection grows with variety, not volume. A place of the same type within
 * {@value #SAME_SPOT_METERS} m of one already counted is a repeat and does not count, and at most {@value #MAX_PER_TRIP}
 * places count per trip (or per visit day, for places outside a trip).
 */
public final class AchievementCalculator {

    static final double SAME_SPOT_METERS = 100;
    static final double REFERRAL_METERS = 200;
    static final int MAX_PER_TRIP = 10;

    /** One of the user's places, with what matters for the achievements. */
    public record PlaceFact(UUID id, PlaceType type, double latitude, double longitude, String city, UUID tripId,
                            LocalDate visitedOn, Instant createdAt, boolean hasTip, int photos) {}

    /** A friend's place on the user's "Quero ir", and when it was saved. */
    public record SavedFact(UUID placeId, UUID ownerId, double latitude, double longitude, Instant savedAt) {}

    /** The user's place {@code placeId} was registered near the friend's place {@code sourcePlaceId}. */
    public record Referral(UUID placeId, UUID sourcePlaceId, UUID sourceUserId) {}

    public record Counts(int places, int cities, int types, int trips, int photos, int cafes, int beaches,
                         int placesWithTips, int bestTripPlaces, int bestTripCities, int referrals) {}

    public record Result(Counts counts, List<Referral> newReferrals) {}

    private AchievementCalculator() {}

    /**
     * @param knownReferrals places of the user already recorded as "Fui por indicação" (they keep counting even if
     *                       the friend's place was removed from "Quero ir" or deleted later)
     */
    public static Result calculate(Collection<PlaceFact> places, Collection<SavedFact> saved, Set<UUID> knownReferrals) {
        List<PlaceFact> counted = counted(places);

        Set<String> cities = new HashSet<>();
        Set<PlaceType> types = EnumSet.noneOf(PlaceType.class);
        Map<UUID, Integer> tripPlaces = new HashMap<>();
        Map<UUID, Set<String>> tripCities = new HashMap<>();
        int photos = 0;
        int cafes = 0;
        int beaches = 0;
        int withTips = 0;
        for (PlaceFact p : counted) {
            String city = normalizeCity(p.city());
            if (city != null) {
                cities.add(city);
            }
            types.add(p.type());
            photos += p.photos();
            cafes += p.type() == PlaceType.CAFE ? 1 : 0;
            beaches += p.type() == PlaceType.BEACH ? 1 : 0;
            withTips += p.hasTip() ? 1 : 0;
            if (p.tripId() != null) {
                tripPlaces.merge(p.tripId(), 1, Integer::sum);
                if (city != null) {
                    tripCities.computeIfAbsent(p.tripId(), k -> new HashSet<>()).add(city);
                }
            }
        }

        List<Referral> referrals = new ArrayList<>();
        Set<UUID> referred = new HashSet<>(knownReferrals);
        for (PlaceFact p : counted) {
            if (referred.contains(p.id())) {
                continue;
            }
            saved.stream()
                    .filter(s -> !s.savedAt().isAfter(p.createdAt()))
                    .filter(s -> meters(s.latitude(), s.longitude(), p.latitude(), p.longitude()) <= REFERRAL_METERS)
                    .min(Comparator.comparingDouble(s -> meters(s.latitude(), s.longitude(), p.latitude(), p.longitude())))
                    .ifPresent(s -> {
                        referrals.add(new Referral(p.id(), s.placeId(), s.ownerId()));
                        referred.add(p.id());
                    });
        }
        Set<UUID> countedIds = new HashSet<>(counted.stream().map(PlaceFact::id).toList());
        int referralCount = (int) referred.stream().filter(countedIds::contains).count();

        Counts counts = new Counts(counted.size(), cities.size(), types.size(), tripPlaces.size(), photos, cafes, beaches,
                withTips, tripPlaces.values().stream().mapToInt(Integer::intValue).max().orElse(0),
                tripCities.values().stream().mapToInt(Set::size).max().orElse(0), referralCount);
        return new Result(counts, referrals);
    }

    /**
     * The places that count, in the order they were registered: a repeat (same type within {@value #SAME_SPOT_METERS}
     * m of one already counted) and anything past {@value #MAX_PER_TRIP} per trip or visit day is left out.
     * Also used for group challenges, over the places of all members together.
     */
    public static List<PlaceFact> counted(Collection<PlaceFact> places) {
        List<PlaceFact> ordered = places.stream()
                .sorted(Comparator.comparing(PlaceFact::createdAt).thenComparing(PlaceFact::id)).toList();
        List<PlaceFact> counted = new ArrayList<>();
        Map<Object, Integer> perGroup = new HashMap<>();
        for (PlaceFact p : ordered) {
            boolean repeat = counted.stream().anyMatch(c -> c.type() == p.type()
                    && meters(c.latitude(), c.longitude(), p.latitude(), p.longitude()) <= SAME_SPOT_METERS);
            if (repeat) {
                continue;
            }
            Object group = p.tripId() != null ? p.tripId() : p.visitedOn();
            if (perGroup.merge(group, 1, Integer::sum) > MAX_PER_TRIP) {
                continue;
            }
            counted.add(p);
        }
        return counted;
    }

    /** "São Paulo", "sao paulo " and "SAO PAULO" are the same city. Blank means no city. */
    static String normalizeCity(String city) {
        if (city == null || city.isBlank()) {
            return null;
        }
        String plain = Normalizer.normalize(city.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /** Great-circle distance in metres. */
    static double meters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6_371_000;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
