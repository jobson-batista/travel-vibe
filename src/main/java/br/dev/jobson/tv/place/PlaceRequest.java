package br.dev.jobson.tv.place;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PlaceRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull PlaceType type,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Size(max = 300) String address,
        @Size(max = 100) String city,
        @NotNull @Min(1) @Max(5) Integer rating,
        @Size(max = 2000) String comment,
        @NotNull LocalDate visitedOn,
        @NotNull Instant updatedAt,
        @Size(max = 200) String tipOrder,
        @Size(max = 200) String tipAvoid,
        @Min(1) @Max(4) Integer priceLevel,
        @Size(max = 100) String bestTime,
        @Size(max = 2000) String otherNotes,
        UUID tripId) {}
