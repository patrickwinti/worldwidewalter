import { ComponentFixture, TestBed } from '@angular/core/testing';

import { SelectPropositionComponent } from './select-proposition.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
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
      component.pick({id: 'p1', gaps: ['a'], numberOfAuthors: 1, readOnly: false});

      component.continue();

      expect(emitted).toHaveBeenCalledOnceWith('p1');
    });

    it('submits nothing if nothing was marked', () => {
      component.continue();

      expect(emitted).toHaveBeenCalledOnceWith(undefined);
    });
  });
});
