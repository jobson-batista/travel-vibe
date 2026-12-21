package br.dev.jobson.tv.recap;

import br.dev.jobson.tv.achievement.Achievement;
import br.dev.jobson.tv.place.PlaceType;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Works out a user's year on the road. Pure: no database. A place belongs to the year of the day it was visited (the
 * date the user typed); an achievement, to the year of its unlock moment in the app's time zone.
 * Only real numbers: no distance, because the app does not measure the route.
 */
public final class RecapCalculator {

    /** Brazil's Northeast, where the app is used; no daylight saving time. */
    public static final ZoneId ZONE = ZoneId.of("America/Fortaleza");
    /** Below this, the recap would say little: the app shows how many places are missing instead. */
    public static final int MIN_PLACES = 3;
    static final int TOP_CITIES = 3;

    public record PlaceFact(UUID id, String name, String city, PlaceType type, int rating, LocalDate visitedOn,
                            UUID tripId, UUID photoId) {}

    /** Someone on one of the user's trips (owner or member) who is an accepted friend. */
    public record Companion(UUID tripId, UUID userId, String name, String username, UUID avatarId) {}

    public record UnlockFact(String code, Instant unlockedAt) {}

    public record CityCount(String name, int places) {}

    public record FavoriteType(PlaceType type, int places) {}

    public record BestPlace(UUID id, String name, String city, PlaceType type, int rating, UUID photoId) {}

    public record TravelFriend(String name, String username, UUID avatarId, int trips) {}

    public record AchievementItem(String code, String title) {}

    public record Recap(int year, boolean ready, int minPlaces, int places, int cities, int trips, int photos,
                       List<CityCount> topCities, FavoriteType favoriteType, BestPlace bestPlace,
                       TravelFriend travelFriend, List<AchievementItem> achievements) {}

    private RecapCalculator() {}

    public static Recap calculate(int year, Collection<PlaceFact> allPlaces, Map<UUID, Integer> photosPerPlace,
                                  Collection<Companion> companions, Collection<UnlockFact> unlocks) {
        List<PlaceFact> places = allPlaces.stream().filter(p -> p.visitedOn().getYear() == year)
                .sorted(Comparator.comparing(PlaceFact::visitedOn).thenComparing(PlaceFact::name)).toList();

        // Cities: same city however it was written; shown with the spelling of its first visit.
        Map<String, String> cityNames = new LinkedHashMap<>();
        Map<String, Integer> cityCounts = new HashMap<>();
        Map<PlaceType, Integer> typeCounts = new HashMap<>();
        Map<PlaceType, LocalDate> typeFirst = new HashMap<>();
        Map<UUID, LocalDate> tripLast = new HashMap<>();
        int photos = 0;
        for (PlaceFact p : places) {
            String key = cityKey(p.city());
            if (key != null) {
                cityNames.putIfAbsent(key, p.city().strip());
                cityCounts.merge(key, 1, Integer::sum);
            }
            typeCounts.merge(p.type(), 1, Integer::sum);
            typeFirst.putIfAbsent(p.type(), p.visitedOn());
            if (p.tripId() != null) {
                tripLast.merge(p.tripId(), p.visitedOn(), (a, b) -> a.isAfter(b) ? a : b);
            }
            photos += photosPerPlace.getOrDefault(p.id(), 0);
        }

        List<CityCount> topCities = cityNames.keySet().stream()
                .sorted(Comparator.comparing((String k) -> -cityCounts.get(k)))
                .limit(TOP_CITIES).map(k -> new CityCount(cityNames.get(k), cityCounts.get(k))).toList();

        // Ties: the type visited first in the year.
        FavoriteType favorite = typeCounts.entrySet().stream()
                .min(Comparator.comparing((Map.Entry<PlaceType, Integer> e) -> -e.getValue())
                        .thenComparing(e -> typeFirst.get(e.getKey())))
                .map(e -> new FavoriteType(e.getKey(), e.getValue())).orElse(null);

        // Ties: one with a photo, then the most recent visit, then the name.
        BestPlace best = places.stream()
                .min(Comparator.comparing((PlaceFact p) -> -p.rating())
                        .thenComparing(p -> p.photoId() == null)
                        .thenComparing(PlaceFact::visitedOn, Comparator.reverseOrder())
                        .thenComparing(PlaceFact::name))
                .map(p -> new BestPlace(p.id(), p.name(), p.city(), p.type(), p.rating(), p.photoId())).orElse(null);

        return new Recap(year, places.size() >= MIN_PLACES, MIN_PLACES, places.size(), cityNames.size(),
                tripLast.size(), photos, topCities, favorite, best, travelFriend(tripLast, companions),
                achievements(year, unlocks));
    }

    /**
     * The friend on most of the year's trips. Ties: the one on the most recent of those trips, then the name, so the
     * answer does not change between calls.
     */
    static TravelFriend travelFriend(Map<UUID, LocalDate> tripLast, Collection<Companion> companions) {
        Map<UUID, Set<UUID>> tripsOf = new HashMap<>();
        Map<UUID, LocalDate> lastWith = new HashMap<>();
        Map<UUID, Companion> who = new HashMap<>();
        for (Companion c : companions) {
            LocalDate last = tripLast.get(c.tripId());
            if (last == null) {
                continue;
            }
            tripsOf.computeIfAbsent(c.userId(), k -> new HashSet<>()).add(c.tripId());
            lastWith.merge(c.userId(), last, (a, b) -> a.isAfter(b) ? a : b);
            who.putIfAbsent(c.userId(), c);
        }
        return tripsOf.keySet().stream()
                .min(Comparator.comparing((UUID u) -> -tripsOf.get(u).size())
                        .thenComparing(lastWith::get, Comparator.reverseOrder())
                        .thenComparing(u -> who.get(u).name().toLowerCase(Locale.ROOT)))
                .map(u -> new TravelFriend(who.get(u).name(), who.get(u).username(), who.get(u).avatarId(),
                        tripsOf.get(u).size()))
                .orElse(null);
    }

    static List<AchievementItem> achievements(int year, Collection<UnlockFact> unlocks) {
        Map<String, Achievement> catalog = new HashMap<>();
        for (Achievement a : Achievement.values()) {
            catalog.put(a.name(), a);
        }
        return unlocks.stream()
                .filter(u -> catalog.containsKey(u.code()) && u.unlockedAt().atZone(ZONE).getYear() == year)
                .sorted(Comparator.comparing(UnlockFact::unlockedAt))
                .map(u -> new AchievementItem(u.code(), catalog.get(u.code()).title())).toList();
    }

    static String cityKey(String city) {
        if (city == null || city.isBlank()) {
            return null;
        }
        String plain = Normalizer.normalize(city.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
