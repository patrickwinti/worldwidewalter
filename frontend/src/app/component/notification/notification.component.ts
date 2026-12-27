import { ChangeDetectionStrategy, Component } from '@angular/core';
import { concat, map, Observable, of, switchMap, timer } from "rxjs";
import { GameNotification, NotificationService } from "../../service/notification.service";

/** Long enough to read one sentence, short enough not to cover the next step of the round. */
export const NOTIFICATION_DURATION_MS = 6000;

/**
 * Shows the messages of the {@link NotificationService} for a few seconds, on top of whatever
 * screen the player is on. Lives outside the game screens, because the round has usually moved on
 * to the next one by the time a submission has definitely failed.
 */
@Component({
  selector: 'www-notification',
  templateUrl: './notification.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class NotificationComponent {
  readonly notification$: Observable<GameNotification | null> = this.notificationService.getNotifications().pipe(
    switchMap(notification => concat(of(notification), timer(NOTIFICATION_DURATION_MS).pipe(map(() => null))))
  );

  constructor(private notificationService: NotificationService) {
  }
}
