package br.com.travelvibe.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

    /** A clock the test moves by hand. */
    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-20T12:00:00Z");

        void advance(Duration d) { now = now.plus(d); }

        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final TestClock clock = new TestClock();
    private final RateLimiter limiter = new RateLimiter(Duration.ofMinutes(15), clock);

    @Test
    void blocksWhenTheMaximumIsReachedUntilTheWindowEnds() {
        limiter.record("login:ana", 3);
        limiter.record("login:ana", 3);
        assertThat(limiter.isBlocked("login:ana")).isFalse();
        limiter.record("login:ana", 3);
        assertThat(limiter.isBlocked("login:ana")).isTrue();
        assertThat(limiter.isBlocked("login:beto")).isFalse();

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertThat(limiter.isBlocked("login:ana")).isFalse();
    }

    @Test
    void attemptsOutsideTheWindowStartANewCount() {
        limiter.record("k", 3);
        limiter.record("k", 3);
        clock.advance(Duration.ofMinutes(16));
        limiter.record("k", 3);
        limiter.record("k", 3);
        assertThat(limiter.isBlocked("k")).isFalse();
    }

    @Test
    void attemptsWhileBlockedKeepTheBlockAfterTheWindow() {
        limiter.record("k", 1);
        clock.advance(Duration.ofMinutes(10));
        limiter.record("k", 1); // still blocked: extends the block
        clock.advance(Duration.ofMinutes(10)); // past the first window, inside the new block
        assertThat(limiter.isBlocked("k")).isTrue();
    }

    @Test
    void aRecordAfterTheBlockEndsStartsAgain() {
        limiter.record("k", 2);
        limiter.record("k", 2);
        clock.advance(Duration.ofMinutes(20));
        limiter.record("k", 2);
        assertThat(limiter.isBlocked("k")).isFalse();
    }

    @Test
    void resetClearsTheKey() {
        limiter.record("k", 1);
        limiter.reset("k");
        assertThat(limiter.isBlocked("k")).isFalse();
    }

    @Test
    void dropsExpiredKeysWhenThereAreTooMany() {
        for (int i = 0; i <= 10_000; i++) {
            limiter.record("old" + i, 100);
        }
        limiter.record("blocked", 1);
        clock.advance(Duration.ofMinutes(16));
        limiter.record("new", 100); // triggers the clean-up of expired entries
        limiter.record("blocked", 1);
        assertThat(limiter.isBlocked("blocked")).isTrue();
    }
}
