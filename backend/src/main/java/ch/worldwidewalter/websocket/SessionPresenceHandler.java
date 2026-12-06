package ch.worldwidewalter.websocket;

import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.websocket.PlayerSessionRegistry.PlayerKey;
import org.springframework.stereotype.Component;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Turns the session-level answers of {@link PlayerSessionRegistry} into player presence in the
 * game: a player is marked disconnected only when their last live session for a game is gone.
 */
@Component
public class SessionPresenceHandler {

    private static final Logger LOGGER = Logger.getLogger(SessionPresenceHandler.class.getSimpleName());

    private final PlayerSessionRegistry registry;
    private final GameService gameService;

    SessionPresenceHandler(PlayerSessionRegistry registry, GameService gameService) {
        this.registry = registry;
        this.gameService = gameService;
    }

    /**
     * Marks a player disconnected because their last live session for the game has closed.
     * <p>
     * The registry decides "last session" under its lock, but the game update happens after it.
     * If a new session registered in between, its {@code connectPlayer} may already have run
     * before this disconnect, which would leave a connected player marked absent. Re-checking
     * the registry afterwards and reconnecting closes that window: whichever order the two
     * game updates land in, the final state matches the registry.
     *
     * @param player the player whose last session closed
     */
    public void lastSessionClosed(PlayerKey player) {
        LOGGER.log(Level.INFO, "Player {0} disconnected from game {1}",
                new Object[]{player.playerId(), player.gameId()});
        gameService.disconnectPlayer(player.gameId(), player.playerId());
        if (registry.hasSession(player.gameId(), player.playerId())) {
            gameService.connectPlayer(player.gameId(), player.playerId());
        }
    }
}
