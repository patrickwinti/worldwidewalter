package ch.worldwidewalter.websocket;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.service.GameNotifier;
import ch.worldwidewalter.service.GameService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Real WebSocket connections against the running broker: a client cannot broadcast to a game's
 * topics, while the server can, and cannot listen to games it does not name. Rate limiting is off, because the check must not depend on it.
 * The frames are written by hand, since a STOMP client library would not send the malicious ones.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "rate-limit.enabled=false")
@ActiveProfiles("test")
class ForgedBroadcastTest {
    private static final String FORGED_BODY = "{\"started\":true,\"forged\":true}";

    @LocalServerPort
    private int port;
    @Autowired
    private GameService gameService;
    @Autowired
    private GameNotifier gameNotifier;
    @Autowired
    private PlayerSessionRegistry sessionRegistry;
    @Autowired
    private SimpleBrokerMessageHandler broker;

    private final List<StompConnection> connections = new ArrayList<>();
    private Game game;
    private Player host;

    @BeforeEach
    void setUp() {
        game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        host = game.getHost().orElseThrow();
    }

    @AfterEach
    void tearDown() {
        connections.forEach(connection -> connection.socket.abort());
    }

    /** {@code MESSAGE} is a server command, but Spring accepts it from clients like a {@code SEND}. */
    @ParameterizedTest
    @ValueSource(strings = {"SEND", "MESSAGE"})
    void forgedMessagesDoNotArriveButServerBroadcastsDo(String command) {
        StompConnection victim = connect();
        victim.subscribe(lobbyTopic());
        victim.subscribe(roundTopic());
        StompConnection attacker = connect();

        attacker.send(command, "destination:" + lobbyTopic() + "\n", FORGED_BODY);
        attacker.send(command, "destination:" + roundTopic() + "\n", FORGED_BODY);
        attacker.send(command, "", FORGED_BODY);

        // Frames are handled concurrently, so give a forged one time to arrive.
        await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5))
                .until(() -> victim.received.stream().noneMatch(frame -> frame.contains("forged")));

        gameNotifier.notifyLobbyChanged(game);
        gameNotifier.notifyRoundChanged(game);
        victim.awaitMessage(lobbyTopic());
        victim.awaitMessage(roundTopic());
        assertThat(victim.received).noneMatch(frame -> frame.contains("forged"));

        // The attacker's connection survives and can still be used properly.
        register(attacker);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/topic/**", "/topic/games/**", "/topic/games/*/lobby", "/topic/games/{gameId}/lobby"})
    void patternSubscriptionsReceiveNothingButExactOnesDo(String pattern) {
        StompConnection eavesdropper = connect();
        eavesdropper.send("SUBSCRIBE", "id:pattern\ndestination:" + pattern + "\n", "");

        // Frames are handled concurrently, so give the subscription time to be registered.
        await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5))
                .until(() -> !hasSubscribers(lobbyTopic()));

        StompConnection player = connect();
        player.subscribe(lobbyTopic());
        gameNotifier.notifyLobbyChanged(game);
        player.awaitMessage(lobbyTopic());

        // The eavesdropper's connection survives and gets what it subscribes to properly.
        eavesdropper.subscribe(roundTopic());
        gameNotifier.notifyRoundChanged(game);
        eavesdropper.awaitMessage(roundTopic());
        assertThat(eavesdropper.received).noneMatch(frame -> frame.contains("destination:" + lobbyTopic() + "\n"));
    }

    @Test
    void presenceRegistrationStillWorks() {
        register(connect());
    }

    /** Anybody can send such a message, so it must not write a stack trace to the log each time. */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void presenceRegistrationWithoutGameIdIsIgnoredWithoutStackTrace(CapturedOutput output) {
        StompConnection connection = connect();

        connection.send("SEND", "destination:/app/presence/register\nplayerToken:" + host.getToken() + "\n", "");

        await().until(() -> output.getAll().contains("Ignored presence registration"));
        assertThat(output.getAll()).doesNotContain("MessageHandlingException");

        // The connection survives and can still be used properly.
        register(connection);
    }

    private void register(StompConnection connection) {
        assertThat(sessionRegistry.hasSession(game.getId(), host.getId())).isFalse();
        connection.send("SEND", "destination:/app/presence/register\ngameId:" + game.getId()
                + "\nplayerToken:" + host.getToken() + "\n", "");
        await().until(() -> sessionRegistry.hasSession(game.getId(), host.getId()));
    }

    private String lobbyTopic() {
        return "/topic/games/" + game.getId() + "/lobby";
    }

    private String roundTopic() {
        return "/topic/games/" + game.getId() + "/round";
    }

    /** Whether the broker would deliver a message sent to this topic to anybody. */
    private boolean hasSubscribers(String topic) {
        var accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        accessor.setDestination(topic);
        var probe = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
        return !broker.getSubscriptionRegistry().findSubscriptions(probe).isEmpty();
    }

    private StompConnection connect() {
        StompConnection connection = new StompConnection();
        connection.socket = HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(URI.create("ws://localhost:" + port + "/ws"), connection)
                .join();
        connections.add(connection);
        connection.send("CONNECT", "accept-version:1.2\nhost:localhost\n", "");
        await().until(() -> connection.received.stream().anyMatch(frame -> frame.startsWith("CONNECTED\n")));
        return connection;
    }

    /** A bare STOMP client that collects the frames it receives. */
    private class StompConnection implements WebSocket.Listener {
        private final List<String> received = new CopyOnWriteArrayList<>();
        private final StringBuilder partial = new StringBuilder();
        private WebSocket socket;

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                received.add(partial.toString());
                partial.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        private void send(String command, String headers, String body) {
            socket.sendText(command + "\n" + headers + "\n" + body + "\0", true).join();
        }

        /** Subscribes and waits until the broker knows it; it sends no receipt for that. */
        private void subscribe(String topic) {
            send("SUBSCRIBE", "id:" + topic + "\ndestination:" + topic + "\n", "");
            await().until(() -> hasSubscribers(topic));
        }

        private void awaitMessage(String topic) {
            await().until(() -> received.stream()
                    .anyMatch(frame -> frame.startsWith("MESSAGE\n") && frame.contains("destination:" + topic + "\n")));
        }
    }
}
