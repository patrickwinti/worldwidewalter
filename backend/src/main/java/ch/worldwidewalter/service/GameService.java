package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;

/**
 * Service to handle changes to state and lifecycle of a game.
 */
public interface GameService {
    /**
     * Creates a new game and registers the creator as its first player and host.
     *
     * @param hostName desired name of the host (creator)
     * @param language language the prompts of the game are in
     * @param deck     which prompts of the language the game draws from
     * @param numberOfRounds rounds the game lasts, or null for {@code game.default-number-of-rounds}
     * @return new game with the host registered
     * @throws GameError.TooManyOpenGamesException if the server already holds
     *                                             {@code game.maximum-open-games} games
     * @throws PlayerError.InvisibleNameException  if the name has no visible character
     */
    Game createGame(@NotNull String hostName, @NotNull Language language, @NotNull Deck deck, @Nullable Integer numberOfRounds)
            throws GameError.ExistAlready, GameError.TooManyOpenGamesException;

    /**
     * Starts the game so the first round can begin. Only the host may start, and only once
     * enough players are present. An ended game has to be restarted first.
     *
     * @param gameId   game identifier
     * @param playerId player requesting the start (must be the host)
     * @return the started game
     * @throws GameError.NotFoundException         if game is not found
     * @throws GameError.NotHostException          if the player is not the host
     * @throws GameError.EndedException            if the game has ended
     * @throws GameError.NotEnoughPlayersException if fewer than the minimum players are present
     */
    Game startGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException, GameError.EndedException,
            GameError.NotEnoughPlayersException;

    /**
     * Ends the game for everybody. Only the host may end it. The final ranking stays available
     * afterwards, but no further round can be entered. Does nothing if the game has already ended.
     *
     * @param gameId   game identifier
     * @param playerId player requesting the end (must be the host)
     * @return the ended game
     * @throws GameError.NotFoundException if game is not found
     * @throws GameError.NotHostException  if the player is not the host
     * @throws GameError.NotRunningException if the game has not been started
     */
    Game endGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException, GameError.NotRunningException;

    /**
     * Adds one round to a game that is in its last one, or whose last one has just been played.
     * Only the host may do so, as often as they like: the added round is the new last one.
     *
     * @param gameId   game identifier
     * @param playerId player requesting the extension (must be the host)
     * @return the extended game
     * @throws GameError.NotFoundException     if game is not found
     * @throws GameError.NotHostException      if the player is not the host
     * @throws GameError.EndedException        if the game has ended in the meantime
     * @throws GameError.NotLastRoundException if more rounds are planned already
     */
    Game extendGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException, GameError.EndedException,
            GameError.NotLastRoundException;

    /**
     * Ends the game if its last round is over and the host has let the time to add another one
     * pass. Leaves the game untouched otherwise.
     *
     * @param gameId game identifier
     * @throws GameError.NotFoundException if game is not found
     */
    void endGameIfNotExtended(@NotNull String gameId) throws GameError.NotFoundException;

    /**
     * Puts an ended game back into the lobby for another match with the same players, with the
     * scores reset. Only the host may restart.
     *
     * @param gameId   game identifier
     * @param playerId player requesting the restart (must be the host)
     * @return the restarted game
     * @throws GameError.NotFoundException if game is not found
     * @throws GameError.NotHostException  if the player is not the host
     */
    Game restartGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException;

    /**
     * Reassigns the host to a random present player, preferably one of the current round, if the
     * current host is no longer present (left, or disconnected beyond the grace period), whether the
     * game is in the lobby, running or has ended: only the host can start, extend, end and restart it.
     * Best-effort and only touches the game when a reassignment actually happens.
     *
     * @param gameId game identifier
     */
    void reassignHostIfAbsent(@NotNull String gameId);
    
    /**
     * Fetches the current state of the game for given game ID
     *
     * @param gameId game identifier
     * @return Existing game
     * @throws GameError.NotFoundException if game is not found
     */
    Game getGame(@NotNull String gameId) throws GameError.NotFoundException;
    
    /**
     * Registration of a new player to a running game
     *
     * @param gameId     game requested to enter
     * @param playerName desired player name to register to game
     * @return new player
     * @throws GameError.NotFoundException     if game is not found
     * @throws GameError.FullCapacityException if every seat is taken; absent players keep theirs
     * @throws GameError.NameTakenException    if the name looks the same as that of another player
     * @throws PlayerError.InvisibleNameException if the name has no visible character
     */
    Player enterGame(@NotNull String gameId, @NotNull String playerName) throws GameError.NotFoundException, GameError.FullCapacityException;
    
    /**
     * Request to leave a game
     *
     * @param gameId   game requested to enter
     * @param playerId player identifier
     * @throws GameError.NotFoundException if game is not found
     */
    void leaveGame(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException;
    
    /**
     * Gives a player the current round once it has started. Players who are part of it get it in
     * every phase, so that a reload can take them back to where they were.
     *
     * @param gameId   game requested to enter
     * @param playerId player requesting round
     * @return the current round
     * @throws GameError.NotFoundException      if game is not found
     * @throws RoundError.IllegalStateException if the round has not started yet or the player is not part of it
     * @throws GameError.EndedException         if the game has ended
     */
    Round getRoundForPlayer(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, RoundError.IllegalStateException;
    
    /**
     * Player requested to participate in the current round of the game. If round is currently not available a new one
     * will be created. A player who is already part of the running round simply stays in it, also of
     * a finished last round that the host may still extend. Somebody who is too late for the running
     * round has to ask again until the next one has been opened.
     *
     * @param gameId   game identifier
     * @param playerId player identifier
     * @throws GameError.NotFoundException      if game is not found
     * @throws PlayerError.NotFoundException    if player is not found
     * @throws GameError.EndedException         if the game has ended
     * @throws RoundError.IllegalStateException if the player has to wait for the next round
     */
    void enterRound(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, PlayerError.NotFoundException;

    /**
     * Same as {@link #enterRound}, but for a player who comes back, e.g. after a reload, instead of
     * continuing on purpose: if they took part in the current round and it is finished, they stay in
     * it. Entering the next round then would cost them the results they were looking at.
     *
     * @param gameId   game identifier
     * @param playerId player identifier
     * @throws GameError.NotFoundException   if game is not found
     * @throws PlayerError.NotFoundException if player is not found
     */
    void resumeRound(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, PlayerError.NotFoundException;

    /**
     * Marks a player as disconnected. The player remains in the game and can rejoin.
     *
     * @param gameId   game identifier
     * @param playerId player identifier
     */
    void disconnectPlayer(@NotNull String gameId, @NotNull String playerId);

    /**
     * Marks a player as connected again. Best-effort: does nothing if the game no longer exists.
     * Used when a WebSocket (re)connects so a recovered connection clears the disconnect grace timer.
     *
     * @param gameId   game identifier
     * @param playerId player identifier
     */
    void connectPlayer(@NotNull String gameId, @NotNull String playerId);

    /**
     * Rejoins an existing player to a game after disconnection
     *
     * @param gameId   game identifier
     * @param playerId player identifier
     * @return the rejoining player
     * @throws GameError.NotFoundException   if game is not found
     * @throws PlayerError.NotFoundException if player is not found in the game
     */
    Player rejoinGame(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, PlayerError.NotFoundException;

}
