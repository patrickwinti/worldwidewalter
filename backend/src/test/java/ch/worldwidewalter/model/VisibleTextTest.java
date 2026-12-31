package ch.worldwidewalter.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisibleTextTest {
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", "\u00A0", "\u200B", " \u200B ", "\u200D \uFE0F", "\u2060\uFEFF", "\u00AD",
            "\u3164", "\u2800"})
    void findsNothingToSee(String text) {
        assertTrue(VisibleText.isInvisible(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "?", " 1 ", "\u200Ba", "❤\uFE0F", "👩\u200D💻", "محمد"})
    void findsSomethingToSee(String text) {
        assertFalse(VisibleText.isInvisible(text));
    }
}
