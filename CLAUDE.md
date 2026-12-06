# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Rules

- Use Context7 MCP (`mcp__context7__resolve-library-id` + `mcp__context7__query-docs`) to fetch current documentation for any library or package used in this project (Spring Boot, Angular, etc.) before answering questions or making changes involving them.

- Only stage, commit, or push when explicitly asked to (including via the "Create PR" flow). Never do so on your own initiative, and never rewrite published history (`git commit --amend`, `git rebase`, or force-push on a pushed branch) unless explicitly asked.

## Project Overview

**Worldwide Walter** is a multiplayer web-based party game where players submit answers to prompts and try to deceive others into selecting their answer as coming from the "Sphinx" (a rotating role). Built as a monorepo with a Spring Boot 4 (Java 25) backend and an Angular 22 frontend.

## Commands

### Full Build (Backend + Frontend)
```bash
mvn clean install              # Prod build (default profile)
mvn -P dev clean package       # Dev build (frontend points at localhost:8080)
mvn clean test package         # Run tests then package (CI default)
```

### Backend Only
```bash
cd backend && mvn clean test   # Run backend tests
cd backend && mvn clean package -DskipTests  # Package without tests
```

### Frontend Only
```bash
cd frontend && npm run start        # Dev server on localhost:4200
cd frontend && npm run test         # Run Karma tests (interactive)
cd frontend && npm run test-headless  # Run tests once (headless Chrome)
cd frontend && npm run build-dev    # Dev build
cd frontend && npm run build        # Production build
```

### Docker
```bash
docker-compose up --build -d   # Start app (port 8080)
docker-compose down            # Stop app
```

### API Documentation
Swagger UI is available at `http://localhost:8080/swagger-ui.html` when the backend is running.

### API contract (OpenAPI)
The file `openapi.json` at the repo root is the **single source of truth** for the REST API.
It is committed and guarded by `OpenApiSpecTest` (backend), which fails `mvn test` whenever it
drifts from the live controllers/DTOs.

- **Regenerate after changing a controller signature or a `dto/` class:**
  ```bash
  cd backend && mvn -Dopenapi.generate=true test -Dtest=OpenApiSpecTest
  ```
  then commit the updated `openapi.json`.
- The frontend generates its models **and** typed Angular HTTP services from `openapi.json`
  into `frontend/src/app/api/` (git-ignored). This runs automatically via the `pre*` npm
  hooks before `start` / `build` / `build-dev` / `test-headless`; run it by hand with
  `cd frontend && npm run generate:api`. Config: `frontend/openapitools.json`.
- `frontend/src/app/service/game.service.ts` is a thin facade over the generated services
  (`GameControllerService` / `RoundControllerService`) — component call sites stay unchanged.
- `openapi-generator-cli` needs a JVM on `PATH` (already present in every Maven build).

## Architecture

### Backend (Spring Boot 4, Java 25)

Layered MVC: **Controller → Service → Repository → Model**

```
ch.zhaw.www/
  controller/   GameController, RoundController (REST endpoints, CORS configured)
  service/      GameService, RoundService, EntityService, EvaluationService, CleanUpService,
                LobbyMaintenanceService, GameNotifier, and the GameError/RoundError/
                PlayerError/PropositionError hierarchy
  model/        Game, Round, Player, Proposition, Prompt
  repository/   GameRepository (Spring Data KeyValue, in-memory), PromptRepository
  dto/          API request/response contracts (source of the OpenAPI schemas)
  utils/        RandomProvider, InstantWrapper, GameTransaction, RoundTransaction
  websocket/    WebSocketConfig, PresenceController, PlayerSessionRegistry, GameNotifierImpl
  config/       HttpsRedirectFilter (enabled via app.https-redirect.enabled)
```

**Key behaviors:**
- All state is held **in-memory** (Spring Data KeyValue — no database)
- `CleanUpService` removes games idle > 30 min (runs every 30 min via `@EnableScheduling`)
- Player identity is passed via `X-PLAYER-ID` request header
- `EntityService` coordinates transactional updates across `GameService` and `RoundService`
- `EvaluationService` computes points after each round's selection phase
- State changes are pushed over STOMP/WebSocket (`/ws`); presence is tracked in
  `PlayerSessionRegistry`, and a disconnected player is marked *absent* (seat kept) rather
  than removed

**Game flow:**
1. Create game → join game → poll for round open → submit proposition → select proposition → view results → repeat

**Configuration** (`backend/src/main/resources/application.properties`):
- `round.proposition-submission-duration=5m`, `round.selection-submission-duration=1m`,
  `round.enter-limit-duration=3m`, `round.continue-wait-duration=45s`
- `game.minimum-players=3`, `game.maximum-players=12`, `game.idle-time-before-removal=30m`
- `app.https-redirect.enabled=true` — plain HTTP answers `301 → https://`, correct behind the
  TLS proxy, confusing locally
- The **`dev` profile** (`application-dev.properties`) is the one to use for local play: no
  HTTPS redirect, short timers, `game.maximum-players=5`

### Frontend (Angular 22, TypeScript strict)

```
src/app/
  component/
    initialization/   WelcomeComponent, JoinComponent, LobbyComponent
    game/             RoundComponent (EnterProposition, SelectProposition, SphinxDisplay),
                      ResultContainerComponent, CurrentGameInfoComponent, PromptDisplay
    count-down/, info/, error/, overlay-spinner/
  service/    GameService (facade over the generated @api services), StateService (app state),
              WsService (STOMP), CookieService, LoadingService, NotificationService,
              AppConfigService, HttpPollingInterceptor
  model/      GameState enum (drives UI routing), AppState, InitializationState
  api/        generated from openapi.json — git-ignored, imported as `@api`, never edit
  shared/     settings.ts (MAX_INPUT_LENGTH, GAME_ID_LENGTH), avatar.ts, util.ts
```

**Key behaviors:**
- No Angular Router — `GameState` enum drives which container is shown
- State changes arrive over the STOMP WebSocket (`WsService`); `HttpPollingInterceptor`
  additionally retries requests answered with 425 *Too Early*
- `StateService` is the single source of truth for player ID, game ID, and current state
- `gameId` / `playerId` / `playerName` are also stored in **cookies** for reconnect — cookies
  are shared by all tabs of a browser profile, which matters when testing several players
- On page unload, the Beacon API marks the player *absent* (it does not leave the game)
- URL param `?gameId=xyz` enables direct game joining and skips the cookie restore

### Testing

- **Backend**: JUnit 5 + Mockito, Jacoco enforces a per-package line-coverage floor (5%, DTOs
  excluded) — a green build is the floor, not the target. Test helpers in `TestHelper` and
  `TimeHelper`.
- **Frontend**: Jasmine + Karma, mocks in `src/app/testing/mock-services.ts`. Run headless.
- There is **no CI** — run the checks locally before opening a PR.
- Two-reviewer PRs required (one junior, one senior). All public methods need Javadoc (except getters/setters).

## Skills

`.claude/skills/` holds repo-specific skills (see [the index](.claude/skills/README.md)):
`conventions`, `api-change`, `playtest` (runs the app and opens a Safari tab per player),
`pr-ready`, `release`, `grill-me`, `worktree`.
