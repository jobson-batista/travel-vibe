package br.dev.jobson.tv.challenge;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A new challenge. {@code people}: user ids of friends or trip companions to invite; {@code tripId}: invites everyone
 * on that trip. At least one of the two.
 */
public record ChallengeRequest(
        @NotBlank(message = "Dê um nome ao desafio.") @Size(max = 80, message = "O nome pode ter até 80 caracteres.") String title,
        @NotNull(message = "Escolha a meta.") @Min(value = 2, message = "A meta vai de 2 a 500 lugares.")
        @Max(value = 500, message = "A meta vai de 2 a 500 lugares.") Integer target,
        @NotNull(message = "Escolha o início.") LocalDate startsOn,
        @NotNull(message = "Escolha o fim.") LocalDate endsOn,
        @Size(max = 19, message = "Um desafio pode ter até 20 pessoas.") List<UUID> people,
        UUID tripId) {}
