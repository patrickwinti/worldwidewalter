package ch.worldwidewalter.websocket;

import ch.worldwidewalter.ratelimit.StompRateLimitInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    /**
     * How often the server sends a heartbeat to an otherwise idle client, in ms. The frontend's
     * {@code heartbeatIncoming} in {@code ws.service.ts} matches it.
     */
    static final long SERVER_HEARTBEAT_MS = 10_000;

    /**
     * How often the server expects a heartbeat from the client, in ms. The frontend's
     * {@code heartbeatOutgoing} in {@code ws.service.ts} matches it. The simple broker closes a
     * session after three silent intervals (15 s), which raises the {@code SessionDisconnectEvent}
     * that starts the player's {@code Game.DISCONNECT_GRACE} period — so a phone that just goes
     * silent counts as absent after about 25 s instead of after a TCP timeout of minutes.
     */
    static final long CLIENT_HEARTBEAT_MS = 5_000;

    /**
     * Origins that may open the WebSocket besides the app's own, which Spring always accepts (so
     * the packaged app works on any host and port). The same list as {@code @CrossOrigin} on the
     * controllers.
     */
    static final String[] ALLOWED_ORIGINS = {"http://localhost:4200", "http://worldwidewalter.ch",
            "https://worldwidewalter.ch", "https://www.worldwidewalter.ch"};

    /** Prefix of the destinations handled by {@code @MessageMapping} methods, the only ones clients may send to. */
    static final String APPLICATION_PREFIX = "/app";

    private TaskScheduler messageBrokerTaskScheduler;
    private ObjectProvider<StompRateLimitInterceptor> rateLimitInterceptor;

    /**
     * Injects the scheduler that {@code @EnableWebSocketMessageBroker} declares itself. It must be
     * {@link Lazy} because that bean is created by the same configuration that calls
     * {@link #configureMessageBroker}, which would otherwise be a dependency cycle.
     *
     * @param taskScheduler the message broker's own task scheduler
     */
    @Autowired
    public void setMessageBrokerTaskScheduler(@Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler taskScheduler) {
        this.messageBrokerTaskScheduler = taskScheduler;
    }

    /**
     * Injects the per-session STOMP frame limit, which is absent when
     * {@code rate-limit.enabled=false}.
     *
     * @param rateLimitInterceptor the interceptor, if rate limiting is enabled
     */
    @Autowired
    public void setRateLimitInterceptor(ObjectProvider<StompRateLimitInterceptor> rateLimitInterceptor) {
        this.rateLimitInterceptor = rateLimitInterceptor;
    }

    /**
     * Puts the per-session frame limit (if rate limiting is on) and the check of the destinations
     * clients send and subscribe to in front of the inbound channel. The limit comes first, so that rejected
     * frames count towards it too.
     *
     * @param registration the client inbound channel registration
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        if (rateLimitInterceptor != null) {
            rateLimitInterceptor.ifAvailable(registration::interceptors);
        }
        registration.interceptors(new ClientDestinationInterceptor());
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOrigins(ALLOWED_ORIGINS);
    }

    /**
     * Enables the simple broker with STOMP heartbeats in both directions. Without a task scheduler
     * the broker negotiates heartbeats to 0,0, and a silent client is only noticed once TCP gives up.
     * Each client gets its messages in the order they were published. Otherwise two that follow each
     * other closely can swap places, and the client keeps showing the older state.
     *
     * @param config the broker registry to configure
     */
    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        config.enableSimpleBroker("/topic")
                .setHeartbeatValue(new long[]{SERVER_HEARTBEAT_MS, CLIENT_HEARTBEAT_MS})
                .setTaskScheduler(messageBrokerTaskScheduler);
        config.setApplicationDestinationPrefixes(APPLICATION_PREFIX);
        config.setPreservePublishOrder(true);
    }
}
