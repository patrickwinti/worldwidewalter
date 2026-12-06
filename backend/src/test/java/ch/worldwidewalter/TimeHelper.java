package ch.worldwidewalter;

import ch.worldwidewalter.utils.InstantWrapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

public class TimeHelper {
    
    private static final Instant INSTANT = Instant.parse("2022-12-22T10:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(INSTANT, ZoneId.of("UTC"));
    
    public static Instant getFixedClockInstant() {
        return INSTANT;
    }
    
    public static void enableFixedClocked() {
        InstantWrapper.setClock(FIXED_CLOCK);
    }
    
    public static void disableFixedClocked() {
        InstantWrapper.setClock(Clock.systemUTC());
    }
    
    public static void offsetFixedClockBy(Duration offset) {
        InstantWrapper.setClock(Clock.offset(FIXED_CLOCK, offset));
    }
}
