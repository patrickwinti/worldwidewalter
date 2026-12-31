package ch.worldwidewalter.model;

import java.util.regex.Pattern;

/**
 * Tells whether a text shows anything. {@link String#isBlank()} does not know the characters that
 * are drawn as nothing, such as the zero-width space.
 */
public final class VisibleText {
    /**
     * Control and formatting characters, and the few letters and symbols that are drawn as nothing,
     * for use in a character class. The frontend has the same list in {@code shared/util.ts}.
     */
    static final String INVISIBLE_CHARACTERS =
            "\\p{Cc}\\p{Cf}\\u034F\\u115F\\u1160\\u2800\\u3164\\uFFA0\\uFE00-\\uFE0F";
    private static final Pattern VISIBLE = Pattern.compile("[^\\s\\p{Z}" + INVISIBLE_CHARACTERS + "]");

    private VisibleText() {
    }

    /**
     * Whether there is anything to see in the text.
     *
     * @param text what a player typed
     * @return false if it consists of nothing but spaces and invisible characters
     */
    public static boolean isVisible(String text) {
        return VISIBLE.matcher(text).find();
    }
}
