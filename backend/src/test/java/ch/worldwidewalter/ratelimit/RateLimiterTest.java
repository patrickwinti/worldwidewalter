package ch.worldwidewalter.ratelimit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;

class RateLimiterTest {
    private static final RateLimitProperties.Limit TWO_PER_MINUTE = new RateLimitProperties.Limit(2, Duration.ofMinutes(1));

    @BeforeEach
    void setUp() {
        enableFixedClocked();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    @Test
    void limitsEachClientOnItsOwn() {
        var limiter = new RateLimiter("test", TWO_PER_MINUTE, 100);
        assertTrue(limiter.tryAcquire("a").isZero());
        assertTrue(limiter.tryAcquire("a").isZero());
        assertEquals(Duration.ofSeconds(30), limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("b").isZero());
    }

    @Test
    void recoversOnceTheBucketRefilled() {
        var limiter = new RateLimiter("test", TWO_PER_MINUTE, 100);
        limiter.tryAcquire("a");
        limiter.tryAcquire("a");
        assertFalse(limiter.tryAcquire("a").isZero());

        offsetFixedClockBy(Duration.ofSeconds(30));
        assertTrue(limiter.tryAcquire("a").isZero());
    }

    @Test
    void evictsOnlyFullyRefilledClients() {
        var limiter = new RateLimiter("test", TWO_PER_MINUTE, 100);
        limiter.tryAcquire("a");
        offsetFixedClockBy(Duration.ofSeconds(40));
        limiter.tryAcquire("b");

        limiter.evictIdle();
        assertEquals(1, limiter.trackedClients(), "a refilled after 30 s, b has not");

        offsetFixedClockBy(Duration.ofSeconds(70));
        limiter.evictIdle();
        assertEquals(0, limiter.trackedClients());
    }

    @Test
    void evictedClientKeepsItsLimit() {
        var limiter = new RateLimiter("test", TWO_PER_MINUTE, 100);
        limiter.tryAcquire("a");
        limiter.tryAcquire("a");
        limiter.evictIdle();
        assertFalse(limiter.tryAcquire("a").isZero(), "an exhausted bucket is not evicted");
    }

    @Test
    void letsNewClientsThroughUntrackedWhenTheTableIsFull() {
        var limiter = new RateLimiter("test", new RateLimitProperties.Limit(1, Duration.ofMinutes(1)), 2);
        limiter.tryAcquire("a");
        limiter.tryAcquire("b");

        assertTrue(limiter.tryAcquire("c").isZero());
        assertTrue(limiter.tryAcquire("c").isZero());
        assertEquals(2, limiter.trackedClients(), "the table never grows beyond its cap");
        assertFalse(limiter.tryAcquire("a").isZero(), "tracked clients stay limited");
    }

    @Test
    void makesRoomByEvictingWhenTheTableIsFull() {
        var limiter = new RateLimiter("test", new RateLimitProperties.Limit(1, Duration.ofMinutes(1)), 2);
        limiter.tryAcquire("a");
        limiter.tryAcquire("b");
        offsetFixedClockBy(Duration.ofMinutes(2));

        assertTrue(limiter.tryAcquire("c").isZero());
        assertFalse(limiter.tryAcquire("c").isZero(), "c got a bucket of its own after the eviction");
        assertEquals(1, limiter.trackedClients());
    }

    @Test
    void looksForRoomAtMostOncePerSecond() {
        var limiter = new RateLimiter("test", new RateLimitProperties.Limit(1, Duration.ofMillis(500)), 1);
        limiter.tryAcquire("a");
        limiter.tryAcquire("b");
        offsetFixedClockBy(Duration.ofMillis(600));
        limiter.tryAcquire("b");
        assertTrue(limiter.tryAcquire("b").isZero(), "a is idle by now, but the table was scanned 0.6 s ago");

        offsetFixedClockBy(Duration.ofMillis(1100));
        limiter.tryAcquire("b");
        assertFalse(limiter.tryAcquire("b").isZero(), "a made room, b is tracked");
    }

    @Test
    void aFactorMultipliesTheLimit() {
        var limiter = new RateLimiter("test", TWO_PER_MINUTE, 100);
        for (int i = 0; i < 6; i++) {
            assertTrue(limiter.tryAcquire("gateway", 3).isZero());
        }
        assertEquals(Duration.ofSeconds(10), limiter.tryAcquire("gateway", 3));
    }
}
