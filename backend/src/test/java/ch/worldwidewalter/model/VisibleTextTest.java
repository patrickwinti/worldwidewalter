package ch.worldwidewalter.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisibleTextTest {
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", "\u00A0", "\u200B", " \u200B ", "\u200D \uFE0F", "\u202E", "\u2060\uFEFF",
            "\u00AD", "\u2800", "\u3164"})
    void findsNothingToSee(String text) {
        assertFalse(VisibleText.isVisible(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"dog", " a ", "7", "?", ":)", "\u200Bdog", "❤\uFE0F", "👩\u200D💻", "محمد"})
    void findsSomethingToSee(String text) {
        assertTrue(VisibleText.isVisible(text));
    }
}
