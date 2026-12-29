import {
  HttpContextToken,
  HttpErrorResponse,
  HttpEvent,
  HttpHandler,
  HttpInterceptor,
  HttpRequest,
  HttpResponse,
  HttpStatusCode
} from '@angular/common/http';
import { finalize, Observable, retry, timer } from 'rxjs';
import { StateService } from "./state.service";
import { GameState } from "../model/game-state";
import { Injectable } from "@angular/core";
import { LoadingService } from "./loading.service";

/**
 * Set on a request's HttpContext to suppress the loading overlay for that request while still
 * getting the 425 retry behaviour (used e.g. for the sphinx's background "everyone selected" poll,
 * so the answers stay readable instead of being hidden behind the spinner).
 */
export const SKIP_LOADING = new HttpContextToken<boolean>(() => false);

/**
 * Set on a request's HttpContext to keep retrying it while the backend cannot be reached. Without
 * it, one request lost in a short network drop would leave the player on a screen that waits for
 * an answer nobody is asking for any more. Only for requests that are safe to repeat.
 */
export const RETRY_UNREACHABLE = new HttpContextToken<boolean>(() => false);

/** No response at all, or a proxy answering on behalf of a backend that is not there. */
const UNREACHABLE_STATUS: number[] = [
  0, HttpStatusCode.BadGateway, HttpStatusCode.ServiceUnavailable, HttpStatusCode.GatewayTimeout
];

/**
 * Whether a request answered with 429 "Too Many Requests" is sent again once the backend's
 * Retry-After has passed. On by default: a poll or a game step that ran into the per-IP limit
 * (a big party behind one Wi-Fi) should just slow down. Creating and joining a game turn it off,
 * because the player started them and needs to be told why nothing happens.
 */
export const RETRY_WHEN_THROTTLED = new HttpContextToken<boolean>(() => true);

/**
 * At most this many 429 retries in a row, so a misconfigured limit cannot hang the game. A 425 in
 * between starts the count again: one long poll may run into the limit now and then for minutes.
 */
export const MAX_THROTTLED_RETRIES = 5;
/** Bounds for the Retry-After wait, in seconds; the backend normally asks for a few seconds. */
const MIN_THROTTLED_DELAY_S = 1;
const MAX_THROTTLED_DELAY_S = 30;

/** Carries the player's secret token, which authenticates every request (see api/openapi.yaml). */
export const PLAYER_TOKEN_HEADER = 'X-PLAYER-TOKEN';

@Injectable()
export class HttpPollingInterceptor implements HttpInterceptor {
  private activeRequests: number = 0;

  constructor(private stateService: StateService,
              private loadingService: LoadingService) {
  }

  intercept(request: HttpRequest<unknown>, next: HttpHandler): Observable<HttpEvent<unknown>> {

    const requestWithHeader = this.addPlayerTokenToHeader(request);
    const skipLoading = request.context.get(SKIP_LOADING);
    const retryUnreachable = request.context.get(RETRY_UNREACHABLE);
    const retryWhenThrottled = request.context.get(RETRY_WHEN_THROTTLED);
    let throttledRetries = 0;

    if (!skipLoading) {
      if (this.activeRequests === 0) {
        this.loadingService.startLoading();
      }
      this.activeRequests++;
    }

    return next.handle(requestWithHeader)
      .pipe(
        retry({
          delay: (response: HttpResponse<unknown> | HttpErrorResponse) => {
            if (response.status === HttpStatusCode.TooManyRequests && retryWhenThrottled
              && throttledRetries < MAX_THROTTLED_RETRIES) {
              throttledRetries++;
              return timer(this.throttledDelayMs(response));
            }
            throttledRetries = 0;
            return this.shouldRetry(response, skipLoading, retryUnreachable);
          }
        }),
        finalize(() => {
          if (!skipLoading) {
            this.activeRequests--;
            if (this.activeRequests === 0) {
              this.loadingService.stopLoading();
            }
          }
        })
      )
  }

  /**
   * "Too early" means the backend is waiting for the other players, not that something went
   * wrong: keep polling, and let the loading overlay say so instead of looking like a slow
   * request.
   */
  private shouldRetry(response: HttpResponse<unknown> | HttpErrorResponse, skipLoading: boolean,
                      retryUnreachable: boolean) {
    if (response.status === HttpStatusCode.TooEarly) {
      if (!skipLoading) {
        this.loadingService.setWaitingForPlayers(true);
      }
      return timer(1000);
    }
    if (retryUnreachable && UNREACHABLE_STATUS.includes(response.status)) {
      if (!skipLoading) {
        // The other players are not to blame for this wait.
        this.loadingService.setWaitingForPlayers(false);
      }
      return timer(1000);
    }
    if (response.status === HttpStatusCode.Gone) {
      // The game has ended. Any request of a round may be the first to learn that, if the message
      // about it got lost.
      this.stateService.setState(GameState.GAME_ENDED);
    }
    throw response;
  }

  /**
   * How long to wait after a 429: what the backend's Retry-After header says (in seconds),
   * bounded, or one second if the header is missing or unreadable.
   */
  private throttledDelayMs(response: HttpResponse<unknown> | HttpErrorResponse): number {
    const seconds = Number(response.headers?.get('Retry-After'));
    if (!Number.isFinite(seconds)) {
      return MIN_THROTTLED_DELAY_S * 1000;
    }
    return Math.min(MAX_THROTTLED_DELAY_S, Math.max(MIN_THROTTLED_DELAY_S, seconds)) * 1000;
  }

  /**
   * Adds the current player's secret token, unless the request already carries one: leaving a
   * previously remembered game sends that game's token, which must not be overwritten with the
   * current one.
   */
  private addPlayerTokenToHeader(request: HttpRequest<unknown>): HttpRequest<unknown> {
    const token = this.stateService.getPlayerToken();
    if (request.headers.has(PLAYER_TOKEN_HEADER) || !token) {
      return request;
    }
    return request.clone({
      headers: request.headers.set(PLAYER_TOKEN_HEADER, token)
    });
  }
}
