import { Injectable } from '@angular/core';

/** Lifetime of a session cookie; a game is removed after 30 min idle, so a day is ample. */
export const COOKIE_LIFETIME_DAYS = 1;

@Injectable({
  providedIn: 'root'
})
export class CookieService {

  /**
   * Reads a cookie.
   * @param name cookie name
   * @returns the cookie's value, or '' if it is not set
   */
  get(name: string): string {
    const value = `; ${document.cookie}`;
    const parts = value.split(`; ${name}=`);
    if (parts.length === 2) {
      return parts.pop()?.split(';').shift() ?? '';
    }
    return '';
  }

  /**
   * Stores a first-party cookie for the whole site, SameSite=Lax and, over HTTPS, Secure.
   * @param name cookie name
   * @param value cookie value
   * @param days lifetime in days
   */
  set(name: string, value: string, days: number = COOKIE_LIFETIME_DAYS): void {
    const expires = new Date();
    expires.setTime(expires.getTime() + days * 24 * 60 * 60 * 1000);
    document.cookie = `${name}=${value};expires=${expires.toUTCString()};path=/${this.attributes()}`;
  }

  /**
   * Removes a cookie set by {@link set}.
   * @param name cookie name
   */
  delete(name: string): void {
    document.cookie = `${name}=;expires=Thu, 01 Jan 1970 00:00:00 UTC;path=/${this.attributes()}`;
  }

  /** Secure only over HTTPS: Safari drops Secure cookies on http://localhost in dev. */
  private attributes(): string {
    return location.protocol === 'https:' ? ';SameSite=Lax;Secure' : ';SameSite=Lax';
  }
}
