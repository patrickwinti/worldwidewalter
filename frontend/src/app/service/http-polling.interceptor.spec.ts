import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { HttpContext, HttpErrorResponse, HttpHandler, HttpHeaders, HttpRequest, HttpResponse } from "@angular/common/http";
import { defer, of, throwError } from "rxjs";
import { HttpPollingInterceptor, PLAYER_TOKEN_HEADER, RETRY_UNREACHABLE } from "./http-polling.interceptor";
import { getLoadingServiceMock, getStateServiceMock } from "../testing/mock-services";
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
});
