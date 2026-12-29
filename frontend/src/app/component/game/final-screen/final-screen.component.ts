import { ChangeDetectionStrategy, Component, OnDestroy, OnInit } from '@angular/core';
import { catchError, map, Observable, of, Subscription } from "rxjs";
import { AwardDto, RankingDto, RoundStatusDto } from "@api";
import { GameService } from "../../../service/game.service";
import { GameStatusService } from "../../../service/game-status.service";
import { LanguageService } from "../../../service/language.service";
import { SessionService } from "../../../service/session.service";
import { StateService } from "../../../service/state.service";

/** Shown to everybody once the game has ended: the final ranking, the awards and the way to another match. */
@Component({
  selector: 'www-final-screen',
  templateUrl: './final-screen.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class FinalScreenComponent implements OnInit, OnDestroy {
  readonly status$ = this.gameStatusService.getStatusObservable();
  /** Best player first; null if the ranking could not be loaded, e.g. because the game is gone. */
  ranking$: Observable<{ entries: RankingDto[] | null, awards?: AwardDto[] }>;

  private polling = new Subscription();

  constructor(private stateService: StateService,
              private gameService: GameService,
              private gameStatusService: GameStatusService,
              private sessionService: SessionService,
              private languageService: LanguageService) {
  }

  ngOnInit(): void {
    // Whoever had scrolled down in the results must not miss who won.
    window.scrollTo({ top: 0 });
    this.ranking$ = this.gameService.getResults(this.stateService.getGameId()).pipe(
      map(result => ({ entries: [...result.ranking].sort((a, b) => b.points - a.points), awards: result.awards })),
      catchError(() => of({ entries: null }))
    );
    this.polling = this.gameStatusService.keepFresh().subscribe();
  }

  ngOnDestroy(): void {
    this.polling.unsubscribe();
  }

  isHost(status: RoundStatusDto | null): boolean {
    return this.gameStatusService.isHost(status);
  }

  /** Who won; several names if they are tied, a note of its own if nobody scored. */
  winnerText(ranking: RankingDto[]): string {
    const best = ranking[0]?.points ?? 0;
    if (best <= 0) {
      return this.languageService.t('final.noWinner');
    }
    const names = ranking.filter(entry => entry.points === best).map(entry => entry.playerName);
    return names.length === 1
      ? this.languageService.t('final.winnerOne', { name: names[0] })
      : this.languageService.t('final.winnerMany', { names: names.slice(0, -1).join(', '), last: names[names.length - 1] });
  }

  playAgain(): void {
    this.gameStatusService.restartGame();
  }

  leaveGame(): void {
    this.sessionService.leave();
  }
}
