package ch.worldwidewalter.websocket;

import ch.worldwidewalter.dto.LaughsDto;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import static ch.worldwidewalter.TestHelper.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class GameNotifierImplTest {

    @Test
    void laughsAreBroadcastAsCountsOnTheirOwnTopic() {
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
        Game game = createGame("ABCD");
        Player author = registerPlayer(game);
        Player laughing = registerPlayer(game);
        Round round = createRound();
        Proposition proposition = createProposition(author.getId(), "a");
        round.addProposition(proposition);
        round.setLaugh(laughing.getId(), proposition, true);

        new GameNotifierImpl(template).notifyLaughsChanged(game, round);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(template).convertAndSend(eq("/topic/games/ABCD/laughs"), payload.capture());
        LaughsDto laughs = (LaughsDto) payload.getValue();
        assertEquals(round.getId(), laughs.getRoundId());
        assertEquals(1, laughs.getCounts().getFirst().getCount());
        assertFalse(laughs.toString().contains(laughing.getId()), "who laughed is not told");
    }
}
