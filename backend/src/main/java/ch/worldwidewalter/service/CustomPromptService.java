package ch.worldwidewalter.service;

import ch.worldwidewalter.model.CustomPrompt;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Manages the prompts players write themselves while the game is in the lobby.
 */
public interface CustomPromptService {

    /**
     * Returns the player's own prompts that are still to be played. Does not count as activity.
     *
     * @param gameId   game identifier
     * @param playerId public id of the author
     * @return the prompts, oldest first as long as the game has not been started
     * @throws GameError.NotFoundException if the game does not exist
     */
    List<CustomPrompt> getPrompts(@NotNull String gameId, @NotNull String playerId) throws GameError.NotFoundException;

    /**
     * Adds a prompt and tells the lobby that there is one more.
     *
     * @param gameId   game identifier
     * @param playerId public id of the author
     * @param text     what the player typed; brought into the form of the decks before it is stored
     * @return the stored prompt
     * @throws GameError.NotFoundException             if the game does not exist
     * @throws CustomPromptError.InvalidException      if the text has no placeholder, too many or nothing else
     * @throws CustomPromptError.NotInLobbyException   if the game has been started
     * @throws CustomPromptError.LimitReachedException if the player or the game has the maximum number of prompts
     * @throws CustomPromptError.DuplicateException    if the same prompt is already there
     */
    CustomPrompt addPrompt(@NotNull String gameId, @NotNull String playerId, @NotNull String text);

    /**
     * Removes one of the player's own prompts and tells the lobby.
     *
     * @param gameId   game identifier
     * @param playerId public id of the author
     * @param promptId the prompt to remove
     * @throws GameError.NotFoundException           if the game does not exist
     * @throws CustomPromptError.NotInLobbyException if the game has been started
     * @throws CustomPromptError.NotFoundException   if the player has no such prompt
     */
    void removePrompt(@NotNull String gameId, @NotNull String playerId, @NotNull String promptId);
}
