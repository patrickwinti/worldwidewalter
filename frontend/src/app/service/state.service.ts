import { Injectable } from '@angular/core';
import { BehaviorSubject, Observable } from "rxjs";
import { GameState } from "../model/game-state";

@Injectable({
  providedIn: 'root'
})
export class StateService {
  private gameState = new BehaviorSubject<GameState>(GameState.INITIALIZATION);
  private gameId: string = '';
  /** Public id: the one the lobby and round payloads show, used to recognise oneself. */
  private playerId: string = '';
  /** Secret token: proves who this client is; never shown, only sent to the backend. */
  private playerToken: string = '';
  private playerName: string = '';
  private prompt: string = '';

  getGameId(): string {
    return this.gameId ?? '';
  }

  setGameId(value: string) {
    this.gameId = value;
  }

  getPlayerId(): string {
    return this.playerId ?? '';
  }

  setPlayerId(value: string) {
    this.playerId = value;
  }

  getPlayerToken(): string {
    return this.playerToken ?? '';
  }

  setPlayerToken(value: string) {
    this.playerToken = value;
  }

  getCurrentState(): GameState {
    return this.gameState.getValue();
  }

  getStateObservable(): Observable<GameState> {
    return this.gameState.asObservable();
  }

  /**
   * Moves the player to another screen. Once the game has ended, only the lobby (or start page) and
   * the first round of another match follow: an answer that was still on its way when the game ended
   * must not take the player back into it.
   */
  setState(state: GameState): void {
    if (this.getCurrentState() === GameState.GAME_ENDED
      && state !== GameState.INITIALIZATION && state !== GameState.REQUEST_NEW_ROUND) {
      return;
    }
    this.gameState.next(state);
  }

  leaveGame() {
    this.setState(GameState.INITIALIZATION);
  }

  isEnteringRound(): boolean {
    return GameState.REQUEST_NEW_ROUND === this.getCurrentState();
  }

  isInRound(): boolean {
    return (
      [
        GameState.ENTER_PROPOSITION,
        GameState.SELECT_PROPOSITION
      ].includes(this.getCurrentState())
    )
  }

  isInitializing(): boolean {
    return this.getCurrentState() === GameState.INITIALIZATION;
  }

  getPlayerName(): string {
    return this.playerName;
  }

  setPlayerName(playerName: string): void {
    this.playerName = playerName;
  }

  setPrompt(prompt: string): void {
    this.prompt = prompt;
  }

  getPrompt(): string {
    return this.prompt;
  }
}
