import { Component, EventEmitter, Input, OnDestroy, OnInit, Output, ChangeDetectionStrategy } from '@angular/core';
import { StateService } from "../../service/state.service";
import { LoadingService } from "../../service/loading.service";
import { SessionService } from "../../service/session.service";
import { LanguageService } from "../../service/language.service";
import { Subscription } from "rxjs";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";

@Component({
  selector: 'www-error',
  templateUrl: './error.component.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  standalone: false,
})
export class ErrorComponent implements OnInit, OnDestroy {
  @Input() httpError: HttpErrorResponse | null;
  @Output() retryEmitter = new EventEmitter<void>();
  isLoading: boolean = false;
  private subscription: Subscription = new Subscription();

  isVisible(): boolean {
    return !this.isLoading;
  }

  constructor(private stateService: StateService,
              private loadingService: LoadingService,
              private sessionService: SessionService,
              private languageService: LanguageService) {
  }

  ngOnInit(): void {
    this.subscription = this.loadingService.getIsLoadingObservable().subscribe((value) => {
      this.isLoading = value;
    });
  }

  ngOnDestroy(): void {
    this.subscription.unsubscribe();
  }

  leaveGame() {
    this.sessionService.leave();
  }

  tryAgain() {
    this.retryEmitter.emit();
  }

  getErrorMessage(): string {
    if (this.httpError !== null) {
      switch (this.httpError.status) {
        case HttpStatusCode.Forbidden:
          return this.languageService.t('error.alreadyRunning');
        case HttpStatusCode.NotFound:
          return this.languageService.t('error.notFound');
        case HttpStatusCode.Conflict:
          return this.languageService.t('error.full');
        case HttpStatusCode.Gone:
          return this.languageService.t('error.ended');
        case HttpStatusCode.TooEarly:
          return this.languageService.t('error.notEnoughPlayers');
        case HttpStatusCode.TooManyRequests:
          return this.languageService.t('common.tooManyRequests');
        case HttpStatusCode.ServiceUnavailable:
          return this.languageService.t('common.serverFull');
      }
    }
    return this.languageService.t('common.unknownError');
  }
}
