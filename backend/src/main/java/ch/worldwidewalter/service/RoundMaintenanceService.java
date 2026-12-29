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
 * Notices players dropping out of a running game, the counterpart of
 * {@link LobbyMaintenanceService} for games that have started. A player counts as absent once
 * their disconnect grace period elapses, and no request or WebSocket event happens at that moment:
 * <ul>
 *     <li>closes the phase of the round if only that player still owed their part,</li>
 *     <li>broadcasts the round status again when the set of present players changed, so nobody is
 *     shown as being waited for who no longer is.</li>
 * </ul>
 */
@Service
public class RoundMaintenanceService {
    private final Logger logger = Logger.getLogger(RoundMaintenanceService.class.getSimpleName());

    private final GameRepository repository;
    private final RoundService roundService;
    private final GameNotifier gameNotifier;
    /** Present players per running game as last seen, used to detect changes. */
    private final Map<String, Set<String>> lastKnownPresence = new ConcurrentHashMap<>();

    public RoundMaintenanceService(GameRepository repository, RoundService roundService, GameNotifier gameNotifier) {
        this.repository = repository;
        this.roundService = roundService;
        this.gameNotifier = gameNotifier;
    }

    @Scheduled(fixedDelayString = "${round.phase-check.interval}", initialDelayString = "${round.phase-check.interval}")
    protected void maintainRounds() {
        List<Game> runningGames;
        synchronized (repository) {
            runningGames = StreamSupport.stream(repository.findAll().spliterator(), false)
                    .filter(game -> game.isStarted() && !game.isEnded())
                    .toList();
        }
        lastKnownPresence.keySet().retainAll(runningGames.stream().map(Game::getId).toList());
        for (Game game : runningGames) {
            try {
                boolean presenceChanged = hasPresenceChanged(game);
                // Closing a phase broadcasts the round itself.
                if (!roundService.closeCompletedPhase(game.getId()) && presenceChanged) {
                    gameNotifier.notifyRoundChanged(game);
                }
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
