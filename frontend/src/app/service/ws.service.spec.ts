import { TestBed } from '@angular/core/testing';
import { Client, IFrame } from '@stomp/stompjs';
import { WsService } from './ws.service';
import { AppConfigService } from './app-config.service';
import { getAppConfigServiceMock } from '../testing/mock-services';

describe('WsService', () => {
  let service: WsService;

  beforeEach(() => {
    const appConfig = getAppConfigServiceMock();
    appConfig.getWsUrl.and.returnValue('ws://localhost/ws');
    TestBed.configureTestingModule({
      providers: [{provide: AppConfigService, useValue: appConfig}]
    });
    service = TestBed.inject(WsService);
    // Never open a real socket in a unit test.
    spyOn(Client.prototype, 'activate');
  });

  afterEach(() => service.disconnect());

  it('registers presence with the secret token, not the public player id', () => {
    const publish = spyOn(Client.prototype, 'publish');

    service.connect('ABCD', 'secret-token');
    const client = (service as unknown as { client: Client }).client;
    client.onConnect({} as IFrame);

    expect(publish).toHaveBeenCalledOnceWith({
      destination: '/app/presence/register',
      headers: {gameId: 'ABCD', playerToken: 'secret-token'}
    });
  });
});
