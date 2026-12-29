import { ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnDestroy, OnInit } from '@angular/core';
import { catchError, EMPTY, Subject, Subscription, switchMap, takeUntil, timer } from "rxjs";
import { LaughsDto, ResultDto, RoundDto, SelectionDto } from "@api";
import { GameService } from "../../../../service/game.service";
import { StateService } from "../../../../service/state.service";
import { WsService } from "../../../../service/ws.service";
import { getRevealProgress, saveRevealProgress } from "../../../../shared/reveal-progress";

const FIRST_ANSWER_DELAY_MS = 500;
const ANSWER_DELAY_MS = 1800;
/** All answers but the Sphinx's together take at most this long; with many players each gets less. */
const MAX_ANSWERS_MS = 10_000;
/** A longer pause before the climax, and time to take it in before the ranking follows. */
const SPHINX_DELAY_MS = 2000;
const RANKING_DELAY_MS = 1500;
/** After skipping, the "Continue" button must not appear under a finger that taps twice. */
const RANKING_DELAY_AFTER_SKIP_MS = 500;

/**
 * Reveals the answers of a finished round one by one, the least picked first and the Sphinx's as
 * the climax, and then the projected content (ranking and "Continue"). Runs on each client by
 * itself, from the results it already has.
 *
 * Also keeps the laughs up to date while the results are open.
 */
@Component({
  selector: 'www-answer-reveal',
  templateUrl: './answer-reveal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class AnswerRevealComponent implements OnInit, OnDestroy {
  @Input() round: RoundDto;
  @Input() result: ResultDto;
  @Input() prompt: string;

  sphinxAnswer: SelectionDto | undefined;

  /** The other answers, in the order they are revealed. */
  private others: SelectionDto[] = [];
  /** Steps shown so far: one per other answer, then the Sphinx's answer, then the ranking. */
  private step = 0;
  private nextStep = Subscription.EMPTY;
  private topic = '';

  private laughs: LaughsDto | undefined;
  /** What this player wants, shown at once, and what the backend has confirmed. */
  private readonly laughing = new Set<string>();
  private readonly confirmed = new Set<string>();
  private readonly sending = new Set<string>();

  private readonly destroy$ = new Subject<void>();

  constructor(private gameService: GameService,
              private stateService: StateService,
              private wsService: WsService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    this.sphinxAnswer = this.result.selections.find(selection => selection.sphinxResponse);
    this.others = this.result.selections
      .filter(selection => selection !== this.sphinxAnswer)
      .sort((a, b) => a.selectors.length - b.selectors.length);
    this.followLaughs();

    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    window.scrollTo({top: 0});
    this.show(reducedMotion ? this.lastStep : Math.min(getRevealProgress(this.round.id), this.lastStep));
  }

  ngOnDestroy(): void {
    this.nextStep.unsubscribe();
    this.wsService.unsubscribe(this.topic);
    this.destroy$.next();
    this.destroy$.complete();
  }

  /** The answers revealed so far without the Sphinx's, the latest on top where it is in view. */
  get revealedAnswers(): SelectionDto[] {
    return this.others.slice(0, this.step).reverse();
  }

  get sphinxRevealed(): boolean {
    return this.step > this.others.length;
  }

  get finished(): boolean {
    return this.step >= this.lastStep;
  }

  /** How well the Sphinx guessed the authors, or undefined if they did not try. */
  get guesses(): { name: string, correct: number, count: number } | undefined {
    const guesses = this.result.selections.flatMap(selection => selection.sphinxGuess ?? []);
    return guesses.length === 0 ? undefined : {
      name: this.round.sphinx?.playerName ?? 'Sphinx',
      correct: guesses.filter(guess => guess.correct).length,
      count: guesses.length
    };
  }

  /** Shows all answers at once; the ranking follows right after. */
  skip(): void {
    this.show(this.lastStep - 1, RANKING_DELAY_AFTER_SKIP_MS);
  }

  trackById(_: number, selection: SelectionDto): string {
    return selection.propositionId;
  }

  //region laughs
  laughCount(selection: SelectionDto): number {
    return this.laughs?.counts.find(laugh => laugh.propositionId === selection.propositionId)?.count ?? 0;
  }

  isLaughing(selection: SelectionDto): boolean {
    return this.laughing.has(selection.propositionId);
  }

  toggleLaugh(selection: SelectionDto): void {
    const id = selection.propositionId;
    toggle(this.laughing, id, !this.laughing.has(id));
    if (!this.sending.has(id)) {
      this.sendLaugh(id);
    }
  }

  /**
   * One request at a time per answer, so that quick taps cannot overtake each other. Not cancelled
   * when the player moves on: the laugh still counts.
   */
  private sendLaugh(id: string): void {
    const wanted = this.laughing.has(id);
    this.sending.add(id);
    this.gameService.setLaugh(this.round.id, id, wanted).subscribe({
      next: laughs => {
        this.sending.delete(id);
        toggle(this.confirmed, id, wanted);
        this.updateLaughs(laughs);
        if (this.laughing.has(id) !== wanted) {
          this.sendLaugh(id);
        }
      },
      error: () => {
        this.sending.delete(id);
        toggle(this.laughing, id, this.confirmed.has(id));
        this.cd.markForCheck();
      }
    });
  }

  private followLaughs(): void {
    this.laughs = this.result.laughs;
    this.result.selections.filter(selection => selection.laughedByMe).forEach(selection => {
      this.laughing.add(selection.propositionId);
      this.confirmed.add(selection.propositionId);
    });
    this.topic = '/topic/games/' + this.stateService.getGameId() + '/laughs';
    this.wsService.subscribe<LaughsDto>(this.topic, laughs => this.updateLaughs(laughs));
    // Messages sent while the socket was down are lost.
    this.wsService.getConnectedObservable().pipe(
      switchMap(() => this.gameService.getResultsForRound(this.round.id, true).pipe(catchError(() => EMPTY))),
      takeUntil(this.destroy$)
    ).subscribe(result => this.updateLaughs(result.laughs));
  }

  private updateLaughs(laughs: LaughsDto | undefined): void {
    // The topic is shared by the whole game: others may still be laughing about another round.
    if (laughs?.roundId === this.round.id && laughs.revision >= (this.laughs?.revision ?? 0)) {
      this.laughs = laughs;
    }
    this.cd.markForCheck();
  }
  //endregion

  private get lastStep(): number {
    return this.others.length + 2;
  }

  private show(step: number, nextDelay = this.delayAfter(step)): void {
    this.step = step;
    saveRevealProgress(this.round.id, step);
    this.nextStep.unsubscribe();
    if (this.sphinxRevealed && !this.finished) {
      // Whoever scrolled down to the other answers must not miss the climax.
      window.scrollTo({top: 0, behavior: 'smooth'});
    }
    if (!this.finished) {
      this.nextStep = timer(nextDelay).subscribe(() => this.show(step + 1));
    }
    this.cd.markForCheck();
  }

  private delayAfter(step: number): number {
    if (step > this.others.length) {
      return RANKING_DELAY_MS;
    }
    if (step === this.others.length) {
      return SPHINX_DELAY_MS;
    }
    return step === 0 ? FIRST_ANSWER_DELAY_MS : Math.min(ANSWER_DELAY_MS, MAX_ANSWERS_MS / this.others.length);
  }
}

function toggle(set: Set<string>, id: string, present: boolean): void {
  if (present) {
    set.add(id);
  } else {
    set.delete(id);
  }
}
