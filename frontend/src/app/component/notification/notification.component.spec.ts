import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { CommonModule } from "@angular/common";
import { NOTIFICATION_DURATION_MS, NotificationComponent } from './notification.component';
import { NotificationService } from "../../service/notification.service";

describe('NotificationComponent', () => {
  let fixture: ComponentFixture<NotificationComponent>;
  let service: NotificationService;

  const shownText = () => {
    fixture.detectChanges();
    return fixture.nativeElement.querySelector('[role=alert]')?.textContent ?? null;
  };

  beforeEach(() => {
    TestBed.configureTestingModule({declarations: [NotificationComponent], imports: [CommonModule]});
    fixture = TestBed.createComponent(NotificationComponent);
    service = TestBed.inject(NotificationService);
    fixture.detectChanges();
  });

  it('shows a message and takes it away again', fakeAsync(() => {
    expect(shownText()).toBeNull();

    service.notify({kind: 'proposition-not-submitted', message: 'Not sent'});
    expect(shownText()).toBe('Not sent');

    tick(NOTIFICATION_DURATION_MS);
    expect(shownText()).toBeNull();
  }));

  it('gives a newer message its full time', fakeAsync(() => {
    service.notify({kind: 'proposition-not-submitted', message: 'First'});
    tick(NOTIFICATION_DURATION_MS - 1);
    service.notify({kind: 'selection-not-submitted', message: 'Second'});
    tick(NOTIFICATION_DURATION_MS - 1);
    expect(shownText()).toBe('Second');

    tick(1);
    expect(shownText()).toBeNull();
  }));
});
