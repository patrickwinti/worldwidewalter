import { ChangeDetectionStrategy, ChangeDetectorRef, Component, EventEmitter, OnInit, Output } from '@angular/core';
import { GameService } from "../../../service/game.service";
import { PlayerCredentialsDto, PlayerJoinRequestDto } from "@api";
import { InitializationState } from "../../../model/initialization-state";
import { firstValueFrom } from "rxjs";
import { StateService } from "../../../service/state.service";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { getJoinUrl, hasVisibleText, isNonEmptyString, normalizeGameId } from "../../../shared/util";
import { GAME_ID_LENGTH, MAX_NAME_LENGTH } from "../../../shared/settings";
import { TranslationKey } from "../../../i18n/en";
import { SessionService } from "../../../service/session.service";

@Component({
  selector: 'www-join',
  templateUrl: './join.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class JoinComponent implements OnInit {
  @Output() initializationStateEmitter = new EventEmitter<InitializationState>();
  gameIdIsReadOnly: boolean;
  playerName: string;
  joinGameId: string;
  errorKey: TranslationKey | null = null;
  isCopyButtonVisible: boolean;
  /** Joining twice would take a second seat. */
  private joining = false;

  constructor(private gameService: GameService,
              private stateService: StateService,
              private cd: ChangeDetectorRef,
              private sessionService: SessionService) {
  }

  get gameId(): string {
    return this.stateService.getGameId();
  }

  get canJoinGame(): boolean {
    return hasVisibleText(this.playerName) && isNonEmptyString(this.joinGameId) && this.joinGameId.length === GAME_ID_LENGTH;
  }

  ngOnInit(): void {
    this.playerName = this.stateService.getPlayerName();
    if (this.gameId !== '') {
      this.gameIdIsReadOnly = true;
      this.joinGameId = this.gameId;
      this.isCopyButtonVisible = true;

    } else {
      this.gameIdIsReadOnly = false;
      this.joinGameId = '';
      this.isCopyButtonVisible = false;
    }
  }

  /** Joins from the keyboard, which covers the button. Does nothing while the code or the name is missing. */
  joinOnEnter(event: Event): void {
    if ((event as KeyboardEvent).isComposing || !this.canJoinGame) {
      return;
    }
    // Closes the keyboard: an error appears below the field.
    (event.target as HTMLElement).blur();
    this.joinGame();
  }

  async joinGame() {
    if (this.joining) {
      return;
    }
    this.playerName = this.playerName.trim();
    this.joinGameId = normalizeGameId(this.joinGameId);

    if (hasVisibleText(this.playerName)) {
      this.joining = true;
      await firstValueFrom(this.gameService.joinGame({
          playerName: this.playerName
        } as PlayerJoinRequestDto,
        this.joinGameId))
        .then(
          (player: PlayerCredentialsDto) => {
            this.sessionService.start(this.joinGameId, player);
            this.initializationStateEmitter.emit(InitializationState.LOBBY);
            console.log('joining game: ' + this.joinGameId + 'with username: ' + this.playerName);
          },
          (error: HttpErrorResponse) => {
            if (error.status === HttpStatusCode.NotFound) {
              this.joinGameId = '';
              this.gameIdIsReadOnly = false;
              this.errorKey = 'join.notFound';
            } else if (error.status === HttpStatusCode.UnprocessableEntity) {
              this.errorKey = 'join.nameTaken';
            } else if (error.status === HttpStatusCode.Conflict) {
              this.errorKey = 'join.full';
            } else if (error.status === HttpStatusCode.TooManyRequests) {
              this.errorKey = 'common.tooManyRequests';
            } else {
              this.errorKey = 'common.unknownError';
            }
            this.cd.markForCheck();
          }
        )
        .finally(() => this.joining = false);
    }
  }

  returnToStart() {
    this.stateService.setGameId('');
    this.initializationStateEmitter.emit(InitializationState.WELCOME_PAGE);
  }

  getTextToBeCopied(): string {
    return getJoinUrl(this.gameId);
  }

  /** The browser may refuse to copy, and offers no clipboard at all over plain HTTP. */
  async copyLink(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.getTextToBeCopied());
    } catch {
      this.errorKey = 'join.copyFailed';
      this.cd.markForCheck();
    }
  }

  protected readonly MAX_NAME_LENGTH = MAX_NAME_LENGTH;
  protected readonly GAME_ID_LENGTH = GAME_ID_LENGTH;
}
