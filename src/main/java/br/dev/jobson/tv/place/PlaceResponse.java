package br.dev.jobson.tv.place;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** What the API returns for a place. Never includes the author's email or internal data. */
public record PlaceResponse(
        String id, String name, PlaceType type, double latitude, double longitude, String address,
        String city, int rating, String comment, LocalDate visitedOn, Instant createdAt,
        Instant updatedAt, String authorName, boolean mine, List<String> photos,
        String tipOrder, String tipAvoid, Integer priceLevel, String bestTime, String otherNotes,
        String tripId, String tripName, boolean saved, int commentCount, String authorAvatar) {

    /** Data about the place that comes from other tables, looked up in bulk by the service. */
    record Context(String authorName, String authorAvatar, boolean mine, List<String> photos, String tripName, boolean saved, int commentCount) {}

    static PlaceResponse of(Place p, Context c) {
        return new PlaceResponse(p.getId().toString(), p.getName(), p.getType(), p.getLatitude(), p.getLongitude(),
                p.getAddress(), p.getCity(), p.getRating(), p.getComment(), p.getVisitedOn(), p.getCreatedAt(),
                p.getUpdatedAt(), c.authorName(), c.mine(), c.photos(), p.getTipOrder(), p.getTipAvoid(),
                p.getPriceLevel() == null ? null : p.getPriceLevel().intValue(), p.getBestTime(), p.getOtherNotes(),
                p.getTripId() == null || c.tripName() == null ? null : p.getTripId().toString(), c.tripName(),
                c.saved(), c.commentCount(), c.authorAvatar());
    }
}
