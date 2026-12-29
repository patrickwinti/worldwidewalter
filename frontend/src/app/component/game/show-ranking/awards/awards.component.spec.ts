import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AwardDto } from '@api';
import { AwardsComponent } from './awards.component';
import { PromptDisplayComponent } from '../../prompt-display/prompt-display.component';
import { TranslatePipe } from '../../../../i18n/translate.pipe';
import { LanguageService } from '../../../../service/language.service';

describe('AwardsComponent', () => {
  let fixture: ComponentFixture<AwardsComponent>;
  const page = (): HTMLElement => fixture.nativeElement;
  const texts = (selector: string) => Array.from(page().querySelectorAll(selector), element => element.textContent!.trim());
  const show = (awards: AwardDto[] | undefined) => {
    fixture = TestBed.createComponent(AwardsComponent);
    fixture.componentInstance.awards = awards;
    fixture.detectChanges();
  };

  beforeEach(() => TestBed.configureTestingModule({
    declarations: [AwardsComponent, PromptDisplayComponent, TranslatePipe]
  }).compileComponents());

  it('shows nothing without awards', () => {
    for (const awards of [undefined, []]) {
      show(awards);
      expect(page().textContent).toBe('');
    }
  });

  it('shows tied winners of an award', () => {
    show([{type: 'BEST_BLUFFER', value: 4, winners: [{playerNames: ['Ann']}, {playerNames: ['Ben']}]}]);

    expect(texts('.www-award__names')).toEqual(['Ann', 'Ben']);
    expect(texts('.www-award__value')).toEqual([TestBed.inject(LanguageService).t('awards.bestBlufferValue', {value: 4})]);
    expect(page().querySelector('www-prompt-display')).toBeNull();
  });

  it('shows the funniest answer in its prompt, with all authors', () => {
    show([{type: 'FUNNIEST_ANSWER', value: 3,
      winners: [{playerNames: ['Ann', 'Ben'], prompt: 'I love <<walter>>.', gaps: ['cake']}]}]);

    expect(texts('.www-award__names')).toEqual(['Ann, Ben']);
    expect(texts('.www-gap--filled')).toEqual(['cake']);
  });

  it('knows how to present every award', () => {
    show(Object.values(AwardDto.TypeEnum).map(type => ({type, value: 2, winners: [{playerNames: ['Ann']}]})));

    expect(texts('.www-award__title').filter(title => title).length).toBe(4);
  });
});
