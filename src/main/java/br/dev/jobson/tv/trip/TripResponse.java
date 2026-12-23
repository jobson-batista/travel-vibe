package br.dev.jobson.tv.trip;

import br.dev.jobson.tv.place.PlaceResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * A trip as the API returns it. {@code places}, {@code members}, {@code stops} and {@code route} are filled only on
 * the detail endpoint. {@code mine}: I created it. {@code canPost}: I created it or was added, so my places can go
 * in it and I can plan its stops. {@code route}: the driving route, only while it matches the stops.
 */
public record TripResponse(
        String id, String name, LocalDate startedOn, LocalDate endedOn, long placeCount,
        boolean mine, boolean canPost, String authorName, List<PlaceResponse> places, List<Member> members,
        List<Stop> stops, Route route) {

    /** Someone in the trip. Never the email or the username. */
    public record Member(String userId, String name, String avatarId, boolean owner, boolean me) {}

    /**
     * A planned stop. {@code sourcePlaceId} and {@code visitedPlaceId} come only when the viewer may open those
     * places.
     */
    public record Stop(String id, LocalDate day, String name, double latitude, double longitude, String note,
                       String sourcePlaceId, String visitedPlaceId) {}

    /** Encoded polyline (precision 5) and, per leg between consecutive stops, metres and seconds. */
    public record Route(String geometry, int[] legMeters, int[] legSeconds, Instant computedAt) {}
}
