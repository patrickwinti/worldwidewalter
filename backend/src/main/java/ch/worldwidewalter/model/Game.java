package ch.worldwidewalter.model;

import ch.worldwidewalter.utils.InstantWrapper;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.keyvalue.annotation.KeySpace;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.lang.Math.max;

/**
 * Class containing all the information related to a game. It controls players in game, running rounds and prompts from
 * the deck
 */
@ToString
@EqualsAndHashCode
@RequiredArgsConstructor
@KeySpace("running_games")
public class Game {
    /** Present players a round needs to start once it had reached the minimum. */
    private static final int MIN_PLAYERS_TO_CONTINUE = 3;
    /**
     * Answers and votes a phase needs before it may close early. Lower than the players needed to
     * start a round, so that those who are left can finish it when others drop out: with two
     * answers there is something to pick, and if one of the two is the sphinx only one can vote.
     */
    private static final int MIN_PROPOSITIONS_TO_CLOSE = 2;
    private static final int MIN_SELECTIONS_TO_CLOSE = 1;
    /**
     * How long a disconnected player is still counted as present. A shorter connection hiccup
     * does not drop them from the round wait or the minimum-player check; only once they have
     * been gone for longer than this are they ignored.
     */
    private static final Duration DISCONNECT_GRACE = Duration.ofSeconds(10);
    @Id
    @Getter
    @NotNull
    private final String id;
    @Getter
    private final int minimumAmountOfPlayers;
    private final int maximumAmountOfPlayers;
    private final int numberOfRoundsInTurn;
    @Getter
    @NotNull
    private final Language language;
    /** The deck the prompts come from, so that the lobby can warn of dirty ones. */
    @Getter
    @NotNull
    private final Deck deck;
    // The collections below are changed only under the lock of EntityService, but requests and
    // broadcasts read them without it. They must therefore tolerate a change while being iterated.
    private final List<Round> rounds = new CopyOnWriteArrayList<>();
    private final Map<String, Player> activePlayers = new ConcurrentHashMap<>();
    private final List<Player> players = new CopyOnWriteArrayList<>();
    // Names of players who left after taking part in a round, which still shows what they did.
    private final Map<String, String> namesOfFormerPlayers = new ConcurrentHashMap<>();
    private boolean roundReachedMinimumPlayers = false;
    // Ids of the players the current round waits for: those who took part in the previous one and
    // have to click "Continue" or, for the first round, everybody who was present in the lobby.
    private Set<String> expectedToContinue = Set.of();
    // Ids of players who joined after an author had left the current round, see registerPlayer().
    private final Set<String> barredFromCurrentRound = ConcurrentHashMap.newKeySet();
    @Getter
    @Setter
    @Nullable
    private String hostId;
    @Getter
    private boolean started = false;
    @Getter
    private boolean ended = false;
    // When the game ended; null while it never has.
    @Nullable
    private Instant endedAt;
    /** Ranking frozen when the game ended, so that nobody leaving afterwards changes it. */
    private List<Standing> finalStandings = List.of();
    /** Names by player id of everybody in the final ranking, who can therefore still win an award. */
    private Map<String, String> namesInFinalRanking = Map.of();
    // A game plays on until the host ends it, unless limitRounds() is called.
    private int chosenNumberOfRounds = Integer.MAX_VALUE;
    @Getter
    private int numberOfRounds = Integer.MAX_VALUE;
    private Duration extensionWait = Duration.ZERO;
    @Setter
    private Map<Player, Integer> sphinxCandidates = new HashMap<>();
    private final List<Prompt> prompts;
    // Rounds that took their prompt from the deck, also those of matches before the last restart.
    private int deckPromptsUsed = 0;
    // Prompts written by the players that are still to be played, the next one first.
    @ToString.Exclude // their texts must not end up in the log
    private final List<CustomPrompt> customPrompts = new CopyOnWriteArrayList<>();
    @Getter
    private final Map<String, Integer> points = new ConcurrentHashMap<>();
    @Setter
    @Getter
    private Instant lastEdit;
    
    /**
     * Gets current round, when the SphinxElector has been selected
     *
     * @return {@link Round} or null
     */
    @Nullable
    public Round getCurrentRound() {
        // One read of the list: a restart may clear it between an isEmpty() and a getLast().
        return rounds.stream().reduce((previous, current) -> current).orElse(null);
    }
    
    /**
     * Existing rounds in current game
     *
     * @return stream of all rounds
     */
    public Stream<Round> getRoundHistory() {
        return rounds.stream();
    }
    
    /**
     * The rounds of the current match that were played to the end. A round that was still running
     * when the game ended never counts, not even once its time is up.
     *
     * @return the finished rounds, oldest first
     */
    public List<Round> getFinishedRounds() {
        Instant moment = ended && endedAt != null ? endedAt : InstantWrapper.getNow();
        return rounds.stream().filter(round -> round.isFinishedAt(moment)).toList();
    }

    /**
     * Gets current round
     *
     * @return Optional {@link Round}
     */
    public Optional<Round> getCurrentRoundOptional() {
        return Optional.ofNullable(getCurrentRound());
    }
    
    /**
     * Check if there is an open round that is finished or if there is no round at all
     *
     * @return true if there is no round or it is finished
     */
    public boolean needsNewRound() {
        return getCurrentRoundOptional()
                .map(this::isRoundFinished)
                .orElse(true);
    }
    
    /**
     * Check if there is an open round that is finished or if there is no round at all
     *
     * @param round round to check
     * @return true if there is no round or it is finished
     */
    public boolean isRoundFinished(Round round) {
        return round.isFinished() || !isMissingPlayerSelections(round);
    }
    
    /**
     * Checks whether player can enter current round or they will need to wait for another round
     *
     * @return true if the round has capacity, and it is still open for propositions
     */
    public boolean canRoundBeEntered() {
        return getCurrentRoundOptional()
                .map(round -> round.canEnterRound() && isMissingPlayerProposition(round) && hasCapacityForNewActivePlayer())
                .orElse(false);
    }
    
    /**
     * Whether the given player can enter the current round, see {@link #canRoundBeEntered()}. Not if
     * they joined after somebody had left it whose answer stays in it, because they may be that player.
     *
     * @param playerId player identifier
     * @return true if the round is open for them
     */
    public boolean canEnterCurrentRound(@NotNull String playerId) {
        return canRoundBeEntered() && !barredFromCurrentRound.contains(playerId);
    }
    
    /**
     * Verifies game can accept any proposition sent
     *
     * @return true if round has not yet receive a proposition submission from each active player
     */
    public boolean canAcceptPropositionsForCurrentRound() {
        return getCurrentRoundOptional()
                .map(this::canAcceptPropositionsForRound)
                .orElse(false);
    }
    
    /**
     * Verifies game can accept any proposition sent.
     * <p>
     * Deliberately does not ask how many players are present: {@link #hasEnoughPlayers()} decides
     * whether a round may start, but once it runs, somebody dropping out must not cost the others
     * their answers.
     *
     * @param round round to check status on
     * @return true if the round is running and has not yet received a proposition from each active player
     */
    public boolean canAcceptPropositionsForRound(Round round) {
        return round.acceptsPropositions() && isMissingPlayerProposition(round);
    }
    
    /**
     * Whether the given player is part of the current round and that round is under way, in
     * whatever phase. Such a player may come back to it, e.g. after a reload.
     *
     * @param playerId the player to check
     * @return true if the player can continue the current round
     */
    public boolean canContinueCurrentRound(@NotNull String playerId) {
        return hasActivePlayer(playerId) && getCurrentRoundOptional()
                .map(round -> canAcceptPropositionsForRound(round) || canAcceptSelectionForRound(round) || isRoundFinished(round))
                .orElse(false);
    }
    
    /**
     * Verifies game can accept send selections
     *
     * @param round round to check status on
     * @return true if round has not yet receive a selections submission from each active player but the sphinx
     */
    public boolean canAcceptSelectionForRound(Round round) {
        return isMissingPlayerSelections(round) &&
                ((round.acceptsPropositions() && !isMissingPlayerProposition(round)) || round.acceptsSelections());
    }
    
    private boolean isMissingPlayerSelections(final Round round) {
        return round.getNumberOfSelectionsSubmitted() < MIN_SELECTIONS_TO_CLOSE
                || !getPlayersMissingSelection(round).isEmpty();
    }

    private boolean isMissingPlayerProposition(final Round round) {
        if (!round.hasSphinxAnswered()) {
            return true;
        }
        if (round.isExtraTimeStarted()) {
            // The others had their time: only the sphinx was still being waited for.
            return false;
        }
        // Asks who is missing rather than comparing totals: the answer of a player who has gone
        // in the meantime must not stand in for the one a present player still owes.
        return round.getNumberOfPropositionsSubmitted() < MIN_PROPOSITIONS_TO_CLOSE
                || !getPlayersMissingProposition(round).isEmpty();
    }

    /**
     * Whether every player the round waits for has submitted a proposition.
     *
     * @param round round to check
     * @return true if no proposition is outstanding
     */
    public boolean hasAllPropositions(final Round round) {
        return !isMissingPlayerProposition(round);
    }

    /**
     * Whether every player the round waits for has submitted a selection.
     *
     * @param round round to check
     * @return true if no selection is outstanding
     */
    public boolean hasAllSelections(final Round round) {
        return !isMissingPlayerSelections(round);
    }

    /**
     * Whether the round's running phase has everything it waits for but is still open. Submitting
     * the last part closes a phase at once; this happens when the last player who still owed
     * theirs drops out or leaves instead. While the sphinx's answer is missing, it means that their
     * extra time is due, or that the round has to end because they have left the game.
     *
     * @param round round to check
     * @return true if {@link #closeCompletedPhase(Round)} would close a phase
     */
    public boolean hasCompletedOpenPhase(final Round round) {
        return round.acceptsPropositions()
                ? hasAllPropositions(round) || hasSphinxLeftWithoutAnswer(round) || isExtraTimeDue(round)
                : round.acceptsSelections() && hasAllSelections(round);
    }

    private boolean hasSphinxLeftWithoutAnswer(final Round round) {
        return !round.hasSphinxAnswered() && players.stream().noneMatch(player -> round.isSphinx(player.getId()));
    }

    /**
     * The extra time starts when the regular time is up or, if the sphinx is absent, already when
     * nobody else has anything left to do: the others should not sit out the time of somebody who
     * may be gone.
     */
    private boolean isExtraTimeDue(final Round round) {
        if (round.hasSphinxAnswered() || round.isExtraTimeStarted()) {
            return false;
        }
        return round.isInExtraTime()
                || !getPresentActivePlayers().isEmpty() && getPresentPlayersWithoutProposition(round).isEmpty();
    }

    /**
     * Closes the round's running phase if nobody present still owes their part. Until that is
     * done, the deadlines stay where they were, and the phase would reopen as soon as the player
     * who dropped out returns. If it is the sphinx who has not answered, the phase does not close:
     * their extra time starts, or the round ends if they have left. See
     * {@link #hasCompletedOpenPhase(Round)}.
     *
     * @param round round to change
     * @return true if that changed the round
     */
    public boolean closeCompletedPhase(final Round round) {
        if (!hasCompletedOpenPhase(round)) {
            return false;
        }
        if (!round.acceptsPropositions()) {
            round.closeSelectionPhase();
        } else if (hasAllPropositions(round)) {
            round.closePropositionPhase();
        } else if (hasSphinxLeftWithoutAnswer(round)) {
            round.cancelWithoutSphinxAnswer();
        } else {
            round.startExtraTime();
        }
        return true;
    }

    /**
     * Number of propositions the round needs before the selection starts: those already there
     * plus the outstanding ones of the present players, but never fewer than a round takes.
     *
     * @param round round to check
     * @return the number of propositions expected in total
     */
    public int getExpectedPropositionCount(final Round round) {
        return max(round.getNumberOfPropositionsSubmitted() + getPlayersMissingProposition(round).size(),
                MIN_PROPOSITIONS_TO_CLOSE);
    }

    /**
     * Number of selections the round needs before it is finished; see
     * {@link #getExpectedPropositionCount(Round)}. The sphinx does not select.
     *
     * @param round round to check
     * @return the number of selections expected in total
     */
    public int getExpectedSelectionCount(final Round round) {
        return max(round.getNumberOfSelectionsSubmitted() + getPlayersMissingSelection(round).size(),
                MIN_SELECTIONS_TO_CLOSE);
    }

    /**
     * Number of active players still counted as present: connected players plus those whose
     * disconnect is still within the {@link #DISCONNECT_GRACE} window. A player gone for longer
     * than the grace period is ignored, so a dead connection no longer blocks the round.
     *
     * @return the number of present active players
     */
    private long getPresentActivePlayersCount() {
        return getPresentActivePlayers().size();
    }

    /**
     * Active players of the current round that are still counted as present.
     *
     * @return the present active players
     */
    public List<Player> getPresentActivePlayers() {
        Instant now = InstantWrapper.getNow();
        return activePlayers.values().stream()
                .filter(player -> player.isPresent(now, DISCONNECT_GRACE))
                .toList();
    }

    /**
     * Players of the current round that still owe a proposition: the present ones or, in the extra
     * time, the sphinx alone, who is waited for even if absent.
     *
     * @param round round to check
     * @return the players the round is waiting for
     */
    public List<Player> getPlayersMissingProposition(final Round round) {
        return round.isInExtraTime() ? List.of(round.getSphinx()) : getPresentPlayersWithoutProposition(round);
    }

    private List<Player> getPresentPlayersWithoutProposition(final Round round) {
        return getPresentActivePlayers().stream()
                .filter(player -> round.getPropositions().stream()
                        .noneMatch(proposition -> proposition.hasSubmitter(player.getId())))
                .toList();
    }

    /**
     * Present players of the current round that still owe a selection. The sphinx does not
     * select and is therefore never included.
     *
     * @param round round to check
     * @return the players the round is waiting for
     */
    public List<Player> getPlayersMissingSelection(final Round round) {
        return getPresentActivePlayers().stream()
                .filter(player -> !round.isSphinx(player.getId()))
                .filter(player -> !round.getSelections().containsKey(player.getId()))
                .toList();
    }

    /**
     * Present players that have not yet continued into the current round.
     *
     * @return the players the round is waiting for before it starts
     */
    public List<Player> getPlayersNotEnteredRound() {
        return getPresentPlayers().stream()
                .filter(player -> !activePlayers.containsKey(player.getId()))
                .toList();
    }

    /**
     * Has enough players to start the current round.
     * Once a round has reached the minimum number of players, it can start as long as
     * at least MIN_PLAYERS_TO_CONTINUE (3) present active players remain. A round that is already
     * running does not depend on this.
     *
     * @return true if there are enough players to start
     */
    public boolean hasEnoughPlayers() {
        if (roundReachedMinimumPlayers) {
            return getPresentActivePlayersCount() >= MIN_PLAYERS_TO_CONTINUE;
        }
        return activePlayers.size() >= minimumAmountOfPlayers;
    }

    /**
     * Marks the game as started by the host. After this the first round may be created.
     */
    public void markStarted() {
        this.started = true;
    }

    /**
     * Ends the game for everybody. No further round can be entered; the final ranking stays
     * available. A round that is still running does not count: some players have voted in it and
     * others have not, and nobody has seen its results.
     */
    public void markEnded() {
        if (ended) {
            return;
        }
        getSettledPoints().forEach(points::put);
        namesInFinalRanking = namesOfPlayers();
        finalStandings = players.stream()
                .map(player -> new Standing(player.getName(), points.getOrDefault(player.getId(), 0)))
                .toList();
        this.ended = true;
        this.endedAt = InstantWrapper.getNow();
    }

    /**
     * The ranking as it was when the game ended, including players who have left since.
     *
     * @return the final points per player, empty as long as the game has not ended
     */
    public List<Standing> getFinalStandings() {
        return finalStandings;
    }

    /**
     * Who can win an award: the players of the game or, once it has ended, those who were in it at
     * that moment, so that nobody leaving the final screen passes their award on to somebody else.
     *
     * @return names by player id
     */
    public Map<String, String> getNamesOfAwardCandidates() {
        return ended ? namesInFinalRanking : namesOfPlayers();
    }

    private Map<String, String> namesOfPlayers() {
        return players.stream().collect(Collectors.toMap(Player::getId, Player::getName, (first, second) -> first));
    }

    /**
     * The points without those of a round that is still being voted in. Votes score at once, so the
     * plain {@link #getPoints()} would tell the remaining voters what the others picked.
     *
     * @return points per player id
     */
    public Map<String, Integer> getSettledPoints() {
        Map<String, Integer> settled = new HashMap<>(points);
        if (!ended) {
            getCurrentRoundOptional()
                    .filter(round -> !isRoundFinished(round))
                    .ifPresent(round -> round.getPointsAwarded().forEach((playerId, value) ->
                            settled.computeIfPresent(playerId, (id, total) -> total - value)));
        }
        return settled;
    }

    /**
     * Limits the game to a number of rounds.
     *
     * @param rounds        rounds after which the game ends, unless the host adds more
     * @param extensionWait how long the host may still add a round once the last one is over
     */
    public void limitRounds(int rounds, Duration extensionWait) {
        this.chosenNumberOfRounds = rounds;
        this.numberOfRounds = rounds;
        this.extensionWait = extensionWait;
    }

    /**
     * @return number of the current round, counted from 1; 0 before the first one
     */
    public int getRoundNumber() {
        return rounds.size();
    }

    /**
     * @return true from the moment the last round is created, also once it is over
     */
    public boolean isInLastRound() {
        return rounds.size() >= numberOfRounds;
    }

    /**
     * Adds one round to the length of the game. It becomes the last one, so the host can extend
     * the game again once it has begun.
     */
    public void extendByOneRound() {
        numberOfRounds++;
    }

    /**
     * Whether the last round is over but the game is not: the host may still add a round.
     *
     * @return true while the host's decision is pending
     */
    public boolean isAwaitingExtension() {
        return started && !ended && isInLastRound()
                && getCurrentRoundOptional().map(this::isRoundFinished).orElse(false);
    }

    /**
     * Time left for the host to add a round before the game ends by itself.
     *
     * @return the time left, never negative, or empty if no decision is pending
     */
    public Optional<Duration> getExtensionTimeLeft() {
        if (!isAwaitingExtension()) {
            return Optional.empty();
        }
        Instant now = InstantWrapper.getNow();
        // A round completed by somebody dropping out may still have its deadline ahead of it.
        Instant roundEnd = getCurrentRoundOptional()
                .map(Round::getSelectionSubmissionEnd)
                .filter(end -> end.isBefore(now))
                .orElse(now);
        Duration left = Duration.between(now, roundEnd.plus(extensionWait));
        return Optional.of(left.isNegative() ? Duration.ZERO : left);
    }

    /**
     * Puts the game back into the lobby for another match with the same players: scores are
     * reset and the sphinx rotation starts over. The rounds of the old match are dropped, so that
     * one that was still running is neither continued nor scored in the next match. The prompt
     * deck continues where it left off instead of repeating the same prompts, and the players' own
     * prompts that have not been played yet stay in the game. The game is as long as its creator
     * chose again, without the rounds added later.
     */
    public void restart() {
        rounds.clear();
        namesOfFormerPlayers.clear();
        points.replaceAll((playerId, value) -> 0);
        activePlayers.clear();
        sphinxCandidates.clear();
        expectedToContinue = Set.of();
        barredFromCurrentRound.clear();
        roundReachedMinimumPlayers = false;
        started = false;
        ended = false;
        finalStandings = List.of();
        namesInFinalRanking = Map.of();
        numberOfRounds = chosenNumberOfRounds;
    }

    /**
     * Checks whether the given player is the host of this game.
     *
     * @param playerId player identifier
     * @return true if the player is the current host
     */
    public boolean isHost(@NotNull String playerId) {
        return playerId.equals(hostId);
    }

    /**
     * @return the host player if one is set and still in the game, otherwise empty
     */
    public Optional<Player> getHost() {
        if (hostId == null) {
            return Optional.empty();
        }
        return players.stream().filter(player -> player.getId().equals(hostId)).findFirst();
    }

    /**
     * @return true if the host is still present (in the game and connected, or within the disconnect grace)
     */
    public boolean isHostPresent() {
        Instant now = InstantWrapper.getNow();
        return getHost().map(host -> host.isPresent(now, DISCONNECT_GRACE)).orElse(false);
    }

    /**
     * Players who are still present in the game (connected or within the disconnect grace). Used
     * for the lobby and its start check.
     *
     * @return the present players
     */
    public List<Player> getPresentPlayers() {
        Instant now = InstantWrapper.getNow();
        return players.stream()
                .filter(player -> player.isPresent(now, DISCONNECT_GRACE))
                .toList();
    }

    /**
     * Who can take over from a host who has gone: the present players of the current round, so that
     * somebody who is still waiting for their first round does not get to end the game for the
     * others. Until that round starts, its players are those it waits for, since a newcomer may
     * enter it while they are still looking at the last results. If there are none, e.g. in the
     * lobby, it can be everybody present.
     *
     * @return the candidates, empty only if nobody is present
     */
    public List<Player> getHostCandidates() {
        List<Player> present = getPresentPlayers();
        boolean waitingToStart = getCurrentRoundOptional().map(round -> round.getSphinx() == null).orElse(false);
        Set<String> playing = waitingToStart ? expectedToContinue : activePlayers.keySet();
        List<Player> candidates = present.stream().filter(player -> playing.contains(player.getId())).toList();
        return candidates.isEmpty() ? present : candidates;
    }

    /**
     * @return true if enough players are present in the lobby for the host to start the game
     */
    public boolean hasEnoughPlayersToStart() {
        return getPresentPlayers().size() >= minimumAmountOfPlayers;
    }

    /**
     * How many more present players the next round needs. Until they are there, nobody can
     * continue, however long they wait.
     *
     * @return the number of players missing, 0 if there are enough
     */
    public int getMissingPlayersCount() {
        return max(0, minimumAmountOfPlayers - getPresentPlayers().size());
    }
    
    /**
     * Returns the prompt for the next round to be added. The players' own prompts, each played
     * once, take turns with those of the deck: an own one opens the match, the next comes from the
     * deck, and so on until the own ones are used up. The deck moves on by one with every prompt
     * taken from it, also across restarts; after its last prompt it starts over.
     *
     * @return the next prompt
     */
    public Prompt consumePrompt() {
        boolean ownPromptsTurn = rounds.size() % 2 == 0;
        if (ownPromptsTurn && !customPrompts.isEmpty()) {
            return customPrompts.getFirst().prompt();
        }
        return prompts.get(deckPromptsUsed % prompts.size());
    }

    /**
     * Adds a prompt written by a player. Callers check the limits first.
     *
     * @param customPrompt the prompt to add
     */
    public void addCustomPrompt(CustomPrompt customPrompt) {
        customPrompts.add(customPrompt);
    }

    /**
     * Takes a prompt out again that has not been played yet.
     *
     * @param promptId identifies the prompt
     * @param authorId the player asking for it; nobody can remove the prompts of others
     * @return false if this player has no such prompt waiting to be played
     */
    public boolean removeCustomPrompt(@NotNull String promptId, @NotNull String authorId) {
        return customPrompts.removeIf(prompt -> prompt.id().equals(promptId) && prompt.authorId().equals(authorId));
    }

    /**
     * The players' own prompts that are still to be played.
     *
     * @return the prompts of all authors, the next one first
     */
    public List<CustomPrompt> getCustomPrompts() {
        return List.copyOf(customPrompts);
    }

    /**
     * Puts the players' own prompts into the order they are played in: everybody's first one, then
     * everybody's second one and so on, so that a short match does not only play those of the
     * keenest author. Within such a turn the order is random.
     *
     * @param randomIndex returns a random index below the given bound
     */
    public void shuffleCustomPrompts(IntUnaryOperator randomIndex) {
        Map<String, List<CustomPrompt>> byAuthor = new LinkedHashMap<>();
        customPrompts.forEach(prompt ->
                byAuthor.computeIfAbsent(prompt.authorId(), author -> new ArrayList<>()).add(prompt));
        List<CustomPrompt> order = new ArrayList<>();
        while (!byAuthor.isEmpty()) {
            List<String> authors = new ArrayList<>(byAuthor.keySet());
            while (!authors.isEmpty()) {
                String author = authors.remove(randomIndex.applyAsInt(authors.size()));
                List<CustomPrompt> remaining = byAuthor.get(author);
                order.add(remaining.remove(randomIndex.applyAsInt(remaining.size())));
                if (remaining.isEmpty()) {
                    byAuthor.remove(author);
                }
            }
        }
        customPrompts.clear();
        customPrompts.addAll(order);
    }
    
    /**
     * The sphinx of the round before the current one, who should not be picked twice in a row.
     *
     * @return the player, or empty if the current round is the first one
     */
    public Optional<Player> getPreviousSphinx() {
        List<Round> history = List.copyOf(rounds);
        return history.size() < 2 ? Optional.empty() : Optional.ofNullable(history.get(history.size() - 2).getSphinx());
    }

    /**
     * Adds a new round to the game and uses up its prompt, see {@link #consumePrompt()}.
     *
     * @param round the round to add
     */
    public void addRound(Round round) {
        // Remember who was in the round we are leaving, so the new round can wait for all of them
        // to re-enter before it starts. Not only how many: a latecomer must not take the place of
        // somebody still looking at the results. The first round waits for everybody from the lobby,
        // or else only the quickest devices could provide its sphinx.
        this.expectedToContinue = (rounds.isEmpty() ? getPresentPlayers() : getPresentActivePlayers()).stream()
                .map(Player::getId).collect(Collectors.toUnmodifiableSet());
        activePlayers.clear();
        barredFromCurrentRound.clear();
        roundReachedMinimumPlayers = false;
        round.setNumber(rounds.size() + 1);
        rounds.add(round);
        if (!customPrompts.isEmpty() && customPrompts.getFirst().prompt() == round.getPrompt()) {
            customPrompts.removeFirst();
        } else {
            deckPromptsUsed++;
        }
    }

    /**
     * Whether everyone who is expected to play the current round has entered it: for the first
     * round the players from the lobby, for later ones those of the previous round. Only the ones
     * still present count, so a player who left cannot block the start.
     *
     * @return true if all expected players have entered the current round
     */
    public boolean allExpectedPlayersEntered() {
        // Once the round is full, nobody else can get in, so there is nobody to wait for either.
        if (!hasCapacityForNewActivePlayer()
                || getPlayersNotEnteredRound().stream().noneMatch(player -> expectedToContinue.contains(player.getId()))) {
            return true;
        }
        // Backstop: a player who leaves the results screen open would otherwise block the next
        // round forever, because they stay present as long as their connection is alive.
        return getCurrentRoundOptional()
                .map(Round::hasWaitedForRemainingPlayers)
                .orElse(false);
    }

    /**
     * Whether the given player may open the round after the current one, once that is finished.
     * Somebody who was not part of it has no results to look at and asks for the next round all the
     * time. They leave opening it to those who were, whose time to continue starts with it. Only when
     * none of those is present, or none has continued for a while, do they not have to wait any longer.
     *
     * @param playerId player identifier
     * @return true if the player's request may create the next round
     */
    public boolean mayOpenNextRound(@NotNull String playerId) {
        return hasActivePlayer(playerId)
                || getPresentActivePlayers().isEmpty()
                || getCurrentRoundOptional().map(Round::hasLeftTimeForResults).orElse(true);
    }
    
    /**
     * Returns a stream of all players in the game, including those in the waiting room and those who are active.
     *
     * @return a stream of all players in the game
     */
    public Stream<Player> getAllPlayers() {
        return players.stream();
    }

    /**
     * Finds the player the given secret token belongs to.
     *
     * @param token token presented by a client, may be null
     * @return the player owning the token, or empty if no player of this game does
     */
    public Optional<Player> findPlayerByToken(@Nullable String token) {
        return getAllPlayers().filter(player -> player.hasToken(token)).findFirst();
    }
    
    /**
     * Fetches the name of a player, also of one who left after taking part in a round of this match
     *
     * @param id player id
     * @return name for given player id or null if not found
     */
    @Nullable
    public String getPlayerNameFromId(String id) {
        return getAllPlayers()
                .filter(player -> player.getId().equals(id))
                .map(Player::getName)
                .findFirst().orElseGet(() -> namesOfFormerPlayers.get(id));
    }
    
    /**
     * Moves players in the waiting room into the active list, if there is space in current round
     *
     * @param player player that will be marked as active
     */
    public void moveToActivePlayers(Player player) {
        activePlayers.put(player.getId(), player);
        if (activePlayers.size() >= minimumAmountOfPlayers) {
            roundReachedMinimumPlayers = true;
        }
    }
    
    /**
     * Checks if player ID is currently an active player
     *
     * @param playerId player identifier
     * @return is an active player or false if in waiting room or not existing
     */
    public boolean hasActivePlayer(@NotNull String playerId) {
        return activePlayers.containsKey(playerId);
    }
    
    /**
     * Removes player from waiting room or active players. Their own prompts that have not been
     * played yet go with them: nobody else could remove those, and leaving and joining again would
     * be a way around the limit per player.
     *
     * @param playerId player identifier
     */
    public void removePlayer(@NotNull String playerId) {
        // Only for players some round knows, so that joining and leaving over and over stores nothing.
        if (rounds.stream().anyMatch(round -> round.hasParticipant(playerId))) {
            Optional.ofNullable(getPlayerNameFromId(playerId))
                    .ifPresent(name -> namesOfFormerPlayers.put(playerId, name));
        }
        customPrompts.removeIf(prompt -> prompt.authorId().equals(playerId));
        players.removeIf(player -> player.getId().equals(playerId));
        activePlayers.remove(playerId);
        points.remove(playerId);
        sphinxCandidates.keySet().stream()
                .filter(integer -> integer.getId().equals(playerId))
                .findFirst().ifPresent(sphinxCandidates::remove);
    }
    
    /**
     * There is room for more active player in this or next round
     *
     * @return true if there is space otherwise false
     */
    public boolean hasCapacityForNewActivePlayer() {
        return activePlayers.size() < maximumAmountOfPlayers;
    }

    /**
     * Whether a new player can still join the game. Every registered player counts, also those who
     * are absent: they keep their seat and their points, so handing the seat to somebody else would
     * leave the game over its maximum as soon as they rejoin.
     *
     * @return true if fewer players than the maximum are registered
     */
    public boolean hasFreeSeat() {
        return players.size() < maximumAmountOfPlayers;
    }
    
    /**
     * Fetches sphinx candidates. If there are no candidates, then it returns a set of entries.
     *
     * @return map of players and rounds per player
     */
    public Map<Player, Integer> getSphinxCandidates() {
        if (sphinxCandidates.isEmpty()) {
            sphinxCandidates = players.stream()
                    .map(player -> Map.entry(player, numberOfRoundsInTurn))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        }
        return new HashMap<>(sphinxCandidates);
    }
    
    /**
     * Adds and stores the points of the players in the game.
     *
     * @param evaluation a map containing the playerId as key and points as value
     */
    public void addPoints(Map<String, Integer> evaluation) {
        evaluation.forEach((k, v) -> points.merge(k, v, Integer::sum));
    }
    
    /**
     * Marks a player as disconnected without removing them from the game
     *
     * @param playerId player identifier
     */
    public void markPlayerDisconnected(@NotNull String playerId) {
        Instant now = InstantWrapper.getNow();
        players.stream().filter(p -> p.getId().equals(playerId)).findFirst()
                .ifPresent(p -> p.markDisconnected(now));
        Player activePlayer = activePlayers.get(playerId);
        if (activePlayer != null) {
            activePlayer.markDisconnected(now);
        }
    }

    /**
     * Marks a player as connected again (rejoining)
     *
     * @param playerId player identifier
     */
    public void markPlayerConnected(@NotNull String playerId) {
        players.stream().filter(p -> p.getId().equals(playerId)).findFirst()
                .ifPresent(Player::markConnected);
        Player activePlayer = activePlayers.get(playerId);
        if (activePlayer != null) {
            activePlayer.markConnected();
        }
    }

    /**
     * Checks if a player is registered and currently connected
     *
     * @param playerId player identifier
     * @return true if the player is registered and connected
     */
    public boolean isPlayerConnected(@NotNull String playerId) {
        return players.stream()
                .anyMatch(p -> p.getId().equals(playerId) && p.isConnected());
    }

    /**
     * Adds player to game and as a sphinx candidate. If the current round holds an answer of somebody
     * who has left, the new player has to wait for the next one: nobody can tell whether they are the
     * same person, who would get a second answer or, as the former sphinx, vote knowing the solution.
     *
     * @param player new player entering
     */
    public void registerPlayer(Player player) {
        if (getCurrentRoundOptional().map(this::hasAnswerOfFormerPlayer).orElse(false)) {
            barredFromCurrentRound.add(player.getId());
        }
        points.put(player.getId(), 0);
        players.add(player);
        sphinxCandidates.put(player, numberOfRoundsInTurn);
    }

    private boolean hasAnswerOfFormerPlayer(Round round) {
        return round.getPropositions().stream()
                .flatMap(proposition -> proposition.getPlayerIds().stream())
                .anyMatch(authorId -> players.stream().noneMatch(player -> player.getId().equals(authorId)));
    }
}