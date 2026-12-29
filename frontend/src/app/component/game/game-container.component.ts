import { Component, OnDestroy, OnInit, ChangeDetectionStrategy } from '@angular/core';
import { GameState } from "../../model/game-state";
import { StateService } from "../../service/state.service";
import { catchError, identity, Observable, Subscription, switchMap, tap, throwError, timeout } from "rxjs";
import { RoundDto } from "@api";
import { Timed } from "../../model/timed";
import { GameService } from "../../service/game.service";
import { GameStatusService } from "../../service/game-status.service";
import { TurnSignalService } from "../../service/turn-signal.service";
import { HttpErrorResponse } from "@angular/common/http";

/** Where a player continues: at the start of a round, or after a reload wherever they left off. */
const STATE_FOR_NEXT_STEP: Record<RoundDto.NextStepEnum, GameState> = {
  [RoundDto.NextStepEnum.PROPOSE]: GameState.ENTER_PROPOSITION,
  [RoundDto.NextStepEnum.SELECT]: GameState.SELECT_PROPOSITION,
  [RoundDto.NextStepEnum.RESULTS]: GameState.SHOW_RESULTS_AND_RANKING,
};

/** See {@code getRoundObservable}. */
const RESUME_TIMEOUT_MS = 5000;

@Component({
  selector: 'www-game-container',
  templateUrl: './game-container.component.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  standalone: false,
})
export class GameContainerComponent implements OnInit, OnDestroy {
  gameState: GameState;
  GameState = GameState;
  round$: Observable<Timed<RoundDto>>;
  httpErr: HttpErrorResponse | null = null;

  private stateSubscription = new Subscription();

  constructor(private stateService: StateService,
              private gameService: GameService,
              private gameStatusService: GameStatusService,
              private turnSignalService: TurnSignalService) {
  }

  ngOnInit(): void {
    this.subscribeToGameState();
    this.getRoundObservable(true);
    this.gameStatusService.follow();
  }

  ngOnDestroy(): void {
    this.stateSubscription.unsubscribe();
    this.gameStatusService.stop();
  }

  private subscribeToGameState() {
    this.stateSubscription = this.stateService.getStateObservable()
      .subscribe(next => {
        if(next == GameState.REQUEST_NEW_ROUND) {
          this.getRound();
        }
        this.gameState = next;
      });
  }

  /**
   * Enters a round and waits for it to start.
   *
   * @param resume for the first round this page shows. After a reload that may be a finished one,
   *   whose results the player should still see. If the others start the next round in the very
   *   moment between the two requests, this player is in neither and would wait in vain; so after a
   *   while they just enter, which changes nothing for somebody who is in the round.
   */
  private getRoundObservable(resume = false): void {
    this.httpErr = null;
    const gameId = this.stateService.getGameId();
    this.round$ = this.gameService.enterRound(gameId, resume).pipe(
      switchMap(() => {
        return this.gameService.getRound(gameId).pipe(
          resume ? timeout({ first: RESUME_TIMEOUT_MS, with: () => this.enterAndGetRound(gameId) }) : identity,
          tap(round => {
            // Set here too: a player coming back to the results never sees the round screen.
            this.stateService.setPrompt(round.prompt);
            this.stateService.setState(STATE_FOR_NEXT_STEP[round.nextStep]);
          })
        );
      }),
      this.turnSignalService.afterWait(round => round.nextStep === RoundDto.NextStepEnum.PROPOSE),
      catchError((err: HttpErrorResponse) => {
        this.httpErr = err;
        return throwError(() => new Error(err.message));
      })
    )
  }

  private enterAndGetRound(gameId: string): Observable<Timed<RoundDto>> {
    return this.gameService.enterRound(gameId).pipe(switchMap(() => this.gameService.getRound(gameId)));
  }

  showRoundComponent(): boolean {
    return this.stateService.isInRound();
  }

  getRound() {
    this.getRoundObservable();
  }

  get playerName(): string {
    return this.stateService.getPlayerName();
  }

  get gameId(): string {
    return this.stateService.getGameId();
  }

  gameInfoAvailable(): boolean {
    return !(this.playerName === '' || this.gameId === '');
  }
}
