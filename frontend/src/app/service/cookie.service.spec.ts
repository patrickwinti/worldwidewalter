import { CookieService } from './cookie.service';

describe('CookieService', () => {
  let service: CookieService;
  const NAME = 'wwwCookieServiceSpec';

  beforeEach(() => {
    service = new CookieService();
  });

  afterEach(() => {
    service.delete(NAME);
  });

  it('should return an empty string for a missing cookie', () => {
    expect(service.get(NAME)).toBe('');
  });

  it('should store and read back a cookie', () => {
    service.set(NAME, 'ABCD');

    expect(service.get(NAME)).toBe('ABCD');
  });

  it('should write SameSite=Lax and a one-day expiry', () => {
    const writes: string[] = [];
    spyOnProperty(document, 'cookie', 'set').and.callFake((v: string) => { writes.push(v); });
    const before = Date.now();

    service.set(NAME, 'ABCD');

    expect(writes.length).toBe(1);
    expect(writes[0]).toContain(`${NAME}=ABCD;`);
    expect(writes[0]).toContain(';path=/');
    expect(writes[0]).toContain(';SameSite=Lax');
    const expires = Date.parse(/expires=([^;]+)/.exec(writes[0])![1]);
    const oneDay = 24 * 60 * 60 * 1000;
    expect(expires).toBeGreaterThanOrEqual(before + oneDay - 1000);
    expect(expires).toBeLessThanOrEqual(Date.now() + oneDay);
  });

  it('should delete a cookie', () => {
    service.set(NAME, 'ABCD');

    service.delete(NAME);

    expect(service.get(NAME)).toBe('');
  });
});
