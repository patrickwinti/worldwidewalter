package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.GameCreationRequestDto;
import ch.worldwidewalter.model.Deck;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SuppressWarnings("deprecation")
class DeckMapperTest {

    @ParameterizedTest
    @EnumSource(Deck.class)
    void everyDeckExistsInTheContract(Deck deck) {
        assertEquals(deck.name(), DeckMapper.toDto(deck).name());
        assertEquals(deck, DeckMapper.toModel(new GameCreationRequestDto()
                .deck(GameCreationRequestDto.DeckEnum.valueOf(deck.name()))));
    }

    @Test
    void understandsTheFlagOfPagesLoadedBeforeTheDeploy() {
        assertEquals(Deck.DIRTY, DeckMapper.toModel(new GameCreationRequestDto().dirtyDeck(true)));
        assertEquals(Deck.STANDARD, DeckMapper.toModel(new GameCreationRequestDto().dirtyDeck(false)));
        assertEquals(Deck.STANDARD, DeckMapper.toModel(new GameCreationRequestDto()));
    }

    @Test
    void theDeckWinsOverTheFlag() {
        assertEquals(Deck.MIXED, DeckMapper.toModel(new GameCreationRequestDto()
                .deck(GameCreationRequestDto.DeckEnum.MIXED).dirtyDeck(true)));
    }
}
