package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.GameCreationRequestDto;
import ch.worldwidewalter.model.Language;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LanguageMapperTest {

    @ParameterizedTest
    @EnumSource(Language.class)
    void toDto_keepsTheLanguage(Language language) {
        assertEquals(language.name(), LanguageMapper.toDto(language).name());
    }

    @ParameterizedTest
    @EnumSource(GameCreationRequestDto.LanguageEnum.class)
    void toModel_keepsTheLanguage(GameCreationRequestDto.LanguageEnum language) {
        assertEquals(language.name(), LanguageMapper.toModel(language).name());
    }
}
