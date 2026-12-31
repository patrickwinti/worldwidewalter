package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Round;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

/**
 * Handles the Sphinx management. Based on the current state of the game
 * in which round in the turn the game is in, the next Sphinx will be selected
 */
public interface RoundService {
    
    /**
     * Selects candidates depending on in which round the game is in.
     * Sphinx can be repeated if the turn has multiple rounds.
     * Players who left the game or have dropped out will not be considered for Sphinx selection
     *
     * @param game in which the sphinx is to be selected
     */
    void selectSphinx(Game game);
    
    /**
     * Creates new round in game
     *
     * @param game game to have a new round
     * @return a new round
     */
    Round createNewRound(Game game);
    
    /**
     * Returns round with given identifier
     *
     * @param roundId  round identifier
     * @param playerId player requesting round
     * @return new or existing round
     * @throws RoundError.NotFoundException     if round is not found
     * @throws RoundError.IllegalStateException if not all players submitted their proposition
     * @throws RoundError.ConflictException     if the round is already over
     * @throws GameError.EndedException         if the game has ended
     * @throws PlayerError.NotFoundException    player not active in round
     */
    Round getRoundReadyForSelections(@NotNull String roundId, @NotNull String playerId) throws RoundError.NotFoundException, RoundError.IllegalStateException, PlayerError.NotFoundException;
    
    /**
     * Player submits their propositions for the prompt.
     * <p>
     * Each player submits one proposition per round. Resubmitting the same gaps (e.g. a client
     * retry after a lost response) is an idempotent success, even after the phase closed.
     *
     * @param roundId  round identifier
     * @param playerId player identifier
     * @param gaps     one entry per walter of the round's prompt, at least one of them visible
     * @throws RoundError.NotFoundException      if round is not found
     * @throws PlayerError.NotFoundException     if player is not found
     * @throws PropositionError.InvalidException if the gaps do not match the prompt's walters,
     *                                           contain null or have nothing visible
     * @throws RoundError.IllegalStateException  if the round has no sphinx yet
     * @throws RoundError.ConflictException      if the player already submitted a different
     *                                           proposition, or the proposition phase is over
     * @throws GameError.EndedException          if the game has ended
     */
    void submitProposition(@NotNull String roundId, @NotNull String playerId, @NotNull List<String> gaps) throws RoundError.NotFoundException, PlayerError.NotFoundException, PropositionError.InvalidException;
    
    /**
     * Player selects a proposition in given round.
     * <p>
     * Each player selects once per round. Selecting the same proposition again (e.g. a client
     * retry after a lost response) is an idempotent success and scores nothing more.
     *
     * @param roundId       round identifier
     * @param playerId      player identifier
     * @param propositionId proposition identifier
     * @throws RoundError.NotFoundException         if round is not found
     * @throws PlayerError.NotFoundException        if player is not found
     * @throws PropositionError.NotFoundException   if the proposition is not part of the round
     * @throws RoundError.IllegalOperationException if the player is the sphinx or selects their
     *                                              own unique proposition
     * @throws RoundError.IllegalStateException     if the proposition phase is still running
     * @throws RoundError.ConflictException         if the player already selected a different
     *                                              proposition, or the selection phase is over
     * @throws GameError.EndedException             if the game has ended
     */
    void selectProposition(@NotNull String roundId, @NotNull String playerId, @NotNull String propositionId) throws RoundError.NotFoundException, PlayerError.NotFoundException, PropositionError.NotFoundException;
    
    /**
     * Player requested round that has all selections already submitted
     *
     * @param round    round requested to enter
     * @param playerId player requesting round
     * @return new or existing round
     * @throws GameError.NotFoundException      if game is not found
     * @throws RoundError.IllegalStateException if there are not enough players anymore
     * @throws GameError.EndedException         if the game ended before the round did
     */
    Round getRoundClosedForSelections(@NotNull String round, @NotNull String playerId) throws GameError.NotFoundException, RoundError.IllegalStateException;
    
    /**
     * The sphinx guesses who wrote which proposition while the others vote. Optional and without
     * points, and the phase does not wait for it. Replaces the guesses made before.
     *
     * @param roundId  round identifier
     * @param playerId player identifier
     * @param guesses  id of the presumed author per proposition id
     * @throws RoundError.NotFoundException         if round is not found
     * @throws PlayerError.NotFoundException        if player is not active in the round
     * @throws RoundError.IllegalOperationException if the player is not the sphinx
     * @throws RoundError.InvalidGuessException     if a proposition or player cannot be guessed, or a
     *                                              player is named twice
     * @throws RoundError.IllegalStateException     if the proposition phase is still running
     * @throws RoundError.ConflictException         if the selection phase is over
     * @throws GameError.EndedException            if the game has ended
     */
    void guessAuthors(@NotNull String roundId, @NotNull String playerId, @NotNull Map<String, String> guesses);

    /**
     * A player laughs about a proposition of a finished round, or takes that back. Repeating it
     * changes nothing. Also possible for a round the others have already left.
     *
     * @param roundId       round identifier
     * @param playerId      player identifier
     * @param propositionId proposition identifier
     * @param laughing      true to laugh, false to take it back
     * @return the round after the change
     * @throws RoundError.NotFoundException         if round is not found
     * @throws PlayerError.NotFoundException        if player is not part of the game
     * @throws PropositionError.NotFoundException   if the proposition is not part of the round
     * @throws RoundError.IllegalOperationException if the player wrote the proposition
     * @throws RoundError.IllegalStateException     if the round is still running
     */
    Round setLaugh(@NotNull String roundId, @NotNull String playerId, @NotNull String propositionId, boolean laughing);

    /**
     * Closes the running phase of the game's current round, and broadcasts that, if nobody present
     * still owes their part. Needed when the last such player drops out or leaves, because then
     * no submission closes the phase. Leaves the game untouched if there is nothing to close.
     *
     * @param gameId game identifier
     * @return true if a phase was closed
     * @throws GameError.NotFoundException if game is not found
     */
    boolean closeCompletedPhase(@NotNull String gameId) throws GameError.NotFoundException;
    
    /**
     * Returns a game for given round id
     *
     * @param roundId round indentifier
     * @return game for given round
     */
    Game getGameForRound(String roundId) throws GameError.NotFoundException;
}
