package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Player;
import jakarta.validation.constraints.NotNull;

import java.util.Optional;

/**
 * Turns the secret player token a client presents into the player it belongs to.
 *
 * <p>Every player has a public id, which the lobby and round payloads show to everybody, and a
 * secret token, which only their own client receives (on create, join and rejoin). Requests are
 * authenticated with the token alone; everything after this service works with the public id,
 * so the token never travels further into the service layer, the logs or a broadcast.
 */
public interface PlayerAuthenticationService {

    /**
     * Resolves the calling player of a game.
     *
     * @param gameId game identifier
     * @param token  secret player token, may be null
     * @return the player owning the token
     * @throws GameError.NotFoundException       if the game does not exist
     * @throws PlayerError.InvalidTokenException if no player of the game owns the token
     */
    Player authenticate(@NotNull String gameId, String token)
            throws GameError.NotFoundException, PlayerError.InvalidTokenException;

    /**
     * Resolves the calling player and requires them to be the player a request names, e.g. in a
     * {@code /players/{playerId}} path: a player may only leave, rejoin or mark absent themselves.
     *
     * @param gameId   game identifier
     * @param playerId public id of the player the request acts on
     * @param token    secret player token, may be null
     * @return the player owning the token, who is the named player
     * @throws GameError.NotFoundException       if the game does not exist
     * @throws PlayerError.InvalidTokenException if the token belongs to nobody, or to another player
     */
    Player authenticateAs(@NotNull String gameId, @NotNull String playerId, String token)
            throws GameError.NotFoundException, PlayerError.InvalidTokenException;

    /**
     * Resolves the calling player of the game the given round belongs to.
     *
     * @param roundId round identifier
     * @param token   secret player token, may be null
     * @return the player owning the token
     * @throws RoundError.NotFoundException      if the round does not exist
     * @throws PlayerError.InvalidTokenException if no player of the round's game owns the token
     */
    Player authenticateForRound(@NotNull String roundId, String token)
            throws RoundError.NotFoundException, PlayerError.InvalidTokenException;

    /**
     * Best-effort variant of {@link #authenticate(String, String)} for callers that cannot answer
     * with an HTTP status, such as the STOMP presence registration.
     *
     * @param gameId game identifier
     * @param token  secret player token, may be null
     * @return the player owning the token, or empty if the game or the player does not exist
     */
    Optional<Player> findPlayer(@NotNull String gameId, String token);
}
