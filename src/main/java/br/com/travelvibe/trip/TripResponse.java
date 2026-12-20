package br.com.travelvibe.trip;

import br.com.travelvibe.place.PlaceResponse;
import java.time.LocalDate;
import java.util.List;

/**
 * A trip as the API returns it. {@code places} and {@code members} are filled only on the detail endpoint.
 * {@code mine}: I created it. {@code canPost}: I created it or was added, so my places can go in it.
 */
public record TripResponse(
        String id, String name, LocalDate startedOn, LocalDate endedOn, long placeCount,
        boolean mine, boolean canPost, String authorName, List<PlaceResponse> places, List<Member> members) {

    /** Someone in the trip. Never the email or the username. */
    public record Member(String userId, String name, String avatarId, boolean owner, boolean me) {}
}
