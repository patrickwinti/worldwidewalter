package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Player;
import jakarta.validation.constraints.NotNull;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Looks tokens up through {@link EntityService}, so the lookup holds the same lock as every edit.
 */
@Service
class PlayerAuthenticationServiceImpl implements PlayerAuthenticationService {

    private final EntityService entityService;

    PlayerAuthenticationServiceImpl(EntityService entityService) {
        this.entityService = entityService;
    }

    @Override
    public Player authenticate(@NotNull String gameId, String token) {
        return entityService.findPlayerByToken(gameId, token)
                .orElseThrow(PlayerError.InvalidTokenException::new);
    }

    @Override
    public Player authenticateAs(@NotNull String gameId, @NotNull String playerId, String token) {
        Player caller = authenticate(gameId, token);
        if (!caller.getId().equals(playerId)) {
            throw new PlayerError.InvalidTokenException();
        }
        return caller;
    }

    @Override
    public Player authenticateForRound(@NotNull String roundId, String token) {
        return entityService.findPlayerByTokenInGameOfRound(roundId, token)
                .orElseThrow(PlayerError.InvalidTokenException::new);
    }

    @Override
    public Optional<Player> findPlayer(@NotNull String gameId, String token) {
        try {
            return entityService.findPlayerByToken(gameId, token);
        } catch (GameError.NotFoundException e) {
            return Optional.empty();
        }
    }
}
