package br.dev.jobson.tv.trip;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A new stop. With {@code sourcePlaceId} the name and position come from that place (the server's copy wins); the
 * place must be one the user may see.
 */
public record TripStopRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
        LocalDate day,
        @Size(max = 200) String note,
        UUID sourcePlaceId) {}
