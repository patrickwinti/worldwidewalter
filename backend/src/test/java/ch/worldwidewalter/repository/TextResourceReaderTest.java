package ch.worldwidewalter.repository;

import ch.worldwidewalter.model.Prompt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static ch.worldwidewalter.TestHelper.WALTER_MARKER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
@SpringBootTest
class TextResourceReaderTest {
    @TempDir
    private Path tempDir;

    @MockitoBean
    private Resource resource;

    @Test
    void readResource() throws IOException {
        File testFile = new File("src/test/resources/testDeck.txt");
        TextResourceReader textResourceReader = new TextResourceReader();
        List<Prompt> prompts = new ArrayList<>(textResourceReader.readResource(getResourceFromFile(testFile)));
        
        assertEquals(4, prompts.size());
        assertNotEquals(10, prompts.size());
        assertEquals(WALTER_MARKER + " " + WALTER_MARKER + " " + WALTER_MARKER, prompts.get(3).getStatement());
        assertEquals(List.of("WALTER", "WALTERING", "WALTER"), prompts.get(3).getWalters());
    }
    
    /**
     * A line without a placeholder is skipped silently, so a typo would drop a prompt unnoticed.
     */
    @ParameterizedTest
    @ValueSource(strings = {"deck_en.txt", "deck_de.txt", "deck_dirty_en.txt", "deck_dirty_de.txt"})
    void everyLineOfTheShippedDecksIsAPrompt(String deck) throws IOException {
        var deckResource = new ClassPathResource(deck);
        long lines = deckResource.getContentAsString(StandardCharsets.UTF_8).lines().filter(line -> !line.isEmpty()).count();

        assertEquals(lines, new TextResourceReader().readResource(deckResource).size());
    }

    @Test
    void testBadInputs() throws IOException {
        Path file = tempDir.resolve("deck_2.txt");
        Files.write(file, List.of("no placeholder", "Walter", "                    ", ""));
        
        TextResourceReader txtFileReader = new TextResourceReader();
        Resource resourceFromFile = getResourceFromFile(file.toFile());
        List<Prompt> prompts = txtFileReader.readResource(resourceFromFile);
        
        assertEquals(0, prompts.size());
    }
    
    /**
     * Checks that the correct amount of placeholders has been set.
     */
    @ParameterizedTest
    @MethodSource("provideWalterStatements")
    void testPlaceholderCounting(String input, int expectedNumberOfPlaceholders) throws IOException {
        Path file = tempDir.resolve("deck.txt");
        Files.write(file, List.of(input));
        
        TextResourceReader txtFileReader = new TextResourceReader();
        List<Prompt> prompts = txtFileReader.readResource(getResourceFromFile(file.toFile()));
        
        assertEquals(1, prompts.size());
        assertEquals(expectedNumberOfPlaceholders, prompts.get(0).getWalters().size());
    }
    
    private static Stream<Arguments> provideWalterStatements() {
        return Stream.of(
                Arguments.of("Maybe I have lived before in a previous life - but I was certainly not one of those who WALTERED.", 1),
                Arguments.of("Excerpt from the Green Party manifesto ten years from now: \"We demand that WALTER\".", 1),
                Arguments.of("WALTERING is something I don't like to see, but sometimes do myself.", 1),
                Arguments.of("WALTER is an unbelievably stupid creature; it WALTERS.", 2),
                Arguments.of("Sometimes I feel a strange urge to WALTER a WALTER.", 2),
                Arguments.of("I wish I could swap my brain for WALTER's for a month.", 1),
                Arguments.of("The next pandemic panic will be caused by the WALTER-virus.", 1),
                Arguments.of("WALTER WALTERING WARTERED WALTERED Walter.", 3),
                Arguments.of("Hello, my name is WALTER", 1),
                Arguments.of("Manchmal verspüre ich den seltsamen Drang, WALTER zu WALTERN.", 2),
                Arguments.of("WALTER ist ein unvorstellbar dummes Lebewesen; es WALTERT.", 2),
                Arguments.of("Eine dramatische Schlüsselszene aus dem Film über meine erste Liebe: Ich WALTERTE.", 1)
        );
    }
    
    @Test
    void testReadFileIOExceptionThrowing() throws IOException {
        doThrow(FileNotFoundException.class).when(resource).getInputStream();
        
        TextResourceReader txtFileReader = new TextResourceReader();
        assertThrows(ResourceReaderError.WrongResourceFormatException.class, () -> txtFileReader.readResource(resource));
    }
    
    private Resource getResourceFromFile(File file) throws IOException {
        when(resource.getInputStream()).thenReturn(new FileInputStream(file));
        return resource;
    }
}