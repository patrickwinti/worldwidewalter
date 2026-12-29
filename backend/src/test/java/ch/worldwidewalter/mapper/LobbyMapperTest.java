package ch.worldwidewalter.mapper;

import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static ch.worldwidewalter.TestHelper.createPlayer;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LobbyMapperTest {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void toDto_tellsWhetherTheDirtyDeckIsPlayed(boolean dirtyDeck) {
        var game = new Game("WXYZ", 3, 12, 1, Language.EN, dirtyDeck, List.of());
        var host = createPlayer("Host");
        game.registerPlayer(host);
        game.setHostId(host.getId());

        assertEquals(dirtyDeck, LobbyMapper.toDto(game).getDirtyDeck());
    }
}
