import { Component, HostListener, OnInit, ChangeDetectionStrategy } from '@angular/core';
import { StateService } from "./service/state.service";
import { GameState } from "./model/game-state";
import { GameService } from "./service/game.service";
import { SessionService } from "./service/session.service";
import { LanguageService } from "./service/language.service";
import { isNonEmptyString, normalizeGameId } from "./shared/util";

@Component({
  selector: 'www-root',
  templateUrl: './app.component.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  standalone: false,
})
export class AppComponent implements OnInit {
  title = 'www-ui';
  joinWithId: boolean;
  ready = false;

  @HostListener('window:beforeunload')
  beforeUnloadHandler() {
    return false;
  }

  /**
   * Marks the player absent when the page goes away: closed, reloaded or navigated off.
   *
   * <p>{@code pagehide} rather than {@code unload}: current Chromium blocks {@code unload}
   * listeners by permissions policy, so the Beacon never left the browser. {@code pagehide} also
   * fires when the page enters the back/forward cache; if it is restored from there, the STOMP
   * client reconnects and its presence registration marks the player connected again.
   *
   * <p>Deliberately not {@code visibilitychange}: a tab that is merely backgrounded keeps its
   * live WebSocket session, so the backend ignores the Beacon anyway, and if the OS later freezes
   * or kills the tab, the closed socket (or the missed heartbeats) marks the player disconnected.
   * Sending it on every tab switch would only add noise.
   */
  @HostListener('window:pagehide')
  pageHideHandler() {
    this.markAbsent();
  }

  constructor(private stateService: StateService,
              private gameService: GameService,
              private sessionService: SessionService,
              private languageService: LanguageService) {
  }

  startGame() {
    this.stateService.setState(GameState.REQUEST_NEW_ROUND);
  }

  gameIsInitializing(): boolean {
    return this.stateService.isInitializing();
  }

  get showGameChip(): boolean {
    return this.ready && !this.stateService.isInitializing() && isNonEmptyString(this.stateService.getGameId());
  }

  /** Whether the player is in a game they can leave, be it in the lobby, running or over. */
  get hasSeat(): boolean {
    return this.ready && isNonEmptyString(this.stateService.getGameId()) && isNonEmptyString(this.stateService.getPlayerId());
  }

  get gameId(): string {
    return this.stateService.getGameId();
  }

  /**
   * Tells the backend that this client is going away. Deliberately not a "leave": leaving
   * removes the player and their points, which would make the reload below fail and silently
   * throw the player out of a running game. Marking them absent keeps their seat, and the
   * disconnect grace period stops them from blocking the round in the meantime.
   */
  private markAbsent() {
    if (isNonEmptyString(this.stateService.getPlayerId()) && isNonEmptyString(this.stateService.getPlayerToken())
      && isNonEmptyString(this.stateService.getGameId())) {
      this.gameService.markAbsentAfterDestruction(
        this.stateService.getPlayerId(), this.stateService.getPlayerToken(), this.stateService.getGameId());
    }
  }

  ngOnInit(): void {
    const urlGameId = normalizeGameId(this.getParameterByName('gameId') ?? '');
    // A link to the game this browser is already part of offers to resume it on the welcome page
    // instead of asking to join it a second time.
    if (urlGameId !== '' && urlGameId !== this.sessionService.getSavedSession()?.gameId) {
      this.joinWithId = true;
      this.stateService.setGameId(urlGameId);
    }
    this.ready = true;
  }

  /**
   * Leaves the game. In the lobby and while it is running only after the player confirmed it, since it
   * removes their sentences or points; the final ranking keeps them.
   */
  async leaveGame(): Promise<void> {
    const question = this.stateService.isInitializing() ? 'app.confirmLeaveLobby' : 'app.confirmLeave';
    if (this.stateService.getCurrentState() === GameState.GAME_ENDED || window.confirm(this.languageService.t(question))) {
      await this.sessionService.leave();
    }
  }

  getParameterByName(name: any) {
    let url = window.location.href;
    name = name.replace(/[[]]/g, "\$&");
    var regex = new RegExp("[?&]" + name + "(=([^&#]*)|&|#|$)"),
      results = regex.exec(url);
    if (!results) return null;
    if (!results[2]) return '';
    return decodeURIComponent(results[2].replace('/+/g', " "));
  }
}
