import { ChangeDetectionStrategy, Component, Input, OnInit } from '@angular/core';
import { StateService } from "../../../service/state.service";
import { RankingDto, ResultDto, RoundDto } from "@api";
import { catchError, distinctUntilChanged, EMPTY, exhaustMap, map, Observable, timer } from "rxjs";
import { GameService } from "../../../service/game.service";
import { GameState } from "../../../model/game-state";
import { SessionService } from "../../../service/session.service";

const MISSING_PLAYERS_POLL_MS = 2000;

@Component({
  selector: 'www-result-container',
  templateUrl: './result-container.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class ResultContainerComponent implements OnInit {
  @Input() round: RoundDto;
  result$: Observable<ResultDto>;
  /**
   * How many players the next round still lacks; continuing is pointless until they are there.
   * Polled while the results are shown rather than pushed, so it also recovers from a lost socket.
   */
  missingPlayers$: Observable<number>;

  constructor(private stateService: StateService,
              private gameService: GameService,
              private sessionService: SessionService) {
  }

  ngOnInit(): void {
    this.result$ = this.gameService.getResultsForRound(this.round.id);
    this.missingPlayers$ = timer(0, MISSING_PLAYERS_POLL_MS).pipe(
      exhaustMap(() => this.gameService.getRoundStatus(this.gameId).pipe(catchError(() => EMPTY))),
      map(status => status.missingPlayers ?? 0),
      distinctUntilChanged()
    );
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
