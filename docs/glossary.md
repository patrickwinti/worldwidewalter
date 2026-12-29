# Glossary

**der Wahre Walter:** "der wahre Walter" is a popular guessing game played at social gatherings since its creation in the 1990s. The goal of the game is to correctly guess the word that one of the players has used to fill a gap in a statement, marked with WALTER.

**WALTER Statement:** a phrase or sentence(s) in which at least one word is replaced with the word WALTER. Also known as prompt. 

**Sphinx:** The "main" player for the round. Reads the WALTER statement, all other players try to guess this player's answer(s)

**Proposition:** Answer submitted to replace the WALTER placeholder.

**Deck:** The collection of WALTER statements a game draws from. Each game language has a standard deck and a dirty one (innuendo, for adults); the host picks one when creating the game.

**Game language:** German or English, picked by the host when creating the game. Decides the deck and the interface language of everyone in the game.

**Player id:** A player's public identifier. Every client of the game sees it (lobby, host marking, sphinx of a round); it is no proof of identity.

**Player token:** A player's secret, handed out only to their own client when they create, join or rejoin a game. It authenticates every request (`X-PLAYER-TOKEN`) and is never shown to the other players.

**Reveal:** The start of the results of a round: the propositions appear one by one with their authors, votes and points, the Sphinx's last.

**Laugh:** A player's reaction to a proposition of a finished round. One per player and proposition, not on one's own, without points.

**Author guess:** The Sphinx's guess who wrote a proposition, made while the others vote. Optional and without points.

**Award:** A distinction for a whole match, computed from its finished rounds: best bluffer, best Sphinx reader, most predictable Sphinx and funniest answer.
