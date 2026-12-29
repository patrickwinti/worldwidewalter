package ch.worldwidewalter.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rules for duplicate answers as a table; docs/glossary.md explains them.
 */
class AnswerTest {

    @ParameterizedTest(name = "{0}: {1} = {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '~', textBlock = """
            # case and whitespace
            EN | Dog              | dog
            DE | HUND             | Hund
            EN | ~  my   dog ~    | my dog
            EN | ~my\u00A0dog~    | my dog
            # invisible characters and Unicode forms
            EN | ~my\u200B dog~   | my dog
            DE | ~Ka\u0308se~     | Käse
            EN | ~\u2764\uFE0F~   | ~\u2764~
            # punctuation and quotes
            EN | dog!             | dog
            EN | Really?!         | really
            EN | "my dog"         | my dog
            DE | „mein Hund“      | «mein Hund»
            EN | 'my dog'         | my dog
            EN | my dog...        | my dog…
            EN | bed, then food   | bed then food
            EN | (my) dog         | my dog
            EN | rock 'n' roll    | rock n roll
            EN | don’t            | don't
            # abbreviations
            EN | U.S.A.           | USA
            DE | z.B. Hunde       | z. B. Hunde
            EN | T.S. Eliot       | T S Eliot
            # accents, umlauts, ß
            EN | Café             | cafe
            DE | Café             | Cafe
            EN | naïve            | naive
            DE | Käse             | Kaese
            DE | Öl               | oel
            DE | Übung            | UEBUNG
            DE | Straße           | Strasse
            # hyphens
            EN | ice-cream        | ice cream
            EN | ice–cream        | ice-cream
            DE | Kaffee-Maschine  | Kaffee Maschine
            DE | T-Shirt          | Tshirt
            DE | T-Shirt          | T Shirt
            EN | e-mail           | email
            DE | O-Saft           | Osaft
            DE | Covid-19         | Covid 19
            # and
            EN | salt & pepper    | salt and pepper
            DE | Salz&Pfeffer     | Salz und Pfeffer
            # leading articles
            EN | the dog          | dog
            EN | a dog            | the dog
            EN | An apple         | apple.
            DE | der Hund         | Hund
            DE | ein Hund         | Hund
            DE | ein Hund         | der Hund
            DE | eine Katze       | die Katze
            DE | das Bier         | ein Bier
            DE | einen Hund       | den Hund
            DE | einem Hund       | dem Hund
            DE | eines Hundes     | des Hundes
            DE | der Frau         | einer Frau
            DE | den Kindern      | Kindern
            DE | „Die Katze!“     | katze
            """)
    void sameAnswer(Language language, String one, String other) {
        assertTrue(same(one, other, language));
        assertTrue(same(other, one, language), "the order must not matter");
    }

    @ParameterizedTest(name = "{0}: {1} is not {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '~', textBlock = """
            # no guessing at typos, singular and plural or word endings
            DE | Hose             | Hase
            DE | Hund             | Hunde
            EN | dog              | dogs
            EN | dog              | dgo
            DE | ein grosser Hund | der grosse Hund
            # umlauts change the word
            DE | schön            | schon
            DE | Mütter           | Mutter
            # spaces and apostrophes within the answer
            EN | the rapist       | therapist
            EN | nowhere          | now here
            EN | take a part      | take apart
            EN | we're            | were
            EN | he'll            | hell
            DE | Kaffeemaschine   | Kaffee Maschine
            # numbers and signs
            EN | 1.5              | 15
            EN | 12:30            | 1230
            EN | 3-4              | 34
            EN | -5               | 5
            EN | .5               | 5
            EN | 100%             | 100
            EN | C++              | C
            EN | C#               | C
            EN | AC/DC            | ACDC
            DE | das 1. Mal       | 1 Mal
            EN | vitamin C        | vitamin D
            EN | $5               | 5
            # articles that change the meaning
            DE | der Ex           | die Ex
            DE | der See          | die See
            DE | das Band         | die Band
            DE | der Lehrer       | die Lehrer
            DE | das Mädchen      | die Mädchen
            EN | a few friends    | few friends
            EN | a little hope    | little hope
            DE | ein wenig Liebe  | wenig Liebe
            # only leading articles, only those of the language, and no other small words
            EN | kiss the dog     | kiss dog
            DE | the dog          | dog
            EN | die Katze        | Katze
            EN | my dog           | the dog
            DE | kein Hund        | ein Hund
            EN | not me           | me
            # nothing but an article or punctuation
            EN | the              | a
            EN | the              | ?
            EN | the              | ~~
            EN | a                | the the
            DE | der              | die
            DE | ein              | ~~
            EN | ?                | !
            EN | ?                | ~~
            EN | ...              | ~~
            EN | :)               | :(
            EN | -                | ~~
            # other scripts and emoji
            EN | 🍆                | 🍑
            EN | 🍆                | ~~
            EN | か                | が
            """)
    void differentAnswers(Language language, String one, String other) {
        assertFalse(same(one, other, language));
        assertFalse(same(other, one, language), "the order must not matter");
    }

    @Test
    void anAnswerOfPunctuationAloneIsStillADuplicateOfItself() {
        assertTrue(same(" ?? ", "??", Language.EN));
        assertTrue(same("...", "…", Language.EN));
        assertTrue(same("Der", "der", Language.DE));
    }

    @Test
    void neverEndsUpEmptyUnlessItIs() {
        assertEquals("", Answer.of("  ", Language.EN).words());
        for (String text : new String[]{"?", "'", "–", "()", "&", "the", "a", "der", "'''"}) {
            for (Language language : Language.values()) {
                assertFalse(Answer.of(text, language).words().isEmpty(), text);
            }
        }
    }

    private static boolean same(String one, String other, Language language) {
        return Answer.of(one, language).isSameAs(Answer.of(other, language));
    }
}
