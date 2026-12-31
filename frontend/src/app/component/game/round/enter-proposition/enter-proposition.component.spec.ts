import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { FormsModule } from "@angular/forms";

import { EnterPropositionComponent } from './enter-proposition.component';
import { RoundDto } from "@api";
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { TranslatePipe } from '../../../../i18n/translate.pipe';

describe('EnterPropositionComponent', () => {
  let component: EnterPropositionComponent;
  let fixture: ComponentFixture<EnterPropositionComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [FormsModule],
      declarations: [EnterPropositionComponent, TranslatePipe],
      schemas: [NO_ERRORS_SCHEMA]
    })
      .compileComponents();

    fixture = TestBed.createComponent(EnterPropositionComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('ngOnInit should initialize Array of Propositions', () => {
    // arrange
    component.round = {
      walters: ['1', '2', '3', '4']
    } as RoundDto;

    // act
    component.ngOnInit();

    // assert
    expect(component.proposition.length).toBe(4);
    expect(component.proposition[0].text).toEqual('');
  });

  it('sendProposition should call gameService', () => {
    // arrange
    component.proposition = [{text: '1'}, {text: '2'}];
    component.round = {id: 'round0'} as RoundDto;
    let spy = spyOn(component.propositionEmitter,'emit');

    // act
    component.emitProposition();

    // assert
    expect(spy).toHaveBeenCalledOnceWith(
      ['1', '2']
    )
  })

  describe('Enter', () => {
    let emitted: string[][];
    const inputs = (): HTMLInputElement[] => Array.from(fixture.nativeElement.querySelectorAll('input'));
    const type = (index: number, text: string) => {
      inputs()[index].value = text;
      inputs()[index].dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    const enter = (index: number, init: KeyboardEventInit = {}) => {
      inputs()[index].focus();
      inputs()[index].dispatchEvent(new KeyboardEvent('keydown', {key: 'Enter', ...init}));
    };
    const show = (gaps: number) => {
      fixture.componentRef.setInput('round', {walters: Array(gaps).fill('')});
      fixture.detectChanges();
      tick();
      fixture.detectChanges();
    };

    beforeEach(() => {
      emitted = [];
      component.propositionEmitter.subscribe(proposition => emitted.push(proposition));
    });

    it('goes to the next empty gap and submits once all are filled', fakeAsync(() => {
      show(3);
      type(1, 'two');

      type(0, 'one');
      enter(0);
      expect(document.activeElement).toBe(inputs()[2]);
      expect(emitted).toEqual([]);

      type(2, 'three');
      enter(2);
      expect(emitted).toEqual([['one', 'two', 'three']]);
      expect(document.activeElement).not.toBe(inputs()[2]);
    }));

    it('starts over at the first gap if that one is still empty', fakeAsync(() => {
      show(2);
      type(1, 'two');

      enter(1);

      expect(document.activeElement).toBe(inputs()[0]);
      expect(emitted).toEqual([]);
    }));

    it('does not submit an empty gap, nor while an input method is composing, nor while held down', fakeAsync(() => {
      show(1);
      type(0, '  ');
      enter(0);
      type(0, '\u200B');
      enter(0);
      type(0, 'one');
      enter(0, {isComposing: true});
      enter(0, {repeat: true});

      expect(emitted).toEqual([]);
    }));

    it('labels the key by what it does', fakeAsync(() => {
      show(2);
      const hints = () => inputs().map(input => input.getAttribute('enterkeyhint'));
      expect(hints()).toEqual(['next', 'next']);

      type(0, 'one');
      expect(hints()).toEqual(['next', 'send']);
    }));
  });
});
