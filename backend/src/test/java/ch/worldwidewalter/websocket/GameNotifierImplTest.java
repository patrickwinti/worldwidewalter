package ch.worldwidewalter.websocket;

import ch.worldwidewalter.dto.LaughsDto;
import ch.worldwidewalter.dto.LobbyDto;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static ch.worldwidewalter.TestHelper.*;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class GameNotifierImplTest {

    @Test
    void theNewestStateIsSentLastWhenTwoPlayersJoinAtOnce() throws InterruptedException {
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
        GameNotifierImpl notifier = new GameNotifierImpl(template);
        Game game = createGame("ABCD");
        registerPlayer(game);
        List<Integer> sentPlayerCounts = new CopyOnWriteArrayList<>();
        Thread secondJoin = new Thread(() -> {
            registerPlayer(game);
            notifier.notifyLobbyChanged(game);
        });
        doAnswer(invocation -> {
            if (secondJoin.getState() == Thread.State.NEW) {
                // The first state has been read but not sent yet: let the second join try to overtake it.
                secondJoin.start();
                await().atMost(Duration.ofSeconds(5)).until(() -> secondJoin.getState() == Thread.State.BLOCKED
                        || secondJoin.getState() == Thread.State.TERMINATED);
            }
            return sentPlayerCounts.add(((LobbyDto) invocation.getArgument(1)).getPlayers().size());
        }).when(template).convertAndSend(anyString(), any(Object.class));

        notifier.notifyLobbyChanged(game);
        secondJoin.join(5000);

        assertEquals(List.of(1, 2), sentPlayerCounts);
    }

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
