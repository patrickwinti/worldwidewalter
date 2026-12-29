package ch.worldwidewalter.repository;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Prompt;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.core.io.Resource;

import java.util.List;

import static ch.worldwidewalter.TestHelper.WALTER_MARKER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest
class PromptRepositoryTest {

    @MockitoBean
    GameProperties gameProperties;

    @MockitoBean
    ResourceReader resourceReader;

    @MockitoBean
    Resource resource;

    @Test
    void getPrompts_returnsTheDeckOfTheLanguage() {
        Resource germanDeck = mock(Resource.class);
        when(gameProperties.getEnglishDeck()).thenReturn(resource);
        when(gameProperties.getGermanDeck()).thenReturn(germanDeck);
        List<Prompt> english = List.of(new Prompt(WALTER_MARKER + " " + WALTER_MARKER + " hello", List.of("WALTER", "WALTER")),
                                       new Prompt(WALTER_MARKER + " says hi", List.of("WALTER")));
        List<Prompt> german = List.of(new Prompt(WALTER_MARKER + " sagt hallo", List.of("WALTER")));
        when(resourceReader.readResource(resource)).thenReturn(english);
        when(resourceReader.readResource(germanDeck)).thenReturn(german);

        PromptRepository promptRepository = new PromptRepositoryImpl(resourceReader, gameProperties);

        assertEquals(english.size(), promptRepository.getPrompts(Language.EN, Deck.STANDARD).size());
        assertTrue(promptRepository.getPrompts(Language.EN, Deck.STANDARD).containsAll(english));
        assertEquals(german, promptRepository.getPrompts(Language.DE, Deck.STANDARD));
    }

    @Test
    void getPrompts_returnsTheDirtyDeckOfTheLanguage() {
        Resource englishDirtyDeck = mock(Resource.class);
        Resource germanDirtyDeck = mock(Resource.class);
        when(gameProperties.getEnglishDirtyDeck()).thenReturn(englishDirtyDeck);
        when(gameProperties.getGermanDirtyDeck()).thenReturn(germanDirtyDeck);
        List<Prompt> english = List.of(new Prompt(WALTER_MARKER + " is naughty", List.of("WALTER")));
        List<Prompt> german = List.of(new Prompt(WALTER_MARKER + " ist versaut", List.of("WALTER")));
        when(resourceReader.readResource(englishDirtyDeck)).thenReturn(english);
        when(resourceReader.readResource(germanDirtyDeck)).thenReturn(german);

        PromptRepository promptRepository = new PromptRepositoryImpl(resourceReader, gameProperties);

        assertEquals(english, promptRepository.getPrompts(Language.EN, Deck.DIRTY));
        assertEquals(german, promptRepository.getPrompts(Language.DE, Deck.DIRTY));
        assertTrue(promptRepository.getPrompts(Language.EN, Deck.STANDARD).isEmpty());
    }

    @Test
    void getPrompts_mixesBothDecksOfTheLanguage() {
        Resource dirtyDeck = mock(Resource.class);
        when(gameProperties.getEnglishDeck()).thenReturn(resource);
        when(gameProperties.getEnglishDirtyDeck()).thenReturn(dirtyDeck);
        Prompt harmless = new Prompt(WALTER_MARKER + " says hi", List.of("WALTER"));
        Prompt naughty = new Prompt(WALTER_MARKER + " is naughty", List.of("WALTER"));
        when(resourceReader.readResource(resource)).thenReturn(List.of(harmless));
        when(resourceReader.readResource(dirtyDeck)).thenReturn(List.of(naughty));

        PromptRepository promptRepository = new PromptRepositoryImpl(resourceReader, gameProperties);

        List<Prompt> mixed = promptRepository.getPrompts(Language.EN, Deck.MIXED);
        assertEquals(2, mixed.size());
        assertTrue(mixed.containsAll(List.of(harmless, naughty)));
        assertEquals(List.of(harmless), promptRepository.getPrompts(Language.EN, Deck.STANDARD));
        assertTrue(promptRepository.getPrompts(Language.DE, Deck.MIXED).isEmpty());
    }

    @Test
    void getPromptsException() {

        doThrow(ResourceReaderError.WrongResourceFormatException.class).when(resourceReader).readResource(any());

        assertThrows(ResourceReaderError.WrongResourceFormatException.class, ()-> new PromptRepositoryImpl(resourceReader, gameProperties));
    }

}