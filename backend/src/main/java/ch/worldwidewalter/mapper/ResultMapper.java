package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.RankingDto;
import ch.worldwidewalter.dto.ResultDto;
import ch.worldwidewalter.dto.SelectionDto;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Round;

import java.util.List;

/**
 * Maps points and propositions onto the result payload of the API contract.
 */
public final class ResultMapper {

    private ResultMapper() {
    }

    /**
     * The standing across the whole game. Carries no per-proposition breakdown, because no
     * single round is being looked at. Once the game has ended this is the final ranking, which no
     * longer changes when players leave or join for another match.
     *
     * @param game the game to score
     * @return the game result
     */
    public static ResultDto toGameResults(Game game) {
        List<RankingDto> ranking = game.isEnded()
                ? game.getFinalStandings().stream()
                        .map(standing -> new RankingDto(standing.playerName(), standing.points()).roundPoints(0))
                        .toList()
                : ranking(game, null);
        return new ResultDto(ranking, List.of());
    }

    /**
     * The standing after a round, with what each proposition scored and who picked it.
     *
     * @param game  the game the round belongs to
     * @param round the round just played
     * @return the round result
     */
    public static ResultDto toRoundResults(Game game, Round round) {
        return new ResultDto(ranking(game, round), selections(game, round));
    }

    private static List<RankingDto> ranking(Game game, Round round) {
        return game.getPoints()
                .entrySet()
                .stream()
                .map(entry -> new RankingDto(game.getPlayerNameFromId(entry.getKey()), entry.getValue())
                        .roundPoints(round == null ? 0 : round.getPointsAwarded().getOrDefault(entry.getKey(), 0)))
                .toList();
    }

    private static List<SelectionDto> selections(Game game, Round round) {
        return round.getPropositions().stream()
                .map(proposition -> new SelectionDto(
                        proposition.getPlayerIds().stream().map(game::getPlayerNameFromId).toList(),
                        proposition.getGaps(),
                        round.getSelections().entrySet().stream()
                                .filter(entry -> entry.getValue().equals(proposition.getId()))
                                .map(entry -> game.getPlayerNameFromId(entry.getKey()))
                                .toList(),
                        proposition.getPlayerIds().stream().anyMatch(round::isSphinx)))
                .toList();
    }
}
