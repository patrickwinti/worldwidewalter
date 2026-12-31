import { ComponentFixture, TestBed } from '@angular/core/testing';

import { SelectPropositionComponent } from './select-proposition.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { By } from '@angular/platform-browser';
import { RoundDto } from '@api';
import { TranslatePipe } from '../../../../i18n/translate.pipe';

describe('SelectPropositionComponent', () => {
  let component: SelectPropositionComponent;
  let fixture: ComponentFixture<SelectPropositionComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [SelectPropositionComponent, TranslatePipe],
      schemas: [NO_ERRORS_SCHEMA]
    })
      .compileComponents();

    fixture = TestBed.createComponent(SelectPropositionComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  describe('when the time is up', () => {
    let emitted: jasmine.Spy;

    beforeEach(() => {
      emitted = jasmine.createSpy('selected');
      component.selectedPropositionEmitter.subscribe(emitted);
    });

    it('submits the pick that was marked but not confirmed', () => {
      component.pick({id: 'p1', gaps: ['a'], numberOfAuthors: 1, readOnly: false, own: false});

      component.continue();

      expect(emitted).toHaveBeenCalledOnceWith('p1');
    });

    it('submits nothing if nothing was marked', () => {
      component.continue();

      expect(emitted).toHaveBeenCalledOnceWith(undefined);
    });
  });

  it('shows which gap of an answer was left empty', () => {
    component.currentPlayerId = 'me';
    component.round = {id: 'r1', sphinx: {id: 'other', playerName: 'Other'}} as RoundDto;
    component.propositionSelectionDto = {roundId: 'r1', propositions: [
      {id: 'p1', gaps: ['', 'cat'], numberOfAuthors: 1, readOnly: false, own: false}]};
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.www-choice__text').textContent.trim()).toBe('…, cat');
  });

  it('lets the Sphinx guess the authors instead of voting', () => {
    component.currentPlayerId = 'me';
    component.round = {id: 'r1', sphinx: {id: 'me', playerName: 'Me'}} as RoundDto;
    component.propositionSelectionDto = {roundId: 'r1', propositions: [
      {id: 'p1', gaps: ['a'], numberOfAuthors: 1, readOnly: true, own: false}]};
    const guesses = jasmine.createSpy('guesses');
    component.guessesEmitter.subscribe(guesses);
    fixture.detectChanges();

    const authorGuess = fixture.debugElement.query(By.css('www-author-guess'));
    authorGuess.triggerEventHandler('guessesChanged', []);

    expect(guesses).toHaveBeenCalledOnceWith([]);
    expect(fixture.nativeElement.querySelector('.www-choices')).toBeNull();
    expect(fixture.nativeElement.querySelector('.www-dock button')).toBeNull();
  });
});
