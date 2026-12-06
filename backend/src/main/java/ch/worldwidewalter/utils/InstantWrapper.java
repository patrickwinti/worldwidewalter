package ch.worldwidewalter.utils;

import jakarta.validation.constraints.NotNull;
import lombok.Setter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Helper class for tests. Per default, it takes UTC timezone.
 */
public class InstantWrapper {
    @Setter
    private static Clock clock = Clock.systemUTC();
    
    private InstantWrapper() {
    }
    
    /**
     * Offsets now by given minutes.
     *
     * @param duration offset from now
     * @return now with minutes offset
     */
    public static Instant offsetNow(@NotNull Duration duration) {
        return getNow().plus(duration);
    }
    
    /**
     * Checks if given instant is after now
     *
     * @param instant instant to check in timeline
     * @return true if instant is in the future
     */
    public static boolean isInFuture(@NotNull Instant instant) {
        return instant.isAfter(getNow());
    }
    
    /**
     * Returns the current Instant
     *
     * @return now
     */
    public static Instant getNow() {
        return Instant.now(clock);
    }
}
