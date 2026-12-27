import { ChangeDetectionStrategy, Component, Input, OnInit } from '@angular/core';
import { StateService } from "../../../service/state.service";
import { RankingDto, ResultDto, RoundDto } from "@api";
import { Observable } from "rxjs";
import { GameService } from "../../../service/game.service";
import { GameState } from "../../../model/game-state";
import { SessionService } from "../../../service/session.service";

@Component({
  selector: 'www-result-container',
  templateUrl: './result-container.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class ResultContainerComponent implements OnInit {
  @Input() round: RoundDto;
  result$: Observable<ResultDto>;

  constructor(private stateService: StateService,
              private gameService: GameService,
              private sessionService: SessionService) {
  }

  ngOnInit(): void {
    this.result$ = this.gameService.getResultsForRound(this.round.id);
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
