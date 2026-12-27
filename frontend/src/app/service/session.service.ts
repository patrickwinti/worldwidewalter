import { Injectable } from '@angular/core';
import { firstValueFrom } from "rxjs";
import { PlayerDto } from "@api";
import { CookieService } from "./cookie.service";
import { GameService } from "./game.service";
import { LanguageService } from "./language.service";
import { StateService } from "./state.service";
import { WsService } from "./ws.service";
import { isNonEmptyString } from "../shared/util";

/** A game this browser has joined, remembered in cookies so a reload can return to it. */
export interface SavedSession {
  gameId: string;
  playerId: string;
  playerName: string;
}

const GAME_ID_COOKIE = 'gameId';
const PLAYER_ID_COOKIE = 'playerId';
const PLAYER_NAME_COOKIE = 'playerName';

/**
 * Owns the lifecycle of the player's seat in a game: entering it, resuming it after a reload and
 * leaving it again. Keeps {@link StateService}, the session cookies and the WebSocket connection
 * in sync, so no screen can leave one of them behind.
 */
@Injectable({
  providedIn: 'root'
})
export class SessionService {

  constructor(private gameService: GameService,
              private stateService: StateService,
              private cookieService: CookieService,
              private wsService: WsService,
              private languageService: LanguageService) {
  }

  /**
   * Returns the game remembered in the cookies, or null if there is none.
   */
  getSavedSession(): SavedSession | null {
    const gameId = this.cookieService.get(GAME_ID_COOKIE);
    const playerId = this.cookieService.get(PLAYER_ID_COOKIE);
    if (!isNonEmptyString(gameId) || !isNonEmptyString(playerId)) {
      return null;
    }
    return { gameId, playerId, playerName: this.cookieService.get(PLAYER_NAME_COOKIE) };
  }

  /**
   * Makes the given player the current one: stores the identity, remembers it in the cookies and
   * opens the WebSocket connection. A different game remembered before is left first, so the
   * player does not linger in it.
   *
   * <p>A different player in the same game is deliberately not removed: tabs of one browser share
   * the cookies, so that player is most likely another tab (e.g. a multi-player playtest) that is
   * still playing.
   *
   * @param gameId game the player has entered
   * @param player the player as returned by the backend
   */
  start(gameId: string, player: PlayerDto): void {
    const previous = this.getSavedSession();
    if (previous && previous.gameId !== gameId) {
      this.leaveOnServer(previous.gameId, previous.playerId);
    }
    this.stateService.setGameId(gameId);
    this.stateService.setPlayerId(player.id);
    this.stateService.setPlayerName(player.playerName);
    this.cookieService.set(GAME_ID_COOKIE, gameId);
    this.cookieService.set(PLAYER_ID_COOKIE, player.id);
    this.cookieService.set(PLAYER_NAME_COOKIE, player.playerName);
    this.wsService.connect(gameId, player.id);
  }

  /**
   * Takes the player back into the remembered game. If the game or the player is gone, the
   * remembered session is forgotten and the promise rejects.
   *
   * @param saved the remembered session
   * @return whether the game has already been started (true) or is still in the lobby (false)
   */
  async resume(saved: SavedSession): Promise<boolean> {
    try {
      const player = await firstValueFrom(this.gameService.rejoinGame(saved.gameId, saved.playerId));
      this.start(saved.gameId, { id: player.id, playerName: player.playerName ?? saved.playerName });
      const lobby = await firstValueFrom(this.gameService.getLobby(saved.gameId)).catch(() => null);
      if (lobby) {
        this.languageService.followGame(lobby.language);
      }
      return !lobby || lobby.started;
    } catch (error) {
      this.forget();
      throw error;
    }
  }

  /**
   * Leaves the current game (or, if none is active, the remembered one): removes the player on the
   * server, forgets the session and returns to the start. Leaving removes the player's points.
   * A failing server call is ignored, as the game may already be gone.
   */
  async leave(): Promise<void> {
    const saved = this.getSavedSession();
    const gameId = this.stateService.getGameId() || saved?.gameId || '';
    const playerId = this.stateService.getPlayerId() || saved?.playerId || '';
    if (isNonEmptyString(gameId) && isNonEmptyString(playerId)) {
      await this.leaveOnServer(gameId, playerId);
    }
    this.forget();
    this.stateService.leaveGame();
  }

  /**
   * Forgets the session locally (cookies, identity, WebSocket, language of the game) without
   * telling the server.
   */
  forget(): void {
    this.cookieService.delete(GAME_ID_COOKIE);
    this.cookieService.delete(PLAYER_ID_COOKIE);
    this.cookieService.delete(PLAYER_NAME_COOKIE);
    this.wsService.disconnect();
    this.stateService.setGameId('');
    this.stateService.setPlayerId('');
    this.languageService.usePreferred();
  }

  private leaveOnServer(gameId: string, playerId: string): Promise<void> {
    return firstValueFrom(this.gameService.leaveGame(playerId, gameId)).catch(() => undefined);
  }
}
