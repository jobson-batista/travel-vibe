package br.com.travelvibe.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * App configuration, read from the TRAVEL_* variables. Invalid values stop the startup.
 */
@Validated
@ConfigurationProperties(prefix = "travel")
public record TravelProperties(
        @NotBlank String photosDir,
        boolean cookieSecure,
        @Min(1) @Max(100) int loginMaxAttempts,
        Duration loginLockout,
        @NotBlank String nominatimUrl,
        @NotBlank String nominatimUserAgent) {

    public TravelProperties {
        if (loginLockout == null || loginLockout.isNegative() || loginLockout.isZero()) {
            throw new IllegalArgumentException("travel.login-lockout must be a positive duration (e.g. 15m)");
        }
        if (!nominatimUrl.startsWith("https://")) {
            throw new IllegalArgumentException("travel.nominatim-url must use https://");
        }
    }
}
