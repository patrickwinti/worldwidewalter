import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { HttpErrorResponse } from "@angular/common/http";
import { FormsModule } from "@angular/forms";
import { of, Subject, throwError } from "rxjs";
import { CustomPromptDto } from "@api";
import { CustomPromptsComponent } from './custom-prompts.component';
import { TranslatePipe } from "../../../i18n/translate.pipe";
import { TranslationKey } from "../../../i18n/en";
import { GameService } from "../../../service/game.service";
import { LanguageService } from "../../../service/language.service";
import { StateService } from "../../../service/state.service";
import { getGameServiceMock, getStateServiceMock } from "../../../testing/mock-services";
import { MAX_PROMPT_LENGTH } from "../../../shared/settings";

describe('CustomPromptsComponent', () => {
  let component: CustomPromptsComponent;
  let fixture: ComponentFixture<CustomPromptsComponent>;
  let gameService: jasmine.SpyObj<GameService>;

  const limits = {maximumPerPlayer: 3, maximumPerGame: 6, maximumGaps: 2};
  const prompt = (id: string): CustomPromptDto => ({id, text: `${id} likes WALTER`});
  const element = (): HTMLElement => fixture.nativeElement;
  const field = () => element().querySelector('textarea')!;
  const buttons = () => element().querySelectorAll<HTMLButtonElement>('.www-own-prompts__actions button');
  const texts = () => Array.from(element().querySelectorAll('.www-own-prompts__text')).map(item => item.textContent);
  const t = (key: TranslationKey, params = {}) => TestBed.inject(LanguageService).t(key, params);

  /** Shows the component for a player who already has the given sentences. */
  const show = (...prompts: CustomPromptDto[]) => {
    gameService.getCustomPrompts.and.returnValue(of({prompts, ...limits}));
    fixture.detectChanges();
    tick();
    fixture.detectChanges();
  };

  const type = (text: string) => {
    field().value = text;
    field().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };

  const settle = () => {
    tick();
    fixture.detectChanges();
    tick();
  };

  beforeEach(async () => {
    gameService = getGameServiceMock();
    const stateService = getStateServiceMock();
    stateService.getGameId.and.returnValue('WXYZ');
    await TestBed.configureTestingModule({
      imports: [FormsModule],
      declarations: [CustomPromptsComponent, TranslatePipe],
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: StateService, useValue: stateService}
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(CustomPromptsComponent);
    component = fixture.componentInstance;
  });

  it('shows the own sentences and only the number of all of them', fakeAsync(() => {
    fixture.componentRef.setInput('total', 4);
    show(prompt('a'));

    expect(texts()).toEqual(['a likes WALTER']);
    expect(element().querySelector('.www-own-prompts-trigger')!.textContent).toContain(t('prompts.total', {count: 4}));
  }));

  it('opens in a sheet and closes again, by the button or a tap beside it', fakeAsync(() => {
    show(prompt('a'));
    const sheet = element().querySelector('dialog')!;
    const open = () => element().querySelector<HTMLButtonElement>('.www-own-prompts-trigger')!.click();
    expect(sheet.open).toBeFalse();

    open();
    expect(sheet.open).toBeTrue();
    field().click();
    expect(sheet.open).toBeTrue();
    element().querySelector<HTMLButtonElement>('.www-own-prompts__close')!.click();
    expect(sheet.open).toBeFalse();

    open();
    sheet.click();
    expect(sheet.open).toBeFalse();
  }));

  it('keeps an unfinished sentence when the sheet is closed', fakeAsync(() => {
    show();
    const sheet = element().querySelector('dialog')!;
    sheet.showModal();
    type('I like');
    sheet.close();
    sheet.showModal();

    expect(field().value).toBe('I like');
  }));

  it('renders markup in a sentence as text', fakeAsync(() => {
    show({id: 'x', text: '<img src=x> & WALTER'});

    expect(texts()).toEqual(['<img src=x> & WALTER']);
    expect(element().querySelector('img')).toBeNull();
  }));

  it('stays out of the way if the sentences cannot be loaded', fakeAsync(() => {
    gameService.getCustomPrompts.and.returnValue(throwError(() => new HttpErrorResponse({status: 500})));
    fixture.detectChanges();
    tick();

    expect(element().querySelector('button')).toBeNull();
  }));

  it('adds a sentence and empties the field for the next one', fakeAsync(() => {
    show();
    gameService.addCustomPrompt.and.returnValue(of(prompt('new')));
    type('new likes walter');

    buttons()[1].click();
    settle();

    expect(gameService.addCustomPrompt).toHaveBeenCalledOnceWith('WXYZ', 'new likes walter');
    expect(texts()).toEqual(['new likes WALTER']);
    expect(field().value).toBe('');
  }));

  it('sends a sentence only once, however often the player taps', fakeAsync(() => {
    show();
    gameService.addCustomPrompt.and.returnValue(new Subject<CustomPromptDto>());
    type('I like Walter');

    component.add();
    component.add();
    tick();

    expect(gameService.addCustomPrompt).toHaveBeenCalledTimes(1);
  }));

  const problems: [string, TranslationKey][] = [
    ['I like my dog', 'prompts.needsGap'],
    ['Walter and Walter like Walter', 'prompts.tooManyGaps'],
    ['Walter!', 'prompts.needsText'],
  ];
  for (const [text, key] of problems) {
    it(`says what is missing in "${text}" and does not send it`, fakeAsync(() => {
      show();
      type(text);

      expect(element().textContent).toContain(t(key, {max: limits.maximumGaps}));
      expect(buttons()[1].disabled).toBeTrue();
      field().dispatchEvent(new KeyboardEvent('keydown', {key: 'Enter'}));
      tick();
      expect(gameService.addCustomPrompt).not.toHaveBeenCalled();
    }));
  }

  it('shows every text below the buttons, so that none can push them behind the keyboard', fakeAsync(() => {
    show();
    type('I like my dog');

    const [actions, hint] = Array.from(element().querySelectorAll('.www-own-prompts__actions, #custom-prompt-problem'));
    expect(field().nextElementSibling).toBe(actions);
    expect(hint.id).toBe(field().getAttribute('aria-describedby')!);
    expect(field().previousElementSibling?.tagName).toBe('H3');
  }));

  it('inserts Walter at the cursor and lets the player type on behind it', fakeAsync(() => {
    show();
    type('I love  dearly');
    field().setSelectionRange(7, 7);

    buttons()[0].click();
    settle();

    expect(field().value).toBe('I love WALTER dearly');
    expect(component.text).toBe('I love WALTER dearly');
    expect(field().selectionStart).toBe('I love WALTER'.length);
  }));

  it('does not insert Walter beyond the maximum length', fakeAsync(() => {
    show();
    const long = 'x'.repeat(MAX_PROMPT_LENGTH - 3);
    type(long);

    component.insertGap();

    expect(field().value).toBe(long);
  }));

  const errors: [number, TranslationKey][] = [
    [422, 'prompts.duplicate'], [409, 'prompts.fullGame'], [429, 'common.tooManyRequests'], [0, 'prompts.error']
  ];
  for (const [status, key] of errors) {
    it(`explains a ${status}, keeps the sentence and loads the list again`, fakeAsync(() => {
      show();
      gameService.addCustomPrompt.and.returnValue(throwError(() => new HttpErrorResponse({status})));
      type('I like Walter');

      buttons()[1].click();
      settle();

      expect(element().querySelector('.www-error-text')!.textContent).toBe(t(key));
      expect(field().value).toBe('I like Walter');
      expect(gameService.getCustomPrompts).toHaveBeenCalledTimes(2);
    }));
  }

  for (const [name, response] of [
    ['removes a sentence', of(undefined)],
    ['takes a sentence that is already gone off the list', throwError(() => new HttpErrorResponse({status: 404}))]
  ] as const) {
    it(name, fakeAsync(() => {
      show(prompt('a'), prompt('b'));
      gameService.removeCustomPrompt.and.returnValue(response);

      element().querySelector<HTMLButtonElement>('.www-own-prompts__remove')!.click();
      settle();

      expect(gameService.removeCustomPrompt).toHaveBeenCalledOnceWith('WXYZ', 'a');
      expect(texts()).toEqual(['b likes WALTER']);
      expect(element().querySelector('.www-error-text')).toBeNull();
    }));
  }

  it('replaces the form by an explanation once the player or the game has enough', fakeAsync(() => {
    show(prompt('a'), prompt('b'), prompt('c'));
    expect(field()).toBeNull();
    expect(element().textContent).toContain(t('prompts.fullPlayer'));

    component.own = {prompts: [], ...limits};
    fixture.componentRef.setInput('total', limits.maximumPerGame);
    settle();
    expect(field()).toBeNull();
    expect(element().textContent).toContain(t('prompts.fullGame'));
  }));
});
