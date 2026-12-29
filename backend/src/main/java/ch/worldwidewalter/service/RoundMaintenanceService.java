package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.repository.GameRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Does what time alone brings about in a game that has started, the counterpart of
 * {@link LobbyMaintenanceService}. A player counts as absent once
 * their disconnect grace period elapses, and no request or WebSocket event happens at that moment:
 * <ul>
 *     <li>closes the phase of the round if only that player still owed their part,</li>
 *     <li>broadcasts the round status again when the set of present players changed, so nobody is
 *     shown as being waited for who no longer is,</li>
 *     <li>hands on the host role if it was the host, also after the game has ended,</li>
 *     <li>ends the game once the host has let the time to extend it pass.</li>
 * </ul>
 */
@Service
public class RoundMaintenanceService {
    private final Logger logger = Logger.getLogger(RoundMaintenanceService.class.getSimpleName());

    private final GameRepository repository;
    private final GameService gameService;
    private final RoundService roundService;
    private final GameNotifier gameNotifier;
    /** Present players per running game as last seen, used to detect changes. */
    private final Map<String, Set<String>> lastKnownPresence = new ConcurrentHashMap<>();

    public RoundMaintenanceService(GameRepository repository, GameService gameService, RoundService roundService,
                                   GameNotifier gameNotifier) {
        this.repository = repository;
        this.gameService = gameService;
        this.roundService = roundService;
        this.gameNotifier = gameNotifier;
    }

    @Scheduled(fixedDelayString = "${round.phase-check.interval}", initialDelayString = "${round.phase-check.interval}")
    protected void maintainRounds() {
        List<Game> startedGames;
        synchronized (repository) {
            startedGames = StreamSupport.stream(repository.findAll().spliterator(), false)
                    .filter(Game::isStarted)
                    .toList();
        }
        lastKnownPresence.keySet().retainAll(startedGames.stream().map(Game::getId).toList());
        for (Game game : startedGames) {
            try {
                gameService.reassignHostIfAbsent(game.getId());
                if (game.isEnded()) {
                    continue;
                }
                boolean presenceChanged = hasPresenceChanged(game);
                // Closing a phase broadcasts the round itself.
                if (!roundService.closeCompletedPhase(game.getId()) && presenceChanged) {
                    gameNotifier.notifyRoundChanged(game);
                }
                gameService.endGameIfNotExtended(game.getId());
            } catch (GameError.NotFoundException e) {
                logger.fine(() -> "Game " + game.getId() + " removed before round check");
            }
        }
    }

    /**
     * Compares the players present in the game with those of the last check. All of them count,
     * not only the active ones: before a round starts, it waits for players who are not active yet.
     *
     * @param game the game to check
     * @return true if somebody appeared or dropped out since, or the game is seen for the first time
     */
    private boolean hasPresenceChanged(Game game) {
        Set<String> present = game.getPresentPlayers().stream()
                .map(Player::getId)
                .collect(Collectors.toSet());
        return !present.equals(lastKnownPresence.put(game.getId(), present));
    }
}
