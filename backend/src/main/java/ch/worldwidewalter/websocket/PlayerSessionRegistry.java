package ch.worldwidewalter.websocket;

import ch.worldwidewalter.service.PlayerConnections;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Tracks which live WebSocket sessions belong to which player of which game.
 * <p>
 * A player can hold several sessions at once: two tabs, or a reconnect (Wi‑Fi to mobile data,
 * a reload) where the new socket registers before the old one's close event arrives. Presence
 * is a property of the player, so the registry keeps the set of live sessions per
 * (game, player) and only reports a player as gone once their <em>last</em> session for that
 * game has been removed.
 * <p>
 * Players are keyed by their public player id only: a socket has been authenticated with the
 * player's secret token by {@link PresenceController} before it is registered here, so the token
 * itself is never held or logged by the registry.
 * <p>
 * Both indexes are updated together under the registry's monitor; presence events are rare,
 * so a single lock is simpler than coordinating two concurrent maps.
 */
@Component
public class PlayerSessionRegistry implements PlayerConnections {

    /**
     * Identifies a player within a game.
     *
     * @param gameId   the game the player belongs to
     * @param playerId the player
     */
    public record PlayerKey(String gameId, String playerId) {}

    private final Map<String, PlayerKey> playerBySession = new HashMap<>();
    private final Map<PlayerKey, Set<String>> sessionsByPlayer = new HashMap<>();

    /**
     * Registers a session for a player. A session that was already registered (for this or
     * another player) is moved, so no stale entry is left behind.
     *
     * @param sessionId the STOMP session id
     * @param gameId    the game the session belongs to
     * @param playerId  the player the session belongs to
     * @return the player the session previously belonged to, if moving the session took away
     * that player's last live session; the caller should then mark that player disconnected
     */
    public synchronized Optional<PlayerKey> register(String sessionId, String gameId, String playerId) {
        PlayerKey key = new PlayerKey(gameId, playerId);
        PlayerKey previous = playerBySession.put(sessionId, key);
        if (key.equals(previous)) {
            return Optional.empty();
        }
        sessionsByPlayer.computeIfAbsent(key, k -> new HashSet<>()).add(sessionId);
        return previous == null ? Optional.empty() : detach(sessionId, previous);
    }

    /**
     * Removes a closed session.
     *
     * @param sessionId the STOMP session id
     * @return the player the session belonged to, only if it was that player's last live
     * session for the game; empty if the session was unknown or the player is still connected
     * through another session
     */
    public synchronized Optional<PlayerKey> remove(String sessionId) {
        PlayerKey key = playerBySession.remove(sessionId);
        return key == null ? Optional.empty() : detach(sessionId, key);
    }

    /**
     * Tells whether a player currently has at least one live session in a game. Callers use it
     * after acting on a "last session closed" result, to undo a disconnect that raced with a
     * new session registering in between.
     *
     * @param gameId   the game
     * @param playerId the player
     * @return {@code true} if the player has a live session in that game
     */
    @Override
    public synchronized boolean hasSession(String gameId, String playerId) {
        return sessionsByPlayer.containsKey(new PlayerKey(gameId, playerId));
    }

    /**
     * Drops a session from a player's session set.
     *
     * @return the player if that was their last session
     */
    private Optional<PlayerKey> detach(String sessionId, PlayerKey key) {
        Set<String> sessions = sessionsByPlayer.get(key);
        if (sessions == null) {
            return Optional.empty();
        }
        sessions.remove(sessionId);
        if (!sessions.isEmpty()) {
            return Optional.empty();
        }
        sessionsByPlayer.remove(key);
        return Optional.of(key);
    }
}
