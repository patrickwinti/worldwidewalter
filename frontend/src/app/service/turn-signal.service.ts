import { Injectable } from '@angular/core';
import { defer, finalize, MonoTypeOperatorFunction, tap } from "rxjs";
import { LoadingService } from "./loading.service";

/** Length of the vibration in milliseconds: noticeable in the hand, not a ringing phone. */
export const TURN_VIBRATION_MS = 200;

/**
 * Vibrates the phone when it is the player's turn after they had to wait for others and may have
 * looked away. Does nothing where the browser has no vibration API, such as Safari on the iPhone.
 */
@Injectable({
  providedIn: 'root'
})
export class TurnSignalService {
  private waitedInLobby = false;

  constructor(private loadingService: LoadingService) {
  }

  /**
   * Remembers that the player waited in the lobby for the host to start. The first round may open
   * without any further wait, but it is still the end of one.
   */
  endLobbyWait(): void {
    this.waitedInLobby = true;
  }

  /**
   * Signals the player's turn when the request delivers it, once per request and only if the backend
   * held the request back for other players. A step that is already open, e.g. after a reload or
   * after the player's own tap, needs no signal, as the player is looking at the screen.
   *
   * @param isTurn whether the response asks the player to do something
   */
  afterWait<T>(isTurn: (response: T) => boolean): MonoTypeOperatorFunction<T> {
    return source => defer(() => {
      let waited = this.waitedInLobby;
      this.waitedInLobby = false;
      const waiting = this.loadingService.getIsWaitingForPlayersObservable()
        .subscribe(isWaiting => waited ||= isWaiting);
      return source.pipe(
        tap(response => {
          if (waited && isTurn(response)) {
            this.vibrate();
          }
          waited = false;
        }),
        finalize(() => waiting.unsubscribe())
      );
    });
  }

  private vibrate(): void {
    navigator.vibrate?.(TURN_VIBRATION_MS);
  }
}
