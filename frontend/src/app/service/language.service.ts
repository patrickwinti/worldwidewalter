import { Injectable, signal } from '@angular/core';
import { CookieService } from "./cookie.service";
import { de } from "../i18n/de";
import { en, TranslationKey, Translations } from "../i18n/en";
import { Language } from "../model/language";

const LANGUAGE_COOKIE = 'language';
const LANGUAGE_COOKIE_DAYS = 365;
const TRANSLATIONS: Record<Language, Translations> = { de, en };

/**
 * Holds the language the interface is shown in and translates its texts.
 *
 * Outside a game that is the player's own choice, or the browser's language until they make one.
 * Inside a game it is the language the host created the game in, so the interface matches the
 * prompts; the player's own choice is kept and returns once they leave.
 */
@Injectable({
  providedIn: 'root'
})
export class LanguageService {
  private readonly current = signal<Language>(Language.en);
  readonly language = this.current.asReadonly();

  constructor(private cookieService: CookieService) {
    this.usePreferred();
  }

  /**
   * Switches to the language the player picked and remembers it for the next visit.
   */
  choose(language: Language): void {
    this.cookieService.set(LANGUAGE_COOKIE, language, LANGUAGE_COOKIE_DAYS);
    this.show(language);
  }

  /**
   * Switches to the language of the game the player is in, without touching their own choice.
   */
  followGame(language: Language): void {
    this.show(language);
  }

  /**
   * Returns to the player's own choice, or the browser's language if they never made one.
   */
  usePreferred(): void {
    const saved = this.cookieService.get(LANGUAGE_COOKIE);
    this.show(isLanguage(saved) ? saved : browserLanguage());
  }

  /**
   * Returns the text for the key in the current language, with {placeholders} filled in.
   */
  t(key: TranslationKey, params: Record<string, string | number> = {}): string {
    return TRANSLATIONS[this.current()][key]
      .replace(/{(\w+)}/g, (placeholder, name) => String(params[name] ?? placeholder));
  }

  private show(language: Language): void {
    this.current.set(language);
    document.documentElement.lang = language;
  }
}

function isLanguage(value: string): value is Language {
  return Object.keys(TRANSLATIONS).includes(value);
}

function browserLanguage(): Language {
  return navigator.language.toLowerCase().startsWith('de') ? Language.de : Language.en;
}
