import { TestBed } from '@angular/core/testing';

import { StateService } from './state.service';

describe('StateService', () => {
  let service: StateService;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    service = TestBed.inject(StateService);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('keeps the public id and the secret token apart', () => {
    service.setPlayerId('public-id');
    service.setPlayerToken('secret-token');

    expect(service.getPlayerId()).toBe('public-id');
    expect(service.getPlayerToken()).toBe('secret-token');
  });
});
