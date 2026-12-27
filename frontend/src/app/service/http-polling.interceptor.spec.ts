import { TestBed } from '@angular/core/testing';
import { HttpHandler, HttpHeaders, HttpRequest, HttpResponse } from "@angular/common/http";
import { of } from "rxjs";
import { HttpPollingInterceptor, PLAYER_TOKEN_HEADER } from "./http-polling.interceptor";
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
});
