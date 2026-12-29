package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.CustomPromptDto;
import ch.worldwidewalter.model.CustomPrompt;

/**
 * Maps the prompts a player wrote onto the API contract. For their author only: to the others they
 * are a surprise.
 */
public final class CustomPromptMapper {

    private CustomPromptMapper() {
    }

    /**
     * Maps one prompt.
     *
     * @param customPrompt the prompt to map
     * @return the prompt as its author sees it
     */
    public static CustomPromptDto toDto(CustomPrompt customPrompt) {
        return new CustomPromptDto(customPrompt.id(), customPrompt.text());
    }
}
