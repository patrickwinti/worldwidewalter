import { ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnDestroy, OnInit } from '@angular/core';
import { StateService } from "../../../service/state.service";
import { RankingDto, ResultDto, RoundDto, RoundStatusDto } from "@api";
import { Observable, Subscription } from "rxjs";
import { GameService } from "../../../service/game.service";
import { GameStatusService } from "../../../service/game-status.service";
import { GameState } from "../../../model/game-state";
import { SessionService } from "../../../service/session.service";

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
    this.extensionDeadline = status?.extensionRemainingMs == null ? undefined
      : this.extensionDeadline ?? Date.now() + status.extensionRemainingMs;
    this.cd.markForCheck();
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

  /**
   * The words the Sphinx filled in, or undefined if the Sphinx gave no answer in this round.
   */
  getSphinxProposition(result: ResultDto): string[] | undefined {
    return result.selections.find(selection => selection.sphinxResponse)?.gaps;
  }
}
