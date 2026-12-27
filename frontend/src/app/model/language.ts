import { LobbyDto } from "@api";

/**
 * Languages the game is available in. The generated API code declares this enum separately in every
 * DTO that uses it, so the rest of the app shares this one.
 */
export const Language = LobbyDto.LanguageEnum;
export type Language = LobbyDto.LanguageEnum;
