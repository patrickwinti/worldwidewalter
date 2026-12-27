import { TestBed } from '@angular/core/testing';
import { GameService } from './game.service';
import { of } from "rxjs";
import { getStateServiceMock } from "../testing/mock-services";
import { AppInfoControllerService, GameControllerService, RoundControllerService } from "@api";
import { StateService } from "./state.service";
import { SKIP_LOADING } from "./http-polling.interceptor";

describe('GameService', () => {
  let service: GameService;
  const gameApi = jasmine.createSpyObj<GameControllerService>('GameControllerService', ['createGame']);
  const roundApi = jasmine.createSpyObj<RoundControllerService>('RoundControllerService', ['getRoundResults']);
  const appInfoApi = jasmine.createSpyObj<AppInfoControllerService>('AppInfoControllerService', ['getVersion']);
  const stateService = getStateServiceMock();

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        { provide: GameControllerService, useValue: gameApi },
        { provide: RoundControllerService, useValue: roundApi },
        { provide: AppInfoControllerService, useValue: appInfoApi },
        { provide: StateService, useValue: stateService }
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
});
