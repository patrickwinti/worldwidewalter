import { Injectable } from '@angular/core';
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { firstValueFrom } from "rxjs";
import { PlayerCredentialsDto } from "@api";
import { CookieService } from "./cookie.service";
import { GameService } from "./game.service";
import { LanguageService } from "./language.service";
import { StateService } from "./state.service";
import { WakeLockService } from "./wake-lock.service";
import { WsService } from "./ws.service";
import { isNonEmptyString } from "../shared/util";

/**
 * A game this browser has joined, remembered in cookies so a reload can return to it. The token is
 * what proves to the backend that the seat is ours; the public player id alone proves nothing.
 */
export interface SavedSession {
  gameId: string;
  playerId: string;
  playerToken: string;
  playerName: string;
}

const GAME_ID_COOKIE = 'gameId';
const PLAYER_ID_COOKIE = 'playerId';
const PLAYER_TOKEN_COOKIE = 'playerToken';
const PLAYER_NAME_COOKIE = 'playerName';

/**
 * Whether a failed {@link SessionService.resume} means the seat is gone for good: the backend no
 * longer knows the game or the player (404), or the token is not valid for the seat (403).
 * Anything else (no network, a deploy in progress, too many requests) says nothing about the seat,
 * so resuming is worth another try.
 */
export function isSeatGone(error: unknown): boolean {
  return error instanceof HttpErrorResponse
    && (error.status === HttpStatusCode.Forbidden || error.status === HttpStatusCode.NotFound);
}

/**
 * Owns the lifecycle of the player's seat in a game: entering it, resuming it after a reload and
 * leaving it again. Keeps {@link StateService}, the session cookies, the WebSocket connection and
 * the screen wake lock in sync, so no screen can leave one of them behind.
 */
@Injectable({
  providedIn: 'root'
})
export class SessionService {

  constructor(private gameService: GameService,
              private stateService: StateService,
              private cookieService: CookieService,
              private wsService: WsService,
              private languageService: LanguageService,
              private wakeLockService: WakeLockService) {
  }

  /**
   * Returns the game remembered in the cookies, or null if there is none.
   */
  getSavedSession(): SavedSession | null {
    const gameId = this.cookieService.get(GAME_ID_COOKIE);
    const playerId = this.cookieService.get(PLAYER_ID_COOKIE);
    const playerToken = this.cookieService.get(PLAYER_TOKEN_COOKIE);
    if (!isNonEmptyString(gameId) || !isNonEmptyString(playerId) || !isNonEmptyString(playerToken)) {
      return null;
    }
    return { gameId, playerId, playerToken, playerName: this.cookieService.get(PLAYER_NAME_COOKIE) };
  }

  /**
   * Makes the given player the current one: stores the identity, remembers it in the cookies and
   * opens the WebSocket connection, and keeps the screen on from now on. A different game remembered
   * before is left first, so the player does not linger in it.
   *
   * <p>A different player in the same game is deliberately not removed: tabs of one browser share
   * the cookies, so that player is most likely another tab (e.g. a multi-player playtest) that is
   * still playing.
   *
   * @param gameId game the player has entered
   * @param player the player's own credentials as returned by the backend (create, join, rejoin)
   */
  start(gameId: string, player: PlayerCredentialsDto): void {
    const previous = this.getSavedSession();
    if (previous && previous.gameId !== gameId) {
      this.leaveOnServer(previous.gameId, previous.playerId, previous.playerToken);
    }
    this.stateService.setGameId(gameId);
    this.stateService.setPlayerId(player.id);
    this.stateService.setPlayerToken(player.token);
    this.stateService.setPlayerName(player.playerName);
    this.cookieService.set(GAME_ID_COOKIE, gameId);
    this.cookieService.set(PLAYER_ID_COOKIE, player.id);
    this.cookieService.set(PLAYER_TOKEN_COOKIE, player.token);
    this.cookieService.set(PLAYER_NAME_COOKIE, player.playerName);
    this.wsService.connect(gameId, player.token);
    this.wakeLockService.hold();
  }

  /**
   * Takes the player back into the remembered game. The promise rejects if that fails, but the
   * remembered session is only forgotten if the seat is gone (see {@link isSeatGone}): the player
   * would otherwise lose their seat and points to a short network failure.
   *
   * @param saved the remembered session
   * @return whether the game has already been started (true) or is still in the lobby (false)
   */
  async resume(saved: SavedSession): Promise<boolean> {
    try {
      const player = await firstValueFrom(
        this.gameService.rejoinGame(saved.gameId, saved.playerId, saved.playerToken));
      this.start(saved.gameId, { ...player, playerName: player.playerName ?? saved.playerName });
      const lobby = await firstValueFrom(this.gameService.getLobby(saved.gameId)).catch(() => null);
      if (lobby) {
        this.languageService.followGame(lobby.language);
      }
      return !lobby || lobby.started;
    } catch (error) {
      if (isSeatGone(error)) {
        this.forget();
      }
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
    const playerToken = this.stateService.getPlayerToken() || saved?.playerToken || '';
    if (isNonEmptyString(gameId) && isNonEmptyString(playerId) && isNonEmptyString(playerToken)) {
      await this.leaveOnServer(gameId, playerId, playerToken);
    }
    this.forget();
    this.stateService.leaveGame();
  }

  /**
   * Forgets the session locally (cookies, identity, WebSocket, language of the game, wake lock)
   * without telling the server.
   */
  forget(): void {
    this.cookieService.delete(GAME_ID_COOKIE);
    this.cookieService.delete(PLAYER_ID_COOKIE);
    this.cookieService.delete(PLAYER_TOKEN_COOKIE);
    this.cookieService.delete(PLAYER_NAME_COOKIE);
    this.wsService.disconnect();
    this.wakeLockService.release();
    this.stateService.setGameId('');
    this.stateService.setPlayerId('');
    this.stateService.setPlayerToken('');
    this.languageService.usePreferred();
  }

  private leaveOnServer(gameId: string, playerId: string, playerToken: string): Promise<void> {
    return firstValueFrom(this.gameService.leaveGame(playerId, gameId, playerToken)).catch(() => undefined);
  }
}
