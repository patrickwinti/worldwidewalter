import { ChangeDetectionStrategy, ChangeDetectorRef, Component, OnDestroy, OnInit } from '@angular/core';
import { distinctUntilChanged, Subscription } from "rxjs";
import { LoadingService } from "../../service/loading.service";
import { StateService } from "../../service/state.service";
import { GameStatusService } from "../../service/game-status.service";
import { LanguageService } from "../../service/language.service";
import { TranslationKey } from "../../i18n/en";
import { GameState } from "../../model/game-state";
import { isNonEmptyString } from "../../shared/util";
import { RoundStatusDto } from "@api";

@Component({
  selector: 'www-overlay-spinner',
  templateUrl: './overlay-spinner.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})

export class OverlaySpinnerComponent implements OnInit, OnDestroy {
  isLoading$ = this.loadingService.getIsLoadingObservable();

  private subscription = new Subscription();
  /** Whether it is the other players who hold things up, rather than a request in flight. */
  waiting = false;
  private status: RoundStatusDto | null = null;
  /** Number of the round that was already under way when this player asked to enter. */
  private missedRound: number | undefined;

  get gameId(): string {
    return this.stateService.getGameId();
  }

  constructor(private loadingService: LoadingService,
              private stateService: StateService,
              private gameStatusService: GameStatusService,
              private languageService: LanguageService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    this.subscription.add(this.gameStatusService.getStatusObservable().subscribe(status => this.onRoundStatus(status)));
    // Only say "waiting for the others" when that is actually what is happening; an ordinary
    // request in flight is not the other players' fault.
    // The interceptor re-flags the wait on every 425 retry, i.e. once a second; only the
    // transitions matter here, otherwise every second would cost another status request.
    this.subscription.add(this.loadingService.getIsWaitingForPlayersObservable().pipe(
      distinctUntilChanged()
    ).subscribe(waiting => {
      this.waiting = waiting;
      if (waiting) {
        this.refreshStatus();
      } else {
        // The names belong to the wait that just ended; keeping them would mislabel the next one.
        this.status = null;
        this.missedRound = undefined;
      }
      this.cd.markForCheck();
    }));
  }

  ngOnDestroy(): void {
    this.subscription.unsubscribe();
  }

  isJoiningGame(): boolean {
    return this.stateService.getCurrentState() == GameState.REQUEST_NEW_ROUND;
  }

  /**
   * Fetches the status at the start of every wait, which keeps the text correct even if the socket
   * is not connected; {@link GameStatusService} delivers the later changes.
   */
  private refreshStatus(): void {
    if (isNonEmptyString(this.stateService.getGameId())) {
      this.gameStatusService.refresh().subscribe();
    }
  }

  private onRoundStatus(status: RoundStatusDto | null): void {
    // A late answer must not put the names back up after the wait has already ended.
    if (!this.waiting) {
      return;
    }
    // Only the first status of a wait tells: a round this player has entered is announced as
    // running too, a moment before their own request learns about it.
    if (this.status === null && this.isJoiningGame() && status?.phase !== RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS) {
      this.missedRound = status?.roundNumber;
    }
    this.status = status;
    this.cd.markForCheck();
  }

  /** Players the next round lacks. Those who are left can still finish a running one. */
  private get missingPlayers(): number {
    return this.status?.phase === RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS ? this.status.missingPlayers ?? 0 : 0;
  }

  /** The last round is over; whoever was not part of it waits for the host's decision. */
  private get isExtensionPending(): boolean {
    return this.isJoiningGame() && this.status?.extensionRemainingMs != null;
  }

  /** The player came too late for the current round and gets into the next one by themselves. */
  private get isWaitingForNextRound(): boolean {
    return this.missedRound !== undefined && this.missedRound === this.status?.roundNumber;
  }

  get displayText(): string {
    if (!this.waiting) {
      return this.languageService.t('overlay.loading');
    }
    if (this.isExtensionPending) {
      return this.languageService.t('overlay.waitingForExtension');
    }
    if (this.isWaitingForNextRound) {
      return this.languageService.t('overlay.nextRound');
    }
    if (this.missingPlayers > 0) {
      return this.languageService.t(this.missingPlayers === 1 ? 'game.missingOne' : 'game.missingMany',
        { count: this.missingPlayers, code: this.gameId });
    }
    const names = this.status?.waitingFor ?? [];
    if (this.status?.extraTimeRemainingMs != null && names.length > 0) {
      return this.languageService.t('overlay.extraTime', { names: this.formatNames(names) });
    }
    return names.length > 0
      ? this.languageService.t(waitingKeyFor(this.status?.phase, names.length), { names: this.formatNames(names) })
      : this.languageService.t('overlay.waiting');
  }

  get progressText(): string {
    const expected = this.status?.expected ?? 0;
    if (!this.waiting || expected <= 0 || this.missingPlayers > 0 || this.isExtensionPending || this.isWaitingForNextRound) {
      return '';
    }
    return this.languageService.t('overlay.progress', { completed: this.status?.completed ?? 0, expected });
  }

  private formatNames(names: string[]): string {
    if (names.length === 1) {
      return names[0];
    }
    if (names.length <= MAX_LISTED_NAMES) {
      return this.languageService.t('overlay.namesAnd', {
        names: names.slice(0, -1).join(', '),
        last: names[names.length - 1]
      });
    }
    return this.languageService.t('overlay.namesMore', {
      names: names.slice(0, MAX_LISTED_NAMES).join(', '),
      count: names.length - MAX_LISTED_NAMES
    });
  }
}

/** Beyond this the list stops being readable and turns into a count. */
const MAX_LISTED_NAMES = 3;

/**
 * Text of the wait, so the overlay says what the others still owe rather than just that they are
 * missing.
 */
function waitingKeyFor(phase: RoundStatusDto.PhaseEnum | undefined, count: number): TranslationKey {
  switch (phase) {
    case RoundStatusDto.PhaseEnum.PROPOSITIONS:
      return count === 1 ? 'overlay.waitingForAnswerOne' : 'overlay.waitingForAnswerMany';
    case RoundStatusDto.PhaseEnum.SELECTIONS:
      return count === 1 ? 'overlay.waitingForPickOne' : 'overlay.waitingForPickMany';
    default:
      return 'overlay.waitingFor';
  }
}
