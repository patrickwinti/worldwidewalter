package ch.worldwidewalter.service;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.PlayerName;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.repository.PromptRepository;
import ch.worldwidewalter.utils.RandomProvider;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Implementation of the GameService interface that interacts with the EntityService and RoundService.
 */
@Service
class GameServiceImpl implements GameService {
    private static final Logger LOGGER = Logger.getLogger(GameService.class.getSimpleName());
    private static final int DEFAULT_NUMBER_OF_ROUNDS = 1;
    private static final int MAX_ROOM_CODE_ATTEMPTS = 20;
    
    private final EntityService entityService;
    private final GameProperties gameProperties;
    private final RoundService roundService;
    private final RandomProvider randomProvider;
    private final GameNotifier gameNotifier;

    private final PromptRepository promptRepository;

    GameServiceImpl(EntityService entityService, GameProperties gameProperties, RoundService roundService,
                    RandomProvider randomProvider, GameNotifier gameNotifier, PromptRepository promptRepository) {
        this.entityService = entityService;
        this.gameProperties = gameProperties;
        this.roundService = roundService;
        this.randomProvider = randomProvider;
        this.gameNotifier = gameNotifier;
        this.promptRepository = promptRepository;
    }
    
    @Override
    public Game createGame(@NotNull String hostName, @NotNull Language language, @NotNull Deck deck,
                           @Nullable Integer numberOfRounds)
            throws GameError.ExistAlready {
        Player host = new Player(UUID.randomUUID().toString(), randomProvider.getPlayerToken(), visibleName(hostName));
        int rounds = numberOfRounds == null ? gameProperties.getDefaultNumberOfRounds() : numberOfRounds;
        for (int attempt = 0; attempt < MAX_ROOM_CODE_ATTEMPTS; attempt++) {
            var game = new Game(randomProvider.getRoomCode(),
                    gameProperties.getMinimumAmountOfActivePlayersPerGame(),
                    gameProperties.getMaximumAmountOfActivePlayersPerGame(),
                    DEFAULT_NUMBER_OF_ROUNDS,
                    language,
                    deck,
                    promptRepository.getPrompts(language, deck));
            game.limitRounds(rounds, gameProperties.getExtensionWaitDuration());
            game.registerPlayer(host);
            game.setHostId(host.getId());
            try {
                entityService.saveNewGame(game, gameProperties.getMaximumOpenGames());
                return game;
            } catch (GameError.ExistAlready e) {
                LOGGER.log(Level.INFO, "Room code {0} already in use, retrying", game.getId());
            }
        }
        throw new GameError.ExistAlready();
    }

    @Override
    public Game startGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException, GameError.EndedException,
            GameError.NotEnoughPlayersException {
        Game game = entityService.editGame(gameId, g -> {
            requireHost(g, playerId);
            if (g.isEnded()) {
                throw new GameError.EndedException();
            }
            if (!g.hasEnoughPlayersToStart()) {
                throw new GameError.NotEnoughPlayersException();
            }
            g.shuffleCustomPrompts(randomProvider::getRandomIndex);
            g.markStarted();
            LOGGER.log(Level.INFO, "Game {0} started by host {1}", new Object[]{gameId, playerId});
            return g;
        });
        gameNotifier.notifyLobbyChanged(game);
        return game;
    }

    @Override
    public Game endGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException {
        Game game = entityService.editGame(gameId, g -> {
            requireHost(g, playerId);
            if (!g.isStarted()) {
                throw new GameError.NotRunningException();
            }
            g.markEnded();
            LOGGER.log(Level.INFO, "Game {0} ended by host {1}", new Object[]{gameId, playerId});
            return g;
        });
        gameNotifier.notifyRoundChanged(game);
        return game;
    }

    @Override
    public Game extendGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException, GameError.EndedException,
            GameError.NotLastRoundException {
        Game game = entityService.editGame(gameId, g -> {
            requireHost(g, playerId);
            // Checked under the lock that ending the game takes too, so exactly one of them wins.
            if (g.isEnded()) {
                throw new GameError.EndedException();
            }
            if (!g.isStarted() || !g.isInLastRound()) {
                throw new GameError.NotLastRoundException();
            }
            g.extendByOneRound();
            LOGGER.log(Level.INFO, "Game {0} extended by host {1}", new Object[]{gameId, playerId});
            return g;
        });
        gameNotifier.notifyRoundChanged(game);
        return game;
    }

    @Override
    public void endGameIfNotExtended(@NotNull String gameId) throws GameError.NotFoundException {
        // Read first: every edit counts as activity and would defeat the idle cleanup.
        if (!isExtensionTimeOver(entityService.getGame(gameId))) {
            return;
        }
        Game game = entityService.editGame(gameId, g -> {
            if (isExtensionTimeOver(g)) {
                g.markEnded();
                LOGGER.log(Level.INFO, "Game {0} ended after its last round", gameId);
            }
            return g;
        });
        gameNotifier.notifyRoundChanged(game);
    }

    private static boolean isExtensionTimeOver(Game game) {
        return game.getExtensionTimeLeft().map(Duration::isZero).orElse(false);
    }

    @Override
    public Game restartGame(@NotNull String gameId, @NotNull String playerId)
            throws GameError.NotFoundException, GameError.NotHostException {
        Game game = entityService.editGame(gameId, g -> {
            requireHost(g, playerId);
            g.restart();
            LOGGER.log(Level.INFO, "Game {0} restarted by host {1}", new Object[]{gameId, playerId});
            return g;
        });
        gameNotifier.notifyLobbyChanged(game);
        // The players are on the final screen (or still in a round), which follows the round topic.
        gameNotifier.notifyRoundChanged(game);
        return game;
    }

    @Override
    public void reassignHostIfAbsent(@NotNull String gameId) {
        // Read first so untouched games do not have their lastEdit bumped (which would defeat idle cleanup).
        Game current = entityService.getGame(gameId);
        if (current.isHostPresent() || current.getPresentPlayers().isEmpty()) {
            return;
        }
        Game game = entityService.editGame(gameId, g -> {
            reassignHost(g);
            return g;
        });
        notifyPresenceChanged(game);
    }

    /**
     * Picks a random one of the {@link Game#getHostCandidates()} as the new host, unless the host
     * became present again in the meantime or nobody is left to promote.
     *
     * @param game the game to reassign the host for
     */
    private void reassignHost(Game game) {
        if (game.isHostPresent()) {
            return;
        }
        List<Player> candidates = game.getHostCandidates();
        if (candidates.isEmpty()) {
            return;
        }
        Player newHost = candidates.get(randomProvider.getRandomIndex(candidates.size()));
        game.setHostId(newHost.getId());
        LOGGER.log(Level.INFO, "Host of game {0} reassigned to {1}", new Object[]{game.getId(), newHost.getId()});
    }
    
    @Override
    public Game getGame(@NotNull String gameId) throws GameError.NotFoundException {
        return entityService.getGame(gameId);
    }
    
    @Override
    public Player enterGame(@NotNull String gameId, @NotNull String playerName) throws GameError.NotFoundException, GameError.FullCapacityException {
        Player[] joined = new Player[1];
        Game game = entityService.editGame(gameId, g -> {
            // Checked under the game's lock, so concurrent joins cannot slip past the maximum. It
            // comes before the name check: picking another name would not help in a full game.
            if (!g.hasFreeSeat()) {
                LOGGER.log(Level.INFO, "Game {0} is full, player cannot join", gameId);
                throw new GameError.FullCapacityException();
            }
            String name = visibleName(playerName);
            // Names identify players in the round and in the results, so a duplicate is
            // rejected and the player picks another one instead of being silently renamed.
            if (g.getAllPlayers().anyMatch(player -> PlayerName.isSame(name, player.getName()))) {
                throw new GameError.NameTakenException(name);
            }
            Player tempPlayer = new Player(UUID.randomUUID().toString(), randomProvider.getPlayerToken(), name);
            g.registerPlayer(tempPlayer);
            joined[0] = tempPlayer;
            return g;
        });
        gameNotifier.notifyLobbyChanged(game);
        if (game.isStarted()) {
            // The others may be waiting for one more player to continue.
            gameNotifier.notifyRoundChanged(game);
        }
        return joined[0];
    }

    private static String visibleName(String typed) {
        String name = PlayerName.clean(typed);
        if (name.isEmpty()) {
            throw new PlayerError.InvisibleNameException();
        }
        return name;
    }

    @Override
    public void leaveGame(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException {
        Game game = entityService.editGame(gameId, g -> {
            checkPlayerInGame(g, playerId);
            g.removePlayer(playerId);
            // If the host left, hand the host role to a random remaining present player.
            reassignHost(g);
            return g;
        });
        // Also sent once the game has started: a client that missed the start while reconnecting
        // is still on the lobby screen, and only moves on with the next lobby broadcast.
        gameNotifier.notifyLobbyChanged(game);
        if (game.isStarted()) {
            // The others may be waiting for the player who just left.
            gameNotifier.notifyRoundChanged(game);
        }
    }

    @Override
    public void enterRound(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, PlayerError.NotFoundException {
        entityService.editGame(gameId, game -> {
            Player playerEnteringRound = checkPlayerInGame(game, playerId);
            if (!game.isStarted()) {
                throw new GameError.NotStartedException();
            }
            if (game.isEnded()) {
                throw new GameError.EndedException();
            }
            if (game.isAwaitingExtension()) {
                if (!game.hasActivePlayer(playerId)) {
                    // Nothing to show them yet: they wait for the round the host may still add.
                    throw new RoundError.IllegalStateException();
                }
                LOGGER.log(Level.INFO, "Player returns to the last round of game {0}", gameId);
            } else if (game.needsNewRound()) {
                if (!game.mayOpenNextRound(playerId)) {
                    throw new RoundError.IllegalStateException();
                }
                var round = roundService.createNewRound(game);
                game.addRound(round);
                game.moveToActivePlayers(playerEnteringRound);
                LOGGER.log(Level.INFO, "Creating a new round for game {0}", gameId);
            } else if (game.canEnterCurrentRound(playerId)) {
                game.moveToActivePlayers(playerEnteringRound);
                roundService.selectSphinx(game);
                LOGGER.log(Level.INFO, "Adding player to round {0}", gameId);
            } else if (game.hasActivePlayer(playerId)) {
                LOGGER.log(Level.INFO, "Player is already part of the running round of game {0}", gameId);
            } else if (!game.hasCapacityForNewActivePlayer()) {
                LOGGER.info("Round is full, player cannot join");
                throw new GameError.FullCapacityException();
            } else {
                // Too late for this round, or not allowed into it. They keep asking and so get into the next one by themselves.
                throw new RoundError.IllegalStateException();
            }
            return game;
        });
        gameNotifier.notifyRoundChanged(entityService.getGame(gameId));
    }
    
    @Override
    public void resumeRound(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, PlayerError.NotFoundException {
        Game game = entityService.getGame(gameId);
        boolean lookingAtResults = !game.isEnded() && game.needsNewRound() && game.canContinueCurrentRound(playerId);
        if (!lookingAtResults) {
            enterRound(gameId, playerId);
        }
    }

    @Override
    public Round getRoundForPlayer(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, RoundError.IllegalStateException {
        Game game = startRoundIfWaitElapsed(gameId);
        checkPlayerInGame(game, playerId);
        if (game.isEnded()) {
            throw new GameError.EndedException();
        }
        if (!game.canContinueCurrentRound(playerId)) {
            LOGGER.info(() -> "Game not in desired state");
            throw new RoundError.IllegalStateException();
        }
        return game.getCurrentRound();
    }
    
    /**
     * Starts a round that is only still waiting for players who never continued, once the wait
     * for them has elapsed. Clients enter a round once and then poll for it, so without this the
     * backstop would never be reached: a single player idling on the results screen would keep
     * everybody else waiting forever.
     * <p>
     * The game is read first and only written when the round can actually start, so that polling
     * does not keep an abandoned game alive past the idle cleanup. {@code selectSphinx} checks
     * again under the lock, so of several concurrent polls only one starts and announces the round.
     *
     * @param gameId game identifier
     * @return the game, with the round started if it was due
     */
    private Game startRoundIfWaitElapsed(@NotNull String gameId) {
        Game game = entityService.getGame(gameId);
        boolean roundReadyToStart = game.isStarted()
                && !game.isEnded()
                && isRoundWithoutSphinx(game)
                && game.hasEnoughPlayers()
                && game.allExpectedPlayersEntered();
        if (!roundReadyToStart) {
            return game;
        }
        boolean startedByThisPoll = entityService.editGame(gameId, g -> {
            boolean wasWaiting = isRoundWithoutSphinx(g);
            roundService.selectSphinx(g);
            return wasWaiting && !isRoundWithoutSphinx(g);
        });
        Game current = entityService.getGame(gameId);
        if (startedByThisPoll) {
            gameNotifier.notifyRoundChanged(current);
        }
        return current;
    }

    /**
     * @param game the game to check
     * @return true if the game has a current round that has not started yet, i.e. has no sphinx
     */
    private static boolean isRoundWithoutSphinx(Game game) {
        return game.getCurrentRoundOptional().map(round -> round.getSphinx() == null).orElse(false);
    }

    @Override
    public void disconnectPlayer(@NotNull String gameId, @NotNull String playerId) {
        try {
            Game game = entityService.editGame(gameId, g -> {
                g.markPlayerDisconnected(playerId);
                return g;
            });
            notifyPresenceChanged(game);
        } catch (GameError.NotFoundException e) {
            LOGGER.log(Level.WARNING, "Game {0} not found on player disconnect", gameId);
        }
    }

    @Override
    public void connectPlayer(@NotNull String gameId, @NotNull String playerId) {
        try {
            closePhaseCompletedWhileAbsent(gameId);
            Game game = entityService.editGame(gameId, g -> {
                g.markPlayerConnected(playerId);
                return g;
            });
            notifyPresenceChanged(game);
        } catch (GameError.NotFoundException e) {
            LOGGER.log(Level.WARNING, "Game {0} not found on player connect", gameId);
        }
    }

    /**
     * Closes a phase that the absence of a player completed, before they count as present again:
     * otherwise a return just before the next periodic check would leave the phase waiting for them.
     *
     * @param gameId the game a player returns to
     */
    private void closePhaseCompletedWhileAbsent(String gameId) {
        roundService.closeCompletedPhase(gameId);
    }

    /**
     * Pushes a presence change to whichever view the game is currently in, so a player who
     * drops out stops being an unexplained blank in the lobby list or in the round wait.
     *
     * @param game the game whose presence changed
     */
    private void notifyPresenceChanged(Game game) {
        if (game.isStarted()) {
            gameNotifier.notifyRoundChanged(game);
        } else {
            gameNotifier.notifyLobbyChanged(game);
        }
    }

    /**
     * @param game     the game to check
     * @param playerId the player that must be the host
     * @throws GameError.NotHostException if the player is not the host of the game
     */
    private static void requireHost(Game game, String playerId) {
        if (!game.isHost(playerId)) {
            throw new GameError.NotHostException();
        }
    }

    @Override
    public Player rejoinGame(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException, PlayerError.NotFoundException {
        closePhaseCompletedWhileAbsent(gameId);
        return entityService.editGame(gameId, game -> {
            Player player = checkPlayerInGame(game, playerId);
            game.markPlayerConnected(playerId);
            LOGGER.log(Level.INFO, "Player {0} rejoined game {1}", new Object[]{playerId, gameId});
            return player;
        });
    }

    private static Player checkPlayerInGame(final Game game, final String playerId) {
        return game.getAllPlayers()
                .filter(p -> Objects.equals(p.getId(), playerId)).findFirst()
                .orElseThrow(() -> new PlayerError.NotFoundException(playerId));
    }
}
