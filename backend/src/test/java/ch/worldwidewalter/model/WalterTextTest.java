package ch.worldwidewalter.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WalterTextTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            I love walter.             | I love WALTER.            | 1
            Walter loves Walter        | WALTER loves WALTER       | 2
            Er will Walter waltern!    | Er will WALTER WALTERN!   | 2
            Ein kleines walterchen     | Ein kleines WALTERchen    | 1
            Das "walter"-Gerät         | Das "WALTER"-Gerät        | 1
            Walters dog is waltering   | WALTERS dog is WALTERING  | 2
            """)
    void recognisesThePlaceholderInAnyCase(String typed, String stored, int gaps) {
        String sentence = WalterText.normalize(typed);

        assertEquals(stored, sentence);
        assertEquals(gaps, WalterText.toPrompt(sentence).getWalters().size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"I love you", "I love Waltraud", "Skywalter is here", "Öwalter ist da", "Walterö ist da", "walter_1", "W A L T E R"})
    void onlyTakesWholeWordsForAPlaceholder(String typed) {
        assertTrue(WalterText.toPrompt(WalterText.normalize(typed)).getWalters().isEmpty());
    }

    @Test
    void putsTheSentenceOnOneLineWithoutInvisibleCharacters() {
        assertEquals("I love WALTER so much",
                WalterText.normalize("  I\tlove\r\n\u202EWal\u200Bter\u202C \u00A0so\u0000much "));
    }

    @Test
    void theMarkerTypedByAPlayerIsJustAnotherPlaceholder() {
        // The frontend splits the statement at the marker: there must be one per walter.
        Prompt prompt = WalterText.toPrompt(WalterText.normalize("a <<walter>> and Walter"));

        assertEquals(2, prompt.getWalters().size());
        assertEquals(2, prompt.getStatement().split("<<walter>>", -1).length - 1);
    }

    @Test
    void replacesThePlaceholdersInTheStatement() {
        Prompt prompt = WalterText.toPrompt("WALTER is WALTERING");

        assertEquals("<<walter>> is <<walter>>", prompt.getStatement());
        assertEquals(List.of("WALTER", "WALTERING"), prompt.getWalters());
    }

    @Test
    void needsSomethingToReadBesidesThePlaceholders() {
        assertTrue(WalterText.hasTextAroundWalters("WALTER?! No"));
        assertFalse(WalterText.hasTextAroundWalters("WALTER?! \"WALTER\"..."));
    }
}
