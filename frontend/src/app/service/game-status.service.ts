import { Injectable } from '@angular/core';
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import {
  BehaviorSubject, catchError, EMPTY, exhaustMap, filter, firstValueFrom, Observable, startWith, Subject, Subscription,
  switchMap, takeUntil, tap, timer
} from "rxjs";
import { RoundStatusDto } from "@api";
import { GameService } from "./game.service";
import { LanguageService } from "./language.service";
import { NotificationService } from "./notification.service";
import { StateService } from "./state.service";
import { WsService } from "./ws.service";
import { GameState } from "../model/game-state";

const REFRESH_INTERVAL_MS = 2000;

/** Answers to a host's action that mean the game has moved on, not that something went wrong. */
const OVERTAKEN_STATUS: number[] = [HttpStatusCode.Forbidden, HttpStatusCode.Conflict, HttpStatusCode.Gone];

/**
 * Knows how the started game is doing: which round it is in, who the host is, whom it waits for and
 * whether it has ended. Follows the round topic for as long as the game is on screen and moves the
 * player along when the game ends or goes back to the lobby, whatever they are doing at that moment.
 */
@Injectable({
  providedIn: 'root'
})
export class GameStatusService {
  private readonly status = new BehaviorSubject<RoundStatusDto | null>(null);
  private readonly pushed = new Subject<void>();
  private snapshots = new Subscription();
  private topic = '';

  constructor(private gameService: GameService,
              private stateService: StateService,
              private wsService: WsService,
              private notificationService: NotificationService,
              private languageService: LanguageService) {
  }

  /**
   * Starts following the current game. The topic only delivers future changes, and those sent while
   * the socket is down are lost, so the status is also fetched now and after every reconnect.
   */
  follow(): void {
    this.stop();
    this.topic = '/topic/games/' + this.stateService.getGameId() + '/round';
    this.wsService.subscribe<RoundStatusDto>(this.topic, status => {
      this.pushed.next();
      this.onStatus(status);
    });
    this.snapshots = this.wsService.getConnectedObservable().pipe(
      startWith(undefined),
      switchMap(() => this.refresh())
    ).subscribe();
  }

  /** Stops following and forgets the status, as the next game has nothing to do with it. */
  stop(): void {
    this.snapshots.unsubscribe();
    if (this.topic) {
      this.wsService.unsubscribe(this.topic);
      this.topic = '';
    }
    this.status.next(null);
  }

  /** The latest status, starting with the one already known; null until the first one arrives. */
  getStatusObservable(): Observable<RoundStatusDto | null> {
    return this.status.asObservable();
  }

  /**
   * Fetches the status once and publishes it to everybody. Dropped if a newer one is pushed in the
   * meantime, or if the player has left the game; a failure is ignored, as the next push or fetch brings the state.
   */
  refresh(): Observable<RoundStatusDto> {
    const gameId = this.stateService.getGameId();
    return this.gameService.getRoundStatus(gameId).pipe(
      takeUntil(this.pushed),
      filter(() => this.stateService.getGameId() === gameId),
      tap(status => this.onStatus(status)),
      catchError(() => EMPTY)
    );
  }

  /**
   * Keeps fetching the status while subscribed. For the screens on which players only wait and that
   * send no other request, so that they do not get stuck where the socket cannot connect.
   */
  keepFresh(): Observable<RoundStatusDto> {
    return timer(0, REFRESH_INTERVAL_MS).pipe(exhaustMap(() => this.refresh()));
  }

  /** Whether this player is the host according to the given status. */
  isHost(status: RoundStatusDto | null): boolean {
    return !!status?.hostId && status.hostId === this.stateService.getPlayerId();
  }

  /** Host only: adds one round to a game in its last round. */
  extendGame(): Promise<void> {
    return this.runAsHost(this.gameService.extendGame(this.stateService.getGameId()));
  }

  /** Host only: ends the game for everybody. */
  endGame(): Promise<void> {
    return this.runAsHost(this.gameService.endGame(this.stateService.getGameId()));
  }

  /** Host only: takes everybody back to the lobby for another match. */
  restartGame(): Promise<void> {
    return this.runAsHost(this.gameService.restartGame(this.stateService.getGameId()));
  }

  /**
   * Runs a host's action. Its effect reaches everybody, the host included, through the status, which
   * is fetched as well in case the socket is down.
   */
  private async runAsHost(action: Observable<void>): Promise<void> {
    try {
      await firstValueFrom(action, { defaultValue: undefined });
    } catch (error) {
      if (!(error instanceof HttpErrorResponse) || !OVERTAKEN_STATUS.includes(error.status)) {
        this.notificationService.notify({
          kind: 'host-action-failed',
          message: this.languageService.t('game.hostActionError')
        });
      }
    }
    this.refresh().subscribe();
  }

  private onStatus(status: RoundStatusDto): void {
    this.status.next(status);
    const state = this.stateService.getCurrentState();
    if (status.gameEnded) {
      if (state !== GameState.GAME_ENDED) {
        this.stateService.setState(GameState.GAME_ENDED);
      }
    } else if (status.gameStarted === false) {
      if (state !== GameState.INITIALIZATION) {
        this.stateService.setState(GameState.INITIALIZATION);
      }
    } else if (state === GameState.GAME_ENDED) {
      // The next match has begun while this client was cut off.
      this.stateService.setState(GameState.REQUEST_NEW_ROUND);
    }
  }
}
