package ch.worldwidewalter.websocket;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the STOMP heartbeat setup: without a task scheduler the simple broker silently
 * negotiates heartbeats to 0,0 and a client that goes quiet is not noticed for minutes.
 */
@SpringBootTest
class WebSocketConfigTest {

    @Autowired
    SimpleBrokerMessageHandler simpleBrokerMessageHandler;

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
}
