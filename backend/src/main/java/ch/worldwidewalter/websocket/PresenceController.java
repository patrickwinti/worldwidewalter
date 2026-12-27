package ch.worldwidewalter.websocket;

import ch.worldwidewalter.service.GameService;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Handles STOMP messages for player presence registration.
 */
@Controller
public class PresenceController {

    private static final Logger LOGGER = Logger.getLogger(PresenceController.class.getSimpleName());

    private final PlayerSessionRegistry registry;
    private final GameService gameService;
    private final SessionPresenceHandler presenceHandler;

    PresenceController(PlayerSessionRegistry registry, GameService gameService,
                       SessionPresenceHandler presenceHandler) {
        this.registry = registry;
        this.gameService = gameService;
        this.presenceHandler = presenceHandler;
    }

    /**
     * Registers the sending session for a player and marks the player connected. If the session
     * was registered for another game or player before, it moves; should that leave the previous
     * player without a live session, they are marked disconnected.
     *
     * @param sessionId the STOMP session id
     * @param gameId    the game the player is in
     * @param playerId  the player
     */
    @MessageMapping("/presence/register")
    public void registerPresence(
            @Header("simpSessionId") String sessionId,
            @Header("gameId") String gameId,
            @Header("playerId") String playerId) {
        registry.register(sessionId, gameId, playerId).ifPresent(presenceHandler::lastSessionClosed);
        // A (re)connecting socket clears any pending disconnect grace timer for the player.
        gameService.connectPlayer(gameId, playerId);
        LOGGER.log(Level.INFO, "Registered session {0} for player {1} in game {2}",
                new Object[]{sessionId, playerId, gameId});
    }
}
