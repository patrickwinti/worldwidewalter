package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.GameCreationRequestDto;
import ch.worldwidewalter.dto.LobbyDto;
import ch.worldwidewalter.model.Language;

/**
 * Maps the language of a game between the model and the API contract. The generated code
 * declares the enum once per DTO, hence the different types in the two directions.
 */
public final class LanguageMapper {

    private LanguageMapper() {
    }

    /**
     * Maps a language onto the API contract.
     *
     * @param language the language to map
     * @return the language as the clients know it
     */
    public static LobbyDto.LanguageEnum toDto(Language language) {
        return switch (language) {
            case DE -> LobbyDto.LanguageEnum.DE;
            case EN -> LobbyDto.LanguageEnum.EN;
        };
    }

    /**
     * Maps a language received from a client onto the model.
     *
     * @param language the language to map
     * @return the language of the model
     */
    public static Language toModel(GameCreationRequestDto.LanguageEnum language) {
        return switch (language) {
            case DE -> Language.DE;
            case EN -> Language.EN;
        };
    }
}
