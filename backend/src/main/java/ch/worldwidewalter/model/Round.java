package ch.worldwidewalter.model;

import ch.worldwidewalter.utils.InstantWrapper;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static ch.worldwidewalter.utils.InstantWrapper.isInFuture;

/**
 * Model class with round information. Its string form names only the round, so that neither the
 * players' own prompts nor their answers can end up in the log.
 */
@Getter
@ToString(onlyExplicitlyIncluded = true)
@EqualsAndHashCode
@RequiredArgsConstructor
public class Round {
    /** What {@code EvaluationService} awards for picking the sphinx's answer. */
    private static final int POINTS_FOR_FINDING_SPHINX = 1;
    @NotNull
    @ToString.Include
    private final String id;
    @NotNull
    private final Prompt prompt;
    
    @Getter(AccessLevel.NONE)
    private final Duration propositionDuration;
    @Getter(AccessLevel.NONE)
    private final Duration enterLimitDuration;
    @Getter(AccessLevel.NONE)
    private final Duration selectionDuration;
    /**
     * How long the round waits for all players of the previous round to re-enter before it
     * starts without the ones who never continued.
     */
    @Getter(AccessLevel.NONE)
    private final Duration continueWaitDuration;
    /**
     * How long the sphinx may still answer once the time is up. Nobody could find an answer that
     * does not exist, so the selection phase never starts without it.
     */
    @Getter(AccessLevel.NONE)
    private final Duration sphinxExtraTime;
    /**
     * Moment the round was created, i.e. when the first player continued into it. Anchor for
     * {@link #hasWaitedForRemainingPlayers()}.
     */
    @Getter(AccessLevel.NONE)
    private final Instant createdAt = InstantWrapper.getNow();
    /** Position of the round within its game, counted from 1; set when it is added to the game. */
    @Setter
    @ToString.Include
    private int number = 0;
    @Setter
    private int tempSphinxPoints = 0;
    @Setter
    private boolean hasNonSphinxPropositionBeenSelected = false;
    
    /**
     * Copy-on-write: requests read the round (to map it onto a response) without the lock that
     * guards changes, so a proposition may be added while the list is being iterated.
     */
    private final List<Proposition> propositions = new CopyOnWriteArrayList<>();
    private final Map<String, String> selections = new ConcurrentHashMap<>();
    /**
     * Points earned in this round per player, so results can show what the round itself scored
     * next to the running total.
     */
    private final Map<String, Integer> pointsAwarded = new ConcurrentHashMap<>();
    
    /**
     * Whom the sphinx takes for the author of which proposition (proposition id to player id).
     * Replaced as a whole and never changed, as it is read without the lock.
     */
    private volatile Map<String, String> authorGuesses = Map.of();
    /** Grows with every change of the laughs, so that clients can tell which counts are newer. */
    private volatile int laughRevision = 0;

    @Nullable
    private Player sphinx;
    @Nullable
    private Instant propositionSubmissionEnd;
    @Nullable
    private Instant selectionSubmissionEnd;
    /** Whether {@link #propositionSubmissionEnd} already includes the extra time of the sphinx. */
    private boolean extraTimeStarted = false;
    
    /**
     * Sets the sphinx player for the round.
     *
     * @param sphinx The sphinx player
     */
    public void setSphinx(Player sphinx) {
        if (this.sphinx == null && sphinx != null) {
            this.sphinx = sphinx;
            this.propositionSubmissionEnd = InstantWrapper.offsetNow(propositionDuration);
            this.selectionSubmissionEnd = InstantWrapper.offsetNow(propositionDuration.plus(selectionDuration));
        }
    }
    
    /**
     * End of the proposition phase as the players see it. Without an answer of the sphinx it moves on
     * by the extra time as soon as it is reached, also before {@link #startExtraTime()} records that.
     *
     * @return the deadline, or null if the round has not started
     */
    @Nullable
    public Instant getPropositionSubmissionEnd() {
        return isInExtraTime() ? getLatestPropositionEnd() : propositionSubmissionEnd;
    }

    /**
     * End of the selection phase, and so of the round. A round the sphinx never answered in has no
     * selection phase; it ends with their extra time.
     *
     * @return the deadline, or null if the round has not started
     */
    @Nullable
    public Instant getSelectionSubmissionEnd() {
        return hasSphinxAnswered() ? selectionSubmissionEnd : getLatestPropositionEnd();
    }

    /** The moment from which on no proposition is accepted any more, unless the phase closes early. */
    @Nullable
    private Instant getLatestPropositionEnd() {
        return propositionSubmissionEnd == null || extraTimeStarted || hasSphinxAnswered()
                ? propositionSubmissionEnd
                : propositionSubmissionEnd.plus(sphinxExtraTime);
    }

    /**
     * Whether the sphinx has submitted a proposition, without which there is nothing to find.
     *
     * @return true if the answer is there
     */
    public boolean hasSphinxAnswered() {
        return getSphinxAnswer().isPresent();
    }

    /**
     * Whether the round only goes on for the sphinx to answer, everybody else's time being up.
     *
     * @return true during the extra time
     */
    public boolean isInExtraTime() {
        return acceptsPropositions() && !hasSphinxAnswered()
                && (extraTimeStarted || !isInFuture(propositionSubmissionEnd));
    }

    /**
     * Starts the extra time of the sphinx: from the deadline if that has passed, otherwise from this
     * moment, because nobody else has anything left to do. Granted once per round.
     */
    public void startExtraTime() {
        if (extraTimeStarted || !acceptsPropositions()) {
            return;
        }
        Instant now = InstantWrapper.getNow();
        Instant start = propositionSubmissionEnd.isBefore(now) ? propositionSubmissionEnd : now;
        this.propositionSubmissionEnd = start.plus(sphinxExtraTime);
        this.selectionSubmissionEnd = propositionSubmissionEnd.plus(selectionDuration);
        this.extraTimeStarted = true;
    }

    /**
     * Ends the round at this moment without a selection phase, because the sphinx has left and can
     * never answer.
     */
    public void cancelWithoutSphinxAnswer() {
        if (!acceptsPropositions() || hasSphinxAnswered()) {
            return;
        }
        this.propositionSubmissionEnd = InstantWrapper.getNow();
        this.extraTimeStarted = true;
    }

    /**
     * Closes the proposition phase at this moment and starts the selection phase from here.
     * <p>
     * Called once every expected proposition has arrived. Without it the selection deadline
     * stays anchored at the round start, so a round in which everybody answers quickly would
     * hand players the unused rest of the proposition time on top of the selection time. Does
     * nothing while the answer of the sphinx is missing, see {@link #startExtraTime()}.
     */
    public void closePropositionPhase() {
        if (!acceptsPropositions() || !hasSphinxAnswered()) {
            return;
        }
        this.propositionSubmissionEnd = InstantWrapper.getNow();
        this.selectionSubmissionEnd = InstantWrapper.offsetNow(selectionDuration);
    }
    
    /**
     * Ends the round at this moment.
     * <p>
     * Called once every expected selection has arrived. Without it the round would count as
     * running again as soon as a player who was absent when it finished comes back, and everybody
     * looking at the results would be sent back to waiting.
     */
    public void closeSelectionPhase() {
        if (!acceptsSelections()) {
            return;
        }
        this.selectionSubmissionEnd = InstantWrapper.getNow();
    }
    
    /**
     * Whether the round has waited long enough for the players of the previous round to
     * re-enter. Once this is true the round starts with whoever is present, so that a single
     * player who never continues cannot stall the game for everybody else.
     *
     * @return true if the wait for the remaining players has elapsed
     */
    public boolean hasWaitedForRemainingPlayers() {
        return !isInFuture(createdAt.plus(continueWaitDuration));
    }

    /**
     * Whether the round has been over for as long as the next one waits for players who do not
     * continue.
     *
     * @return true if the players had that time to look at the results
     */
    public boolean hasLeftTimeForResults() {
        return isFinishedAt(InstantWrapper.getNow().minus(continueWaitDuration));
    }
    
    /**
     * Adds a player's selection for a proposition.
     *
     * @param playerId      The ID of the player making the selection
     * @param propositionId The ID of the proposition being selected
     */
    public void addSelection(String playerId, String propositionId) {
        selections.put(playerId, propositionId);
    }
    
    /**
     * Checks whether the round can be entered by players.
     *
     * @return true if the round can be entered; false otherwise
     */
    public boolean canEnterRound() {
        return propositionSubmissionEnd == null || isInFuture(propositionSubmissionEnd.minus(enterLimitDuration));
    }
    
    /**
     * Adds a player's proposition for the prompt.
     *
     * @param proposition The proposition to be added
     */
    public void addProposition(Proposition proposition) {
        propositions.add(proposition);
    }
    
    /**
     * Records the points a selection earned in this round.
     *
     * @param evaluation points per player as awarded for a single selection
     */
    public void addPoints(Map<String, Integer> evaluation) {
        evaluation.forEach((playerId, value) -> pointsAwarded.merge(playerId, value, Integer::sum));
    }
    
    /**
     * Gets the number of selections submitted by players.
     *
     * @return the number of selections submitted
     */
    public int getNumberOfSelectionsSubmitted() {
        return selections.size();
    }
    
    /**
     * Gets the number of propositions submitted by players.
     *
     * @return the number of propositions submitted
     */
    public int getNumberOfPropositionsSubmitted() {
        return propositions.stream()
                .map(proposition -> proposition.getPlayerIds().size())
                .reduce(0, Integer::sum);
    }
    
    /**
     * Checks whether player can send a proposition
     *
     * @return true if player can still submit propositions
     */
    public boolean acceptsPropositions() {
        Instant end = getLatestPropositionEnd();
        return sphinx != null && end != null && isInFuture(end);
    }
    
    /**
     * Checks whether players can still make their selections. Never without an answer of the sphinx.
     *
     * @return true if players can still make their selections; false otherwise
     */
    boolean acceptsSelections() {
        return !acceptsPropositions() && hasSphinxAnswered()
                && selectionSubmissionEnd != null && isInFuture(selectionSubmissionEnd);
    }
    
    /**
     * Checks if round has timed out and no proposition or selections are possible
     *
     * @return true if round is finished
     */
    public boolean isFinished() {
        return sphinx != null && !acceptsSelections() && !acceptsPropositions();
    }
    
    /**
     * Checks if player with given playerId is sphinx in this round
     *
     * @param playerId the playerId to be checked
     * @return boolean if playerId is sphinx
     */
    public boolean isSphinx(String playerId) {
        return sphinx != null && sphinx.getId().equals(playerId);
    }
    
    /**
     * Checks if proposition with given propositionId exists in round
     *
     * @param propositionId the propositionId to be checked
     * @return boolean if proposition exists in round
     */
    public boolean hasProposition(String propositionId) {
        return findProposition(propositionId).isPresent();
    }

    /**
     * Finds the proposition with the given id.
     *
     * @param propositionId the id to look for
     * @return the proposition, or empty if this round has none with that id
     */
    public Optional<Proposition> findProposition(String propositionId) {
        return propositions.stream().filter(proposition -> proposition.getId().equals(propositionId)).findFirst();
    }

    /**
     * Finds the proposition the given player submitted in this round, if any.
     *
     * @param playerId the player whose proposition is looked up
     * @return the player's proposition, or empty if they have not submitted one
     */
    public Optional<Proposition> findPropositionOf(String playerId) {
        return propositions.stream().filter(proposition -> proposition.hasSubmitter(playerId)).findFirst();
    }

    /**
     * Finds the proposition the given player selected in this round, if any.
     *
     * @param playerId the player whose selection is looked up
     * @return the ID of the selected proposition, or empty if the player has not selected yet
     */
    public Optional<String> findSelectionOf(String playerId) {
        return Optional.ofNullable(selections.get(playerId));
    }

    /**
     * Checks whether the sphinx wrote the given proposition, alone or together with others.
     *
     * @param proposition a proposition of this round
     * @return true if it is the answer the others look for
     */
    public boolean isSphinxAnswer(Proposition proposition) {
        return proposition.getPlayerIds().stream().anyMatch(this::isSphinx);
    }

    /**
     * Finds the answer of the sphinx.
     *
     * @return the sphinx's proposition, or empty if they have not submitted one
     */
    public Optional<Proposition> getSphinxAnswer() {
        return propositions.stream().filter(this::isSphinxAnswer).findFirst();
    }

    /**
     * Lists who picked the given proposition.
     *
     * @param proposition a proposition of this round
     * @return ids of the players who selected it
     */
    public List<String> getSelectorsOf(Proposition proposition) {
        return selections.entrySet().stream()
                .filter(entry -> entry.getValue().equals(proposition.getId()))
                .map(Map.Entry::getKey)
                .toList();
    }

    /**
     * How many of the points awarded in this round an author earned with the given proposition, as
     * opposed to those for finding the sphinx's answer.
     *
     * @param proposition a proposition of this round
     * @return the points of its author, 0 if it has several, as they earn nothing
     */
    public int getAuthorPoints(Proposition proposition) {
        if (proposition.hasDuplicates()) {
            return 0;
        }
        String authorId = proposition.getPlayerIds().getFirst();
        boolean foundSphinx = getSphinxAnswer()
                .map(answer -> answer.getId().equals(selections.get(authorId)))
                .orElse(false);
        return Math.max(0, pointsAwarded.getOrDefault(authorId, 0) - (foundSphinx ? POINTS_FOR_FINDING_SPHINX : 0));
    }

    /**
     * How many points each player who picked the given proposition got for that.
     *
     * @param proposition a proposition of this round
     * @return the points per selector
     */
    public int getSelectorPoints(Proposition proposition) {
        return isSphinxAnswer(proposition) ? POINTS_FOR_FINDING_SPHINX : 0;
    }

    /**
     * Replaces the sphinx's guesses who wrote what.
     *
     * @param guesses player id per proposition id
     */
    public void setAuthorGuesses(Map<String, String> guesses) {
        this.authorGuesses = Map.copyOf(guesses);
    }

    /**
     * Records whether a player laughs about a proposition.
     *
     * @param playerId    the laughing player
     * @param proposition a proposition of this round
     * @param laughing    true to laugh, false to take it back
     * @return true if that changed anything
     */
    public boolean setLaugh(String playerId, Proposition proposition, boolean laughing) {
        boolean changed = laughing ? proposition.getLaughs().add(playerId) : proposition.getLaughs().remove(playerId);
        if (changed) {
            laughRevision++;
        }
        return changed;
    }

    /**
     * Whether the round was over at the given moment.
     *
     * @param moment the moment to check
     * @return true if both phases had ended by then
     */
    public boolean isFinishedAt(Instant moment) {
        Instant end = getSelectionSubmissionEnd();
        return sphinx != null && end != null && !end.isAfter(moment);
    }

    /**
     * Whether the given player did anything in this round.
     *
     * @param playerId the player to look for
     * @return true for the sphinx and for everybody who submitted a proposition or a selection
     */
    public boolean hasParticipant(String playerId) {
        return isSphinx(playerId) || selections.containsKey(playerId) || findPropositionOf(playerId).isPresent();
    }

    /**
     * Checks whether the given proposition was submitted by the given player alone, which makes
     * it an illegal choice for that player: nobody may vote for their own unique answer.
     *
     * @param playerId      the selecting player
     * @param propositionId the proposition to check
     * @return true if the player is the proposition's only submitter
     */
    public boolean isOwnUniqueProposition(String playerId, String propositionId) {
        return propositions.stream()
                .filter(proposition -> proposition.getId().equals(propositionId))
                .anyMatch(proposition -> proposition.hasSubmitter(playerId) && !proposition.hasDuplicates());
    }
}
