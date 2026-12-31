package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.repository.GameRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.logging.Logger;
import java.util.stream.StreamSupport;

import static ch.worldwidewalter.utils.InstantWrapper.isInFuture;

/**
 * Service responsible for cleaning up idle games: those nobody has done anything in for a while. As
 * long as somebody is still connected, e.g. because the group is having dinner between two rounds, a
 * game is kept much longer, but not forever: a forgotten browser tab must not occupy one of the
 * limited number of open games for good.
 */
@Service
public class CleanUpService {
    private final Logger logger = Logger.getLogger(CleanUpService.class.getSimpleName());
    
    @Value("${game.idle-time-before-removal}")
    private Duration gameIdleTimeBeforeRemoval;
    @Value("${game.idle-time-before-removal-while-connected}")
    private Duration gameIdleTimeBeforeRemovalWhileConnected;
    private final GameRepository repository;
    private final PlayerConnections connections;
    
    public CleanUpService(GameRepository repository, PlayerConnections connections) {
        this.repository = repository;
        this.connections = connections;
    }
    
    @Scheduled(fixedRateString = "${clean-up-service.game-cleanup.interval}", initialDelayString = "${clean-up-service.game-cleanup.interval}")
    protected void runGameCleanUp() {
        logger.info("running game cleanup");
        synchronized (repository) {
            StreamSupport.stream(this.repository.findAll().spliterator(), false)
                    .filter(this::isAbandoned)
                    .forEach(game -> {
                        this.repository.delete(game);
                        logger.info("deleted game: " + game.getId());
                    });
        }
    }

    private boolean isAbandoned(Game game) {
        boolean stillInUse = game.getAllPlayers()
                .anyMatch(player -> connections.hasSession(game.getId(), player.getId()));
        Duration limit = stillInUse ? gameIdleTimeBeforeRemovalWhileConnected : gameIdleTimeBeforeRemoval;
        return !isInFuture(game.getLastEdit().plus(limit));
    }
}
