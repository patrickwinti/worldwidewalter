import { TestBed } from '@angular/core/testing';
import { GameService } from './game.service';
import { of, Subject } from "rxjs";
import { getAppConfigServiceMock, getStateServiceMock } from "../testing/mock-services";
import { AppInfoControllerService, CustomPromptControllerService, GameControllerService, RoundControllerService } from "@api";
import { StateService } from "./state.service";
import { AppConfigService } from "./app-config.service";
import { RETRY_UNREACHABLE, RETRY_WHEN_THROTTLED, SKIP_LOADING } from "./http-polling.interceptor";

describe('GameService', () => {
  let service: GameService;
  let gameApi: jasmine.SpyObj<GameControllerService>;
  let roundApi: jasmine.SpyObj<RoundControllerService>;
  let appInfoApi: jasmine.SpyObj<AppInfoControllerService>;
  let customPromptApi: jasmine.SpyObj<CustomPromptControllerService>;
  let stateService: jasmine.SpyObj<StateService>;
  let appConfigService: jasmine.SpyObj<AppConfigService>;

  beforeEach(() => {
    gameApi = jasmine.createSpyObj<GameControllerService>('GameControllerService',
      ['createGame', 'enterGame', 'startGame', 'leaveGame', 'rejoinGame', 'getLobby', 'enterRound', 'getRound']);
    roundApi = jasmine.createSpyObj<RoundControllerService>('RoundControllerService',
      ['getRoundResults', 'selectProposition', 'submitProposition', 'getAllPropositionForRound', 'addLaugh', 'removeLaugh', 'guessAuthors']);
    appInfoApi = jasmine.createSpyObj<AppInfoControllerService>('AppInfoControllerService', ['getVersion']);
    customPromptApi = jasmine.createSpyObj<CustomPromptControllerService>('CustomPromptControllerService',
      ['getCustomPrompts', 'addCustomPrompt', 'removeCustomPrompt']);
    stateService = getStateServiceMock();
    stateService.getPlayerId.and.returnValue('public-id');
    stateService.getPlayerToken.and.returnValue('secret-token');
    appConfigService = getAppConfigServiceMock();
    appConfigService.getBaseUrl.and.returnValue('/api');

    TestBed.configureTestingModule({
      providers: [
        { provide: GameControllerService, useValue: gameApi },
        { provide: RoundControllerService, useValue: roundApi },
        { provide: AppInfoControllerService, useValue: appInfoApi },
        { provide: CustomPromptControllerService, useValue: customPromptApi },
        { provide: StateService, useValue: stateService },
        { provide: AppConfigService, useValue: appConfigService }
      ]
    }).compileComponents();

    service = TestBed.inject(GameService);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should delegate requestNewGame to the generated GameControllerService', () => {
    gameApi.createGame.and.returnValue(of(undefined) as any);

    service.requestNewGame('Host', 'de', 'mixed', 7);

    expect(gameApi.createGame.calls.mostRecent().args[0]).toEqual({ playerName: 'Host', language: 'de', deck: 'mixed', numberOfRounds: 7 });
  });

  it('does not retry a throttled game creation, so the welcome page can explain it', () => {
    gameApi.createGame.and.returnValue(of(undefined) as any);

    service.requestNewGame('Host', 'de', 'standard', 7);

    const options = gameApi.createGame.calls.mostRecent().args[3] as any;
    expect(options.context.get(RETRY_WHEN_THROTTLED)).toBeFalse();
  });

  it('does not retry a throttled join, so the join page can explain it', () => {
    gameApi.enterGame.and.returnValue(of(undefined) as any);

    service.joinGame({ playerName: 'Maria' }, 'ABCD');

    expect(gameApi.enterGame.calls.mostRecent().args.slice(0, 2)).toEqual(['ABCD', { playerName: 'Maria' }]);
    const options = gameApi.enterGame.calls.mostRecent().args[4] as any;
    expect(options.context.get(RETRY_WHEN_THROTTLED)).toBeFalse();
  });

  it('keeps retrying throttled polls (the default)', () => {
    gameApi.getLobby.and.returnValue(of(undefined) as any);

    service.getLobby('ABCD');

    expect(gameApi.getLobby.calls.mostRecent().args.length).toBe(1);
  });

  it('refreshes the lobby in the background and outlasts a network drop', () => {
    gameApi.getLobby.and.returnValue(of(undefined) as any);

    service.refreshLobby('ABCD');

    const options = gameApi.getLobby.calls.mostRecent().args[3] as any;
    expect(options.context.get(SKIP_LOADING)).toBeTrue();
    expect(options.context.get(RETRY_UNREACHABLE)).toBeTrue();
  });

  it('loads, adds and removes own sentences with the secret token and without the spinner', () => {
    customPromptApi.getCustomPrompts.and.returnValue(of(undefined) as any);
    customPromptApi.addCustomPrompt.and.returnValue(of(undefined) as any);
    customPromptApi.removeCustomPrompt.and.returnValue(of(undefined) as any);

    service.getCustomPrompts('ABCD');
    service.addCustomPrompt('ABCD', 'I love WALTER');
    service.removeCustomPrompt('ABCD', 'prompt-1');

    const getArgs = customPromptApi.getCustomPrompts.calls.mostRecent().args as any[];
    const addArgs = customPromptApi.addCustomPrompt.calls.mostRecent().args as any[];
    const removeArgs = customPromptApi.removeCustomPrompt.calls.mostRecent().args as any[];
    expect(getArgs.slice(0, 2)).toEqual(['ABCD', 'secret-token']);
    expect(addArgs.slice(0, 3)).toEqual(['ABCD', 'secret-token', { text: 'I love WALTER' }]);
    expect(removeArgs.slice(0, 3)).toEqual(['ABCD', 'prompt-1', 'secret-token']);
    [getArgs, addArgs, removeArgs].forEach(args => expect(args.at(-1).context.get(SKIP_LOADING)).toBeTrue());
    // The form reports these two itself; only the list is loaded again until it arrives.
    [addArgs, removeArgs].forEach(args => expect(args.at(-1).context.get(RETRY_WHEN_THROTTLED)).toBeFalse());
    expect(getArgs.at(-1).context.get(RETRY_UNREACHABLE)).toBeTrue();
  });

  it('should load the version in the background, without the loading spinner', () => {
    appInfoApi.getVersion.and.returnValue(of({ version: '1.0.5', revision: 'abc1234' }) as any);

    service.getVersion().subscribe(version => expect(version.version).toBe('1.0.5'));

    const options = appInfoApi.getVersion.calls.mostRecent().args[2] as any;
    expect(options.context.get(SKIP_LOADING)).toBeTrue();
  });

  it('authenticates with the secret token, never with the public id', () => {
    gameApi.startGame.and.returnValue(of(undefined) as any);
    roundApi.selectProposition.and.returnValue(of(undefined) as any);

    service.startGame('ABCD');
    service.submitPropositionSelection('round-1', 'proposition-1');

    expect(gameApi.startGame).toHaveBeenCalledWith('ABCD', 'secret-token');
    expect(roundApi.selectProposition.calls.mostRecent().args.slice(0, 3))
      .toEqual(['round-1', 'proposition-1', 'secret-token']);
  });

  it('leaves and rejoins with the token it is given', () => {
    gameApi.leaveGame.and.returnValue(of(undefined) as any);
    gameApi.rejoinGame.and.returnValue(of(undefined) as any);

    service.leaveGame('old-id', 'WXYZ', 'old-token');
    service.rejoinGame('ABCD', 'public-id', 'secret-token');

    expect(gameApi.leaveGame).toHaveBeenCalledWith('WXYZ', 'old-id', 'old-token');
    expect(gameApi.rejoinGame).toHaveBeenCalledWith('ABCD', 'public-id', 'secret-token');
  });

  it('sends the token as the beacon body, not in the URL', () => {
    const beacon = spyOn(navigator, 'sendBeacon').and.returnValue(true);

    service.markAbsentAfterDestruction('public-id', 'secret-token', 'ABCD');

    expect(beacon).toHaveBeenCalledOnceWith('/api/games/ABCD/players/public-id/disconnect', 'secret-token');
  });

  it('lets every request of a running round outlast a network drop', () => {
    const calls: jasmine.Spy[] = [gameApi.enterRound, gameApi.getRound, roundApi.submitProposition,
      roundApi.getAllPropositionForRound, roundApi.selectProposition, roundApi.getRoundResults];
    calls.forEach(call => call.and.returnValue(of(undefined)));

    service.enterRound('ABCD');
    service.getRound('ABCD');
    service.submitProposition('r1', { gaps: ['a'] });
    service.getAllPropositions('r1');
    service.submitPropositionSelection('r1', 'p1');
    service.getResultsForRound('r1');

    calls.forEach(call => {
      const options = call.calls.mostRecent().args.at(-1);
      expect(options.context.get(RETRY_UNREACHABLE)).toBeTrue();
    });
  });

  describe('on a device whose clock is wrong', () => {
    // The backend's deadline is in 60 s; this device believes it is ten minutes later or earlier.
    const serverNow = Date.UTC(2026, 0, 1, 12, 0, 0);

    beforeEach(() => jasmine.clock().install());
    afterEach(() => jasmine.clock().uninstall());

    [10, -10].forEach(minutes => it(`gives the round and the selection their full time (${minutes} min off)`, () => {
      const deviceNow = serverNow + minutes * 60_000;
      jasmine.clock().mockDate(new Date(deviceNow));
      gameApi.getRound.and.returnValue(of({
        id: 'r1', endOfSubmissionsInUtc: '2026-01-01 12:01:00', submissionRemainingMs: 60_000
      }) as any);
      roundApi.getAllPropositionForRound.and.returnValue(of({
        roundId: 'r1', selectionSubmissionEndInUtc: '2026-01-01 12:01:00', selectionRemainingMs: 60_000
      }) as any);
      const deadlines: (number | undefined)[] = [];

      service.getRound('ABCD').subscribe(round => deadlines.push(round.deadline));
      service.getAllPropositions('r1').subscribe(selection => deadlines.push(selection.deadline));

      expect(deadlines).toEqual([deviceNow + 60_000, deviceNow + 60_000]);
    }));

    it('starts from the moment the response arrives, not the request', () => {
      jasmine.clock().mockDate(new Date(serverNow));
      const response = new Subject<any>();
      gameApi.getRound.and.returnValue(response as any);
      let deadline: number | undefined;
      service.getRound('ABCD').subscribe(round => deadline = round.deadline);

      jasmine.clock().tick(30_000);
      response.next({ id: 'r1', submissionRemainingMs: 60_000 });

      expect(deadline).toBe(serverNow + 90_000);
    });

    it('sets no deadline when the backend sends none', () => {
      gameApi.getRound.and.returnValue(of({ id: 'r1', submissionRemainingMs: null }) as any);
      let deadline: number | undefined = 1;

      service.getRound('ABCD').subscribe(round => deadline = round.deadline);

      expect(deadline).toBeUndefined();
    });
  });

  it('gives a laugh and takes it back in the background', () => {
    service.setLaugh('r1', 'p1', true);
    service.setLaugh('r1', 'p1', false);

    for (const call of [roundApi.addLaugh.calls.mostRecent(), roundApi.removeLaugh.calls.mostRecent()]) {
      expect(call.args.slice(0, 3)).toEqual(['r1', 'p1', 'secret-token']);
      expect((call.args[5] as any).context.get(SKIP_LOADING)).toBeTrue();
    }
  });

  it('saves the guesses of the Sphinx in the background', () => {
    const guesses = [{propositionId: 'p1', playerId: 'anna'}];

    service.guessAuthors('r1', guesses);

    const args = roundApi.guessAuthors.calls.mostRecent().args;
    expect(args.slice(0, 3)).toEqual(['r1', 'secret-token', {guesses}]);
    expect((args[5] as any).context.get(SKIP_LOADING)).toBeTrue();
  });
});
