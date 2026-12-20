package br.com.travelvibe.place;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** What the API returns for a place. Never includes the author's email or internal data. */
public record PlaceResponse(
        String id, String name, PlaceType type, double latitude, double longitude, String address,
        String city, int rating, String comment, LocalDate visitedOn, Instant createdAt,
        Instant updatedAt, String authorName, boolean mine, List<String> photos) {

    static PlaceResponse of(Place p, String authorName, boolean mine, List<String> photos) {
        return new PlaceResponse(p.getId().toString(), p.getName(), p.getType(), p.getLatitude(), p.getLongitude(),
                p.getAddress(), p.getCity(), p.getRating(), p.getComment(), p.getVisitedOn(), p.getCreatedAt(),
                p.getUpdatedAt(), authorName, mine, photos);
    }
}
