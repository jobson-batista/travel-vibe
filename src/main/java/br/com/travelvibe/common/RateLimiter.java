package br.com.travelvibe.common;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts attempts per key within a time window and blocks once the maximum is reached.
 * In memory: enough for a single instance (see docs/duvidas.md).
 */
public class RateLimiter {

    private record Entry(int attempts, Instant start, Instant blockedUntil) {}

    private static final int MAX_KEYS = 10_000;

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final Duration window;
    private final Clock clock;

    public RateLimiter(Duration window, Clock clock) {
        this.window = window;
        this.clock = clock;
    }

    /** true if the key is blocked right now. */
    public boolean isBlocked(String key) {
        Entry e = entries.get(key);
        return e != null && e.blockedUntil() != null && clock.instant().isBefore(e.blockedUntil());
    }

    /** Records an attempt (failed login, signup, etc.); blocks when it reaches {@code max}. */
    public void record(String key, int max) {
        Instant now = clock.instant();
        if (entries.size() > MAX_KEYS) {
            removeExpired(now);
        }
        entries.compute(key, (k, e) -> {
            if (e == null || now.isAfter(e.start().plus(window))
                    && (e.blockedUntil() == null || now.isAfter(e.blockedUntil()))) {
                e = new Entry(0, now, null);
            }
            int n = e.attempts() + 1;
            Instant block = n >= max ? now.plus(window) : e.blockedUntil();
            return new Entry(n, e.start(), block);
        });
    }

    /** Clears the key (e.g. after a successful login). */
    public void reset(String key) {
        entries.remove(key);
    }

    private void removeExpired(Instant now) {
        entries.entrySet().removeIf(item -> {
            Entry e = item.getValue();
            Instant end = e.blockedUntil() != null ? e.blockedUntil() : e.start().plus(window);
            return now.isAfter(end);
        });
    }
}
