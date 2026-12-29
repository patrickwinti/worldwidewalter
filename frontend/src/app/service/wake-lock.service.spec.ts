import { WakeLockService } from './wake-lock.service';

describe('WakeLockService', () => {
  let service: WakeLockService;
  let request: jasmine.Spy;
  let locks: { released: boolean, release: jasmine.Spy }[];
  let visibility: DocumentVisibilityState;

  const newLock = () => {
    const lock = {released: false, release: jasmine.createSpy('release')};
    lock.release.and.callFake(async () => { lock.released = true; });
    locks.push(lock);
    return lock;
  };
  const settle = () => new Promise(resolve => setTimeout(resolve));
  const show = async (state: DocumentVisibilityState) => {
    visibility = state;
    document.dispatchEvent(new Event('visibilitychange'));
    await settle();
  };
  const setWakeLock = (value: unknown) =>
    Object.defineProperty(navigator, 'wakeLock', {configurable: true, value});

  beforeEach(() => {
    locks = [];
    visibility = 'visible';
    spyOnProperty(document, 'visibilityState').and.callFake(() => visibility);
    request = jasmine.createSpy('request').and.callFake(async () => newLock());
    setWakeLock({request});
    service = new WakeLockService();
  });

  afterEach(() => {
    service.ngOnDestroy();
    // Uncovers the browser's own property again.
    delete (navigator as { wakeLock?: unknown }).wakeLock;
  });

  it('holds one screen lock, however often it is asked to', async () => {
    service.hold();
    service.hold();
    await settle();
    service.hold();
    document.body.click();
    await settle();

    expect(request).toHaveBeenCalledOnceWith('screen');
  });

  it('takes the lock again when the page is back, as the browser dropped it', async () => {
    service.hold();
    await settle();
    locks[0].released = true;

    await show('hidden');
    expect(request).toHaveBeenCalledTimes(1);

    await show('visible');
    expect(request).toHaveBeenCalledTimes(2);
  });

  it('lets the screen turn off after the game, for good', async () => {
    service.hold();
    await settle();

    service.release();
    await show('visible');
    document.body.click();
    await settle();

    expect(locks[0].release).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledTimes(1);
  });

  it('gives back a lock that is only granted after the player has left', async () => {
    let grant: (lock: unknown) => void = () => undefined;
    request.and.returnValue(new Promise(resolve => grant = resolve));
    service.hold();
    service.release();

    grant(newLock());
    await settle();

    expect(locks[0].release).toHaveBeenCalledTimes(1);
  });

  it('stays silent when refused and tries again on the next tap', async () => {
    request.and.rejectWith(new DOMException('no', 'NotAllowedError'));
    service.hold();
    await settle();
    request.and.callFake(async () => newLock());

    document.body.click();
    await settle();

    expect(locks.length).toBe(1);
  });

  it('does nothing in a browser without wake locks', async () => {
    setWakeLock(undefined);

    expect(() => service.hold()).not.toThrow();
    await settle();
    expect(() => service.release()).not.toThrow();
  });
});
