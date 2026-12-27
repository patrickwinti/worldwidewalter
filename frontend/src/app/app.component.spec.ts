import { NO_ERRORS_SCHEMA } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AppComponent } from './app.component';
import { GameService } from './service/game.service';
import { StateService } from './service/state.service';
import { SessionService } from './service/session.service';
import { getGameServiceMock, getStateServiceMock } from './testing/mock-services';

describe('AppComponent', () => {
  let fixture: ComponentFixture<AppComponent>;
  let gameService: jasmine.SpyObj<GameService>;
  let stateService: jasmine.SpyObj<StateService>;

  const signedIn = (playerId: string, playerToken: string, gameId: string) => {
    stateService.getPlayerId.and.returnValue(playerId);
    stateService.getPlayerToken.and.returnValue(playerToken);
    stateService.getGameId.and.returnValue(gameId);
  };

  beforeEach(() => {
    gameService = getGameServiceMock();
    stateService = getStateServiceMock();
    const sessionService = jasmine.createSpyObj<SessionService>('SessionService', ['getSavedSession', 'leave']);
    sessionService.getSavedSession.and.returnValue(null);
    TestBed.configureTestingModule({
      declarations: [AppComponent],
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: StateService, useValue: stateService},
        {provide: SessionService, useValue: sessionService}
      ],
      // The child components are not under test here.
      schemas: [NO_ERRORS_SCHEMA]
    });
    fixture = TestBed.createComponent(AppComponent);
  });

  afterEach(() => fixture.destroy());

  it('marks the player absent with their token when the page is hidden for good', () => {
    signedIn('public-id', 'secret-token', 'ABCD');

    window.dispatchEvent(new PageTransitionEvent('pagehide', {persisted: false}));

    expect(gameService.markAbsentAfterDestruction).toHaveBeenCalledOnceWith('public-id', 'secret-token', 'ABCD');
  });

  it('sends nothing on pagehide without a seat', () => {
    signedIn('', '', '');

    window.dispatchEvent(new PageTransitionEvent('pagehide'));

    expect(gameService.markAbsentAfterDestruction).not.toHaveBeenCalled();
  });

  it('sends nothing on pagehide without a token, as the backend would refuse it', () => {
    signedIn('public-id', '', 'ABCD');

    window.dispatchEvent(new PageTransitionEvent('pagehide'));

    expect(gameService.markAbsentAfterDestruction).not.toHaveBeenCalled();
  });

  it('no longer relies on the unload event, which Chromium blocks', () => {
    signedIn('public-id', 'secret-token', 'ABCD');

    window.dispatchEvent(new Event('unload'));

    expect(gameService.markAbsentAfterDestruction).not.toHaveBeenCalled();
  });

  it('does not mark a merely backgrounded tab absent', () => {
    signedIn('public-id', 'secret-token', 'ABCD');

    document.dispatchEvent(new Event('visibilitychange'));

    expect(gameService.markAbsentAfterDestruction).not.toHaveBeenCalled();
  });
});
