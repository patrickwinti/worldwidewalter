package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.AwardDto;
import ch.worldwidewalter.dto.AwardWinnerDto;
import ch.worldwidewalter.dto.RankingDto;
import ch.worldwidewalter.dto.ResultDto;
import ch.worldwidewalter.dto.SelectionDto;
import ch.worldwidewalter.dto.SphinxGuessDto;
import ch.worldwidewalter.model.Award;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;

import java.util.List;
import java.util.Objects;

/**
 * Maps points and propositions onto the result payload of the API contract.
 */
public final class ResultMapper {

    private ResultMapper() {
    }

    /**
     * The standing across the whole game, without the votes of a round still running. Carries no
     * per-proposition breakdown, because no single round is being looked at. Once the game has
     * ended this is the final ranking, which no longer changes when players leave or join for another match.
     *
     * @param game   the game to score
     * @param awards the awards of the match so far
     * @return the game result
     */
    public static ResultDto toGameResults(Game game, List<Award> awards) {
        List<RankingDto> ranking = game.isEnded()
                ? game.getFinalStandings().stream()
                        .map(standing -> new RankingDto(standing.playerName(), standing.points()).roundPoints(0))
                        .toList()
                : ranking(game, null);
        return new ResultDto(ranking, List.of())
                .awards(awards.stream().map(ResultMapper::award).toList());
    }

    /**
     * The standing after a round, with what each proposition scored and who picked it. Tells all
     * authors, so it must not be used before the voting is over.
     *
     * @param game     the game the round belongs to
     * @param round    the round just played
     * @param playerId id of the player the payload is for
     * @return the round result
     */
    public static ResultDto toRoundResults(Game game, Round round, String playerId) {
        return new ResultDto(ranking(game, round), selections(game, round, playerId))
                .laughs(LaughsMapper.toDto(round));
    }

    private static List<RankingDto> ranking(Game game, Round round) {
        return game.getSettledPoints()
                .entrySet()
                .stream()
                .map(entry -> new RankingDto(game.getPlayerNameFromId(entry.getKey()), entry.getValue())
                        .roundPoints(round == null ? 0 : round.getPointsAwarded().getOrDefault(entry.getKey(), 0)))
                .toList();
    }

    private static List<SelectionDto> selections(Game game, Round round, String playerId) {
        return round.getPropositions().stream()
                .map(proposition -> new SelectionDto(
                        proposition.getId(),
                        names(game, proposition.getPlayerIds()),
                        proposition.getGaps(),
                        names(game, round.getSelectorsOf(proposition)),
                        round.isSphinxAnswer(proposition),
                        round.getAuthorPoints(proposition),
                        round.getSelectorPoints(proposition),
                        proposition.hasSubmitter(playerId),
                        proposition.getLaughs().contains(playerId))
                        .sphinxGuess(sphinxGuess(game, round, proposition)))
                .toList();
    }

    private static List<String> names(Game game, List<String> playerIds) {
        return playerIds.stream().map(game::getPlayerNameFromId).filter(Objects::nonNull).toList();
    }

    private static SphinxGuessDto sphinxGuess(Game game, Round round, Proposition proposition) {
        String guessedId = round.getAuthorGuesses().get(proposition.getId());
        String name = guessedId == null ? null : game.getPlayerNameFromId(guessedId);
        return name == null ? null : new SphinxGuessDto(name, proposition.hasSubmitter(guessedId));
    }

    private static AwardDto award(Award award) {
        return new AwardDto(AwardDto.TypeEnum.valueOf(award.type().name()), award.value(),
                award.winners().stream()
                        .map(winner -> new AwardWinnerDto(winner.playerNames())
                                .prompt(winner.prompt())
                                .gaps(winner.gaps()))
                        .toList());
    }
}
