import { Component, OnDestroy, OnInit, ChangeDetectionStrategy } from '@angular/core';
import { GameState } from "../../model/game-state";
import { StateService } from "../../service/state.service";
import { catchError, Observable, Subscription, switchMap, tap, throwError } from "rxjs";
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
    this.getRoundObservable();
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

  private getRoundObservable(): void {
    this.httpErr = null;
    this.round$ = this.gameService.enterRound(this.stateService.getGameId()).pipe(
      switchMap(() => {
        return this.gameService.getRound(this.stateService.getGameId()).pipe(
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
