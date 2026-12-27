package ch.worldwidewalter.ratelimit;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class TokenBucketTest {
    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void allowsTheBurstThenRefuses() {
        var bucket = new TokenBucket(3, Duration.ofSeconds(30), T0);
        for (int i = 0; i < 3; i++) {
            assertEquals(Duration.ZERO, bucket.tryConsume(T0));
        }
        // 3 tokens per 30 s: the next one arrives 10 s after the bucket ran dry.
        assertEquals(Duration.ofSeconds(10), bucket.tryConsume(T0));
    }

    @Test
    void refillsContinuously() {
        var bucket = new TokenBucket(3, Duration.ofSeconds(30), T0);
        for (int i = 0; i < 3; i++) {
            bucket.tryConsume(T0);
        }
        assertEquals(Duration.ofSeconds(6), bucket.tryConsume(T0.plusSeconds(4)));
        assertEquals(Duration.ZERO, bucket.tryConsume(T0.plusSeconds(10)));
        assertFalse(bucket.tryConsume(T0.plusSeconds(10)).isZero());
    }

    @Test
    void neverHoldsMoreThanItsCapacity() {
        var bucket = new TokenBucket(2, Duration.ofSeconds(10), T0);
        Instant muchLater = T0.plus(Duration.ofHours(5));
        assertEquals(Duration.ZERO, bucket.tryConsume(muchLater));
        assertEquals(Duration.ZERO, bucket.tryConsume(muchLater));
        assertFalse(bucket.tryConsume(muchLater).isZero());
    }

    @Test
    void isFullOnlyOnceRefilledCompletely() {
        var bucket = new TokenBucket(2, Duration.ofSeconds(10), T0);
        assertTrue(bucket.isFull(T0));
        bucket.tryConsume(T0);
        assertFalse(bucket.isFull(T0.plusSeconds(4)));
        assertTrue(bucket.isFull(T0.plusSeconds(5)));
    }

    @Test
    void ignoresAClockThatGoesBackwards() {
        var bucket = new TokenBucket(1, Duration.ofSeconds(10), T0);
        bucket.tryConsume(T0);
        assertFalse(bucket.tryConsume(T0.minusSeconds(60)).isZero());
        assertEquals(Duration.ZERO, bucket.tryConsume(T0.plusSeconds(10)));
    }

    @Test
    void rejectsInvalidSettings() {
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(0, Duration.ofSeconds(1), T0));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(1, Duration.ZERO, T0));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(1, Duration.ofSeconds(-1), T0));
    }
}
