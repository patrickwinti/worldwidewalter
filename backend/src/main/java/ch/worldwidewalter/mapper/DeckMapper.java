package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.GameCreationRequestDto;
import ch.worldwidewalter.dto.LobbyDto;
import ch.worldwidewalter.model.Deck;

/**
 * Maps the deck of a game between the model and the API contract; like {@link LanguageMapper}.
 */
public final class DeckMapper {

    private DeckMapper() {
    }

    /**
     * Maps a deck onto the API contract.
     *
     * @param deck the deck to map
     * @return the deck as the clients know it
     */
    public static LobbyDto.DeckEnum toDto(Deck deck) {
        return switch (deck) {
            case STANDARD -> LobbyDto.DeckEnum.STANDARD;
            case MIXED -> LobbyDto.DeckEnum.MIXED;
            case DIRTY -> LobbyDto.DeckEnum.DIRTY;
        };
    }

    /**
     * Reads the deck a client asks for. Pages loaded before there were three of them only send the
     * {@code dirtyDeck} flag.
     *
     * @param request the request to create a game
     * @return the deck to play with
     */
    @SuppressWarnings("deprecation")
    public static Deck toModel(GameCreationRequestDto request) {
        if (request.getDeck() == null) {
            return Boolean.TRUE.equals(request.getDirtyDeck()) ? Deck.DIRTY : Deck.STANDARD;
        }
        return switch (request.getDeck()) {
            case STANDARD -> Deck.STANDARD;
            case MIXED -> Deck.MIXED;
            case DIRTY -> Deck.DIRTY;
        };
    }
}
