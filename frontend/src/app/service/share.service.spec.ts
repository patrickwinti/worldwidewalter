import { TestBed } from '@angular/core/testing';
import { ShareService } from './share.service';
import { LanguageService } from "./language.service";
import { de } from "../i18n/de";
import { en } from "../i18n/en";
import { Language } from "../model/language";

describe('ShareService', () => {
  let service: ShareService;
  let share: jasmine.Spy;

  const setShare = (value: unknown) => Object.defineProperty(navigator, 'share', {configurable: true, value});

  beforeEach(() => {
    share = jasmine.createSpy('share').and.resolveTo();
    setShare(share);
    service = TestBed.inject(ShareService);
  });

  // Uncovers the browser's own function again, if it has one.
  afterEach(() => delete (navigator as { share?: unknown }).share);

  it('is only available where the browser can share', () => {
    expect(service.canShare()).toBeTrue();
    setShare(undefined);
    expect(service.canShare()).toBeFalse();
  });

  ([[Language.de, de], [Language.en, en]] as const).forEach(([language, texts]) =>
    it(`shares the join link with an invitation in the interface language: ${language}`, async () => {
      TestBed.inject(LanguageService).followGame(language);

      expect(await service.shareGame('WXYZ')).toBeTrue();

      expect(share).toHaveBeenCalledOnceWith(
        {text: texts['lobby.shareText'], url: window.location.origin + '/?gameId=WXYZ'});
    }));

  ['AbortError', 'InvalidStateError'].forEach(name =>
    it(`does not treat a closed or already open share sheet as a failure: ${name}`, async () => {
      share.and.rejectWith(new DOMException('', name));
      expect(await service.shareGame('WXYZ')).toBeTrue();
    }));

  it('reports a browser that refuses to share', async () => {
    share.and.rejectWith(new DOMException('', 'NotAllowedError'));
    expect(await service.shareGame('WXYZ')).toBeFalse();
  });
});
