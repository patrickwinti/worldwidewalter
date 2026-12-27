package ch.worldwidewalter.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * The {@code rate-limit.*} settings from {@code application.properties}.
 *
 * @param enabled              switches the HTTP and STOMP limits on or off as a whole
 * @param trustedProxies       CIDR ranges of the reverse proxies whose {@code X-Forwarded-For}
 *                             is believed (see {@link ClientIpResolver})
 * @param sharedClientFactor   how many times the per-IP limits apply to an address that hides
 *                             many clients (see {@link ClientIpResolver.Client#shared()})
 * @param maxTrackedClients    how many clients each limiter tracks at most
 * @param evictionInterval     how often fully refilled buckets are forgotten
 * @param createGame           {@code POST /api/games}, per client IP
 * @param joinGame             {@code POST /api/games/{gameId}/players}, per client IP
 * @param api                  every other {@code /api} request, per client IP
 * @param websocketHandshake   opening a WebSocket on {@code /ws}, per client IP
 * @param websocketMessages    STOMP frames sent over one WebSocket session (heartbeats excluded)
 */
@ConfigurationProperties("rate-limit")
public record RateLimitProperties(boolean enabled,
                                  List<String> trustedProxies,
                                  int sharedClientFactor,
                                  int maxTrackedClients,
                                  Duration evictionInterval,
                                  Limit createGame,
                                  Limit joinGame,
                                  Limit api,
                                  Limit websocketHandshake,
                                  Limit websocketMessages) {

    /**
     * One limit: a burst of {@code capacity} requests, refilled completely after
     * {@code refillPeriod} (so the sustained rate is {@code capacity / refillPeriod}).
     *
     * @param capacity     the allowed burst
     * @param refillPeriod the time an exhausted client needs to get the full burst back
     */
    public record Limit(int capacity, Duration refillPeriod) {
    }
}
