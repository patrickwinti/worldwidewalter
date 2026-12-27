package ch.worldwidewalter.websocket;

import ch.worldwidewalter.controller.AppInfoController;
import ch.worldwidewalter.controller.GameController;
import ch.worldwidewalter.controller.RoundController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.CrossOrigin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Performs real handshakes on {@code /ws}, since the origin is only checked there. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocketOriginTest {

    @LocalServerPort
    private int port;

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:4200", "http://worldwidewalter.ch",
            "https://worldwidewalter.ch", "https://www.worldwidewalter.ch"})
    void acceptsConfiguredOrigins(String origin) {
        connect(origin).abort();
    }

    @Test
    void acceptsTheAppsOwnOrigin() {
        connect("http://localhost:" + port).abort();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.example", "https://worldwidewalter.ch.evil.example",
            "https://sub.worldwidewalter.ch", "http://localhost:1", "null"})
    void rejectsOtherOrigins(String origin) {
        CompletionException failure = catchThrowableOfType(CompletionException.class, () -> connect(origin));

        assertThat(failure).hasCauseInstanceOf(WebSocketHandshakeException.class);
        assertThat(((WebSocketHandshakeException) failure.getCause()).getResponse().statusCode()).isEqualTo(403);
    }

    @Test
    void allowsTheSameOriginsAsTheRestControllers() {
        Stream.of(GameController.class, RoundController.class, AppInfoController.class).forEach(controller ->
                assertThat(controller.getAnnotation(CrossOrigin.class).value())
                        .as(controller.getSimpleName())
                        .containsExactlyInAnyOrder(WebSocketConfig.ALLOWED_ORIGINS));
    }

    private WebSocket connect(String origin) {
        return HttpClient.newHttpClient().newWebSocketBuilder()
                .header("Origin", origin)
                .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new WebSocket.Listener() { })
                .join();
    }
}
