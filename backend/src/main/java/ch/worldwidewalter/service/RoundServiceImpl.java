package ch.worldwidewalter.service;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Prompt;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.model.VisibleText;
import ch.worldwidewalter.utils.RandomProvider;
import jakarta.validation.constraints.NotNull;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
class RoundServiceImpl implements RoundService {
    private static final int ONE_ROUND_LEFT = 1;
    
    private final GameProperties gameProperties;
    private final EntityService entityService;
    private final EvaluationService evaluationService;
    private final GameNotifier gameNotifier;
    private final RandomProvider randomProvider;
    
    /**
     * Constructs a RoundServiceImpl object with the specified GameProperties and EntityService instances.
     *
     * @param gameProperties the GameProperties instance to use
     * @param entityService  the EntityService instance to use
     */
    RoundServiceImpl(GameProperties gameProperties,
                     EntityService entityService,
                     EvaluationService evaluationService,
                     GameNotifier gameNotifier,
                     RandomProvider randomProvider) {
        this.gameProperties = gameProperties;
        this.entityService = entityService;
        this.evaluationService = evaluationService;
        this.gameNotifier = gameNotifier;
        this.randomProvider = randomProvider;
    }
    
    @Override
    public void selectSphinx(Game game) {
        if (!game.hasEnoughPlayers()) return;
        // Do not start the round until everyone who played the previous round has re-entered.
        if (!game.allExpectedPlayersEntered()) return;
        var round = game.getCurrentRoundOptional();
        if (round.isEmpty() || round.get().getSphinx() != null) return;

        // Entering the round is not enough: somebody who has dropped out since would leave it without
        // an answer to find. They keep their turn for a later round.
        var presentPlayerIds = game.getPresentActivePlayers().stream().map(Player::getId).collect(Collectors.toSet());
        var sphinxCandidates = game.getSphinxCandidates();
        if (sphinxCandidates.keySet().stream().noneMatch(player -> presentPlayerIds.contains(player.getId()))) {
            // Everybody still due in this cycle is gone. Waiting for them would block the game
            // for the others until they come back, so a new cycle starts early instead.
            game.setSphinxCandidates(new HashMap<>());
            sphinxCandidates = game.getSphinxCandidates();
        }
        var presentCandidates = new HashMap<>(sphinxCandidates);
        presentCandidates.keySet().removeIf(player -> !presentPlayerIds.contains(player.getId()));
        if (presentCandidates.isEmpty()) return;

        Player sphinx = pickSphinx(presentCandidates, game.getPreviousSphinx().orElse(null));
        int turnsLeft = presentCandidates.get(sphinx);
        if (turnsLeft > ONE_ROUND_LEFT) {
            sphinxCandidates.put(sphinx, turnsLeft - 1);
        } else {
            sphinxCandidates.remove(sphinx);
        }
        game.setSphinxCandidates(sphinxCandidates);
        round.get().setSphinx(sphinx);
    }

    /**
     * Picks at random among the candidates who are due, i.e. have the fewest turns left. A new cycle
     * may begin with the player who was the last of the previous one; they are passed over, unless
     * nobody else is due.
     */
    private Player pickSphinx(Map<Player, Integer> candidates, Player previousSphinx) {
        int fewestTurnsLeft = Collections.min(candidates.values());
        List<Player> due = candidates.keySet().stream()
                .filter(player -> candidates.get(player) == fewestTurnsLeft)
                .toList();
        List<Player> others = due.stream().filter(player -> !player.equals(previousSphinx)).toList();
        List<Player> choice = others.isEmpty() ? due : others;
        return choice.get(randomProvider.getRandomIndex(choice.size()));
    }
    
    @Override
    public Round createNewRound(final Game game) {
        return new Round(UUID.randomUUID().toString(),
                game.consumePrompt(),
                gameProperties.getPropositionSubmissionDuration(),
                gameProperties.getRoundEnterLimitDuration(),
                gameProperties.getSelectionSubmissionDuration(),
                gameProperties.getContinueWaitDuration(),
                gameProperties.getSphinxExtraTime());
    }
    
    @Override
    public void submitProposition(@NotNull String roundId, @NotNull String playerId, @NotNull List<String> gaps) {
        verifyPlayerIsActive(roundId, playerId);
        // The extra time of the sphinx may have begun without anybody having noticed yet.
        closeCompletedPhaseOfRound(roundId);
        entityService.editRound(roundId, (game, round) -> {
            verifyGameNotEnded(game);
            if (round.getSphinx() == null) {
                throw new RoundError.IllegalStateException();
            }
            // Validated first: a malformed body is a 400 whatever the round's state, and the
            // retry check below compares gaps, which must not be null.
            verifyGapsFitPrompt(round.getPrompt(), gaps);
            // Checked before the phase: a retry of the last proposition, which closed the phase,
            // must still succeed.
            var ownProposition = round.findPropositionOf(playerId);
            if (ownProposition.isPresent()) {
                if (ownProposition.get().hasSameGaps(gaps, game.getLanguage())) {
                    return round;
                }
                throw new RoundError.ConflictException("Player has already submitted a different proposition");
            }
            if (!game.canAcceptPropositionsForRound(round)) {
                throw new RoundError.ConflictException("Round no longer accepts propositions");
            }
            round.getPropositions()
                    .stream()
                    .filter(proposition -> proposition.hasSameGaps(gaps, game.getLanguage()))
                    .findFirst()
                    .ifPresentOrElse(proposition -> proposition.submittedBy(playerId, gaps), () -> {
                        Proposition proposition = new Proposition(UUID.randomUUID().toString(), gaps);
                        proposition.submittedBy(playerId);
                        round.addProposition(proposition);
                    });
            // Start the selection phase now instead of leaving its deadline anchored at the
            // round start, which would add the unused proposition time to the selection time.
            game.closeCompletedPhase(round);
            return round;
        });
        notifyRoundChanged(roundId);
    }
    
    /**
     * Keeps the final ranking final, and tells clients that still wait for the round that there is
     * nothing left to wait for.
     */
    private static void verifyGameNotEnded(Game game) {
        if (game.isEnded()) {
            throw new GameError.EndedException();
        }
    }
    
    /**
     * Rejects gaps that cannot be a proposition for this prompt. Each gap is one walter, so a
     * longer list would smuggle extra text into what every player sees; a shorter one would leave
     * walters unfilled. An empty gap is allowed as long as another one is filled, which is what
     * the frontend lets a player send.
     */
    private static void verifyGapsFitPrompt(Prompt prompt, List<String> gaps) {
        int expected = prompt.getWalters().size();
        if (gaps.size() != expected) {
            throw new PropositionError.InvalidException(
                    String.format("expected %d gaps but got %d", expected, gaps.size()));
        }
        if (gaps.stream().anyMatch(Objects::isNull)) {
            throw new PropositionError.InvalidException("a gap is null");
        }
        if (gaps.stream().allMatch(VisibleText::isInvisible)) {
            throw new PropositionError.InvalidException("there is nothing to see in any gap");
        }
    }

    @Override
    public void selectProposition(@NotNull String roundId, @NotNull String playerId, @NotNull String propositionId) {
        verifyPlayerIsActive(roundId, playerId);
        verifyPropositionExists(roundId, propositionId);
        entityService.editRound(roundId, (game, round) -> {
            verifyGameNotEnded(game);
            if (round.isSphinx(playerId) || round.isOwnUniqueProposition(playerId, propositionId)) {
                throw new RoundError.IllegalOperationException();
            }
            // Checked before the phase: a retry of the last selection, which closed the round,
            // must still succeed — and must not score a second time.
            var previousSelection = round.findSelectionOf(playerId);
            if (previousSelection.isPresent()) {
                if (previousSelection.get().equals(propositionId)) {
                    return game;
                }
                throw new RoundError.ConflictException("Player has already selected a different proposition");
            }
            if (!game.canAcceptSelectionForRound(round)) {
                if (game.canAcceptPropositionsForRound(round)) {
                    // Still collecting propositions: the selection phase is yet to come.
                    throw new RoundError.IllegalStateException();
                }
                throw new RoundError.ConflictException("Round no longer accepts selections");
            }
            // The propositions may have been completed by a dropout nobody has noticed yet.
            game.closeCompletedPhase(round);
            round.addSelection(playerId, propositionId);
            var evaluation = evaluationService.evaluateSelection(round, propositionId, playerId);
            evaluation.entrySet().removeIf(entry -> !game.hasActivePlayer(entry.getKey()));
            game.addPoints(evaluation);
            round.addPoints(evaluation);
            if (game.hasAllSelections(round)) {
                round.closeSelectionPhase();
            }
            return game;
        });
        notifyRoundChanged(roundId);
    }
    
    @Override
    public void guessAuthors(@NotNull String roundId, @NotNull String playerId, @NotNull Map<String, String> guesses) {
        verifyPlayerIsActive(roundId, playerId);
        entityService.editRound(roundId, (game, round) -> {
            verifyGameNotEnded(game);
            if (!round.isSphinx(playerId)) {
                throw new RoundError.IllegalOperationException();
            }
            if (!game.canAcceptSelectionForRound(round)) {
                if (game.canAcceptPropositionsForRound(round)) {
                    throw new RoundError.IllegalStateException();
                }
                throw new RoundError.ConflictException("Round no longer accepts guesses");
            }
            // The propositions may have been completed by a dropout nobody has noticed yet.
            game.closeCompletedPhase(round);
            verifyGuessesFitRound(round, guesses);
            round.setAuthorGuesses(guesses);
            return round;
        });
    }

    /**
     * Rejects guesses that could not possibly be right. The reasons only repeat what the sphinx
     * knows anyway: their own answer, and who submitted one.
     */
    private static void verifyGuessesFitRound(Round round, Map<String, String> guesses) {
        for (String propositionId : guesses.keySet()) {
            boolean canBeGuessed = round.findProposition(propositionId)
                    .map(proposition -> !round.isSphinxAnswer(proposition))
                    .orElse(false);
            if (!canBeGuessed) {
                throw new RoundError.InvalidGuessException("not a proposition of another player");
            }
        }
        if (guesses.values().stream().anyMatch(id -> round.isSphinx(id) || round.findPropositionOf(id).isEmpty())) {
            throw new RoundError.InvalidGuessException("not a player who submitted a proposition");
        }
        if (Set.copyOf(guesses.values()).size() != guesses.size()) {
            throw new RoundError.InvalidGuessException("a player is named twice");
        }
    }

    @Override
    public Round setLaugh(@NotNull String roundId, @NotNull String playerId, @NotNull String propositionId, boolean laughing) {
        // Before the end of the round, a laugh or a refused one could give an author away.
        Round closedRound = getRoundClosedForSelections(roundId, playerId);
        Game changedGame = entityService.editRound(roundId, (game, round) -> {
            var proposition = round.findProposition(propositionId)
                    .orElseThrow(() -> new PropositionError.NotFoundException(propositionId));
            if (proposition.hasSubmitter(playerId)) {
                throw new RoundError.IllegalOperationException();
            }
            return round.setLaugh(playerId, proposition, laughing) ? game : null;
        });
        if (changedGame != null) {
            gameNotifier.notifyLaughsChanged(changedGame, closedRound);
        }
        return closedRound;
    }

    @Override
    public Round getRoundReadyForSelections(final @NotNull String roundId, final @NotNull String playerId) throws RoundError.NotFoundException, RoundError.IllegalStateException, PlayerError.NotFoundException {
        verifyPlayerIsActive(roundId, playerId);
        closeCompletedPhaseOfRound(roundId);
        var game = entityService.getGameForRound(roundId);
        var round = entityService.getRound(roundId);
        verifyGameNotEnded(game);
        if (!game.canAcceptSelectionForRound(round)) {
            if (game.isRoundFinished(round)) {
                // Waiting will not help a player who was cut off during the selection phase.
                throw new RoundError.ConflictException("Round is over");
            }
            throw new RoundError.IllegalStateException();
        }
        return round;
    }
    
    @Override
    public Round getRoundClosedForSelections(@NotNull String roundId, @NotNull String playerId) throws GameError.NotFoundException, RoundError.IllegalStateException {
        closeCompletedPhaseOfRound(roundId);
        var game = entityService.getGameForRound(roundId);
        var round = entityService.getRound(roundId);
        verifyPlayerInGameOfRound(roundId, playerId);
        if (!game.isRoundFinished(round)) {
            verifyGameNotEnded(game);
            throw new RoundError.IllegalStateException();
        }
        return round;
    }
    
    @Override
    public Game getGameForRound(String roundId) throws GameError.NotFoundException {
        return entityService.getGameForRound(roundId);
    }
    
    @Override
    public boolean closeCompletedPhase(@NotNull String gameId) throws GameError.NotFoundException {
        // Read first: every edit counts as activity and would defeat the idle cleanup.
        if (!hasCompletedOpenPhase(entityService.getGame(gameId))) {
            return false;
        }
        boolean closed = entityService.editGame(gameId, game ->
                game.getCurrentRoundOptional().map(game::closeCompletedPhase).orElse(false));
        if (closed) {
            gameNotifier.notifyRoundChanged(entityService.getGame(gameId));
        }
        return closed;
    }
    
    private static boolean hasCompletedOpenPhase(Game game) {
        return game.getCurrentRoundOptional().map(game::hasCompletedOpenPhase).orElse(false);
    }
    
    /**
     * Same as {@link #closeCompletedPhase(String)} for the round a request is about, so that the
     * response never carries a deadline that the next periodic check would move.
     *
     * @param roundId the round to check
     */
    private void closeCompletedPhaseOfRound(String roundId) {
        if (!entityService.getGameForRound(roundId).hasCompletedOpenPhase(entityService.getRound(roundId))) {
            return;
        }
        boolean closed = entityService.editRound(roundId, Game::closeCompletedPhase);
        if (closed) {
            notifyRoundChanged(roundId);
        }
    }
    
    /**
     * Pushes the current round status to the game's subscribers so clients can show what the
     * round is waiting for instead of polling blindly.
     *
     * @param roundId the round whose game should be notified
     */
    private void notifyRoundChanged(String roundId) {
        gameNotifier.notifyRoundChanged(entityService.getGameForRound(roundId));
    }
    
    /**
     * Verifies that the player with the specified ID is active in the round with the specified ID.
     *
     * @param roundId  the ID of the round to verify the player for
     * @param playerId the ID of the player to verify
     */
    private void verifyPlayerIsActive(String roundId, String playerId) {
        if (!entityService.isPlayerActiveInRound(roundId, playerId)) {
            throw new PlayerError.NotFoundException(playerId);
        }
    }
    
    /**
     * Verifies that the player with the specified ID is registered in the game with the specified ID.
     *
     * @param roundId  the ID of the round to verify the player for
     * @param playerId the ID of the player to verify
     */
    private void verifyPlayerInGameOfRound(String roundId, String playerId) {
        if (!entityService.isPlayerRegisteredInGameOfRound(roundId, playerId)) {
            throw new PlayerError.NotFoundException(playerId);
        }
    }
    
    private void verifyPropositionExists(String roundId, String propositionId) {
        if (!entityService.getRound(roundId).hasProposition(propositionId)) {
            throw new PropositionError.NotFoundException(propositionId);
        }
    }
    
}
