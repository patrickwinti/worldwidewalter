import { LobbyDto } from "@api";

/** Which prompts a game draws from. Shared for the same reason as {@link Language}. */
export const Deck = LobbyDto.DeckEnum;
export type Deck = LobbyDto.DeckEnum;
