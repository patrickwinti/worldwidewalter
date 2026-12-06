---
name: conventions
description: Use when writing or reviewing code in this repo — adding a backend service/controller/model class or an Angular component/service, or when asking "how do we do this here", "does this fit our conventions", "what does the team require before merging".
---

# House conventions

The team rules live in [guidelines.md](../../../docs/decisions/guidelines.md); this
is the working version of them, plus the patterns the existing code actually
follows. Match the surrounding code before matching this file.

## Backend (Spring Boot, Java 25)

Layering is strict: **Controller → Service → Repository → Model**. A controller
never touches a repository, a model never reaches out to a service.

- **The API is spec-first.** Endpoints and DTOs are defined in `api/openapi.yaml`;
  the backend generates `ch.zhaw.www.dto` and the controller interfaces in
  `ch.zhaw.www.api` from it. Change the spec first, then follow the compiler (see
  the `api-change` skill). Never hand-write a DTO.
- **Controllers** stay thin: implement the generated interface, delegate, map to a
  DTO, log the outcome.
- **DTOs** are the API boundary. Models never leave the service layer; the
  model → DTO mapping lives in `ch.zhaw.www.mapper` (`LobbyMapper`,
  `RoundStatusMapper`, …), not in the controller.
- **Services** own the rules. Interface plus `…Impl` (`GameService` /
  `GameServiceImpl`) so tests can mock the interface. Cross-aggregate changes go
  through `EntityService` and the `GameTransaction` / `RoundTransaction` helpers —
  never mutate a `Game` and a `Round` in two independent steps.
- **Errors** are the typed hierarchy in `service/` (`GameError`, `RoundError`,
  `PlayerError`, `PropositionError`), mapped to HTTP status codes in the
  controller. No raw `RuntimeException` across a layer boundary.
- **No time or randomness inline.** Use `InstantWrapper` and `RandomProvider` so
  tests can control both (`TimeHelper` in the test sources).
- **Everything is in memory.** Spring Data KeyValue, no database. Any state you add
  dies with the process and is cleaned up by `CleanUpService` after
  `game.idle-time-before-removal`.
- **Configuration, not constants.** Timers and limits belong in
  `application.properties` via `GameProperties`; `application-dev.properties`
  overrides them with short values for playtesting.
- **Javadoc on every public method** except getters and setters. Explain *why*, not
  what the signature already says — the good examples in this codebase document a
  decision (see `AppComponent.markAbsent`, `HttpsRedirectFilter`).

## Frontend (Angular 22, TypeScript strict)

- **No router for game flow.** The `GameState` enum in `StateService` decides which
  container is rendered; `InitializationState` does the same inside the welcome /
  join / lobby flow. Do not add routes for game screens.
- **`StateService` is the single source of truth** for player id, game id, player
  name and current state. Components read it, they do not keep their own copy.
- **HTTP goes through `GameService`** (the facade), never through the generated
  `@api` services directly, and never through a bare `HttpClient`.
- **Generated code is off limits.** `frontend/src/app/api/` is regenerated on every
  build; anything hand-written there is lost.
- **`ChangeDetectionStrategy.OnPush`** on new components, with
  `ChangeDetectorRef.markForCheck()` after async work — most components already do
  this; a few older ones (e.g. `AppComponent`) still use `Eager`.
- **The player's seat goes through `SessionService`** (start, resume, leave), so the
  cookies, `StateService` and the WebSocket never get out of step.
- Shared limits live in `shared/settings.ts` (`MAX_INPUT_LENGTH`,
  `GAME_ID_LENGTH`); reuse them instead of retyping numbers in a template.
- **UI text is German**, user-facing error messages included ("Spiel nicht
  gefunden."). Code, comments and commit messages are English.

## Tests

- Backend: JUnit 5 + Mockito, helpers in `TestHelper` / `TimeHelper`. Every public
  method of a feature branch is expected to be unit tested; Jacoco enforces a
  (deliberately low) line-coverage floor per package, so a green build is the
  minimum bar, not the goal.
- Frontend: Jasmine + Karma, mocks in `src/app/testing/mock-services.ts`. Run
  headless (`npm run test-headless`) — it regenerates the API client first.
- Test the round mechanics through the state machine, not through the clock: fake
  time with `TimeHelper` rather than sleeping.

## Docs and process

- Update `docs/diagrams/*.plantuml` when the class or sequence structure changes —
  the team treats the diagrams as living documentation.
- New domain terms go into [the glossary](../../../docs/decisions/Glossary.md).
- Small branches, small PRs, one feature per branch; `main` always runs.
- Two reviewers per PR: first a less experienced one, then an experienced one.
- **Never stage, commit or push unless explicitly asked**, and never rewrite
  published history.
