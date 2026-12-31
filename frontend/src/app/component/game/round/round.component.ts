import { ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnDestroy, OnInit } from '@angular/core';
import { StateService } from "../../../service/state.service";
import { GameService } from "../../../service/game.service";
import { GameStatusService } from "../../../service/game-status.service";
import { AuthorGuessDto, PropositionSelectionDto, PropositionSubmissionDto, RoundDto, RoundStatusDto } from "@api";
import { GameState } from "../../../model/game-state";
import { Timed } from "../../../model/timed";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { catchError, EMPTY, filter, firstValueFrom, ignoreElements, merge, Observable, Subject, take, takeUntil } from "rxjs";
import { containsNonEmptyString, isNonEmptyString } from "../../../shared/util";
import { LanguageService } from "../../../service/language.service";
import { GameNotification, NotificationService } from "../../../service/notification.service";
import { TurnSignalService } from "../../../service/turn-signal.service";

/** The interceptor has already taken the player to the final screen then. */
function isGameEnded(error: unknown): boolean {
  return error instanceof HttpErrorResponse && error.status === HttpStatusCode.Gone;
}

/** Answers to a submission after which another attempt would be refused as well. */
const FINAL_STATUS: number[] = [
  HttpStatusCode.Forbidden, HttpStatusCode.NotFound, HttpStatusCode.Conflict, HttpStatusCode.Gone
];

function canTryAgain(error: unknown): boolean {
  return !(error instanceof HttpErrorResponse && FINAL_STATUS.includes(error.status));
}

@Component({
  selector: 'www-round',
  templateUrl: './round.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class RoundComponent implements OnInit, OnDestroy {

  @Input() round: Timed<RoundDto>;
  GameState = GameState;

  propositionSelectionDto$: Observable<Timed<PropositionSelectionDto>>;
  stateObservable$: Observable<GameState>;
  /**
   * Until when the sphinx can still answer once the regular time is up, on this device's clock.
   * Kept as first reported, so the countdown does not start over with every update.
   */
  extraTimeDeadline?: number;

  private readonly destroy$ = new Subject<void>();
  /** A submission may take a while on a bad connection; the expiring timer must not repeat it. */
  private submitting = false;
  /** Guesses waiting to be saved; only the latest ones matter. */
  private unsavedGuesses: AuthorGuessDto[] | undefined;
  private savingGuesses = false;

  constructor(private stateService: StateService,
              private gameService: GameService,
              private notificationService: NotificationService,
              private languageService: LanguageService,
              private turnSignalService: TurnSignalService,
              private gameStatusService: GameStatusService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    this.stateObservable$ = this.stateService.getStateObservable();
    this.propositionSelectionDto$ = this.gameService.getAllPropositions(this.round.id).pipe(
      this.turnSignalService.afterWait(selection => this.canVote(selection)),
      catchError((error: HttpErrorResponse) => {
        this.leaveClosedRound(error);
        return EMPTY;
      })
    );
    this.stateService.setPrompt(this.round.prompt);

    // The sphinx cannot select a proposition, so advance them to the results automatically
    // once every active player has selected (instead of requiring a manual "Continue" click).
    if (this.isSphinx()) {
      this.stateObservable$.pipe(
        filter(state => state === GameState.SELECT_PROPOSITION),
        take(1),
        takeUntil(this.destroy$)
      ).subscribe(() => this.advanceSphinxWhenSelectionsComplete());
    }
    this.followStatusWhileWriting();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  async submitSelection(selectedPropositionId: string): Promise<void> {
    if (this.submitting) {
      return;
    }
    this.submitting = true;
    if (isNonEmptyString(selectedPropositionId)) {
      try {
        await firstValueFrom(this.gameService.submitPropositionSelection(this.round.id, selectedPropositionId));
      } catch (error) {
        // The round moves on either way, but the player must not be left believing their vote
        // counted when it never reached the backend.
        this.notifyNotSubmitted(error, {
          kind: 'selection-not-submitted',
          message: this.languageService.t('selection.sendError')
        });
      }
    }
    this.submitting = false;
    this.stateService.setState(GameState.SHOW_RESULTS_AND_RANKING);
  }

  async sendProposition(gapReplacements: string[]): Promise<void> {
    if (this.submitting) {
      return;
    }
    if (!containsNonEmptyString(gapReplacements) && this.isSphinx() && this.extraTimeDeadline === undefined) {
      // The time is up, but there is no vote without the sphinx: their extra time is about to start.
      return;
    }
    this.submitting = true;
    if (containsNonEmptyString(gapReplacements)) {
      try {
        await firstValueFrom(this.gameService.submitProposition(this.round.id, {
          gaps: gapReplacements
        } as PropositionSubmissionDto));
      } catch (error) {
        this.notifyNotSubmitted(error, {
          kind: 'proposition-not-submitted',
          message: this.languageService.t('proposition.sendError')
        });
        if (this.isSphinx() && canTryAgain(error)) {
          // Everybody depends on this answer, so the sphinx stays here with what they have typed.
          this.submitting = false;
          return;
        }
      }
    }
    this.submitting = false;
    this.stateService.setState(GameState.SELECT_PROPOSITION);
  }

  /**
   * Saves the Sphinx's guesses in the background, one request after the other so that an older one
   * cannot arrive last. They are only for fun: one that comes too late or fails is let go.
   */
  async saveGuesses(guesses: AuthorGuessDto[]): Promise<void> {
    this.unsavedGuesses = guesses;
    if (this.savingGuesses) {
      return;
    }
    this.savingGuesses = true;
    while (this.unsavedGuesses) {
      const next: AuthorGuessDto[] = this.unsavedGuesses;
      this.unsavedGuesses = undefined;
      await firstValueFrom(this.gameService.guessAuthors(this.round.id, next)).catch(() => undefined);
    }
    this.savingGuesses = false;
  }

  getCurrentPlayerId(): string {
    return this.stateService.getPlayerId();
  }

  /**
   * The answers can no longer be picked from: the round finished while this player was cut off.
   * Shows its results, or enters the current round if the game has already moved on.
   */
  private leaveClosedRound(error: HttpErrorResponse): void {
    if (isGameEnded(error)) {
      return;
    }
    this.stateService.setState(error.status === HttpStatusCode.Conflict
      ? GameState.SHOW_RESULTS_AND_RANKING
      : GameState.REQUEST_NEW_ROUND);
  }

  /** Once the game has ended, the final ranking says it all: the answer would not have counted. */
  private notifyNotSubmitted(error: unknown, notification: GameNotification): void {
    if (!isGameEnded(error)) {
      this.notificationService.notify(notification);
    }
  }

  /**
   * While the player is writing, watches for the round to go on without their answer, e.g. because the
   * sphinx has left, and for the extra time of the sphinx to start.
   */
  private followStatusWhileWriting(): void {
    const answered$ = this.stateObservable$.pipe(filter(state => state !== GameState.ENTER_PROPOSITION));
    merge(this.gameStatusService.getStatusObservable(), this.gameStatusService.keepFresh().pipe(ignoreElements())).pipe(
      takeUntil(merge(answered$, this.destroy$))
    ).subscribe(status => this.onStatusWhileWriting(status));
  }

  private onStatusWhileWriting(status: RoundStatusDto | null): void {
    if (this.submitting || status?.roundNumber === undefined || this.round.roundNumber === undefined
      || status.roundNumber < this.round.roundNumber) {
      return;
    }
    if (status.roundNumber > this.round.roundNumber || status.phase === RoundStatusDto.PhaseEnum.SELECTIONS
      || status.phase === RoundStatusDto.PhaseEnum.FINISHED) {
      // Loading the answers finds out whether to show the vote, the results or the next round.
      this.stateService.setState(GameState.SELECT_PROPOSITION);
    } else if (this.isSphinx() && status.extraTimeRemainingMs != null && this.extraTimeDeadline === undefined) {
      this.extraTimeDeadline = Date.now() + status.extraTimeRemainingMs;
      this.cd.markForCheck();
    }
  }

  /** The sphinx only watches, and a player whose own answer is the only one has nothing to pick. */
  private canVote(selection: PropositionSelectionDto): boolean {
    return !this.isSphinx() && selection.propositions.some(proposition => !proposition.readOnly);
  }

  private isSphinx(): boolean {
    return this.round.sphinx?.id === this.getCurrentPlayerId();
  }

  /**
   * Polls the results endpoint, which only succeeds once every active player has selected
   * (the polling interceptor retries while it returns 425 Too Early), then moves the sphinx
   * to the results view. Cancelled if the round component is destroyed first (e.g. the
   * selection timer advances the round).
   */
  private advanceSphinxWhenSelectionsComplete(): void {
    // Poll silently (no loading overlay) so the sphinx can read the answers while waiting.
    this.gameService.getResultsForRound(this.round.id, true).pipe(
      takeUntil(this.destroy$)
    ).subscribe({
      next: () => this.stateService.setState(GameState.SHOW_RESULTS_AND_RANKING),
      error: () => { /* leave the sphinx on the page; the selection timer is the backstop */ }
    });
  }
}
