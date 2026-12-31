import { ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnDestroy, OnInit } from '@angular/core';
import { StateService } from "../../../service/state.service";
import { RankingDto, ResultDto, RoundDto, RoundStatusDto } from "@api";
import { Observable, Subscription } from "rxjs";
import { GameService } from "../../../service/game.service";
import { GameStatusService } from "../../../service/game-status.service";
import { GameState } from "../../../model/game-state";
import { SessionService } from "../../../service/session.service";
import { TranslationKey } from "../../../i18n/en";

@Component({
  selector: 'www-result-container',
  templateUrl: './result-container.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class ResultContainerComponent implements OnInit, OnDestroy {
  @Input() round: RoundDto;
  result$: Observable<ResultDto>;
  /** How many players the next round still lacks; continuing is pointless until they are there. */
  missingPlayers = 0;
  isHost = false;
  /** Tells a player still looking at the results that the others have gone on; undefined if they have not. */
  nextRoundNotice?: { key: TranslationKey, number: number };
  /**
   * Until when the host can still add a round, on this device's clock; set only once the last round
   * is over. Kept as first reported, so the countdown does not jump with every update.
   */
  extensionDeadline?: number;

  private subscription = new Subscription();

  constructor(private stateService: StateService,
              private gameService: GameService,
              private gameStatusService: GameStatusService,
              private sessionService: SessionService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    this.result$ = this.gameService.getResultsForRound(this.round.id);
    this.subscription.add(this.gameStatusService.getStatusObservable().subscribe(status => this.onStatus(status)));
    this.subscription.add(this.gameStatusService.keepFresh().subscribe());
  }

  ngOnDestroy(): void {
    this.subscription.unsubscribe();
  }

  private onStatus(status: RoundStatusDto | null): void {
    this.missingPlayers = status?.missingPlayers ?? 0;
    this.isHost = this.gameStatusService.isHost(status);
    this.nextRoundNotice = this.noticeFor(status);
    this.extensionDeadline = status?.extensionRemainingMs == null ? undefined
      : this.extensionDeadline ?? Date.now() + status.extensionRemainingMs;
    this.cd.markForCheck();
  }

  /**
   * The next round does not wait forever, but nobody is moved into it by themselves: a player who
   * has put the phone down would then keep everybody waiting for their answer.
   */
  private noticeFor(status: RoundStatusDto | null): { key: TranslationKey, number: number } | undefined {
    const number = status?.roundNumber;
    if (number === undefined || this.round?.roundNumber === undefined || number <= this.round.roundNumber
      || this.missingPlayers > 0) {
      return undefined;
    }
    if (status?.phase === RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS) {
      return { key: 'results.nextRoundWaiting', number };
    }
    return { key: status?.joinable ? 'results.nextRoundStarted' : 'results.nextRoundMissed', number };
  }

  extendGame(): void {
    this.gameStatusService.extendGame();
  }

  /** The regular end after the last round, so unlike cutting a game short it needs no confirmation. */
  showFinalRanking(): void {
    this.gameStatusService.endGame();
  }

  continue() {
    this.stateService.setState(GameState.REQUEST_NEW_ROUND);
  }

  sortRanking(ranking: RankingDto[]): RankingDto[] {
    return ranking.sort((a, b) => b.points - a.points);
  }

  leaveGame() {
    this.sessionService.leave();
  }

  get gameId(): string {
    return this.stateService.getGameId();
  }

  get prompt(): string {
    return this.stateService.getPrompt();
  }
}
