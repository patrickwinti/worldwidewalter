---
name: api-change
description: Use when changing the REST API of Worldwide Walter — adding or editing an endpoint, a request/response model, a status code, or anything under api/; when a controller no longer compiles against the generated ch.worldwidewalter.api interfaces; or when OpenApiSpecTest fails because openapi.json is stale or the served operations differ from the contract. Covers the spec-first chain from api/openapi.yaml to the Angular frontend.
---

# Changing the API contract

The API is **spec-first**. `api/openapi.yaml` and the files it references are the
single source of truth; both sides generate their code from it. Nothing under
backend `dto/` / `api/` or `frontend/src/app/api/` is hand-written — it is
regenerated on every build.

## The chain

```
api/openapi.yaml + api/paths/ + api/components/
   ├─ backend:  ch.worldwidewalter.dto (models) + ch.worldwidewalter.api (controller interfaces)
   │            → GameController / RoundController implement them
   │            → ch.worldwidewalter.mapper turns model objects into DTOs
   ├─ frontend: frontend/src/app/api/ (models + Angular services, imported as @api)
   │            → service/game.service.ts (hand-written facade) → components
   └─ openapi.json (repo root): single-file bundle, committed, guarded by OpenApiSpecTest
```

## Steps

1. **Edit the spec.** One file per path in `api/paths/` (e.g.
   `games.gameId.lobby.yaml`), one per schema / parameter / response under
   `api/components/`. A new path also needs its `$ref` entry under `paths:` in
   `api/openapi.yaml`. Write the `summary`, the `description`s and every status code
   the endpoint can produce — they are the documentation shown in Swagger UI.
   Reuse `components/responses/` (`GameNotFound`, `InternalServerError`, …) and
   `components/parameters/` (`GameIdPath`, `PlayerTokenHeader`, …) instead of repeating
   them.

2. **Follow the compiler on the backend.**

   ```bash
   mvn -pl backend -am compile
   ```

   The controllers implement the generated `GameControllerApi` / `RoundControllerApi`,
   so a changed signature shows up as a compile error until the controller matches.
   Map model → DTO in `ch.worldwidewalter.mapper` (`LobbyMapper`, `RoundMapper`, …), not in
   the controller. Generated models cannot carry `@JsonFormat`; the `*InUtc` timestamp
   format is set for every `Instant` in `config/JacksonConfig`.

3. **Regenerate and commit the bundle:**

   ```bash
   cd backend && mvn -Dopenapi.generate=true test -Dtest=OpenApiSpecTest
   ```

   Review `git diff openapi.json` — it should contain your change and nothing else.
   Commit it together with the spec change.

4. **Frontend.** The generated client is refreshed by the `pre*` npm hooks (`start`,
   `build`, `build-dev`, `test`, `test-headless`); force it with:

   ```bash
   cd frontend && npm run generate:api
   ```

   Add or adjust the call in
   [game.service.ts](../../../frontend/src/app/service/game.service.ts) rather than
   injecting a generated service into a component. The facade keeps what the
   generated code does not know about:
   - the secret `X-PLAYER-TOKEN` header, injected from `StateService`;
   - the 425 *Too Early* polling retry from `HttpPollingInterceptor`, plus
     `SKIP_LOADING` for background polls that must not show the spinner;
   - `markAbsentAfterDestruction`, which uses the Beacon API on page unload, and
     the retry around a player's own submission.

5. **Tests.** Controller tests (`GameControllerTest`, `RoundControllerTest`) for the
   new status codes and validation, mapper/service tests for the behaviour. Then:

   ```bash
   mvn -pl backend -am test
   cd frontend && npm run test-headless
   ```

## What OpenApiSpecTest checks

- `openapi.json` matches the bundle generated from `api/openapi.yaml` — if not,
  someone changed the spec without regenerating (step 3).
- The running app serves exactly the operations the contract declares — an
  endpoint added to a controller but not to the spec (or the other way round) fails.

## Rules of thumb

- Renaming a field is a breaking change for the frontend: the generated model
  changes and every call site using the old name stops compiling. Do both sides in
  one commit.
- WebSocket payloads (`/topic/games/{id}/lobby`, `/round`) reuse the same DTOs but
  are not part of the OpenAPI contract — check the STOMP subscribers too.
- The caller proves who they are with the secret `X-PLAYER-TOKEN` header (the
  disconnect beacon, which cannot set headers, sends it as its text/plain body) — never
  in the path or a query string, which end up in logs. Path segments and payloads only
  ever carry the public player id; resolve the token with `PlayerAuthenticationService`
  in the controller, and never put the token into a DTO other players can receive.
