package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.RoundStatusDto;
import ch.worldwidewalter.dto.RoundStatusDto.PhaseEnum;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.utils.InstantWrapper;

import java.time.Duration;
import java.util.List;

/**
 * Works out what the current round is waiting for. Lets clients tell players how far the round
 * has got and who is still missing, instead of showing an unexplained spinner.
 */
public final class RoundStatusMapper {

    private RoundStatusMapper() {
    }

    /**
     * Builds the status of the game's current round.
     *
     * @param game the game to describe
     * @return the current round status
     */
    public static RoundStatusDto toDto(Game game) {
        Round round = game.getCurrentRound();
        if (round == null || round.getSphinx() == null) {
            List<String> waitingFor = names(game.getPlayersNotEnteredRound());
            int entered = game.getPresentActivePlayers().size();
            return status(PhaseEnum.WAITING_FOR_PLAYERS,
                    entered + waitingFor.size(),
                    entered,
                    waitingFor,
                    game);
        }
        // A closed phase waits for nobody, although a player who missed it may be present again.
        if (round.acceptsPropositions() && !game.hasAllPropositions(round)) {
            List<String> waitingFor = names(game.getPlayersMissingProposition(round));
            int expected = game.getExpectedPropositionCount(round);
            return status(PhaseEnum.PROPOSITIONS,
                    expected,
                    round.getNumberOfPropositionsSubmitted(),
                    waitingFor,
                    game);
        }
        if (!round.isFinished() && !game.hasAllSelections(round)) {
            List<String> waitingFor = names(game.getPlayersMissingSelection(round));
            return status(PhaseEnum.SELECTIONS,
                    game.getExpectedSelectionCount(round),
                    round.getNumberOfSelectionsSubmitted(),
                    waitingFor,
                    game);
        }
        int submitted = round.getNumberOfSelectionsSubmitted();
        return status(PhaseEnum.FINISHED, submitted, submitted, List.of(), game);
    }

    private static RoundStatusDto status(PhaseEnum phase, int expected, int completed,
                                         List<String> waitingFor, Game game) {
        return new RoundStatusDto()
                .phase(phase)
                .expected(expected)
                .completed(completed)
                .waitingFor(waitingFor)
                .gameEnded(game.isEnded())
                .gameStarted(game.isStarted())
                .hostId(game.getHostId())
                .roundNumber(game.getRoundNumber())
                .numberOfRounds(game.getNumberOfRounds())
                .extensionRemainingMs(game.getExtensionTimeLeft().map(Duration::toMillis).orElse(null))
                .extraTimeRemainingMs(extraTimeRemainingMs(game))
                .joinable(game.canRoundBeEntered())
                .missingPlayers(game.getMissingPlayersCount());
    }

    private static Long extraTimeRemainingMs(Game game) {
        return game.getCurrentRoundOptional()
                .filter(Round::isInExtraTime)
                .map(round -> Math.max(0, Duration.between(InstantWrapper.getNow(), round.getPropositionSubmissionEnd()).toMillis()))
                .orElse(null);
    }

    private static List<String> names(List<Player> players) {
        return players.stream().map(Player::getName).toList();
    }
}
