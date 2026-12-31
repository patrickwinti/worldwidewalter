package ch.worldwidewalter.websocket;

import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.service.PlayerAuthenticationService;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;

import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Handles STOMP messages for player presence registration.
 *
 * <p>A socket proves whose it is with the player's secret token (STOMP header
 * {@code playerToken}), never with the public player id that every client of the game can read
 * from the lobby: otherwise anybody could keep an absent player "connected", or have their seat
 * marked absent when the impostor's socket closes.
 */
@Controller
public class PresenceController {

    private static final Logger LOGGER = Logger.getLogger(PresenceController.class.getSimpleName());

    private final PlayerSessionRegistry registry;
    private final GameService gameService;
    private final SessionPresenceHandler presenceHandler;
    private final PlayerAuthenticationService authenticationService;

    PresenceController(PlayerSessionRegistry registry, GameService gameService,
                       SessionPresenceHandler presenceHandler,
                       PlayerAuthenticationService authenticationService) {
        this.registry = registry;
        this.gameService = gameService;
        this.presenceHandler = presenceHandler;
        this.authenticationService = authenticationService;
    }

    /**
     * Registers the sending session for the player owning the token and marks the player
     * connected. If the session was registered for another game or player before, it moves;
     * should that leave the previous player without a live session, they are marked
     * disconnected.
     * <p>
     * A token that belongs to no player of the game is ignored: there is nobody to answer over
     * STOMP, and the socket still receives the public topics. A session that was registered
     * before keeps that registration. A message without a game id is ignored in the same way:
     * a required header would write a stack trace to the log for everyone who leaves it out.
     *
     * @param sessionId   the STOMP session id
     * @param gameId      the game the player is in, may be missing
     * @param playerToken secret token of the player, may be missing
     */
    @MessageMapping("/presence/register")
    public void registerPresence(
            @Header("simpSessionId") String sessionId,
            @Header(name = "gameId", required = false) String gameId,
            @Header(name = "playerToken", required = false) String playerToken) {
        Optional<Player> player = gameId == null
                ? Optional.empty()
                : authenticationService.findPlayer(gameId, playerToken);
        if (player.isEmpty()) {
            LOGGER.log(Level.WARNING, "Ignored presence registration of session {0} in game {1}: unknown player token",
                    new Object[]{sessionId, gameId});
            return;
        }
        String playerId = player.get().getId();
        registry.register(sessionId, gameId, playerId).ifPresent(presenceHandler::lastSessionClosed);
        // A (re)connecting socket clears any pending disconnect grace timer for the player.
        gameService.connectPlayer(gameId, playerId);
        LOGGER.log(Level.INFO, "Registered session {0} for player {1} in game {2}",
                new Object[]{sessionId, playerId, gameId});
    }
}
