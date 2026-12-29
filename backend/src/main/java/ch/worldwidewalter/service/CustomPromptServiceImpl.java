package ch.worldwidewalter.service;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.CustomPrompt;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Prompt;
import ch.worldwidewalter.model.WalterText;
import jakarta.validation.constraints.NotNull;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Checks the limits under the lock of {@link EntityService}, so that concurrent requests cannot
 * slip past them.
 */
@Service
class CustomPromptServiceImpl implements CustomPromptService {

    private final EntityService entityService;
    private final GameProperties gameProperties;
    private final GameNotifier gameNotifier;

    CustomPromptServiceImpl(EntityService entityService, GameProperties gameProperties, GameNotifier gameNotifier) {
        this.entityService = entityService;
        this.gameProperties = gameProperties;
        this.gameNotifier = gameNotifier;
    }

    @Override
    public List<CustomPrompt> getPrompts(@NotNull String gameId, @NotNull String playerId) {
        return promptsOf(entityService.getGame(gameId), playerId);
    }

    @Override
    public CustomPrompt addPrompt(@NotNull String gameId, @NotNull String playerId, @NotNull String text) {
        String sentence = WalterText.normalize(text);
        Prompt prompt = WalterText.toPrompt(sentence);
        verifyPlayable(sentence, prompt);
        CustomPrompt customPrompt = new CustomPrompt(UUID.randomUUID().toString(), playerId, sentence, prompt);
        Game game = entityService.editGame(gameId, g -> {
            verifyInLobby(g);
            verifyStillInGame(g, playerId);
            List<CustomPrompt> existing = g.getCustomPrompts();
            // Before the limits: someone repeating a request that got lost should learn that the
            // prompt has arrived, even if it was the last one allowed.
            if (existing.stream().anyMatch(customPrompt::isSameSentenceAs)) {
                throw new CustomPromptError.DuplicateException();
            }
            if (existing.size() >= gameProperties.getMaximumCustomPromptsPerGame()
                    || promptsOf(g, playerId).size() >= gameProperties.getMaximumCustomPromptsPerPlayer()) {
                throw new CustomPromptError.LimitReachedException();
            }
            g.addCustomPrompt(customPrompt);
            return g;
        });
        gameNotifier.notifyLobbyChanged(game);
        return customPrompt;
    }

    @Override
    public void removePrompt(@NotNull String gameId, @NotNull String playerId, @NotNull String promptId) {
        Game game = entityService.editGame(gameId, g -> {
            verifyInLobby(g);
            if (!g.removeCustomPrompt(promptId, playerId)) {
                throw new CustomPromptError.NotFoundException();
            }
            return g;
        });
        gameNotifier.notifyLobbyChanged(game);
    }

    private void verifyPlayable(String sentence, Prompt prompt) {
        int gaps = prompt.getWalters().size();
        if (gaps == 0) {
            throw new CustomPromptError.InvalidException("no placeholder");
        }
        if (gaps > gameProperties.getMaximumCustomPromptGaps()) {
            throw new CustomPromptError.InvalidException("too many placeholders");
        }
        if (!WalterText.hasTextAroundWalters(sentence)) {
            throw new CustomPromptError.InvalidException("nothing but placeholders");
        }
    }

    private static void verifyInLobby(Game game) {
        if (game.isStarted()) {
            throw new CustomPromptError.NotInLobbyException();
        }
    }

    /**
     * The token was looked up before the lock was taken. A player who left in between would leave
     * a prompt behind that nobody can remove.
     */
    private static void verifyStillInGame(Game game, String playerId) {
        if (game.getAllPlayers().noneMatch(player -> player.getId().equals(playerId))) {
            throw new PlayerError.NotFoundException(playerId);
        }
    }

    private static List<CustomPrompt> promptsOf(Game game, String playerId) {
        return game.getCustomPrompts().stream().filter(prompt -> prompt.authorId().equals(playerId)).toList();
    }
}
