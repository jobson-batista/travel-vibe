package br.dev.jobson.tv.trip;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Changes a stop: its name, day (null: no day) and note. */
public record TripStopUpdate(@NotBlank @Size(max = 120) String name, LocalDate day, @Size(max = 200) String note) {}
