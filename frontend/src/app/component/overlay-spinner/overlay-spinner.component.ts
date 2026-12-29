import { ChangeDetectionStrategy, ChangeDetectorRef, Component, OnDestroy, OnInit } from '@angular/core';
import { distinctUntilChanged, firstValueFrom, Subscription } from "rxjs";
import { LoadingService } from "../../service/loading.service";
import { StateService } from "../../service/state.service";
import { GameService } from "../../service/game.service";
import { WsService } from "../../service/ws.service";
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
              private languageService: LanguageService,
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
    this.cd.markForCheck();
  }

  /** Players the next round lacks. Those who are left can still finish a running one. */
  private get missingPlayers(): number {
    return this.status?.phase === RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS ? this.status.missingPlayers ?? 0 : 0;
  }

  get displayText(): string {
    if (!this.waiting) {
      return this.languageService.t('overlay.loading');
    }
    if (this.missingPlayers > 0) {
      return this.languageService.t(this.missingPlayers === 1 ? 'game.missingOne' : 'game.missingMany',
        { count: this.missingPlayers, code: this.gameId });
    }
    const names = this.status?.waitingFor ?? [];
    return names.length > 0
      ? this.languageService.t(waitingKeyFor(this.status?.phase, names.length), { names: this.formatNames(names) })
      : this.languageService.t('overlay.waiting');
  }

  get progressText(): string {
    const expected = this.status?.expected ?? 0;
    if (!this.waiting || expected <= 0 || this.missingPlayers > 0) {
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
