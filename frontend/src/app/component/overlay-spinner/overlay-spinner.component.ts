import { ChangeDetectionStrategy, ChangeDetectorRef, Component, OnDestroy, OnInit } from '@angular/core';
import { distinctUntilChanged, firstValueFrom, Subscription } from "rxjs";
import { LoadingService } from "../../service/loading.service";
import { StateService } from "../../service/state.service";
import { GameService } from "../../service/game.service";
import { WsService } from "../../service/ws.service";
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
  displayText = LOADING_TEXT;
  progressText = '';

  private subscription = new Subscription();
  private waiting = false;
  private status: RoundStatusDto | null = null;
  private subscribedTopic = '';

  get gameId(): string {
    return this.stateService.getGameId();
  }

  constructor(private loadingService: LoadingService,
              private stateService: StateService,
              private gameService: GameService,
              private wsService: WsService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    // Only say "waiting for the others" when that is actually what is happening; an ordinary
    // request in flight is not the other players' fault.
    // The interceptor re-flags the wait on every 425 retry, i.e. once a second; only the
    // transitions matter here, otherwise every second would cost another status request.
    this.subscription.add(this.loadingService.getIsWaitingForPlayersObservable().pipe(
      distinctUntilChanged()
    ).subscribe(waiting => {
      this.waiting = waiting;
      if (waiting) {
        this.followRoundStatus();
      } else {
        // The names belong to the wait that just ended; keeping them would mislabel the next one.
        this.status = null;
      }
      this.updateTexts();
      this.cd.markForCheck();
    }));
  }

  ngOnDestroy(): void {
    if (this.subscribedTopic) {
      this.wsService.unsubscribe(this.subscribedTopic);
    }
    this.subscription.unsubscribe();
  }

  isJoiningGame(): boolean {
    return this.stateService.getCurrentState() == GameState.REQUEST_NEW_ROUND;
  }

  /**
   * Starts (or keeps) listening for what the current round is waiting for. The push subscription
   * carries later changes; the snapshot is fetched on every wait because a fresh subscription
   * only receives future messages, and because it keeps the text correct even if the socket is
   * not currently connected.
   */
  private followRoundStatus(): void {
    const gameId = this.stateService.getGameId();
    if (!isNonEmptyString(gameId)) {
      return;
    }
    this.subscribeToRoundTopic(gameId);
    firstValueFrom(this.gameService.getRoundStatus(gameId)).then(
      status => this.onRoundStatus(status),
      () => { /* ignore; a WebSocket update may still follow */ }
    );
  }

  /**
   * Subscribes on every wait, even to the same topic: a (re)connect of the WebSocket, e.g. when
   * resuming a game, drops all subscriptions, and WsService replaces a repeated one anyway.
   */
  private subscribeToRoundTopic(gameId: string): void {
    const topic = '/topic/games/' + gameId + '/round';
    if (this.subscribedTopic && this.subscribedTopic !== topic) {
      this.wsService.unsubscribe(this.subscribedTopic);
    }
    this.subscribedTopic = topic;
    this.wsService.subscribe<RoundStatusDto>(topic, status => this.onRoundStatus(status));
  }

  private onRoundStatus(status: RoundStatusDto): void {
    // A late answer must not put the names back up after the wait has already ended.
    if (!this.waiting) {
      return;
    }
    this.status = status;
    this.updateTexts();
    this.cd.markForCheck();
  }

  private updateTexts(): void {
    if (!this.waiting) {
      this.displayText = LOADING_TEXT;
      this.progressText = '';
      return;
    }
    const names = this.status?.waitingFor ?? [];
    this.displayText = names.length > 0
      ? `${leadFor(this.status?.phase, names.length)} ${formatNames(names)}`
      : WAITING_FOR_PLAYERS_TEXT;
    this.progressText = formatProgress(this.status);
  }
}

const LOADING_TEXT = 'Einen Moment…';
const WAITING_FOR_PLAYERS_TEXT = 'Warten auf andere Spieler:innen';
/** Beyond this the list stops being readable and turns into a count. */
const MAX_LISTED_NAMES = 3;

/**
 * Opening of the waiting text, so the overlay says what the others still owe rather than just
 * that they are missing.
 */
function leadFor(phase: RoundStatusDto.PhaseEnum | undefined, count: number): string {
  switch (phase) {
    case RoundStatusDto.PhaseEnum.PROPOSITIONS:
      return count === 1 ? 'Warten auf die Antwort von' : 'Warten auf die Antworten von';
    case RoundStatusDto.PhaseEnum.SELECTIONS:
      return 'Warten auf die Auswahl von';
    default:
      return 'Warten auf';
  }
}

function formatNames(names: string[]): string {
  if (names.length <= MAX_LISTED_NAMES) {
    if (names.length === 1) {
      return names[0];
    }
    return names.slice(0, -1).join(', ') + ' und ' + names[names.length - 1];
  }
  const shown = names.slice(0, MAX_LISTED_NAMES).join(', ');
  const rest = names.length - MAX_LISTED_NAMES;
  return `${shown} und ${rest} weitere`;
}

function formatProgress(status: RoundStatusDto | null): string {
  const expected = status?.expected ?? 0;
  const completed = status?.completed ?? 0;
  if (expected <= 0) {
    return '';
  }
  return `${completed} von ${expected}`;
}
