package ch.worldwidewalter.ratelimit;

import java.time.Duration;
import java.time.Instant;

/**
 * A token bucket: holds up to {@code capacity} tokens, each request takes one, and the bucket
 * refills continuously so that an empty bucket is full again after {@code refillPeriod}.
 *
 * <p>The capacity is the burst a client may send at once (a whole party joining from one Wi-Fi),
 * the refill period sets the sustained rate ({@code capacity / refillPeriod}). The current time
 * is passed in rather than read, so tests control it without sleeping.
 *
 * <p>Thread-safe: every method synchronizes on the bucket, which is only ever shared by the
 * requests of one client.
 */
public final class TokenBucket {
    private final int capacity;
    private final double nanosPerToken;
    private double tokens;
    private Instant lastRefill;

    /**
     * Creates a full bucket.
     *
     * @param capacity     maximum number of tokens (the allowed burst), at least 1
     * @param refillPeriod time an empty bucket needs to become full again, positive
     * @param now          the current time
     */
    public TokenBucket(int capacity, Duration refillPeriod, Instant now) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        if (refillPeriod.isZero() || refillPeriod.isNegative()) {
            throw new IllegalArgumentException("refill period must be positive");
        }
        this.capacity = capacity;
        this.nanosPerToken = (double) refillPeriod.toNanos() / capacity;
        this.tokens = capacity;
        this.lastRefill = now;
    }

    /**
     * Takes one token if there is one.
     *
     * @param now the current time
     * @return {@link Duration#ZERO} if a token was taken, otherwise how long the caller has to
     * wait until the next token is available (never zero)
     */
    public synchronized Duration tryConsume(Instant now) {
        refill(now);
        if (tokens >= 1) {
            tokens -= 1;
            return Duration.ZERO;
        }
        long waitNanos = (long) Math.ceil((1 - tokens) * nanosPerToken);
        return Duration.ofNanos(Math.max(1, waitNanos));
    }

    /**
     * Whether the bucket has refilled completely, i.e. it is indistinguishable from a client that
     * was never seen and can be forgotten without loosening the limit.
     *
     * @param now the current time
     * @return true if the bucket holds its full capacity
     */
    public synchronized boolean isFull(Instant now) {
        refill(now);
        return tokens >= capacity;
    }

    private void refill(Instant now) {
        if (now.isAfter(lastRefill)) {
            long elapsed = Duration.between(lastRefill, now).toNanos();
            tokens = Math.min(capacity, tokens + elapsed / nanosPerToken);
            lastRefill = now;
        }
    }
}
