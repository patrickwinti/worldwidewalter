package ch.worldwidewalter.websocket;

import ch.worldwidewalter.websocket.PlayerSessionRegistry.PlayerKey;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerSessionRegistryTest {

    private static final PlayerKey PLAYER = new PlayerKey("WXYZ", "player-1");

    private final PlayerSessionRegistry registry = new PlayerSessionRegistry();

    @Test
    void removeUnknownSessionReportsNothing() {
        assertEquals(Optional.empty(), registry.remove("unknown"));
    }

    @Test
    void removeOnlySessionReportsPlayerGone() {
        registry.register("s1", "WXYZ", "player-1");

        assertEquals(Optional.of(PLAYER), registry.remove("s1"));
        assertFalse(registry.hasSession("WXYZ", "player-1"));
    }

    @Test
    void removeOldSessionKeepsPlayerWhileAnotherIsLive() {
        registry.register("old", "WXYZ", "player-1");
        registry.register("new", "WXYZ", "player-1");

        assertEquals(Optional.empty(), registry.remove("old"));
        assertTrue(registry.hasSession("WXYZ", "player-1"));
        assertEquals(Optional.of(PLAYER), registry.remove("new"));
        assertFalse(registry.hasSession("WXYZ", "player-1"));
    }

    @Test
    void removeSameSessionTwiceReportsOnlyOnce() {
        registry.register("s1", "WXYZ", "player-1");

        assertEquals(Optional.of(PLAYER), registry.remove("s1"));
        assertEquals(Optional.empty(), registry.remove("s1"));
    }

    @Test
    void reRegisterSameSessionForSamePlayerIsIdempotent() {
        assertEquals(Optional.empty(), registry.register("s1", "WXYZ", "player-1"));
        assertEquals(Optional.empty(), registry.register("s1", "WXYZ", "player-1"));

        assertEquals(Optional.of(PLAYER), registry.remove("s1"));
        assertFalse(registry.hasSession("WXYZ", "player-1"));
    }

    @Test
    void reRegisterSessionForAnotherGameMovesItAndReportsPreviousPlayerGone() {
        registry.register("s1", "WXYZ", "player-1");

        assertEquals(Optional.of(PLAYER), registry.register("s1", "ABCD", "player-2"));
        assertFalse(registry.hasSession("WXYZ", "player-1"));
        assertTrue(registry.hasSession("ABCD", "player-2"));
        assertEquals(Optional.of(new PlayerKey("ABCD", "player-2")), registry.remove("s1"));
        assertFalse(registry.hasSession("ABCD", "player-2"));
    }

    @Test
    void reRegisterSessionKeepsPreviousPlayerWhileTheyHaveAnotherSession() {
        registry.register("s1", "WXYZ", "player-1");
        registry.register("s2", "WXYZ", "player-1");

        assertEquals(Optional.empty(), registry.register("s1", "ABCD", "player-1"));
        assertTrue(registry.hasSession("WXYZ", "player-1"));
        assertEquals(Optional.of(PLAYER), registry.remove("s2"));
    }

    @Test
    void sessionsAreTrackedPerGame() {
        registry.register("s1", "WXYZ", "player-1");
        registry.register("s2", "ABCD", "player-1");

        assertEquals(Optional.of(PLAYER), registry.remove("s1"));
        assertTrue(registry.hasSession("ABCD", "player-1"));
    }
}
