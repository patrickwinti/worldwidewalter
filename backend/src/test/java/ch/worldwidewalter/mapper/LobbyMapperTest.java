package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.LobbyDto;
import ch.worldwidewalter.model.CustomPrompt;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.WalterText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static ch.worldwidewalter.TestHelper.createPlayer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class LobbyMapperTest {

    @SuppressWarnings("deprecation")
    @ParameterizedTest
    @CsvSource({"STANDARD, STANDARD, false", "MIXED, MIXED, true", "DIRTY, DIRTY, true"})
    void toDto_tellsWhichDeckIsPlayedAndWhetherItIsForAdults(Deck deck, LobbyDto.DeckEnum expected, boolean adult) {
        LobbyDto lobby = LobbyMapper.toDto(gameWith(deck));

        assertEquals(expected, lobby.getDeck());
        assertEquals(adult, lobby.getDirtyDeck(), "pages loaded before the deploy only know this flag");
    }

    @Test
    void toDto_countsThePlayersPromptsWithoutGivingThemAway() {
        Game game = gameWith(Deck.STANDARD);
        String sentence = "My neighbour collects WALTER.";
        game.addCustomPrompt(new CustomPrompt("1", "author", sentence, WalterText.toPrompt(sentence)));

        LobbyDto lobby = LobbyMapper.toDto(game);

        assertEquals(1, lobby.getCustomPrompts());
        assertFalse(new JsonMapper().writeValueAsString(lobby).contains("neighbour"));
    }

    private static Game gameWith(Deck deck) {
        var game = new Game("WXYZ", 3, 12, 1, Language.EN, deck, List.of());
        var host = createPlayer("Host");
        game.registerPlayer(host);
        game.setHostId(host.getId());
        return game;
    }
}
