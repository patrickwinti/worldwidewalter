package ch.worldwidewalter.model;

import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Knows how the placeholder is written in a sentence, both in the deck files and in the prompts
 * the players write themselves.
 */
public final class WalterText {
    /** Stands for a gap in {@link Prompt#getStatement()}; the frontend splits the statement at it. */
    private static final String MARKER = "<<walter>>";
    private static final String WALTER = "WALTER";
    private static final String DIMINUTIVE = "chen";
    /**
     * WALTER with the endings the German (E, T, TEN, ...) and English (S, ED, ING) decks use, as a
     * whole word. Not {@code \b}, which takes an umlaut for the end of a word.
     */
    private static final String PLACEHOLDER =
            "(?<![\\p{L}\\p{M}\\p{N}_])WALTER(E|T|TEN|TE|N|ST|chen|S|ED|ING)?(?![\\p{L}\\p{M}\\p{N}_])";
    private static final Pattern STRICT = Pattern.compile(PLACEHOLDER);
    private static final Pattern IN_ANY_CASE = Pattern.compile(PLACEHOLDER, Pattern.CASE_INSENSITIVE);
    /**
     * Invisible characters: soft hyphen, zero-width space and the like, and the controls that turn
     * the writing direction around, with which a prompt could garble the text next to it. The
     * zero-width joiner stays, emoji are made with it.
     */
    private static final Pattern INVISIBLE =
            Pattern.compile("[\\u00AD\\u200B\\u200E\\u200F\\u2060\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}\\p{Cc}]+");
    private static final Pattern WORD_CHARACTER = Pattern.compile("[\\p{L}\\p{N}]");

    private WalterText() {
    }

    /**
     * Brings a sentence typed by a player into the form of the decks: the placeholders in capitals,
     * on one line, without superfluous whitespace or invisible characters.
     *
     * @param text what the player typed
     * @return the sentence as the decks would have it
     */
    public static String normalize(String text) {
        String visible = INVISIBLE.matcher(text).replaceAll("");
        String oneLine = WHITESPACE.matcher(visible).replaceAll(" ").strip();
        return IN_ANY_CASE.matcher(oneLine).replaceAll(match -> WALTER + capitalizedEnding(match));
    }

    private static String capitalizedEnding(MatchResult match) {
        String ending = match.group(1);
        if (ending == null) {
            return "";
        }
        return DIMINUTIVE.equalsIgnoreCase(ending) ? DIMINUTIVE : ending.toUpperCase(Locale.ROOT);
    }

    /**
     * Turns a sentence of a deck into a prompt.
     *
     * @param sentence sentence with its placeholders in capitals
     * @return the prompt, with an empty list of walters if the sentence has no placeholder
     */
    public static Prompt toPrompt(String sentence) {
        return new Prompt(STRICT.matcher(sentence).replaceAll(MARKER),
                STRICT.matcher(sentence).results().map(MatchResult::group).toList());
    }

    /**
     * Whether there is anything to read besides the placeholders. Without it players have nothing
     * to go by.
     *
     * @param sentence sentence with its placeholders in capitals
     * @return true if a letter or digit is left once the placeholders are gone
     */
    public static boolean hasTextAroundWalters(String sentence) {
        return WORD_CHARACTER.matcher(STRICT.matcher(sentence).replaceAll("")).find();
    }
}
