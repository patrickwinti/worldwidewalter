package ch.worldwidewalter.ratelimit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Per-client-IP rate limits for the REST API and the WebSocket handshake, answering
 * {@code 429 Too Many Requests} with a {@code Retry-After} header (whole seconds).
 *
 * <p>Creating and joining a game add state that lives for half an hour, so they get tight
 * limits of their own; every other {@code /api} request shares one loose limit that only a
 * script reaches: legitimate clients poll at most once a second per player (the 425 retry of
 * {@code HttpPollingInterceptor}), and the limit is sized for a whole party behind one Wi-Fi.
 * Static files are not limited.
 */
public class RateLimitFilter extends OncePerRequestFilter {
    private static final Pattern JOIN_PATH = Pattern.compile("/api/games/[^/]+/players/?");

    private final ClientIpResolver clientIpResolver;
    private final RateLimiter createGame;
    private final RateLimiter joinGame;
    private final RateLimiter api;
    private final RateLimiter websocketHandshake;

    /**
     * @param properties       the limits
     * @param clientIpResolver tells the clients apart behind the reverse proxy
     */
    public RateLimitFilter(RateLimitProperties properties, ClientIpResolver clientIpResolver) {
        this.clientIpResolver = clientIpResolver;
        int maxClients = properties.maxTrackedClients();
        this.createGame = new RateLimiter("create-game", properties.createGame(), maxClients);
        this.joinGame = new RateLimiter("join-game", properties.joinGame(), maxClients);
        this.api = new RateLimiter("api", properties.api(), maxClients);
        this.websocketHandshake = new RateLimiter("websocket-handshake", properties.websocketHandshake(), maxClients);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        Optional<RateLimiter> limiter = limiterFor(request);
        if (limiter.isPresent()) {
            Duration wait = limiter.get().tryAcquire(clientIpResolver.clientKey(request));
            if (!wait.isZero()) {
                reject(response, wait);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Forgets the clients whose buckets have refilled, so the limiters' memory follows the
     * clients that are active right now rather than everyone ever seen.
     */
    @Scheduled(fixedRateString = "${rate-limit.eviction-interval}", initialDelayString = "${rate-limit.eviction-interval}")
    public void evictIdleClients() {
        createGame.evictIdle();
        joinGame.evictIdle();
        api.evictIdle();
        websocketHandshake.evictIdle();
    }

    private Optional<RateLimiter> limiterFor(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean post = HttpMethod.POST.matches(request.getMethod());
        if (post && (path.equals("/api/games") || path.equals("/api/games/"))) {
            return Optional.of(createGame);
        }
        if (post && JOIN_PATH.matcher(path).matches()) {
            return Optional.of(joinGame);
        }
        if (path.startsWith("/api/")) {
            return Optional.of(api);
        }
        if (path.equals("/ws") || path.startsWith("/ws/")) {
            return Optional.of(websocketHandshake);
        }
        return Optional.empty();
    }

    private static void reject(HttpServletResponse response, Duration wait) throws IOException {
        long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        response.setContentType(MediaType.TEXT_PLAIN_VALUE);
        response.getWriter().write("Too many requests, retry in " + seconds + " s");
    }
}
