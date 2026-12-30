package ch.worldwidewalter.websocket;

import ch.worldwidewalter.ratelimit.StompRateLimitInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the order of the inbound interceptors and the STOMP heartbeat setup: without a task
 * scheduler the simple broker silently negotiates heartbeats to 0,0 and a client that goes quiet
 * is not noticed for minutes.
 */
@SpringBootTest
class WebSocketConfigTest {

    @Autowired
    SimpleBrokerMessageHandler simpleBrokerMessageHandler;
    @Autowired
    @Qualifier("clientInboundChannel")
    ExecutorSubscribableChannel clientInboundChannel;

    @Test
    void simpleBrokerHasHeartbeatsAndAScheduler() {
        assertThat(simpleBrokerMessageHandler.getTaskScheduler()).isNotNull();
        assertThat(simpleBrokerMessageHandler.getHeartbeatValue())
                .containsExactly(WebSocketConfig.SERVER_HEARTBEAT_MS, WebSocketConfig.CLIENT_HEARTBEAT_MS);
    }

    @Test
    void simpleBrokerHasScheduledItsHeartbeatTask() {
        // The broker schedules its heartbeat task on start(); this proves the lazy scheduler resolved.
        assertThat(simpleBrokerMessageHandler.isRunning()).isTrue();
        assertThat(ReflectionTestUtils.getField(simpleBrokerMessageHandler, "heartbeatFuture")).isNotNull();
    }

    @Test
    void messagesReachAClientInTheOrderTheyWerePublished() {
        assertThat(simpleBrokerMessageHandler.isPreservePublishOrder()).isTrue();
    }

    @Test
    void framesToForbiddenDestinationsCountTowardsTheRateLimit() {
        // The rate limiter must see a frame before the destination check drops it.
        assertThat(clientInboundChannel.getInterceptors())
                .filteredOn(interceptor -> interceptor instanceof StompRateLimitInterceptor
                        || interceptor instanceof ClientDestinationInterceptor)
                .hasExactlyElementsOfTypes(StompRateLimitInterceptor.class, ClientDestinationInterceptor.class);
    }
}
