package ch.worldwidewalter.ratelimit;

import ch.worldwidewalter.utils.InstantWrapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One {@link TokenBucket} per client key (a client IP, or a WebSocket session) for one kind of
 * request.
 *
 * <p>The buckets live in memory, like everything else in this application, so the limiter must
 * not itself become what a flood fills up: buckets that have refilled completely are dropped by
 * {@link #evictIdle()}, and at most {@code maxTrackedClients} keys are tracked. A key that arrives
 * while the table is full (after an eager eviction) is let through untracked: that only happens
 * when requests come from more distinct clients at once than the limit is meant for, and the
 * global cap on open games still bounds the memory in that case. Refusing them instead would
 * lock out every new, legitimate client for as long as the attack lasts.
 */
public class RateLimiter {
    private static final Logger LOGGER = Logger.getLogger(RateLimiter.class.getSimpleName());

    private final String name;
    private final RateLimitProperties.Limit limit;
    private final int maxTrackedClients;
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    /** Logs the overflow once per episode rather than once per request of a flood. */
    private final AtomicBoolean overflowLogged = new AtomicBoolean();

    /**
     * @param name              what is limited, for the log
     * @param limit             burst and refill period of each client's bucket
     * @param maxTrackedClients how many client keys are tracked at most
     */
    public RateLimiter(String name, RateLimitProperties.Limit limit, int maxTrackedClients) {
        this.name = name;
        this.limit = limit;
        this.maxTrackedClients = maxTrackedClients;
    }

    /**
     * Takes one token from the client's bucket, creating a full bucket for a client not seen yet.
     *
     * @param clientKey identifies the client (see {@link ClientIpResolver#clientKey})
     * @return {@link Duration#ZERO} if the request may go ahead, otherwise how long the client
     * has to wait before the next request of this kind is accepted
     */
    public Duration tryAcquire(String clientKey) {
        Instant now = InstantWrapper.getNow();
        TokenBucket bucket = buckets.get(clientKey);
        if (bucket == null) {
            if (buckets.size() >= maxTrackedClients) {
                evictIdle();
                if (buckets.size() >= maxTrackedClients) {
                    if (overflowLogged.compareAndSet(false, true)) {
                        LOGGER.log(Level.WARNING, "{0}: {1} clients tracked, letting new clients through untracked",
                                new Object[]{name, buckets.size()});
                    }
                    return Duration.ZERO;
                }
            }
            bucket = buckets.computeIfAbsent(clientKey,
                    key -> new TokenBucket(limit.capacity(), limit.refillPeriod(), now));
        }
        Duration wait = bucket.tryConsume(now);
        if (!wait.isZero()) {
            LOGGER.log(Level.FINE, "{0}: throttled {1} for {2}", new Object[]{name, clientKey, wait});
        }
        return wait;
    }

    /**
     * Forgets every client whose bucket has refilled completely. Dropping such a bucket changes
     * nothing for the client (a new one starts full), but frees its memory.
     */
    public void evictIdle() {
        Instant now = InstantWrapper.getNow();
        buckets.values().removeIf(bucket -> bucket.isFull(now));
        if (buckets.size() < maxTrackedClients) {
            overflowLogged.set(false);
        }
    }

    /**
     * @return how many clients are currently tracked
     */
    public int trackedClients() {
        return buckets.size();
    }
}
