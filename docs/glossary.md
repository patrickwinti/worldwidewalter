# Glossary

**der Wahre Walter:** "der wahre Walter" is a popular guessing game played at social gatherings since its creation in the 1990s. The goal of the game is to correctly guess the word that one of the players has used to fill a gap in a statement, marked with WALTER.

**WALTER Statement:** a phrase or sentence(s) in which at least one word is replaced with the word WALTER. Also known as prompt. 

**Sphinx:** The "main" player for the round. Reads the WALTER statement, all other players try to guess this player's answer(s)

**Proposition:** Answer submitted to replace the WALTER placeholder.

**Deck:** The collection of WALTER statements a game draws from. Each game language has a standard deck and a dirty one (innuendo, for adults); the host picks one of them or both shuffled together ("mixed") when creating the game.

**Custom prompt:** A WALTER statement a player adds in the lobby ("own sentence" in the interface). Custom prompts take turns with those of the deck, starting with a custom one, and each is played once.

**Duplicate:** A proposition several players had. It is shown once and earns its authors no points. See [Duplicate answers](#duplicate-answers).

**Game language:** German or English, picked by the host when creating the game. Decides the deck and the interface language of everyone in the game.

**Host:** The player who created the game, or the one the role moved on to when they left or dropped out. Starts the game, can add a round in the last round, ends the game and starts another match.

**Last round:** The final one of the rounds the host chose when creating the game. Everyone is told, and the host can extend the game by one round, which becomes the new last round.

**Final screen:** What everyone sees once the game has ended: the final ranking, "Play again" for the host and leaving.

**Extra time:** The time the Sphinx alone still gets for their answer when everybody else's is up. The vote does not open without it; if it never comes, the round ends without a vote.

**Player id:** A player's public identifier. Every client of the game sees it (lobby, host marking, sphinx of a round); it is no proof of identity.

**Player token:** A player's secret, handed out only to their own client when they create, join or rejoin a game. It authenticates every request (`X-PLAYER-TOKEN`) and is never shown to the other players.

**Reveal:** The start of the results of a round: the propositions appear one by one with their authors, votes and points, the Sphinx's last.

**Laugh:** A player's reaction to a proposition of a finished round. One per player and proposition, not on one's own, without points.

**Author guess:** The Sphinx's guess who wrote a proposition, made while the others vote. Optional and without points.

**Award:** A distinction for a whole match, computed from its finished rounds: best bluffer, best Sphinx reader, most predictable Sphinx and funniest answer.

## Duplicate answers

Two propositions are duplicates if every gap is the same after the rules below. The rules are only
used to compare; players always see an answer the way somebody typed it. They are implemented in
`Answer` (backend, `model/`), and `AnswerTest` has all examples as a table.

The guiding principle: **merging two different answers is worse than missing a near-duplicate**,
because merged answers score nothing.

### What makes no difference

| Rule | Same answer | Language |
| --- | --- | --- |
| Upper and lower case | `HUND` = `Hund` | both |
| Whitespace, also repeated or invisible | `my  dog ` = `my dog` | both |
| Unicode form of a letter (one character or letter + accent) | `ä` = `a` + `¨` | both |
| Punctuation, quotes and brackets | `Really?!` = `really`, `„mein Hund“` = `mein Hund`, `(my) dog` = `my dog` | both |
| Dots of an abbreviation | `U.S.A.` = `USA`, `z.B.` = `z. B.` | both |
| Accents on Latin letters | `Café` = `Cafe` | both |
| Umlauts written out | `Käse` = `Kaese` | German |
| ß and ss | `Straße` = `Strasse` | both |
| Hyphen or space | `ice-cream` = `ice cream` | both |
| Hyphen or space after a single letter | `T-Shirt` = `T Shirt` = `Tshirt`, `E-Mail` = `Email` | both |
| & and the word | `salt & pepper` = `salt and pepper`, `Salz & Pfeffer` = `Salz und Pfeffer` | the language's word |
| Leading article | `the dog` = `a dog` = `dog` | English: the, a, an |
| Leading article | `der Hund` = `ein Hund` = `Hund`, `einem Hund` = `dem Hund` | German: der, die, das, den, dem, des, ein, eine, einen, einem, einer, eines |

### What stays different

| Reason | Different answers |
| --- | --- |
| No guessing at typos, plurals or word endings: one letter is often another word | `Hose` / `Hase`, `Hund` / `Hunde` |
| In German an umlaut is another letter than its vowel | `schön` / `schon`, `Mütter` / `Mutter` |
| Spaces within the answer matter | `the rapist` / `therapist`, `Kaffee Maschine` / `Kaffeemaschine` |
| So do apostrophes within a word | `we're` / `were` |
| Punctuation that belongs to a number, and signs with a meaning | `1.5` / `15`, `-5` / `5`, `100%` / `100`, `C++` / `C`, `das 1. Mal` / `1 Mal` |
| Two German articles that cannot be the same gender, number and case | `der Ex` / `die Ex`, `der Lehrer` / `die Lehrer` |
| Words that an article changes: few, little, wenig | `a few friends` / `few friends` |
| Only articles, only leading ones and only those of the game's language | `my dog` / `the dog`, `kiss the dog` / `kiss dog` |
| An answer of nothing but an article or punctuation stays what it is | `the` / `a`, `?` / `!`, `:)` / `:(`, `?` / an empty gap |

`Ex` without an article fits `der Ex` as well as `die Ex`. It joins the one that was submitted
first; the other two still stay apart.

### Which spelling is shown

The one most of the authors typed; if there is a tie, the first in alphabetical order. So it depends
on the spellings alone, neither on who is the sphinx nor on who answered first: a player who sees
their answer in somebody else's spelling learns nothing about whether that is the sphinx.
