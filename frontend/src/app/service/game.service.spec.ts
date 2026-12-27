import { TestBed } from '@angular/core/testing';
import { GameService } from './game.service';
import { of } from "rxjs";
import { getAppConfigServiceMock, getStateServiceMock } from "../testing/mock-services";
import { AppInfoControllerService, GameControllerService, RoundControllerService } from "@api";
import { StateService } from "./state.service";
import { AppConfigService } from "./app-config.service";
import { SKIP_LOADING } from "./http-polling.interceptor";

describe('GameService', () => {
  let service: GameService;
  let gameApi: jasmine.SpyObj<GameControllerService>;
  let roundApi: jasmine.SpyObj<RoundControllerService>;
  let appInfoApi: jasmine.SpyObj<AppInfoControllerService>;
  let stateService: jasmine.SpyObj<StateService>;
  let appConfigService: jasmine.SpyObj<AppConfigService>;

  beforeEach(() => {
    gameApi = jasmine.createSpyObj<GameControllerService>('GameControllerService',
      ['createGame', 'startGame', 'leaveGame', 'rejoinGame']);
    roundApi = jasmine.createSpyObj<RoundControllerService>('RoundControllerService',
      ['getRoundResults', 'selectProposition']);
    appInfoApi = jasmine.createSpyObj<AppInfoControllerService>('AppInfoControllerService', ['getVersion']);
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

    service.requestNewGame('Host', 'de');

    expect(gameApi.createGame).toHaveBeenCalledWith({ playerName: 'Host', language: 'de' });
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
    expect(roundApi.selectProposition).toHaveBeenCalledWith('round-1', 'proposition-1', 'secret-token');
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
});
