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
import org.springframework.http.server.PathContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Per-client-IP rate limits for the REST API and the WebSocket handshake, answering
 * {@code 429 Too Many Requests} with a {@code Retry-After} header (whole seconds).
 *
 * <p>Creating and joining a game add state that lives for half an hour, so they get tight
 * limits of their own; every other {@code /api} request shares one loose limit that only a
 * script reaches: legitimate clients poll at most once a second per player (the 425 retry of
 * {@code HttpPollingInterceptor}), and the limit is sized for several full tables behind one
 * Wi-Fi. Static files are not limited.
 *
 * <p>The general limit is keyed on the IP alone rather than on the player token: a token is
 * whatever the client sends until it has been looked up under the game lock, so a script could
 * give itself a new bucket with every request by making tokens up.
 */
public class RateLimitFilter extends OncePerRequestFilter {
    private static final Logger LOGGER = Logger.getLogger(RateLimitFilter.class.getSimpleName());
    // The matching Spring MVC does itself: on decoded segments without ;parameters. Comparing the
    // raw URI would let /api/%67ames or /api/games;x create games past the tight limit.
    private static final PathPattern CREATE_PATH = PathPatternParser.defaultInstance.parse("/api/games");
    private static final PathPattern JOIN_PATH = PathPatternParser.defaultInstance.parse("/api/games/{gameId}/players");
    private static final PathPattern API_PATH = PathPatternParser.defaultInstance.parse("/api/**");
    private static final PathPattern WEBSOCKET_PATH = PathPatternParser.defaultInstance.parse("/ws/**");

    private final ClientIpResolver clientIpResolver;
    private final int sharedClientFactor;
    private final AtomicBoolean sharedClientLogged = new AtomicBoolean();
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
        this.sharedClientFactor = properties.sharedClientFactor();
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
            ClientIpResolver.Client client = clientIpResolver.identify(request);
            if (client.shared() && sharedClientLogged.compareAndSet(false, true)) {
                LOGGER.log(Level.WARNING, "Requests arrive from {0}, a proxy or gateway that hides the real client: "
                        + "everybody behind it shares {1} times the per-IP limits", new Object[]{client.key(), sharedClientFactor});
            }
            Duration wait = limiter.get().tryAcquire(client.key(), client.shared() ? sharedClientFactor : 1);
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
        PathContainer path = ServletRequestPathUtils.parse(request).pathWithinApplication();
        boolean post = HttpMethod.POST.matches(request.getMethod());
        if (post && CREATE_PATH.matches(path)) {
            return Optional.of(createGame);
        }
        if (post && JOIN_PATH.matches(path)) {
            return Optional.of(joinGame);
        }
        if (API_PATH.matches(path)) {
            return Optional.of(api);
        }
        if (WEBSOCKET_PATH.matches(path)) {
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
