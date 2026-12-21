package br.dev.jobson.tv.achievement;

import br.dev.jobson.tv.achievement.AchievementCalculator.Counts;
import java.util.function.ToIntFunction;

/**
 * The catalog. {@code track} groups milestones of the same counter, so the app shows the next one of each track.
 * Titles and descriptions are user-facing (PT-BR).
 */
public enum Achievement {
    FIRST_PLACE("places", "Primeira parada", "Registre o primeiro lugar.", 1, Counts::places, "lugar", "lugares"),
    PLACES_10("places", "Pé na estrada", "Registre 10 lugares.", 10, Counts::places, "lugar", "lugares"),
    PLACES_50("places", "Estradeiro", "Registre 50 lugares.", 50, Counts::places, "lugar", "lugares"),
    PLACES_100("places", "Cem paradas", "Registre 100 lugares.", 100, Counts::places, "lugar", "lugares"),
    CITIES_5("cities", "Cinco cidades", "Registre lugares em 5 cidades.", 5, Counts::cities, "cidade", "cidades"),
    CITIES_25("cities", "Vinte e cinco cidades", "Registre lugares em 25 cidades.", 25, Counts::cities, "cidade", "cidades"),
    CAFE_10("cafes", "Caçador de café", "Registre 10 cafés.", 10, Counts::cafes, "café", "cafés"),
    BEACH_5("beaches", "Pé na areia", "Registre 5 praias.", 5, Counts::beaches, "praia", "praias"),
    TYPES_8("types", "Eclético", "Registre lugares de 8 tipos diferentes.", 8, Counts::types, "tipo", "tipos"),
    TRIP_COMPLETE("tripPlaces", "Viagem completa", "Registre 5 lugares numa mesma viagem.", 5, Counts::bestTripPlaces,
            "lugar", "lugares"),
    TRIP_LONG("tripCities", "Viagem longa", "Registre lugares em 3 cidades numa mesma viagem.", 3,
            Counts::bestTripCities, "cidade", "cidades"),
    GUIDE_10("guide", "Guia", "Deixe dicas em 10 lugares.", 10, Counts::placesWithTips, "lugar", "lugares"),
    PHOTOGRAPHER_50("photos", "Fotógrafo", "Guarde 50 fotos nos seus lugares.", 50, Counts::photos, "foto", "fotos"),
    REFERRAL("referral", "Fui por indicação", "Registre um lugar que estava no seu \"Quero ir\".", 1,
            Counts::referrals, "lugar", "lugares");

    private final String track;
    private final String title;
    private final String description;
    private final int target;
    private final ToIntFunction<Counts> counter;
    private final String one;
    private final String many;

    Achievement(String track, String title, String description, int target, ToIntFunction<Counts> counter, String one,
                String many) {
        this.track = track;
        this.title = title;
        this.description = description;
        this.target = target;
        this.counter = counter;
        this.one = one;
        this.many = many;
    }

    public String track() { return track; }
    public String title() { return title; }
    public String description() { return description; }
    public int target() { return target; }

    int progress(Counts c) {
        return Math.min(counter.applyAsInt(c), target);
    }

    boolean reached(Counts c) {
        return counter.applyAsInt(c) >= target;
    }

    /** "Falta 1 cidade", "Faltam 3 lugares". */
    String remaining(Counts c) {
        int left = target - progress(c);
        return left == 1 ? "Falta 1 " + one : "Faltam " + left + " " + many;
    }
}
