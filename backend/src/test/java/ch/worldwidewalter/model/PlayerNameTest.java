package ch.worldwidewalter.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerNameTest {
    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {
            "  Ann ,Ann",
            "\u00A0Ann\u3000,Ann",
            "Ann   Lee,Ann Lee",
            "Ann\u200B,Ann",
            "Ann \u200B Lee,Ann Lee",
            "\u202EAnn,Ann",
            "René,René",
            "Rene\u0301,René",
            "محمد,محمد",
            // Joined emoji stay in one piece.
            "👩\u200D💻,👩\u200D💻",
            "❤\uFE0F,❤\uFE0F"})
    void showsATrimmedNameWithoutInvisibleCharacters(String typed, String shown) {
        assertEquals(shown, PlayerName.clean(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", "\u00A0", "\u3000 ", "\u200B", " \u200B ", "\u200D", "\u200D \uFE0F",
            "\u2060\uFEFF", "\u00AD", "\u3164", "\u2800"})
    void findsNothingInAnInvisibleName(String typed) {
        assertEquals("", PlayerName.clean(typed));
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {
            "Ann,ann", "Ann,ANN", "Ann, Ann ", "Ann,Ann\u200B", "Ann,A\u200Dnn", "Ann Lee,ann  lee", "Zoë,ZOE\u0308",
            "Ann,Ａｎｎ"})
    void treatsNamesThatLookAlikeAsTheSame(String one, String other) {
        assertTrue(PlayerName.isSame(one, other));
        assertTrue(PlayerName.isSame(other, one));
    }

    @ParameterizedTest
    @CsvSource({"Ann,Anna", "Rene,René", "Ann Lee,Annlee", "Ann,Ann 2", "👩,👨"})
    void keepsDifferentNamesApart(String one, String other) {
        assertFalse(PlayerName.isSame(one, other));
    }
}
