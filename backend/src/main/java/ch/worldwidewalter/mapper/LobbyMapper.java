package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.LobbyDto;
import ch.worldwidewalter.dto.PlayerDto;
import ch.worldwidewalter.model.Game;

import java.util.List;

/**
 * Maps a game onto the lobby snapshot of the API contract.
 */
public final class LobbyMapper {

    private LobbyMapper() {
    }

    /**
     * Builds a lobby snapshot from the current game state.
     *
     * @param game the game to map
     * @return the lobby snapshot
     */
    public static LobbyDto toDto(Game game) {
        // Only players that are actually there: someone who closed the tab should not linger in
        // the list as a ghost that the host waits for.
        List<PlayerDto> players = game.getPresentPlayers().stream()
                .map(player -> new PlayerDto(player.getId(), player.getName()))
                .toList();
        return new LobbyDto(players, game.getHostId(), game.isStarted(), game.getMinimumAmountOfPlayers(),
                LanguageMapper.toDto(game.getLanguage()))
                .deck(DeckMapper.toDto(game.getDeck()))
                .dirtyDeck(game.getDeck().hasAdultContent())
                .customPrompts(game.getCustomPrompts().size())
                .ended(game.isEnded())
                .numberOfRounds(game.getNumberOfRounds());
    }
}
