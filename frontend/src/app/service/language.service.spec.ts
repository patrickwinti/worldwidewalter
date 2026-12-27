import { TestBed } from '@angular/core/testing';

import { LanguageService } from './language.service';
import { CookieService } from "./cookie.service";
import { de } from "../i18n/de";
import { en, TranslationKey } from "../i18n/en";
import { Language } from "../model/language";

describe('LanguageService', () => {
  let cookies: Map<string, string>;

  beforeEach(() => {
    cookies = new Map();
    TestBed.configureTestingModule({
      providers: [{
        provide: CookieService, useValue: {
          get: (name: string) => cookies.get(name) ?? '',
          set: (name: string, value: string) => cookies.set(name, value)
        }
      }]
    });
  });

  it('starts in the browser language', () => {
    spyOnProperty(navigator, 'language').and.returnValue('de-CH');
    expect(TestBed.inject(LanguageService).language()).toBe(Language.de);
  });

  it('falls back to English for other browser languages', () => {
    spyOnProperty(navigator, 'language').and.returnValue('fr-CH');
    expect(TestBed.inject(LanguageService).language()).toBe(Language.en);
  });

  it('prefers the remembered choice over the browser language', () => {
    spyOnProperty(navigator, 'language').and.returnValue('de-CH');
    cookies.set('language', 'en');
    expect(TestBed.inject(LanguageService).language()).toBe(Language.en);
  });

  it('follows the game without forgetting the player\'s own choice', () => {
    const service = TestBed.inject(LanguageService);
    service.choose(Language.en);

    service.followGame(Language.de);
    expect(service.t('lobby.start')).toBe('Spiel starten');
    expect(document.documentElement.lang).toBe('de');

    service.usePreferred();
    expect(service.t('lobby.start')).toBe('Start game');
    expect(document.documentElement.lang).toBe('en');
  });

  it('fills in placeholders', () => {
    const service = TestBed.inject(LanguageService);
    service.choose(Language.en);
    expect(service.t('overlay.progress', {completed: 0, expected: 4})).toBe('0 of 4');
    expect(service.t('sphinx.other', {name: '{name} $&'})).toBe('Sphinx: {name} $&');
  });

  it('uses the same placeholders in every language', () => {
    const placeholders = (text: string) => (text.match(/{\w+}/g) ?? []).sort();
    for (const key of Object.keys(en) as TranslationKey[]) {
      expect(placeholders(de[key])).withContext(key).toEqual(placeholders(en[key]));
    }
  });
});
