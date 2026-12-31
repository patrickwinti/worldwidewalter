import { ChangeDetectionStrategy, ChangeDetectorRef, Component, EventEmitter, OnDestroy, OnInit, Output } from '@angular/core';
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { GameService } from "../../../service/game.service";
import { StateService } from "../../../service/state.service";
import { WsService } from "../../../service/ws.service";
import { LanguageService } from "../../../service/language.service";
import { ShareService } from "../../../service/share.service";
import { TurnSignalService } from "../../../service/turn-signal.service";
import { NotificationService } from "../../../service/notification.service";
import { SessionService } from "../../../service/session.service";
import { InitializationState } from "../../../model/initialization-state";
import { LobbyDto, PlayerDto } from "@api";
import {
  catchError, EMPTY, firstValueFrom, map, mergeWith, Observable, startWith, Subject, Subscription, switchMap, takeUntil, timer
} from "rxjs";
import { avatarHue, initials } from "../../../shared/avatar";
import { getJoinUrl } from "../../../shared/util";
import { Deck } from "../../../model/deck";
import { TranslationKey } from "../../../i18n/en";

/** How often to check that the game still exists. Reading the lobby does not keep an idle game alive. */
const REFRESH_INTERVAL_MS = 10_000;

function isGameGone(error: unknown): boolean {
  return error instanceof HttpErrorResponse && error.status === HttpStatusCode.NotFound;
}

@Component({
  selector: 'www-lobby',
  templateUrl: './lobby.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class LobbyComponent implements OnInit, OnDestroy {
  @Output() initializationStateEmitter = new EventEmitter<InitializationState>();
  lobby: LobbyDto | null = null;
  private topic = '';
  private snapshots = new Subscription();
  private pushed = new Subject<void>();

  constructor(private gameService: GameService,
              private stateService: StateService,
              private wsService: WsService,
              private languageService: LanguageService,
              private shareService: ShareService,
              private turnSignalService: TurnSignalService,
              private notificationService: NotificationService,
              private sessionService: SessionService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    const gameId = this.stateService.getGameId();
    this.topic = '/topic/games/' + gameId + '/lobby';
    // Push updates as players join/leave and when the host starts.
    this.wsService.subscribe<LobbyDto>(this.topic, lobby => {
      this.pushed.next();
      this.onLobbyUpdate(lobby);
    });
    // A WebSocket subscription only receives future changes. So load a snapshot now, and again
    // each time the socket has (re)connected: the start may have been missed while it was down,
    // e.g. on a locked phone, and is not broadcast again. Nor is the removal of an idle game, so
    // ask now and then whether it is still there.
    this.snapshots = this.wsService.getConnectedObservable().pipe(
      mergeWith(timer(REFRESH_INTERVAL_MS, REFRESH_INTERVAL_MS)),
      map(() => this.gameService.refreshLobby(gameId)),
      startWith(this.gameService.getLobby(gameId)),
      switchMap(snapshot => this.untilPushed(snapshot))
    ).subscribe(lobby => this.onLobbyUpdate(lobby));
  }

  ngOnDestroy(): void {
    this.snapshots.unsubscribe();
    if (this.topic) {
      this.wsService.unsubscribe(this.topic);
    }
  }

  get gameId(): string {
    return this.stateService.getGameId();
  }

  /** Link behind both the QR code and the share icon. */
  get joinUrl(): string {
    return getJoinUrl(this.gameId);
  }

  get players(): PlayerDto[] {
    return this.lobby?.players ?? [];
  }

  /** Tells everybody, not only the host who chose it, if the deck is for adults. */
  get deckWarningKey(): TranslationKey | null {
    switch (this.lobby?.deck) {
      case Deck.mixed:
        return 'lobby.mixedDeck';
      case Deck.dirty:
        return 'lobby.dirtyDeck';
      default:
        return null;
    }
  }

  get isHost(): boolean {
    return !!this.lobby && this.lobby.hostId === this.stateService.getPlayerId();
  }

  get canStart(): boolean {
    return this.isHost && this.players.length >= (this.lobby?.minimumPlayers ?? Number.MAX_SAFE_INTEGER);
  }

  startGame(): void {
    firstValueFrom(this.gameService.startGame(this.gameId)).then(
      () => { /* transition happens for everyone via the "started" broadcast */ },
      (error: unknown) => {
        if (isGameGone(error)) {
          this.leaveVanishedGame();
          return;
        }
        // Only the answer may have got lost: then the broadcast has already moved everybody on.
        if (!this.lobby?.started) {
          this.notificationService.notify({
            kind: 'host-action-failed',
            message: this.languageService.t('game.hostActionError')
          });
        }
      }
    );
  }

  get minimumPlayers(): number {
    return this.lobby?.minimumPlayers ?? 0;
  }

  get missingPlayers(): number {
    return Math.max(0, this.minimumPlayers - this.players.length);
  }

  get emptySlots(): number[] {
    return Array.from({ length: this.missingPlayers }, (_, i) => i);
  }

  readonly initials = initials;
  readonly avatarHue = avatarHue;

  copied = false;

  copyLink(): void {
    navigator.clipboard?.writeText(this.joinUrl).then(
      () => {
        this.copied = true;
        this.cd.markForCheck();
        setTimeout(() => { this.copied = false; this.cd.markForCheck(); }, 2000);
      },
      () => { /* clipboard unavailable; the code is shown regardless */ }
    );
  }

  get canShare(): boolean {
    return this.shareService.canShare();
  }

  /**
   * Opens the share sheet of the device, which also offers to copy the link. Where there is none, or
   * it fails, the link is copied right away, so the tap does not go unanswered.
   */
  async shareLink(): Promise<void> {
    if (!this.canShare || !await this.shareService.shareGame(this.gameId)) {
      this.copyLink();
    }
  }

  /**
   * Drops a snapshot that is still loading when an update is pushed: the push may be newer, and
   * the live subscription delivers everything after it. A failed snapshot is ignored, as the next
   * push or snapshot brings the state, unless it says that there is no such game any more.
   */
  private untilPushed(snapshot: Observable<LobbyDto>): Observable<LobbyDto> {
    return snapshot.pipe(takeUntil(this.pushed), catchError((error: unknown) => {
      if (isGameGone(error)) {
        this.leaveVanishedGame();
      }
      return EMPTY;
    }));
  }

  /**
   * The backend no longer knows the game: nobody did anything for too long, or it was restarted. Staying
   * would show a code that nobody can join with, so the player is told and goes back to the start.
   */
  private leaveVanishedGame(): void {
    if (this.snapshots.closed) {
      // A late answer: the player has already moved on, perhaps into another game.
      return;
    }
    this.sessionService.forget();
    this.notificationService.notify({
      kind: 'game-gone',
      message: this.languageService.t('welcome.resumeError')
    });
    this.initializationStateEmitter.emit(InitializationState.WELCOME_PAGE);
  }

  private onLobbyUpdate(lobby: LobbyDto): void {
    const waited = this.lobby !== null;
    this.lobby = lobby;
    this.languageService.followGame(lobby.language);
    if (lobby.started) {
      // The host tapped start themselves, and whoever joins a running game never waited here.
      if (waited && !this.isHost) {
        this.turnSignalService.endLobbyWait();
      }
      this.initializationStateEmitter.emit(InitializationState.DONE);
    }
    this.cd.markForCheck();
  }
}
