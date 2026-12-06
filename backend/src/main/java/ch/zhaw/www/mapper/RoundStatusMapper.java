package ch.zhaw.www.mapper;

import ch.zhaw.www.dto.RoundStatusDto;
import ch.zhaw.www.dto.RoundStatusDto.PhaseEnum;
import ch.zhaw.www.model.Game;
import ch.zhaw.www.model.Player;
import ch.zhaw.www.model.Round;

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
                    game.isEnded());
        }
        int expected = (int) game.getExpectedResponderCount();
        if (!game.hasAllPropositions(round)) {
            List<String> waitingFor = names(game.getPlayersMissingProposition(round));
            return status(PhaseEnum.PROPOSITIONS,
                    expected,
                    expected - waitingFor.size(),
                    waitingFor,
                    game.isEnded());
        }
        if (!game.hasAllSelections(round)) {
            // Everybody but the sphinx selects.
            int expectedSelections = expected - 1;
            List<String> waitingFor = names(game.getPlayersMissingSelection(round));
            return status(PhaseEnum.SELECTIONS,
                    expectedSelections,
                    expectedSelections - waitingFor.size(),
                    waitingFor,
                    game.isEnded());
        }
        return status(PhaseEnum.FINISHED, expected, expected, List.of(), game.isEnded());
    }

    private static RoundStatusDto status(PhaseEnum phase, int expected, int completed,
                                         List<String> waitingFor, boolean gameEnded) {
        return new RoundStatusDto()
                .phase(phase)
                .expected(expected)
                .completed(completed)
                .waitingFor(waitingFor)
                .gameEnded(gameEnded);
    }

    private static List<String> names(List<Player> players) {
        return players.stream().map(Player::getName).toList();
    }
}
