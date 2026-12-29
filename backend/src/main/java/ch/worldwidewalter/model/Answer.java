package ch.worldwidewalter.model;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a player filled into one gap, reduced to what matters when two answers are compared. Only
 * for comparing; players always see an answer the way somebody typed it.
 *
 * <p>Merging two different answers is worse than missing a near-duplicate, because merged answers
 * score nothing for their authors. So a rule is only here if hardly any two answers with a
 * different meaning differ in nothing else, and there is no guessing at typos. The rules with
 * examples are in {@code docs/glossary.md}.
 *
 * @param words   the answer without its spelling variants and without its leading article
 * @param article the leading article, or an empty string
 */
record Answer(String words, String article) {
    private static final Pattern INVISIBLE = Pattern.compile("[\\u00AD\\u200B\\u200E\\u200F\\u2060\\uFE0E\\uFE0F\\uFEFF]");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern DASH = Pattern.compile("[\\p{Pd}\\u2212]");
    private static final Pattern APOSTROPHE = Pattern.compile("[\\u2018\\u2019\\u201B\\u00B4`]");
    /** Accents on Latin letters only: in other scripts such marks can be a vowel or another letter. */
    private static final Pattern ACCENT = Pattern.compile("(\\p{IsLatin})\\p{Mn}+");
    /** The dots of an abbreviation such as U.S.A. */
    private static final Pattern ABBREVIATION_DOT = Pattern.compile("(?<=(?<!\\p{L})\\p{L})\\.(?=\\p{L}(?!\\p{L}))");
    /** The hyphen of T-Shirt or E-Mail, which many leave out. */
    private static final Pattern LETTER_HYPHEN = Pattern.compile("(?<=(?<![\\p{L}\\p{N}])\\p{L})-(?=\\p{L})");
    /**
     * Punctuation that says nothing, i.e. all of it except:
     * an apostrophe within a word (we're is not were);
     * a point, comma, colon or dash that belongs to a number (1.5, 12:30, 3-4, -5);
     * the point of a German ordinal number followed by a word (das 1. Mal is not 1 Mal).
     * Signs with a meaning of their own, such as those in 100%, C++, C# or AC/DC, are not listed.
     */
    private static final Pattern PUNCTUATION = Pattern.compile("""
            [!?;…¡¿"„“”«»‹›‚()\\[\\]{}]\
            |(?<!\\p{L})'|'(?!\\p{L})\
            |(?<=\\p{L})[.,:\\-]|[.,:\\-](?!\\d)(?!(?<=\\d\\.) ?\\p{L})""");
    /**
     * The space in T Shirt (like T-Shirt) and in Z B (like Z.B.), but not the one after the last
     * letter of such an abbreviation. Not after a, i and o, which are words of their own.
     */
    private static final Pattern SPACE_AFTER_LETTER = Pattern.compile(
            "(?<=(?<!\\S)[b-hj-np-z]) (?=[b-hj-np-z](?!\\S))"
                    + "|(?<=(?<!\\S)(?<!(?<!\\S)[b-hj-np-z] )[b-hj-np-z]) (?=\\p{L}{2})");

    private static final Set<String> ENGLISH_ARTICLES = Set.of("the", "a", "an");
    /**
     * The German articles with the forms they can be, as case and gender (m, f, n) or plural (p).
     * Both answers fill the same gap, so they are in the same case.
     */
    private static final Map<String, Set<String>> GERMAN_ARTICLES = Map.ofEntries(
            Map.entry("der", Set.of("nom m", "gen f", "gen p", "dat f")),
            Map.entry("die", Set.of("nom f", "nom p", "acc f", "acc p")),
            Map.entry("das", Set.of("nom n", "acc n")),
            Map.entry("den", Set.of("acc m", "dat p")),
            Map.entry("dem", Set.of("dat m", "dat n")),
            Map.entry("des", Set.of("gen m", "gen n")),
            Map.entry("ein", Set.of("nom m", "nom n", "acc n")),
            Map.entry("eine", Set.of("nom f", "acc f")),
            Map.entry("einen", Set.of("acc m")),
            Map.entry("einem", Set.of("dat m", "dat n")),
            Map.entry("einer", Set.of("gen f", "dat f")),
            Map.entry("eines", Set.of("gen m", "gen n")));
    /** Words that mean something else after an article: few friends are not a few friends. */
    private static final Set<String> CHANGED_BY_ARTICLE = Set.of("few", "little", "wenig");

    /**
     * Reads an answer.
     *
     * @param text     what the player typed
     * @param language language of the game, which decides about articles, umlauts and "&amp;"
     * @return the answer in comparable form
     */
    static Answer of(String text, Language language) {
        String spelling = unifyCharacters(text);
        String words = dropPunctuation(foldLetters(spelling, language), language);
        if (words.isEmpty()) {
            // Nothing but punctuation, e.g. "?" or ":)". Then that is the answer.
            return new Answer(spelling, "");
        }
        String[] parts = words.split(" ", 2);
        boolean hasArticle = parts.length == 2 && isArticle(parts[0], language)
                && !isArticle(parts[1], language)
                && !CHANGED_BY_ARTICLE.contains(parts[1].split(" ", 2)[0]);
        return hasArticle ? new Answer(parts[1], parts[0]) : new Answer(words, "");
    }

    /**
     * Whether both answers are the same as far as the game is concerned. An answer without an
     * article is the same as one with any article, but two German articles have to agree: "der Ex"
     * and "die Ex" are two people.
     *
     * @param other the answer to compare with
     * @return true if they are duplicates
     */
    boolean isSameAs(Answer other) {
        return words.equals(other.words) && articlesAgree(article, other.article);
    }

    private static boolean articlesAgree(String one, String other) {
        Set<String> forms = GERMAN_ARTICLES.get(one);
        Set<String> otherForms = GERMAN_ARTICLES.get(other);
        return forms == null || otherForms == null || forms.stream().anyMatch(otherForms::contains);
    }

    private static boolean isArticle(String word, Language language) {
        return switch (language) {
            case DE -> GERMAN_ARTICLES.containsKey(word);
            case EN -> ENGLISH_ARTICLES.contains(word);
        };
    }

    /** Levels out what depends on the keyboard rather than on the player. */
    private static String unifyCharacters(String text) {
        String result = INVISIBLE.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)).replaceAll("");
        result = WHITESPACE.matcher(result).replaceAll(" ").strip();
        result = DASH.matcher(result).replaceAll("-");
        result = APOSTROPHE.matcher(result).replaceAll("'");
        return result.replace("…", "...").toLowerCase(Locale.ROOT);
    }

    /** Umlauts stay apart from their vowels in German (schön, schon) but not from ae, oe and ue. */
    private static String foldLetters(String text, Language language) {
        String result = text.replace("ß", "ss");
        if (language == Language.DE) {
            result = result.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue");
        }
        result = ACCENT.matcher(Normalizer.normalize(result, Normalizer.Form.NFD)).replaceAll("$1");
        return Normalizer.normalize(result, Normalizer.Form.NFC);
    }

    private static String dropPunctuation(String text, Language language) {
        String result = text.replace("&", language == Language.DE ? " und " : " and ");
        result = ABBREVIATION_DOT.matcher(result).replaceAll("");
        result = LETTER_HYPHEN.matcher(result).replaceAll("");
        result = PUNCTUATION.matcher(result).replaceAll(" ");
        result = WHITESPACE.matcher(result).replaceAll(" ").strip();
        return SPACE_AFTER_LETTER.matcher(result).replaceAll("");
    }
}
