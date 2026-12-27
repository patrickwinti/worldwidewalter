package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.repository.GameRepository;
import ch.worldwidewalter.utils.GameTransaction;
import ch.worldwidewalter.utils.InstantWrapper;
import ch.worldwidewalter.utils.RoundTransaction;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.StreamSupport;

@Service
class EntityServiceImpl implements EntityService {
    
    private final GameRepository gamesRepository;
    
    /**
     * Constructor that injects the GameRepository.
     *
     * @param gamesRepository The GameRepository to be injected
     */
    EntityServiceImpl(GameRepository gamesRepository) {
        this.gamesRepository = gamesRepository;
    }
    
    @Override
    public Game getGame(@NotNull String gameId) throws GameError.NotFoundException {
        synchronized (gamesRepository) {
            return findGame(gameId);
        }
    }
    
    @Override
    public <T> T editGame(@NotNull String gameId, GameTransaction<T> editor) throws GameError.NotFoundException {
        synchronized (gamesRepository) {
            var game = findGame(gameId);
            T result = editor.transactionalChange(game);
            game.setLastEdit(InstantWrapper.getNow());
            gamesRepository.save(game);
            return result;
        }
    }
    
    @Override
    public Game getGameForRound(final String roundId) {
        synchronized (gamesRepository) {
            return findGameForRound(roundId).getFirst();
        }
    }
    
    @Override
    public Round getRound(@NotNull String roundId) throws RoundError.NotFoundException {
        synchronized (gamesRepository) {
            return findGameForRound(roundId).getSecond();
        }
    }
    
    @Override
    public <T> T editRound(@NotNull String roundId, RoundTransaction<T> editor) throws RoundError.NotFoundException {
        synchronized (gamesRepository) {
            var gameRoundPair = findGameForRound(roundId);
            T result = editor.transactionalChange(gameRoundPair.getFirst(), gameRoundPair.getSecond());
            gameRoundPair.getFirst().setLastEdit(InstantWrapper.getNow());
            gamesRepository.save(gameRoundPair.getFirst());
            return result;
        }
    }
    
    @Override
    public boolean isPlayerActiveInRound(final @NotNull String roundId, final @NotNull String playerId) throws RoundError.NotFoundException {
        synchronized (gamesRepository) {
            return findGameForRound(roundId).getFirst().hasActivePlayer(playerId);
        }
    }
    
    @Override
    public boolean isPlayerRegisteredInGameOfRound(final @NotNull String roundId, final @NotNull String playerId) throws RoundError.NotFoundException {
        synchronized (gamesRepository) {
            return findGameForRound(roundId).getFirst().getAllPlayers().anyMatch(player -> player.getId().equals(playerId));
        }
    }
    
    @Override
    public Optional<Player> findPlayerByToken(@NotNull String gameId, String token) throws GameError.NotFoundException {
        synchronized (gamesRepository) {
            return findGame(gameId).findPlayerByToken(token);
        }
    }

    @Override
    public Optional<Player> findPlayerByTokenInGameOfRound(@NotNull String roundId, String token) throws RoundError.NotFoundException {
        synchronized (gamesRepository) {
            return findGameForRound(roundId).getFirst().findPlayerByToken(token);
        }
    }

    @Override
    public void saveNewGame(@NotNull Game game, int maximumOpenGames) {
        synchronized (gamesRepository) {
            if (gamesRepository.count() >= maximumOpenGames) {
                throw new GameError.TooManyOpenGamesException();
            }
            if (!gamesRepository.existsById(game.getId())) {
                game.setLastEdit(InstantWrapper.getNow());
                gamesRepository.save(game);
            } else {
                throw new GameError.ExistAlready();
            }
        }
    }
    
    /**
     * Finds a game in the repository by ID.
     *
     * @param gameId The ID of the game to find
     * @return The game with the specified ID
     * @throws GameError.NotFoundException if no game with the specified ID is found
     */
    
    private Game findGame(String gameId) {
        return gamesRepository.findById(normalizeGameId(gameId))
                .orElseThrow(() -> new GameError.NotFoundException(gameId));
    }

    /**
     * Normalizes a game code so that lookups are case-insensitive. Codes are always stored
     * in upper case (see {@code RandomProvider#getRoomCode}), so a player may type the code
     * in any casing when joining.
     *
     * @param gameId the game code as provided by the client
     * @return the upper-cased game code, or {@code null} if the input was {@code null}
     */
    private static String normalizeGameId(String gameId) {
        return gameId == null ? null : gameId.toUpperCase(Locale.ROOT);
    }
    
    /**
     * Finds the game that contains a round with the specified ID.
     *
     * @param roundId The ID of the round to find
     * @return The game that contains the round with the specified ID
     * @throws RoundError.NotFoundException if no round with the specified ID is found
     */
    private Pair<Game, Round> findGameForRound(String roundId) {
        Predicate<Round> matchesRound = round -> round.getId().equals(roundId);
        return StreamSupport.stream(gamesRepository.findAll().spliterator(), true)
                .filter(game -> game.getRoundHistory().anyMatch(matchesRound))
                .findFirst()
                .map(game -> Pair.of(game, game.getRoundHistory()
                        .filter(matchesRound)
                        .findFirst()
                        .orElseThrow(() -> new RoundError.NotFoundException(roundId))))
                .orElseThrow(() -> new RoundError.NotFoundException(roundId));
    }
}
