package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.AwardDto;
import ch.worldwidewalter.model.Award;
import ch.worldwidewalter.model.Award.Winner;
import ch.worldwidewalter.model.AwardType;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static ch.worldwidewalter.TestHelper.createGame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The round results are covered by RoundFunTest. */
class ResultMapperTest {

    @Test
    void awardsOfPlayersAndAnswersAreMapped() {
        var awards = ResultMapper.toGameResults(createGame(), List.of(
                new Award(AwardType.BEST_BLUFFER, 4, List.of(Winner.player("Anna"))),
                new Award(AwardType.FUNNIEST_ANSWER, 3,
                        List.of(new Winner(List.of("Ben", "Cleo"), "I am <<walter>>", List.of("late")))))).getAwards();

        assertEquals(AwardDto.TypeEnum.BEST_BLUFFER, awards.getFirst().getType());
        assertEquals(4, awards.getFirst().getValue());
        assertEquals(List.of("Anna"), awards.getFirst().getWinners().getFirst().getPlayerNames());
        assertNull(awards.getFirst().getWinners().getFirst().getPrompt());
        var answer = awards.getLast().getWinners().getFirst();
        assertEquals(List.of("Ben", "Cleo"), answer.getPlayerNames());
        assertEquals("I am <<walter>>", answer.getPrompt());
        assertEquals(List.of("late"), answer.getGaps());
    }

    @Test
    void everyAwardExistsInTheContract() {
        assertEquals(Arrays.stream(AwardType.values()).map(Enum::name).toList(),
                Arrays.stream(AwardDto.TypeEnum.values()).map(Enum::name).toList());
    }
}
