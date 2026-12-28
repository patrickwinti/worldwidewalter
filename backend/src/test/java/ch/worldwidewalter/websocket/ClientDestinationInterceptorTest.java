package ch.worldwidewalter.websocket;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ClientDestinationInterceptorTest {
    private final MessageChannel channel = mock(MessageChannel.class);
    private final ClientDestinationInterceptor interceptor = new ClientDestinationInterceptor();

    private static Message<byte[]> frame(SimpMessageType type, String destination) {
        var accessor = SimpMessageHeaderAccessor.create(type);
        accessor.setSessionId("s1");
        if (destination != null) {
            accessor.setDestination(destination);
        }
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    void passesMessagesToTheApplication() {
        var message = frame(SimpMessageType.MESSAGE, "/app/presence/register");

        assertThat(interceptor.preSend(message, channel)).isSameAs(message);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "/", "/topic/games/ABCD/lobby", "/topic/games/ABCD/round", "/user/s1/topic/x",
            "/app", "/application/x", "/APP/presence/register", " /app/presence/register",
            "topic/app/x", "/topic/app/x"})
    void dropsMessagesToAnyOtherOrNoDestination(String destination) {
        assertThat(interceptor.preSend(frame(SimpMessageType.MESSAGE, destination), channel)).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = SimpMessageType.class, names = "MESSAGE", mode = EnumSource.Mode.EXCLUDE)
    void passesAllOtherFrameTypes(SimpMessageType type) {
        var withoutDestination = frame(type, null);
        var withTopic = frame(type, "/topic/games/ABCD/lobby");

        assertThat(interceptor.preSend(withoutDestination, channel)).isSameAs(withoutDestination);
        assertThat(interceptor.preSend(withTopic, channel)).isSameAs(withTopic);
    }
}
