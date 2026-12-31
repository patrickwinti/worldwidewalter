import { NO_ERRORS_SCHEMA } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AppComponent } from './app.component';
import { GameState } from './model/game-state';
import { GameService } from './service/game.service';
import { StateService } from './service/state.service';
import { LanguageService } from './service/language.service';
import { SessionService } from './service/session.service';
import { getGameServiceMock, getStateServiceMock } from './testing/mock-services';

describe('AppComponent', () => {
  let fixture: ComponentFixture<AppComponent>;
  let gameService: jasmine.SpyObj<GameService>;
  let stateService: jasmine.SpyObj<StateService>;
  let sessionService: jasmine.SpyObj<SessionService>;

  const signedIn = (playerId: string, playerToken: string, gameId: string) => {
    stateService.getPlayerId.and.returnValue(playerId);
    stateService.getPlayerToken.and.returnValue(playerToken);
    stateService.getGameId.and.returnValue(gameId);
  };

  beforeEach(() => {
    gameService = getGameServiceMock();
    stateService = getStateServiceMock();
    sessionService = jasmine.createSpyObj<SessionService>('SessionService', ['getSavedSession', 'leave']);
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

  describe('join link', () => {
    const openLink = (urlGameId: string | null) => {
      spyOn(fixture.componentInstance, 'getParameterByName').and.returnValue(urlGameId);
      fixture.componentInstance.ngOnInit();
    };
    const remember = (gameId: string) => sessionService.getSavedSession.and.returnValue(
      {gameId, playerId: 'public-id', playerToken: 'secret-token', playerName: 'Ben'});

    it('offers to resume the remembered game even if the link is in lower case', () => {
      remember('ABCD');

      openLink(' abcd ');

      expect(fixture.componentInstance.joinWithId).toBeFalsy();
      expect(stateService.setGameId).not.toHaveBeenCalled();
    });

    it('joins another game with the code in upper case', () => {
      remember('WXYZ');

      openLink('abcd');

      expect(fixture.componentInstance.joinWithId).toBeTrue();
      expect(stateService.setGameId).toHaveBeenCalledOnceWith('ABCD');
    });

    describe('as the browser hands it over', () => {
      const original = window.location.href;
      const visit = (query: string) => {
        window.history.replaceState(null, '', query);
        fixture.componentInstance.ngOnInit();
      };

      afterEach(() => window.history.replaceState(null, '', original));

      it('reads the game code next to other parameters', () => {
        visit('?utm=x&gameId=abcd#top');

        expect(stateService.setGameId).toHaveBeenCalledOnceWith('ABCD');
      });

      for (const code of ['%', 'ABC', 'ABCDE', '']) {
        it(`opens the welcome page if the link is broken (${code || 'empty'})`, () => {
          visit('?gameId=' + code);

          expect(fixture.componentInstance.ready).toBeTrue();
          expect(fixture.componentInstance.joinWithId).toBeFalsy();
          expect(stateService.setGameId).not.toHaveBeenCalled();
        });
      }
    });

    it('opens the welcome page without a game code', () => {
      openLink(null);

      expect(fixture.componentInstance.joinWithId).toBeFalsy();
      expect(stateService.setGameId).not.toHaveBeenCalled();
    });
  });

  it('asks before leaving a running game, but not on the final screen', async () => {
    const confirm = spyOn(window, 'confirm').and.returnValue(false);
    stateService.getCurrentState.and.returnValue(GameState.ENTER_PROPOSITION);
    await fixture.componentInstance.leaveGame();
    expect(sessionService.leave).not.toHaveBeenCalled();

    stateService.getCurrentState.and.returnValue(GameState.GAME_ENDED);
    await fixture.componentInstance.leaveGame();
    expect(confirm).toHaveBeenCalledTimes(1);
    expect(sessionService.leave).toHaveBeenCalledTimes(1);
  });

  it('offers to leave as soon as the player has a seat, and asks without mentioning points in the lobby', async () => {
    const confirm = spyOn(window, 'confirm').and.returnValue(true);
    stateService.isInitializing.and.returnValue(true);
    stateService.getCurrentState.and.returnValue(GameState.INITIALIZATION);
    fixture.componentInstance.ready = true;
    signedIn('', '', 'ABCD');
    expect(fixture.componentInstance.hasSeat).toBeFalse();
    signedIn('public-id', 'secret-token', 'ABCD');
    expect(fixture.componentInstance.hasSeat).toBeTrue();
    expect(fixture.componentInstance.showGameChip).toBeFalse();

    await fixture.componentInstance.leaveGame();

    expect(confirm).toHaveBeenCalledOnceWith(TestBed.inject(LanguageService).t('app.confirmLeaveLobby'));
    expect(sessionService.leave).toHaveBeenCalledTimes(1);
  });

  describe('closing or reloading the page', () => {
    // Karma's own handler takes the event for a real reload and aborts the whole run.
    let karmaHandler: typeof window.onbeforeunload;
    const browserAsks = () => {
      const event = new Event('beforeunload', {cancelable: true});
      window.dispatchEvent(event);
      return event.defaultPrevented;
    };

    beforeEach(() => {
      karmaHandler = window.onbeforeunload;
      window.onbeforeunload = null;
      fixture.componentInstance.ready = true;
    });

    afterEach(() => window.onbeforeunload = karmaHandler);

    it('does not make the browser ask on the start page', () => {
      signedIn('', '', '');

      expect(browserAsks()).toBeFalse();
    });

    it('does not make the browser ask on the join page of a link, before the player has joined', () => {
      signedIn('', '', 'ABCD');

      expect(browserAsks()).toBeFalse();
    });

    it('makes the browser ask while the player has a seat in a game', () => {
      signedIn('public-id', 'secret-token', 'ABCD');

      expect(browserAsks()).toBeTrue();
    });
  });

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
