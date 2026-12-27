import { ChangeDetectionStrategy, ChangeDetectorRef, Component, EventEmitter, OnInit, Output } from '@angular/core';
import { GameService } from "../../../service/game.service";
import { InitializationState } from "../../../model/initialization-state";
import { firstValueFrom } from "rxjs";
import { StateService } from "../../../service/state.service";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { isNonEmptyString } from "../../../shared/util";
import { MAX_INPUT_LENGTH } from "../../../shared/settings";
import { LanguageService } from "../../../service/language.service";
import { SavedSession, SessionService } from "../../../service/session.service";

@Component({
  selector: 'www-welcome',
  templateUrl: './welcome.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class WelcomeComponent implements OnInit {
  @Output() initializationStateEmitter = new EventEmitter<InitializationState>()
  playerName = '';
  error = false;
  /** A game this browser is still part of, offered to resume. */
  savedSession: SavedSession | null = null;
  resumeError = false;

  constructor(private gameService: GameService,
              private stateService: StateService,
              private sessionService: SessionService,
              private languageService: LanguageService,
              private cd: ChangeDetectorRef) {
  }

  /**
   * Offers to resume a remembered game, provided it still exists and has not ended. A game that
   * is gone is forgotten silently.
   */
  ngOnInit(): void {
    const saved = this.sessionService.getSavedSession();
    if (!saved) {
      return;
    }
    if (isNonEmptyString(saved.playerName)) {
      this.playerName = saved.playerName;
    }
    firstValueFrom(this.gameService.getLobby(saved.gameId)).then(
      (lobby) => {
        if (lobby.ended) {
          this.sessionService.forget();
        } else {
          this.savedSession = saved;
        }
        this.cd.markForCheck();
      },
      (error: HttpErrorResponse) => {
        if (error.status === HttpStatusCode.NotFound) {
          this.sessionService.forget();
        }
      }
    );
  }

  get canCreateGame(): boolean {
    return isNonEmptyString(this.playerName);
  }

  /**
   * Creates a new game in the current language with the entered name as the host, opens the WebSocket connection and
   * moves to the lobby.
   */
  async requestNewGame() {
    const name = this.playerName.trim();
    if (!isNonEmptyString(name)) {
      return;
    }
    await firstValueFrom(this.gameService.requestNewGame(name, this.languageService.language())).then(
      (created) => {
        this.sessionService.start(created.gameId, created.host);
        this.initializationStateEmitter.emit(InitializationState.LOBBY);
      },
      (error: HttpErrorResponse) => {
        this.error = true;
        this.cd.markForCheck();
        console.log('error occurred: ' + error.message);
      }
    );
  }

  /**
   * Returns to the remembered game: the lobby if it has not been started yet, the game otherwise.
   */
  async resumeGame() {
    if (!this.savedSession) {
      return;
    }
    try {
      const started = await this.sessionService.resume(this.savedSession);
      this.initializationStateEmitter.emit(started ? InitializationState.DONE : InitializationState.LOBBY);
    } catch {
      this.savedSession = null;
      this.resumeError = true;
      this.cd.markForCheck();
    }
  }

  /**
   * Leaves the remembered game for good, so it is no longer offered.
   */
  async leaveSavedGame() {
    await this.sessionService.leave();
    this.savedSession = null;
    this.cd.markForCheck();
  }

  goToJoinPage() {
    // Carry the entered name over to the join screen so it is pre-filled there.
    this.stateService.setPlayerName(this.playerName.trim());
    this.initializationStateEmitter.emit(InitializationState.JOIN_GAME);
  }

  protected readonly MAX_INPUT_LENGTH = MAX_INPUT_LENGTH;
}
