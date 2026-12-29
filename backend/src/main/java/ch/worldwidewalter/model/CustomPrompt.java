package ch.worldwidewalter.model;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A prompt a player wrote for this game.
 *
 * @param id       identifies the prompt, so that its author can remove it
 * @param authorId public id of the player who wrote it
 * @param text     the sentence as in the decks, see {@link WalterText#normalize(String)}
 * @param prompt   what is played
 */
public record CustomPrompt(String id, String authorId, String text, Prompt prompt) {
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");

    /**
     * Whether both are the same sentence apart from upper and lower case and punctuation.
     *
     * @param other the prompt to compare with
     * @return true if playing both would repeat the prompt
     */
    public boolean isSameSentenceAs(CustomPrompt other) {
        return words(text).equals(words(other.text));
    }

    private static String words(String text) {
        return BETWEEN_WORDS.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }
}
