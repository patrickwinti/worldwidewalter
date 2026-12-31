import { ComponentFixture, discardPeriodicTasks, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { CountDownComponent } from './count-down.component';
import { TranslatePipe } from '../../i18n/translate.pipe';

describe('CountDownComponent', () => {
  let component: CountDownComponent;
  let fixture: ComponentFixture<CountDownComponent>;
  let timeouts: number;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [CountDownComponent, TranslatePipe]
    })
    .compileComponents();

    fixture = TestBed.createComponent(CountDownComponent);
    component = fixture.componentInstance;
    timeouts = 0;
    component.timeoutEmitter.subscribe(() => timeouts++);
  });

  it('counts down to shortly before the deadline and reports it once', fakeAsync(() => {
    component.deadline = Date.now() + 60_000;
    fixture.detectChanges();
    tick(0);
    expect(component.clock).toBe('0:58');

    tick(56_000);
    expect(timeouts).toBe(0);
    tick(1_000);
    expect(timeouts).toBe(1);
    tick(10_000);
    expect(timeouts).toBe(1);
    expect(component.clock).toBe('0:00');
  }));

  it('starts over when the phase is extended, and reports the new deadline too', fakeAsync(() => {
    fixture.componentRef.setInput('deadline', Date.now() + 5_000);
    fixture.detectChanges();
    tick(6_000);
    expect(timeouts).toBe(1);

    fixture.componentRef.setInput('deadline', Date.now() + 30_000);
    fixture.detectChanges();
    tick(0);
    expect(component.clock).toBe('0:28');
    tick(30_000);
    expect(timeouts).toBe(2);
  }));

  it('does nothing without a deadline', fakeAsync(() => {
    fixture.detectChanges();
    tick(10_000);
    expect(timeouts).toBe(0);
    discardPeriodicTasks();
  }));
});
