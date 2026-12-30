package ch.worldwidewalter.websocket;

import ch.worldwidewalter.mapper.LaughsMapper;
import ch.worldwidewalter.mapper.LobbyMapper;
import ch.worldwidewalter.mapper.RoundStatusMapper;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.service.GameNotifier;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Broadcasts game state changes over STOMP to {@code /topic/games/{gameId}/lobby},
 * {@code /topic/games/{gameId}/round} and {@code /topic/games/{gameId}/laughs}.
 *
 * <p>The state is read and sent under a lock per game. The callers have released theirs by then, so
 * of two changes at the same moment the one read first could otherwise be sent last, and everybody
 * would be left with the older state.
 */
@Component
public class GameNotifierImpl implements GameNotifier {

    private static final String LOBBY_TOPIC_TEMPLATE = "/topic/games/%s/lobby";
    private static final String ROUND_TOPIC_TEMPLATE = "/topic/games/%s/round";
    private static final String LAUGHS_TOPIC_TEMPLATE = "/topic/games/%s/laughs";

    private final SimpMessagingTemplate messagingTemplate;

    GameNotifierImpl(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public void notifyLobbyChanged(Game game) {
        synchronized (game) {
            messagingTemplate.convertAndSend(
                    String.format(LOBBY_TOPIC_TEMPLATE, game.getId()),
                    LobbyMapper.toDto(game));
        }
    }

    @Override
    public void notifyRoundChanged(Game game) {
        synchronized (game) {
            messagingTemplate.convertAndSend(
                    String.format(ROUND_TOPIC_TEMPLATE, game.getId()),
                    RoundStatusMapper.toDto(game));
        }
    }

    @Override
    public void notifyLaughsChanged(Game game, Round round) {
        synchronized (game) {
            messagingTemplate.convertAndSend(
                    String.format(LAUGHS_TOPIC_TEMPLATE, game.getId()),
                    LaughsMapper.toDto(round));
        }
    }
}
