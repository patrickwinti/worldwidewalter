package ch.worldwidewalter.model;

import java.util.regex.Pattern;

/**
 * Tells whether a text has anything to see in it. {@code String.isBlank()} does not know zero-width
 * characters and the like.
 */
public final class VisibleText {
    /**
     * Control and formatting characters, and the few letters and symbols that are drawn as nothing,
     * for use in a character class. The frontend has the same list in {@code shared/util.ts}.
     */
    static final String INVISIBLE_CHARACTERS =
            "\\p{Cc}\\p{Cf}\\u034F\\u115F\\u1160\\u2800\\u3164\\uFFA0\\uFE00-\\uFE0F";
    private static final Pattern NOTHING_TO_SEE = Pattern.compile("[\\s\\p{Z}" + INVISIBLE_CHARACTERS + "]*");

    private VisibleText() {
    }

    /**
     * Whether a text consists of nothing but spaces and invisible characters.
     *
     * @param text what a player typed
     * @return true if the others would see nothing
     */
    public static boolean isInvisible(String text) {
        return NOTHING_TO_SEE.matcher(text).matches();
    }
}
