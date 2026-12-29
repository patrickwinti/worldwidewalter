import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import {
  HttpContext,
  HttpErrorResponse,
  HttpHandler,
  HttpHeaders,
  HttpRequest,
  HttpResponse,
  HttpStatusCode
} from "@angular/common/http";
import { defer, Observable, of, throwError } from "rxjs";
import {
  HttpPollingInterceptor,
  MAX_THROTTLED_RETRIES,
  PLAYER_TOKEN_HEADER,
  RETRY_UNREACHABLE,
  RETRY_WHEN_THROTTLED
} from "./http-polling.interceptor";
import { getLoadingServiceMock, getStateServiceMock } from "../testing/mock-services";
import { GameState } from "../model/game-state";
import { StateService } from "./state.service";
import { LoadingService } from "./loading.service";

describe('HttpPollingInterceptor', () => {
  let interceptor: HttpPollingInterceptor;
  let stateService: jasmine.SpyObj<StateService>;
  let handler: jasmine.SpyObj<HttpHandler>;

  beforeEach(() => {
    stateService = getStateServiceMock();
    handler = jasmine.createSpyObj<HttpHandler>('HttpHandler', ['handle']);
    handler.handle.and.returnValue(of(new HttpResponse()));
    TestBed.configureTestingModule({
      providers: [
        HttpPollingInterceptor,
        {provide: StateService, useValue: stateService},
        {provide: LoadingService, useValue: getLoadingServiceMock()}
      ]
    }).compileComponents();

    interceptor = TestBed.inject(HttpPollingInterceptor);
  });

  const sentRequest = (): HttpRequest<unknown> => handler.handle.calls.mostRecent().args[0];

  it('should be created', () => {
    expect(interceptor).toBeTruthy();
  });

  it('adds the current player\'s secret token', () => {
    stateService.getPlayerToken.and.returnValue('secret-token');

    interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/rounds'), handler).subscribe();

    expect(sentRequest().headers.get(PLAYER_TOKEN_HEADER)).toBe('secret-token');
    expect(sentRequest().headers.has('X-PLAYER-ID')).toBeFalse();
  });

  it('keeps a token the request already carries, e.g. when leaving a previous game', () => {
    stateService.getPlayerToken.and.returnValue('current-token');
    const request = new HttpRequest('DELETE', '/api/games/WXYZ/players/p1', null,
      {headers: new HttpHeaders({[PLAYER_TOKEN_HEADER]: 'previous-token'})});

    interceptor.intercept(request, handler).subscribe();

    expect(sentRequest().headers.get(PLAYER_TOKEN_HEADER)).toBe('previous-token');
  });

  it('takes the player to the final screen when any request learns that the game has ended', () => {
    handler.handle.and.returnValue(throwError(() => new HttpErrorResponse({status: HttpStatusCode.Gone})));
    const onError = jasmine.createSpy();

    interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/rounds'), handler).subscribe({error: onError});

    expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.GAME_ENDED);
    expect(onError).toHaveBeenCalled();
  });

  it('sends no token header before the player has one', () => {
    stateService.getPlayerToken.and.returnValue('');

    interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/lobby'), handler).subscribe();

    expect(sentRequest().headers.has(PLAYER_TOKEN_HEADER)).toBeFalse();
  });

  /** Fails with the given status twice, then succeeds. */
  const failTwiceWith = (status: number) => {
    let attempts = 0;
    handler.handle.and.returnValue(defer(() => ++attempts <= 2
      ? throwError(() => new HttpErrorResponse({status}))
      : of(new HttpResponse({status: 200}))));
    return () => attempts;
  };
  const persistent = () => new HttpRequest('GET', '/api/rounds/r1/propositions',
    {context: new HttpContext().set(RETRY_UNREACHABLE, true)});

  [0, 502, 503, 504].forEach(status =>
    it(`outlasts an unreachable backend (${status}) for a request that asks for it`, fakeAsync(() => {
      const attempts = failTwiceWith(status);
      const next = jasmine.createSpy('next');

      interceptor.intercept(persistent(), handler).subscribe(next);
      tick(2000);

      expect(attempts()).toBe(3);
      expect(next).toHaveBeenCalledTimes(1);
    })));

  it('does not repeat other requests when the backend is unreachable', () => {
    const attempts = failTwiceWith(0);
    const error = jasmine.createSpy('error');

    interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/lobby'), handler).subscribe({error});

    expect(attempts()).toBe(1);
    expect(error).toHaveBeenCalledTimes(1);
  });

  it('does not repeat a request the backend refused', () => {
    const attempts = failTwiceWith(409);
    const error = jasmine.createSpy('error');

    interceptor.intercept(persistent(), handler).subscribe({error});

    expect(attempts()).toBe(1);
    expect(error).toHaveBeenCalledTimes(1);
  });

  describe('on 429 Too Many Requests', () => {
    const throttled = (retryAfter?: string) => new HttpErrorResponse({
      status: HttpStatusCode.TooManyRequests,
      headers: retryAfter === undefined ? new HttpHeaders() : new HttpHeaders({'Retry-After': retryAfter})
    });

    /** How often the request has been sent: retry() subscribes to the handled request again. */
    let attempts: number;

    /** Answers with the given responses in turn, one per attempt; the last one repeats. */
    const answerWith = (...responses: (HttpErrorResponse | HttpResponse<unknown>)[]) => {
      attempts = 0;
      handler.handle.and.callFake(() => defer(() => {
        const response = responses[Math.min(attempts++, responses.length - 1)];
        return response instanceof HttpErrorResponse
          ? throwError(() => response)
          : of(response) as Observable<any>;
      }));
    };

    it('waits as long as Retry-After says, then tries again', fakeAsync(() => {
      answerWith(throttled('3'), new HttpResponse({status: 200}));
      let done = false;

      interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/rounds'), handler)
        .subscribe(() => done = true);

      tick(2999);
      expect(attempts).toBe(1);
      tick(1);
      expect(attempts).toBe(2);
      expect(done).toBeTrue();
    }));

    it('waits one second without a usable Retry-After, and at most 30 seconds', fakeAsync(() => {
      answerWith(throttled(), throttled('soon'), throttled('3600'), new HttpResponse({status: 200}));

      interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/rounds'), handler).subscribe();

      tick(1000);
      expect(attempts).toBe(2);
      tick(1000);
      expect(attempts).toBe(3);
      tick(29_999);
      expect(attempts).toBe(3);
      tick(1);
      expect(attempts).toBe(4);
    }));

    it('gives up after a bounded number of retries', fakeAsync(() => {
      answerWith(throttled('1'));
      let error: HttpErrorResponse | undefined;

      interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/rounds'), handler)
        .subscribe({error: e => error = e});
      tick(MAX_THROTTLED_RETRIES * 1000);

      expect(attempts).toBe(MAX_THROTTLED_RETRIES + 1);
      expect(error?.status).toBe(HttpStatusCode.TooManyRequests);
    }));

    it('counts only consecutive 429s, so a long poll survives occasional throttling', fakeAsync(() => {
      const tooEarly = new HttpErrorResponse({status: HttpStatusCode.TooEarly});
      const rounds = MAX_THROTTLED_RETRIES + 1;
      answerWith(...Array.from({length: rounds}, () => [throttled('1'), tooEarly]).flat(),
        new HttpResponse({status: 200}));
      let done = false;

      interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/rounds'), handler)
        .subscribe(() => done = true);
      tick(rounds * 2 * 1000);

      expect(done).toBeTrue();
    }));

    it('hands the 429 straight to the caller when the request opted out', fakeAsync(() => {
      answerWith(throttled('5'));
      let error: HttpErrorResponse | undefined;
      const request = new HttpRequest('POST', '/api/games', {},
        {context: new HttpContext().set(RETRY_WHEN_THROTTLED, false)});

      interceptor.intercept(request, handler).subscribe({error: e => error = e});
      tick(10_000);

      expect(attempts).toBe(1);
      expect(error?.status).toBe(HttpStatusCode.TooManyRequests);
    }));

    it('does not retry a 503', fakeAsync(() => {
      answerWith(new HttpErrorResponse({status: HttpStatusCode.ServiceUnavailable}));
      let error: HttpErrorResponse | undefined;

      interceptor.intercept(new HttpRequest('GET', '/api/games/ABCD/rounds'), handler)
        .subscribe({error: e => error = e});
      tick(10_000);

      expect(attempts).toBe(1);
      expect(error?.status).toBe(HttpStatusCode.ServiceUnavailable);
    }));
  });
});
