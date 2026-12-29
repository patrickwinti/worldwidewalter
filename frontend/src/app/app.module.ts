import { NgModule } from '@angular/core';
import { BrowserModule } from '@angular/platform-browser';
import { BASE_PATH } from '@api';
import { environment } from '../environments/environment';

import { AppRoutingModule } from './app-routing.module';
import { AppComponent } from './app.component';
import { WelcomeComponent } from "./component/initialization/welcome/welcome.component";
import { HTTP_INTERCEPTORS, provideHttpClient, withInterceptorsFromDi, withXhr } from "@angular/common/http";
import { InitializationContainerComponent } from './component/initialization/initialization-container.component';
import { JoinComponent } from './component/initialization/join/join.component';
import { LobbyComponent } from './component/initialization/lobby/lobby.component';
import { CustomPromptsComponent } from './component/initialization/custom-prompts/custom-prompts.component';
import { FormsModule } from "@angular/forms";
import { GameContainerComponent } from './component/game/game-container.component';
import { HttpPollingInterceptor } from "./service/http-polling.interceptor";
import { ResultContainerComponent } from "./component/game/show-ranking/result-container.component";
import { RoundComponent } from './component/game/round/round.component';
import { OverlaySpinnerComponent } from './component/overlay-spinner/overlay-spinner.component';
import { SphinxDisplayComponent } from './component/game/round/sphinx-display/sphinx-display.component';
import { CountDownComponent } from './component/count-down/count-down.component';
import { RankingDisplayComponent } from './component/game/show-ranking/ranking-display/ranking-display.component';
import { EnterPropositionComponent } from "./component/game/round/enter-proposition/enter-proposition.component";
import { SelectPropositionComponent } from "./component/game/round/select-proposition/select-proposition.component";
import { AnswerRevealComponent } from './component/game/show-ranking/answer-reveal/answer-reveal.component';
import { RevealedAnswerComponent } from './component/game/show-ranking/revealed-answer/revealed-answer.component';
import { AwardsComponent } from './component/game/show-ranking/awards/awards.component';
import { AuthorGuessComponent } from './component/game/round/author-guess/author-guess.component';
import { ErrorComponent } from './component/error/error.component';
import { InfoComponent } from "./component/info/info.component";
import { NgOptimizedImage } from "@angular/common";
import { CurrentGameInfoComponent } from './component/game/current-game-info/current-game-info.component';
import { PromptDisplayComponent } from './component/game/prompt-display/prompt-display.component';
import { LanguageSwitchComponent } from './component/language-switch/language-switch.component';
import { TranslatePipe } from './i18n/translate.pipe';
import { provideZoneChangeDetection } from '@angular/core';
import { NotificationComponent } from "./component/notification/notification.component";
import { QrCodeComponent } from "./component/qr-code/qr-code.component";
import { GameProgressComponent } from "./component/game/game-progress/game-progress.component";
import { FinalScreenComponent } from "./component/game/final-screen/final-screen.component";
import { VersionComponent } from "./component/version/version.component";

@NgModule({
  declarations: [
    AppComponent,
    WelcomeComponent,
    InitializationContainerComponent,
    JoinComponent,
    LobbyComponent,
    CustomPromptsComponent,
    GameContainerComponent,
    GameProgressComponent,
    FinalScreenComponent,
    EnterPropositionComponent,
    SelectPropositionComponent,
    ResultContainerComponent,
    RoundComponent,
    OverlaySpinnerComponent,
    CountDownComponent,
    RankingDisplayComponent,
    SphinxDisplayComponent,
    AnswerRevealComponent,
    RevealedAnswerComponent,
    AwardsComponent,
    AuthorGuessComponent,
    ErrorComponent,
    InfoComponent,
    CurrentGameInfoComponent,
    PromptDisplayComponent,
    VersionComponent,
    QrCodeComponent,
    LanguageSwitchComponent,
    NotificationComponent,
    TranslatePipe
  ],
  imports: [
    BrowserModule,
    AppRoutingModule,
    FormsModule,
    NgOptimizedImage,
  ],
  providers: [
    provideZoneChangeDetection({ eventCoalescing: true }),
    provideHttpClient(withXhr(), withInterceptorsFromDi()),
    { provide: BASE_PATH, useValue: environment.apiUrl.replace(/\/api\/?$/, '') },
    {
      provide: HTTP_INTERCEPTORS,
      useClass: HttpPollingInterceptor,
      multi: true
    }
  ],
  bootstrap: [AppComponent]
})
export class AppModule {
}
