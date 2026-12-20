package br.com.travelvibe.trip;

import br.com.travelvibe.place.PlaceResponse;
import java.time.LocalDate;
import java.util.List;

/** A trip as the API returns it. {@code places} is filled only on the detail endpoint. */
public record TripResponse(
        String id, String name, LocalDate startedOn, LocalDate endedOn, long placeCount,
        boolean mine, String authorName, List<PlaceResponse> places) {}
