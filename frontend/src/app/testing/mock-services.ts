import { HttpClient } from "@angular/common/http";
import { GameService } from "../service/game.service";
import { GameStatusService } from "../service/game-status.service";
import { StateService } from "../service/state.service";
import { AppConfigService } from "../service/app-config.service";
import { LoadingService } from "../service/loading.service";
import { WsService } from "../service/ws.service";

export function getHttpClientMock(): jasmine.SpyObj<HttpClient> {
  return jasmine.createSpyObj(
    'HttpClient',
    [
      'get',
      'post',
      'put'
    ]
  )
}

export function getGameServiceMock(): jasmine.SpyObj<GameService> {
  return jasmine.createSpyObj(
    'GameService',
    [
      'requestNewGame',
      'joinGame',
      'startGame',
      'getLobby',
      'refreshLobby',
      'getCustomPrompts',
      'addCustomPrompt',
      'removeCustomPrompt',
      'submitProposition',
      'submitPropositionSelection',
      'getAllPropositions',
      'getResultsForRound',
      'guessAuthors',
      'setLaugh',
      'enterRound',
      'getRound',
      'getRoundStatus',
      'getResults',
      'extendGame',
      'endGame',
      'restartGame',
      'markAbsentAfterDestruction',
      'getVersion'
    ]
  )
}

export function getGameStatusServiceMock(): jasmine.SpyObj<GameStatusService> {
  return jasmine.createSpyObj(
    'GameStatusService',
    [
      'follow',
      'stop',
      'getStatusObservable',
      'refresh',
      'keepFresh',
      'isHost',
      'extendGame',
      'endGame',
      'restartGame'
    ]
  )
}

export function getWsServiceMock(): jasmine.SpyObj<WsService> {
  return jasmine.createSpyObj(
    'WsService',
    [
      'connect',
      'getConnectedObservable',
      'subscribe',
      'unsubscribe',
      'disconnect'
    ]
  )
}

export function getStateServiceMock(): jasmine.SpyObj<StateService> {
  return jasmine.createSpyObj(
    'StateService',
    [
      'isInitializing',
      'goToNextState',
      'getStateObservable',
      'getCurrentState',
      'setGameId',
      'getGameId',
      'setPlayerId',
      'getPlayerId',
      'setPlayerToken',
      'getPlayerToken',
      'setPlayerName',
      'getPlayerName',
      'setRound',
      'getRound',
      'setState',
      'setPrompt',
      'isInRound'
    ]
  )
}

export function getAppConfigServiceMock(): jasmine.SpyObj<AppConfigService> {
  return jasmine.createSpyObj(
    'AppConfigService',
    [
      'getBaseUrl',
      'getWsUrl'
    ]
  )
}

export function getLoadingServiceMock(): jasmine.SpyObj<LoadingService> {
  return jasmine.createSpyObj(
    'LoadingService',
    [
      'startLoading',
      'stopLoading',
      'getIsLoadingObservable',
      'setWaitingForPlayers',
      'getIsWaitingForPlayersObservable'
    ]
  )
}
