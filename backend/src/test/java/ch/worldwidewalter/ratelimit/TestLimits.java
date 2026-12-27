package ch.worldwidewalter.ratelimit;

import java.time.Duration;
import java.util.List;

/** Small limits, so a test reaches them in a few requests. */
final class TestLimits {
    private TestLimits() {
    }

    static RateLimitProperties.Limit limit(int capacity) {
        return new RateLimitProperties.Limit(capacity, Duration.ofMinutes(1));
    }

    static RateLimitProperties properties() {
        return new RateLimitProperties(true, List.of("127.0.0.0/8"), 3, 100, Duration.ofMinutes(1),
                limit(2), limit(3), limit(5), limit(1), limit(2));
    }
}
