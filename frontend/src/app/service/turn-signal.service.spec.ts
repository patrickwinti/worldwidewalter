import { Subject } from "rxjs";
import { LoadingService } from "./loading.service";
import { TURN_VIBRATION_MS, TurnSignalService } from './turn-signal.service';

describe('TurnSignalService', () => {
  let service: TurnSignalService;
  let loadingService: LoadingService;
  let vibrate: jasmine.Spy;
  let response: Subject<string>;

  const setVibrate = (value: unknown) => Object.defineProperty(navigator, 'vibrate', {configurable: true, value});
  const request = () => response.pipe(service.afterWait(value => value === 'my turn'));

  beforeEach(() => {
    vibrate = jasmine.createSpy('vibrate');
    setVibrate(vibrate);
    loadingService = new LoadingService();
    service = new TurnSignalService(loadingService);
    response = new Subject<string>();
  });

  // Uncovers the browser's own function again.
  afterEach(() => delete (navigator as { vibrate?: unknown }).vibrate);

  it('vibrates once when the turn comes after a wait, however often the backend was polled', () => {
    request().subscribe();
    loadingService.setWaitingForPlayers(true);
    loadingService.setWaitingForPlayers(true);
    loadingService.stopLoading();
    expect(vibrate).not.toHaveBeenCalled();

    response.next('my turn');
    response.next('my turn');

    expect(vibrate).toHaveBeenCalledOnceWith(TURN_VIBRATION_MS);
  });

  it('stays still if the step was open already, e.g. after a reload', () => {
    request().subscribe();
    response.next('my turn');

    expect(vibrate).not.toHaveBeenCalled();
  });

  it('stays still if the wait ends with nothing to do', () => {
    request().subscribe();
    loadingService.setWaitingForPlayers(true);
    response.next('watch');

    expect(vibrate).not.toHaveBeenCalled();
  });

  it('does not carry a wait over to the next request', () => {
    const first = request().subscribe();
    loadingService.setWaitingForPlayers(true);
    first.unsubscribe();
    loadingService.stopLoading();

    request().subscribe();
    response.next('my turn');

    expect(vibrate).not.toHaveBeenCalled();
  });

  it('counts the wait in the lobby for the first request only', () => {
    service.endLobbyWait();
    const first = request().subscribe();
    response.next('my turn');
    first.unsubscribe();
    expect(vibrate).toHaveBeenCalledTimes(1);

    request().subscribe();
    response.next('my turn');
    expect(vibrate).toHaveBeenCalledTimes(1);
  });

  it('delivers the response in a browser without vibration', () => {
    setVibrate(undefined);
    const received: string[] = [];
    request().subscribe(value => received.push(value));
    loadingService.setWaitingForPlayers(true);

    response.next('my turn');

    expect(received).toEqual(['my turn']);
  });
});
