import { ComponentFixture, TestBed } from '@angular/core/testing';

import { LanguageSwitchComponent } from './language-switch.component';
import { LanguageService } from "../../service/language.service";
import { CookieService } from "../../service/cookie.service";
import { TranslatePipe } from "../../i18n/translate.pipe";
import { Language } from "../../model/language";

describe('LanguageSwitchComponent', () => {
  let fixture: ComponentFixture<LanguageSwitchComponent>;
  let languageService: LanguageService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [LanguageSwitchComponent, TranslatePipe],
      providers: [{provide: CookieService, useValue: {get: () => 'en', set: () => undefined}}]
    }).compileComponents();

    languageService = TestBed.inject(LanguageService);
    fixture = TestBed.createComponent(LanguageSwitchComponent);
    fixture.detectChanges();
  });

  it('switches the language and the texts already on screen', () => {
    const element: HTMLElement = fixture.nativeElement;
    expect(element.querySelector('.www-label')?.textContent).toBe('Language');

    element.querySelector<HTMLButtonElement>('button[lang="de"]')?.click();
    fixture.detectChanges();

    expect(languageService.language()).toBe(Language.de);
    expect(element.querySelector('.www-label')?.textContent).toBe('Sprache');
    expect(element.querySelector('[aria-pressed="true"]')?.textContent).toBe('Deutsch');
  });
});
