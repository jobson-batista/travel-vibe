package br.com.travelvibe.trip;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record TripRequest(
        @NotBlank @Size(max = 80) String name,
        @NotNull LocalDate startedOn,
        LocalDate endedOn) {}
