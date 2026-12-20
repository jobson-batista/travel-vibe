package br.com.travelvibe.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TravelPropertiesTest {

    private static TravelProperties props(Duration lockout, String url) {
        return new TravelProperties("/data", true, 5, lockout, url, "travel-vibe");
    }

    @Test
    void acceptsAValidConfiguration() {
        assertThat(props(Duration.ofMinutes(15), "https://nominatim.example").loginLockout()).hasMinutes(15);
    }

    @Test
    void refusesAMissingZeroOrNegativeLockout() {
        for (Duration d : new Duration[] {null, Duration.ZERO, Duration.ofMinutes(-1)}) {
            assertThatThrownBy(() -> props(d, "https://x")).hasMessageContaining("login-lockout");
        }
    }

    @Test
    void refusesAnAddressServiceWithoutHttps() {
        assertThatThrownBy(() -> props(Duration.ofMinutes(1), "http://nominatim.example"))
                .hasMessageContaining("https://");
    }
}
