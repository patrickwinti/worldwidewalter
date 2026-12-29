package ch.worldwidewalter.repository;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Prompt;

import java.util.List;

/**
 * Prompt repository to integrate prompts into the game.
 */
public interface PromptRepository {

    /**
     * Returns the shuffled deck of the given language
     *
     * @param language language of the prompts
     * @param deck     which prompts of the language to return
     * @return List of prompts
     */
    List<Prompt> getPrompts(Language language, Deck deck);
}
