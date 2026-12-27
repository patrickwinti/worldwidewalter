package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.utils.GameTransaction;
import ch.worldwidewalter.utils.RoundTransaction;
import jakarta.validation.constraints.NotNull;

import java.util.Optional;

/**
 * Game repository with protected access to game instances
 */
public interface EntityService {
    
    /**
     * Gets a read only instance of the game. This game can not be read and is subject to dirty reads.
     *
     * @param gameId the game required
     * @return an existing game
     * @throws GameError.NotFoundException if game does not exist
     */
    Game getGame(@NotNull String gameId) throws GameError.NotFoundException;
    
    /**
     * Fetches the game for the provided ID. Changes needed to the game state can be done through the edit operator.
     *
     * @param gameId the required game ID
     * @param editor the changes on the game
     * @throws GameError.NotFoundException if game does not exist
     */
    <T> T editGame(@NotNull String gameId, GameTransaction<T> editor) throws GameError.NotFoundException;
    
    /**
     * Fetches game for given round ID
     *
     * @param roundId round id that needs to be found
     * @return game and round with round given identifier
     * @throws RoundError.NotFoundException if no round is found matching the ID
     */
    Game getGameForRound(String roundId);
    
    /**
     * Fetches the round for given round ID
     *
     * @param roundId round id that needs to be found
     * @return round for given identifier
     * @throws RoundError.NotFoundException if no round is found matching the ID
     */
    Round getRound(@NotNull String roundId) throws RoundError.NotFoundException;
    
    /**
     * Checks if player is active for given round id
     *
     * @param roundId round id that needs to be found
     * @return if player is active otherwise false
     * @throws RoundError.NotFoundException if no round is found matching the ID
     */
    boolean isPlayerActiveInRound(@NotNull String roundId, @NotNull String playerId) throws RoundError.NotFoundException;
    
    /**
     * Checks if player is registered in the game for given round id
     *
     * @param roundId round id that needs to be found
     * @return if player is registered otherwise false
     * @throws RoundError.NotFoundException if no round is found matching the ID
     */
    boolean isPlayerRegisteredInGameOfRound(@NotNull String roundId, @NotNull String playerId) throws RoundError.NotFoundException;
    
    /**
     * Finds the player of the given game that owns the secret token. Read under the same lock as
     * the edits, so it never sees a half-changed player list, and without touching the game's
     * last edit: an authenticated poll alone must not keep an abandoned game alive.
     *
     * @param gameId game identifier
     * @param token  secret player token presented by a client, may be null
     * @return the owning player, or empty if no player of the game has that token
     * @throws GameError.NotFoundException if game does not exist
     */
    Optional<Player> findPlayerByToken(@NotNull String gameId, String token) throws GameError.NotFoundException;

    /**
     * Finds the player owning the secret token in the game that the given round belongs to.
     * Same locking and last-edit semantics as {@link #findPlayerByToken(String, String)}.
     *
     * @param roundId round identifier
     * @param token   secret player token presented by a client, may be null
     * @return the owning player, or empty if no player of the game has that token
     * @throws RoundError.NotFoundException if no round is found matching the ID
     */
    Optional<Player> findPlayerByTokenInGameOfRound(@NotNull String roundId, String token) throws RoundError.NotFoundException;

    /**
     * Edits round with given round ID
     *
     * @param roundId round id that needs to be found
     * @param editor  for changes in round
     * @throws RoundError.NotFoundException if no round is found matching the ID
     */
    <T> T editRound(@NotNull String roundId, RoundTransaction<T> editor) throws RoundError.NotFoundException;
    
    /**
     * Saves a new game. If game is already saved it will throw an exception. The capacity check
     * and the save happen under the same lock, so concurrent creations cannot overshoot the cap.
     *
     * @param game             to be saved
     * @param maximumOpenGames how many games may exist at most, this one included
     * @throws GameError.ExistAlready             if a game with this ID exists already
     * @throws GameError.TooManyOpenGamesException if {@code maximumOpenGames} games exist already
     */
    void saveNewGame(@NotNull Game game, int maximumOpenGames)
            throws GameError.ExistAlready, GameError.TooManyOpenGamesException;
    
}
