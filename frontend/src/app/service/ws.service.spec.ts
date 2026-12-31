import { TestBed } from '@angular/core/testing';
import { Client, IFrame, IMessage } from '@stomp/stompjs';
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

  it('reports every (re)connect once the topics are subscribed', () => {
    spyOn(Client.prototype, 'publish');
    spyOnProperty(Client.prototype, 'connected').and.returnValue(true);
    const subscribe = spyOn(Client.prototype, 'subscribe').and.returnValue({id: '1', unsubscribe: () => {}});
    const subscribedBefore: number[] = [];
    service.getConnectedObservable().subscribe(() => subscribedBefore.push(subscribe.calls.count()));

    service.connect('ABCD', 'secret-token');
    const client = (service as unknown as { client: Client }).client;
    service.subscribe('/topic/games/ABCD/lobby', () => {});
    subscribe.calls.reset();
    expect(subscribedBefore).toEqual([]);

    client.onConnect({} as IFrame);
    client.onConnect({} as IFrame);

    expect(subscribedBefore).toEqual([1, 2]);
  });

  describe('messages still under way', () => {
    const topic = '/topic/games/ABCD/round';
    let deliver: (body: unknown) => void;
    let received: jasmine.Spy;

    beforeEach(() => {
      spyOnProperty(Client.prototype, 'connected').and.returnValue(true);
      const subscribe = spyOn(Client.prototype, 'subscribe').and.returnValue({id: '1', unsubscribe: () => {}});
      service.connect('ABCD', 'secret-token');
      received = jasmine.createSpy('received');
      service.subscribe(topic, received);
      const onMessage = subscribe.calls.mostRecent().args[1];
      deliver = body => onMessage({body: JSON.stringify(body)} as IMessage);
    });

    it('are delivered while the topic is subscribed', () => {
      deliver({gameEnded: true});
      expect(received).toHaveBeenCalledOnceWith({gameEnded: true});
    });

    it('are dropped after disconnecting, as the player has left the game', () => {
      service.disconnect();
      deliver({gameEnded: true});
      expect(received).not.toHaveBeenCalled();
    });

    it('are dropped after unsubscribing', () => {
      service.unsubscribe(topic);
      deliver({gameEnded: true});
      expect(received).not.toHaveBeenCalled();
    });
  });
});
