import { ChangeDetectionStrategy, Component, Input } from '@angular/core';
import { RoundStatusDto } from "@api";
import { GameStatusService } from "../../../service/game-status.service";
import { LanguageService } from "../../../service/language.service";
import { LoadingService } from "../../../service/loading.service";

/**
 * Bar above a running game: how far it has got, a notice in the last round, and what the host can do
 * about it. Stays above the waiting overlay, so that the host can act at any time.
 */
@Component({
  selector: 'www-game-progress',
  templateUrl: './game-progress.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class GameProgressComponent {
  /**
   * Number of the round this player is looking at. The game may be one ahead of it, when others
   * have continued already; without it, the game's own number is shown.
   */
  @Input() roundNumber?: number;
  /** Set where the results screen offers the host to extend the game itself. */
  @Input() extensionOfferedElsewhere = false;

  readonly status$ = this.gameStatusService.getStatusObservable();
  readonly isLoading$ = this.loadingService.getIsLoadingObservable();

  constructor(private gameStatusService: GameStatusService,
              private loadingService: LoadingService,
              private languageService: LanguageService) {
  }

  numberShown(status: RoundStatusDto): number {
    return this.roundNumber || status.roundNumber || 0;
  }

  isLastRound(status: RoundStatusDto): boolean {
    return this.numberShown(status) > 0 && this.numberShown(status) >= (status.numberOfRounds ?? Infinity);
  }

  isHost(status: RoundStatusDto): boolean {
    return this.gameStatusService.isHost(status);
  }

  canExtend(status: RoundStatusDto): boolean {
    return this.isHost(status) && !(this.extensionOfferedElsewhere && status.extensionRemainingMs != null);
  }

  extendGame(): void {
    this.gameStatusService.extendGame();
  }

  /** Ends the game for everybody after the host confirmed it, since it cannot be undone. */
  endGame(): void {
    if (window.confirm(this.languageService.t('game.confirmEnd'))) {
      this.gameStatusService.endGame();
    }
  }
}
