import { ChangeDetectionStrategy, ChangeDetectorRef, Component, EventEmitter, OnInit, Output } from '@angular/core';
import { GameService } from "../../../service/game.service";
import { InitializationState } from "../../../model/initialization-state";
import { firstValueFrom } from "rxjs";
import { StateService } from "../../../service/state.service";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { hasVisibleText, isNonEmptyString } from "../../../shared/util";
import { DEFAULT_ROUNDS, MAX_NAME_LENGTH, MAX_ROUNDS, MIN_ROUNDS } from "../../../shared/settings";
import { LanguageService } from "../../../service/language.service";
import { isSeatGone, SavedSession, SessionService } from "../../../service/session.service";
import { TranslationKey } from "../../../i18n/en";
import { Deck } from "../../../model/deck";

@Component({
  selector: 'www-welcome',
  templateUrl: './welcome.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class WelcomeComponent implements OnInit {
  @Output() initializationStateEmitter = new EventEmitter<InitializationState>()
  playerName = '';
  /** Which prompts the new game draws from. */
  deck: Deck = Deck.standard;
  readonly deckOptions: { deck: Deck, labelKey: TranslationKey, hintKey: TranslationKey }[] = [
    { deck: Deck.standard, labelKey: 'welcome.deckStandard', hintKey: 'welcome.deckStandardHint' },
    { deck: Deck.mixed, labelKey: 'welcome.deckMixed', hintKey: 'welcome.deckMixedHint' },
    { deck: Deck.dirty, labelKey: 'welcome.deckDirty', hintKey: 'welcome.deckDirtyHint' }
  ];
  /** How many rounds the new game lasts. */
  numberOfRounds = DEFAULT_ROUNDS;
  /** Why creating the game failed, if it did. */
  createErrorKey: TranslationKey | null = null;
  /** A game this browser is still part of, offered to resume. */
  savedSession: SavedSession | null = null;
  /** Why returning to the remembered game failed, if it did. */
  resumeErrorKey: TranslationKey | null = null;

  constructor(private gameService: GameService,
              private stateService: StateService,
              private sessionService: SessionService,
              private languageService: LanguageService,
              private cd: ChangeDetectorRef) {
  }

  /**
   * Offers to resume a remembered game, also one that has ended (to its final ranking), unless it no
   * longer exists: then it is forgotten silently. If the check itself fails, the game may well still
   * be there, so it is offered too.
   */
  ngOnInit(): void {
    const saved = this.sessionService.getSavedSession();
    if (!saved) {
      return;
    }
    if (isNonEmptyString(saved.playerName)) {
      // It may be from before names were limited.
      this.playerName = saved.playerName.slice(0, MAX_NAME_LENGTH);
    }
    firstValueFrom(this.gameService.getLobby(saved.gameId)).then(
      () => {
        this.savedSession = saved;
        this.cd.markForCheck();
      },
      (error: HttpErrorResponse) => {
        if (error.status === HttpStatusCode.NotFound) {
          this.sessionService.forget();
        } else {
          this.savedSession = saved;
        }
        this.cd.markForCheck();
      }
    );
  }

  /** Makes the new game longer or shorter, within the bounds the backend accepts. */
  changeRounds(by: number): void {
    this.numberOfRounds = Math.min(MAX_ROUNDS, Math.max(MIN_ROUNDS, this.numberOfRounds + by));
  }

  get canCreateGame(): boolean {
    return hasVisibleText(this.playerName);
  }

  /**
   * Creates a new game in the current language, with the chosen deck and length, with the entered name as the host, opens the
   * WebSocket connection and moves to the lobby.
   */
  async requestNewGame() {
    const name = this.playerName.trim();
    if (!hasVisibleText(name)) {
      return;
    }
    await firstValueFrom(this.gameService.requestNewGame(name, this.languageService.language(), this.deck,
      this.numberOfRounds)).then(
      (created) => {
        this.sessionService.start(created.gameId, created.host);
        this.initializationStateEmitter.emit(InitializationState.LOBBY);
      },
      (error: HttpErrorResponse) => {
        this.createErrorKey = WelcomeComponent.createErrorKeyFor(error);
        this.cd.markForCheck();
        console.log('error occurred: ' + error.message);
      }
    );
  }

  /**
   * A throttled request (429) and a full server (503) are temporary, so they get a message
   * that says to wait instead of the generic failure.
   */
  private static createErrorKeyFor(error: HttpErrorResponse): TranslationKey {
    switch (error.status) {
      case HttpStatusCode.TooManyRequests:
        return 'common.tooManyRequests';
      case HttpStatusCode.ServiceUnavailable:
        return 'common.serverFull';
      default:
        return 'welcome.createError';
    }
  }

  /**
   * Returns to the remembered game: the lobby if it has not been started yet, the game otherwise.
   * If that fails, the game stays on offer for another try unless the seat is gone.
   */
  async resumeGame() {
    if (!this.savedSession) {
      return;
    }
    this.resumeErrorKey = null;
    try {
      const started = await this.sessionService.resume(this.savedSession);
      this.initializationStateEmitter.emit(started ? InitializationState.DONE : InitializationState.LOBBY);
    } catch (error) {
      if (isSeatGone(error)) {
        this.savedSession = null;
        this.resumeErrorKey = 'welcome.resumeError';
      } else {
        this.resumeErrorKey = 'welcome.resumeRetry';
      }
      this.cd.markForCheck();
    }
  }

  /**
   * Leaves the remembered game for good, so it is no longer offered.
   */
  async leaveSavedGame() {
    this.resumeErrorKey = null;
    await this.sessionService.leave();
    this.savedSession = null;
    this.cd.markForCheck();
  }

  goToJoinPage() {
    // Carry the entered name over to the join screen so it is pre-filled there.
    this.stateService.setPlayerName(this.playerName.trim());
    this.initializationStateEmitter.emit(InitializationState.JOIN_GAME);
  }

  protected readonly MAX_NAME_LENGTH = MAX_NAME_LENGTH;
  protected readonly MIN_ROUNDS = MIN_ROUNDS;
  protected readonly MAX_ROUNDS = MAX_ROUNDS;
}
