package ch.worldwidewalter.model;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Rules for the names of players. A name tells the others who somebody is, so it has to be visible
 * and must not look like the name of another player of the game.
 */
public final class PlayerName {
    /** Control and formatting characters, and the few letters and symbols that are drawn as nothing. */
    private static final String INVISIBLE_CHARACTERS =
            "\\p{Cc}\\p{Cf}\\u034F\\u115F\\u1160\\u2800\\u3164\\uFFA0\\uFE00-\\uFE0F";
    private static final Pattern INVISIBLE = Pattern.compile("[" + INVISIBLE_CHARACTERS + "]");
    /**
     * The invisible characters no name needs. Not among them are the joiners, variation selectors
     * and tags, which hold an emoji such as a family or a flag together and shape some scripts.
     */
    private static final Pattern USELESS = Pattern.compile("[" + INVISIBLE_CHARACTERS
            + "&&[^\\u200C\\u200D\\uFE00-\\uFE0F\\x{E0020}-\\x{E007F}]]");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");

    private PlayerName() {
    }

    /**
     * Brings a name into the form everybody sees: trimmed, with single spaces and without
     * characters that show nothing.
     *
     * @param name what the player typed
     * @return the name to show, or an empty string if there is nothing to see in it
     */
    public static String clean(String name) {
        String result = WHITESPACE.matcher(Normalizer.normalize(name, Normalizer.Form.NFC)).replaceAll(" ");
        result = oneSpaceBetweenWords(USELESS.matcher(result).replaceAll(""));
        return comparable(result).isEmpty() ? "" : result;
    }

    /**
     * Whether two names look the same: upper and lower case, spaces around them and invisible
     * characters make no difference. Accents do, since René and Rene can be two people.
     *
     * @param one   a name
     * @param other the name to compare with
     * @return true if they cannot both be used in a game
     */
    public static boolean isSame(String one, String other) {
        return comparable(one).equals(comparable(other));
    }

    private static String comparable(String name) {
        String visible = INVISIBLE.matcher(WHITESPACE.matcher(name).replaceAll(" ")).replaceAll("");
        // The compatibility form also levels out letters that differ in width only.
        return oneSpaceBetweenWords(Normalizer.normalize(visible, Normalizer.Form.NFKC)).toLowerCase(Locale.ROOT);
    }

    private static String oneSpaceBetweenWords(String text) {
        return WHITESPACE.matcher(text).replaceAll(" ").strip();
    }
}
