import { TestBed } from '@angular/core/testing';

import { StateService } from './state.service';
import { GameState } from '../model/game-state';

describe('StateService', () => {
  let service: StateService;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    service = TestBed.inject(StateService);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('does not let a late answer take the player from the final screen back into the round', () => {
    service.setState(GameState.GAME_ENDED);

    service.setState(GameState.SHOW_RESULTS_AND_RANKING);
    expect(service.getCurrentState()).toBe(GameState.GAME_ENDED);

    service.setState(GameState.REQUEST_NEW_ROUND);
    expect(service.getCurrentState()).toBe(GameState.REQUEST_NEW_ROUND);
  });

  it('keeps the public id and the secret token apart', () => {
    service.setPlayerId('public-id');
    service.setPlayerToken('secret-token');

    expect(service.getPlayerId()).toBe('public-id');
    expect(service.getPlayerToken()).toBe('secret-token');
  });
});
