import { ComponentFixture, TestBed } from '@angular/core/testing';
import { SelectionDto } from '@api';
import { RevealedAnswerComponent } from './revealed-answer.component';
import { TranslatePipe } from '../../../../i18n/translate.pipe';
import { LanguageService } from '../../../../service/language.service';

describe('RevealedAnswerComponent', () => {
  let fixture: ComponentFixture<RevealedAnswerComponent>;
  const page = (): HTMLElement => fixture.nativeElement;
  const points = () => Array.from(page().querySelectorAll('.www-answer__points'), element => element.textContent!.trim());

  const show = (more: Partial<SelectionDto> = {}) => {
    fixture = TestBed.createComponent(RevealedAnswerComponent);
    fixture.componentInstance.selection = {
      propositionId: 'p1', gaps: ['cake', 'tea'], authors: ['Ann'], selectors: ['Ben', 'Cleo'], sphinxResponse: false,
      authorPoints: 2, selectorPoints: 0, own: false, laughedByMe: false, ...more
    };
    fixture.detectChanges();
  };

  beforeEach(() => TestBed.configureTestingModule({
    declarations: [RevealedAnswerComponent, TranslatePipe]
  }).compileComponents());

  it('shows the answer, its author, who picked it and the points', () => {
    show();

    expect(page().querySelector('.www-answer__text')!.textContent).toBe('cake, tea');
    expect(page().textContent).toContain('Ann');
    expect(page().textContent).toContain('Ben, Cleo');
    expect(points()).toEqual(['+2']);
  });

  it('shows which gap was left empty', () => {
    show({gaps: ['cake', '']});
    expect(page().querySelector('.www-answer__text')!.textContent).toBe('cake, …');
  });

  it('shows no points where nobody earned any', () => {
    show({authors: ['Ann', 'Dora'], authorPoints: 0});
    expect(points()).toEqual([]);

    show({selectors: [], authorPoints: 0, selectorPoints: 1});
    expect(points()).toEqual([]);
    expect(page().textContent).toContain(TestBed.inject(LanguageService).t('results.nobody'));
  });

  it('shows what each finder of the Sphinx got', () => {
    show({authorPoints: 0, selectorPoints: 1});
    expect(points()).toEqual([TestBed.inject(LanguageService).t('results.selectorPointsMany', {points: 1})]);
  });

  it('marks whether the Sphinx guessed right', () => {
    show({sphinxGuess: {playerName: 'Dora', correct: false}});
    expect(page().textContent).toContain('Dora');
    expect(page().querySelector('.www-answer__wrong')).not.toBeNull();

    show({sphinxGuess: {playerName: 'Ann', correct: true}});
    expect(page().querySelector('.www-answer__right')).not.toBeNull();
  });

  it('offers a laugh, but only counts those about the own answer', () => {
    show();
    const toggled = jasmine.createSpy('toggled');
    fixture.componentInstance.laughToggled.subscribe(toggled);
    page().querySelector('button')!.click();
    expect(toggled).toHaveBeenCalledTimes(1);

    show({own: true});
    expect(page().querySelector('button')).toBeNull();
    expect(page().querySelector('.www-laugh__count')!.textContent).toBe('0');
  });
});
