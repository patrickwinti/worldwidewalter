# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Rules

- Use Context7 MCP (`mcp__context7__resolve-library-id` + `mcp__context7__query-docs`) to fetch current documentation for any library or package used in this project (Spring Boot, Angular, etc.) before answering questions or making changes involving them.

- Only stage, commit, or push when explicitly asked to (including via the "Create PR" flow). Never do so on your own initiative, and never rewrite published history (`git commit --amend`, `git rebase`, or force-push on a pushed branch) unless explicitly asked.

## Project Overview

**Worldwide Walter** is a multiplayer web-based party game where players fill in the gaps of a
prompt and try to deceive the others into selecting their answer as the one coming from the
"Sphinx" (a rotating role). Monorepo: Spring Boot backend + Angular frontend, packaged into a
single fat jar (the built Angular app is copied into the backend's `static/`).

**Stack:** Java 25, Spring Boot 4.2.1, Maven multi-module · Angular 22, TypeScript 6, RxJS 7 ·
in-memory state only (no database) · STOMP over WebSocket + HTTP long-poll retries.

**CI/CD is GitHub Actions** (`.github/workflows/`): `ci.yml` tests every PR and push to `main`,
`release.yml` / `release.sh` open a release PR, `deploy.yml` builds, deploys and tags it once
that PR is merged. See "Release" below.

## Commands

### Full build (backend + frontend)
The reactor builds the frontend module first (downloads its own Node/npm via
`frontend-maven-plugin`, runs `npm install`, runs the headless Karma tests in the `test` phase,
then `ng build`) and copies `frontend/dist/frontend/` into the backend jar.

```bash
mvn clean install              # Prod build (prod profile is active by default)
mvn -P dev clean package       # Dev build (frontend uses environment.dev.ts -> localhost:8080)
mvn clean package              # Runs backend + frontend tests, then packages
```

Run the packaged app (the `dev` profile turns off the HTTPS redirect, which nothing answers locally):

```bash
java -jar backend/target/backend-*.jar --spring.profiles.active=dev
```

### Backend only

```bash
mvn -pl backend -am test                     # Backend tests
cd backend && mvn clean package -DskipTests  # Package without tests
```

Note: the backend module depends on the `frontend` artifact at runtime scope, so a clean build of
`backend` alone still needs the frontend module in the reactor (`-am`) — which also runs the
frontend's headless Karma tests, since they are bound to the `test` phase. `cd backend && mvn
test` works only once the `frontend` artifact has been installed into the local repository by a
previous full build.

### Frontend only

```bash
cd frontend && npm run start          # ng serve on :4200, dev config -> API/WS at localhost:8080
cd frontend && npm run test           # Karma (interactive)
cd frontend && npm run test-headless  # Karma once, headless Chrome
cd frontend && npm run build-dev      # Dev build
cd frontend && npm run build          # Production build (prod config, hashed output)
```

`ng serve` defaults to the **dev** configuration, `ng build` to **prod** — the difference is the
`environment.ts` file replacement (`/api` + `/ws` relative in prod, absolute `localhost:8080` in dev).

### Docker

```bash
./build-image.sh                              # mvn clean package + docker build -> worldwidewalter:local
./build-image.sh worldwidewalter:<version> --push # also tag/push ghcr.io/patrickwinti/worldwidewalter
docker-compose up --build -d                  # Start on port 8080 with the dev profile
```

### Release (GitHub Actions)

```bash
./release.sh patch|minor|major   # bump on release/<version>, open PR "Release <version>"
```

`main` only takes changes through pull requests, so a release is a PR too. Same from the
phone: Actions → **Release** → patch/minor/major. **Merging the release PR releases it.**
Rollback: Actions → **Deploy** → an existing version (no rebuild).

- `ci.yml`: `mvn verify` on every PR and push to `main` (x86 runner, Chrome for Karma).
- `release.yml`: runs `release.sh` on `main` (needs "Allow GitHub Actions to create and approve
  pull requests"). A PR opened with the workflow token gets no CI run; the Deploy build runs
  all tests anyway.
- `deploy.yml`: on every push to `main` it reads the `pom.xml` version; if `v<version>` is not
  tagged yet (a release PR was merged) it builds the jar with all tests on x86, the image for
  `linux/arm64` (the CAX11) via `build-image.sh`, pushes `<version>` + `latest` to GHCR, copies
  `deploy/compose.yaml` + `deploy/remote-deploy.sh` to `~/worldwidewalter` and runs the script
  there (pins `IMAGE_TAG` in `.env`, pulls, restarts, waits for the app), reads `/api/version`,
  and only then tags the commit `v<version>`. Started by hand it deploys an existing tag.
  Needs the repo secrets `HETZNER_HOST`, `HETZNER_USER`, `HETZNER_SSH_KEY`, `HETZNER_PORT`.

TLS and routing are **not** in this repo: the server's one Caddy (and its single Caddyfile)
lives in `patrickwinti/server` and reaches the app on the shared Docker network `web` by the
alias `worldwidewalter`. The repo is the source of truth for the app's setup; hand edits on
the server are overwritten. Every deploy ends the games in progress, since all state is in
memory. See the `release` skill.

**Versioning:** `pom.xml` is the single source of the version (kept in sync with the module
parents and `frontend/package.json`); only `release.sh` changes it. It refuses a dirty tree, a
branch other than `main`, a `main` out of step with `origin/main`, an already-released version
or an open release branch. Tags `v<version>` are set by the Deploy workflow after a deploy. The running version is served at
`GET /api/version` (from Spring Boot's build-info, revision passed in by `build-image.sh`) and
shown in the footer; images carry `org.opencontainers.image.version` / `.revision` labels.

The `Dockerfile` only copies `backend/target/backend-*.jar` — the Maven build must run first
(`build-image.sh` does this for you).

### API documentation
Swagger UI: `http://localhost:8080/swagger-ui.html` (shows the committed `openapi.json`
bundle); springdoc's view of the running controllers: `/api-docs`. Both are **off by default**
(`springdoc.*.enabled=false`, so in production too) and on in the `dev` and `test` profiles. The
static `/openapi.json` is always served.

### API contract (OpenAPI) — spec-first
`api/openapi.yaml` and the files it references are the **single source of truth** for the REST
API. They are hand-maintained and split by concern:

```
api/
  openapi.yaml              root document: info, servers, tags, paths (all $ref)
  paths/                    one file per URL, e.g. games.gameId.rounds.yaml
  components/schemas/       one file per DTO
  components/parameters/    reusable path/header parameters
  components/responses/     responses repeated verbatim across operations
```

**Nothing in `dto/` or `api/` on the backend, or `frontend/src/app/api/`, is hand-written.**
To change the API, edit the spec first, then follow the compiler.

- **Backend** generates DTOs (`ch.worldwidewalter.dto`) *and* controller interfaces
  (`ch.worldwidewalter.api`) via `openapi-generator-maven-plugin` into
  `backend/target/generated-sources/openapi`, during `generate-sources`. `GameController` and
  `RoundController` implement those interfaces, so paths, verbs and payload types cannot drift
  from the contract without breaking the build.
- Logic that used to live on the hand-written DTOs is in `ch.worldwidewalter.mapper`
  (`LobbyMapper`, `RoundStatusMapper`, `RoundMapper`, `ResultMapper`).
- Generated models carry no `@JsonFormat`, so the `*InUtc` wire format
  (`yyyy-MM-dd HH:mm:ss`, UTC) is pinned globally for
  `Instant` in `ch.worldwidewalter.config.JacksonConfig`. Note Spring Boot 4 uses **Jackson 3**
  (`tools.jackson`), not `com.fasterxml.jackson.databind`. The same class makes requests strict: a value
  of another type than the contract says (1.5 rounds, a number as an answer) is a **400**, not converted.
- **Frontend** generates its models and typed Angular HTTP services from the same spec into
  `frontend/src/app/api/` (git-ignored, imported via the `@api` path alias), automatically via
  the `pre*` npm hooks before `start` / `build` / `build-dev` / `test` / `test-headless`; by hand
  with `cd frontend && npm run generate:api`. Config: `frontend/openapitools.json`.
- `frontend/src/app/service/game.service.ts` is a thin facade over the generated services
  (`GameControllerService` / `RoundControllerService`) — component call sites stay unchanged.
- **`openapi.json` at the repo root is a generated bundle, not a source file.** Regenerate and
  commit it after every spec change:
  ```bash
  cd backend && mvn -Dopenapi.generate=true test -Dtest=OpenApiSpecTest
  ```
  `OpenApiSpecTest` fails `mvn test` if the bundle is stale, or if the running application
  serves a different set of operations than the contract declares.
- `openapi-generator-cli` needs a JVM on `PATH` (already present in every Maven build).
- WebSocket/STOMP messages are **not** part of the OpenAPI contract; the payloads reuse the same
  DTOs (`LobbyDto`, `RoundStatusDto`).

## Architecture

### Backend (`backend/src/main/java/ch/worldwidewalter`)

Layered MVC: **Controller → Service → Repository → Model**

```
ch.worldwidewalter/
  controller/   GameController, RoundController, CustomPromptController (REST under /api, @CrossOrigin per controller),
                CapacityExceptionHandler (503 + Retry-After when the server is full)
  service/      GameService, RoundService, CustomPromptService, EntityService, EvaluationService,
                AwardService, CleanUpService, LobbyMaintenanceService, RoundMaintenanceService,
                GameNotifier (interface),
                GameError / RoundError / PlayerError / PropositionError / CustomPromptError hierarchies
  websocket/    WebSocketConfig, ClientDestinationInterceptor, PresenceController,
                WebSocketEventListener, PlayerSessionRegistry, GameNotifierImpl (STOMP broadcast)
  config/       HttpsRedirectFilter, SecurityHeadersFilter, JacksonConfig (UTC timestamp wire format)
  ratelimit/    RateLimitFilter (HTTP), StompRateLimitInterceptor (STOMP frames), RateLimiter,
                TokenBucket, ClientIpResolver + IpRange, RateLimitProperties, RateLimitConfiguration
  model/        Game, Round, Player, Proposition, Answer (duplicate rules), Prompt, CustomPrompt,
                VisibleText (is there anything to see), WalterText (the placeholder in a sentence), Deck, Language, Award
  repository/   GameRepository (Spring Data KeyValue, in-memory), PromptRepository,
                TextResourceReader (loads deck_en.txt / deck_de.txt and deck_dirty_en.txt / deck_dirty_de.txt)
  api/          generated controller interfaces (target/generated-sources, from api/openapi.yaml)
  dto/          generated request/response models (target/generated-sources, from api/openapi.yaml)
  mapper/       model -> DTO mapping (LobbyMapper, LanguageMapper, DeckMapper, CustomPromptMapper, RoundStatusMapper,
                RoundMapper, ResultMapper, LaughsMapper)
  utils/        RandomProvider, InstantWrapper, GameTransaction, RoundTransaction
  GameProperties   @Value-bound durations/limits from application.properties
```

**Key behaviors:**
- All state is held **in-memory** (Spring Data KeyValue — no database); restarting the app drops
  every game.
- `EntityService` is the only way to mutate a game/round: `editGame(id, transaction)` applies the
  change under a pessimistic lock and saves — never mutate a `Game` fetched via `getGame`.
- `CleanUpService` removes games idle > `game.idle-time-before-removal` (scheduled via
  `@EnableScheduling`). Every edit counts as activity, so polls must not edit a game they cannot
  change: players who only wait (e.g. for a third player) do not count as active. While a player still
  has a live WebSocket session (`PlayerConnections`; `Player.connected` is also true for somebody who
  never opened one), a game is kept for `game.idle-time-before-removal-while-connected` instead.
- **Flood protection** keeps a request flood from exhausting the in-memory state; everything is
  in-process (no external store) and configured under `rate-limit.*`:
  - At most `game.maximum-open-games` games exist at once. `EntityService.saveNewGame` checks the
    count under the same lock as the save; one more creation is answered with **503** and
    `Retry-After: 60` (`GameError.TooManyOpenGamesException` → `CapacityExceptionHandler`). There
    is no separate cap on total players: `maximum-open-games × game.maximum-players` bounds it.
  - `RateLimitFilter` keeps per-client-IP token buckets (hand-written `TokenBucket`, so time comes
    from `InstantWrapper` and no dependency is needed) and answers **429** with `Retry-After`
    (whole seconds) and a short text/plain body: tight limits on `POST /api/games` and
    `POST /api/games/{id}/players`, one loose limit for every other `/api` request, one for the
    `/ws` handshake. Static files are not limited. Limits are sized for about four full tables
    behind one Wi-Fi (one IP); IPv6 clients are limited per /64. Paths are matched with Spring's
    `PathPattern`, like the controllers, so encoded or `;x` variants do not slip past.
  - The general limit is per IP, not per player token: a token is client-chosen until it has been
    looked up under the game lock, so made-up tokens would each open a new bucket.
  - `StompRateLimitInterceptor` limits the STOMP frames per WebSocket session (heartbeats and
    `DISCONNECT` are never counted or dropped); excess frames are dropped silently.
  - **Client IP:** `ClientIpResolver` reads the *unwrapped* container request: `X-Forwarded-For`
    is only believed when the socket peer is in `rate-limit.trusted-proxies` (loopback + private
    ranges, i.e. Caddy on the `web` network), and is read from the right (the rightmost
    untrusted hop). Not `getRemoteAddr()` after `ForwardedHeaderFilter`, which takes the leftmost,
    client-controlled hop from any peer. RFC 7239 `Forwarded` is never read.
  - **Shared addresses:** a client address that is itself in a trusted range is a gateway hiding
    many people, so it gets `rate-limit.shared-client-factor` times the per-IP limits (and one
    warning in the log). A safety net that production should not need: the Docker network `web`
    has IPv6 (see `docs/ipv6-web-network.md` in `patrickwinti/server`). On an IPv4-only `web`,
    `docker-proxy` would relay every IPv6 visitor to Caddy as the network's gateway.
  - Buckets that have refilled completely are evicted every `rate-limit.eviction-interval`; each
    limiter tracks at most `rate-limit.max-tracked-clients` keys and lets new clients through
    untracked beyond that (the open-games cap still bounds memory).
- `LobbyMaintenanceService` runs every `lobby.host-check.interval` and, for lobbies only,
  reassigns the host if the current one is gone and re-broadcasts the lobby when presence changed
  (presence expiry produces no request or WS event of its own).
- **Player identity** has two halves. The **public player id** (`PlayerDto.id`) is safe to
  broadcast: the lobby, the host marking, the sphinx of a round and the `{playerId}` path segments
  use it. The **secret player token** (32 `SecureRandom` bytes, URL-safe Base64, from
  `RandomProvider.getPlayerToken`) is handed out only in the owner's own `PlayerCredentialsDto`
  (create, join, rejoin) and authenticates every request: the `X-PLAYER-TOKEN` header (the
  frontend interceptor adds it), the text/plain body of the disconnect beacon, and the
  `playerToken` header of `/app/presence/register` over STOMP.
- Controllers resolve the token to the player first (`PlayerAuthenticationService`, lookup via
  `EntityService` under the game lock, constant-time compare in `Player.hasToken`) and pass only
  the public id on — services, logs and payloads never see the token (`Player.toString` excludes
  it). An unknown token, or one that belongs to another player than the `{playerId}` in the path,
  is answered with **403** (`PlayerError.InvalidTokenException`); a player may only leave, rejoin
  or mark absent themselves.
- `EvaluationService` computes points after each selection: selecting the sphinx's proposition
  scores the selector; the sphinx scores only if some non-sphinx proposition was also selected;
  the sole submitter of a chosen non-sphinx proposition scores; the sphinx may not select, and a
  player may not select their own unique proposition.
- **Laughs** (`RoundService.setLaugh`): one per player and proposition, not on one's own (nor a shared one),
  idempotent, without points. Refused with 425 until the round is over, so neither a count nor the
  403 for an own answer can give an author away; possible afterwards for every round still kept, also
  by players who are behind the others. `LaughsDto.revision` orders the counts, which reach a
  client by response, broadcast and refetch.
- **The sphinx's guesses** who wrote what (`RoundService.guessAuthors`, during the selection phase
  only) replace each other as a whole. No phase waits for them and they give no points. Only the
  sphinx's own `PropositionSelectionDto` carries the candidates (sorted by name) and saved guesses; whether
  they are right is first told by the round results, like all authors.
- `AwardService` computes the awards of the match for `GET /games/{id}/results` from
  `Game.getFinishedRounds()` (a round running when the game ends never counts). Its Javadoc and
  constants define the rules: tied winners share, more than three or too little data means no award.
  Once the game has ended, those who were in it then stay the candidates (`Game.getNamesOfAwardCandidates`).
- Votes score at once, but rankings show `Game.getSettledPoints()`, without the round still being voted
  in: the points would tell the remaining voters what the others picked.
- **Duplicate answers:** `Answer` decides by the rules of the game's language whether two answers are
  the same; `docs/glossary.md` lists the rules with examples and `AnswerTest` has them as a table.
  Change all three together. A wrong merge is worse than a missed duplicate (merged answers score
  nothing), so no typo matching. It is for comparison only: `Proposition` keeps every author's
  spelling and shows the most common one, chosen from the texts alone, so that it says nothing
  about the sphinx or who answered first.
- **Custom prompts:** any player may add prompts in the lobby (`CustomPromptService`), within the
  limits `game.custom-prompts.*`, which count prompts still to be played. `WalterText` recognises the
  placeholder in any case and stores the sentence the way the decks do. `Game.consumePrompt` plays
  them alternately with the deck (a custom one opens the match), each once, in turns by author (`shuffleCustomPrompts` at the start); those
  not reached stay for the next match. A player who leaves takes theirs along, an absent one does
  not. The texts go only to their author: broadcasts and `LobbyDto` just carry the number.
- `HttpsRedirectFilter` redirects HTTP→HTTPS behind the reverse proxy; enabled by
  `app.https-redirect.enabled` (off in the `dev` and `test` Spring profiles). See
  `docs/tls-www-setup.md`.
- `SecurityHeadersFilter` sends the CSP and the other security headers on every response, HSTS
  only over HTTPS. A new external host (font, image, API) must be added to its CSP. Inline
  scripts are blocked, so `inlineCritical` must stay off in `frontend/angular.json`.

**Round progress:** a phase closes when no *present* active player still owes their part
(`Game.getPlayersMissing*`), not when a number of answers is reached: answers of players who left
stay in the round but do not replace those of present ones. Enough present players are needed only
to *start* a round (`Game.hasEnoughPlayers`), and only a present one can become the
sphinx; a running one keeps taking answers however many are absent. A phase closes early with at least two propositions or one selection, so two players who are
left can finish the round; the next one starts only with enough players again
(`RoundStatusDto.missingPlayers`), and until then the results screen blocks "Continue" and shows the
game code. The
collections in `Game`, `Round` and `Proposition` are concurrent/copy-on-write, because mappers and
broadcasts read them outside the lock.

When the last player who owes something drops out or leaves, no submission closes the phase:
`Game.closeCompletedPhase` does, called by `RoundMaintenanceService` (every
`round.phase-check.interval`), by the requests that read the propositions or results, by a vote, and
before a returning player counts as present again. So voting always gets its full time and a closed
phase never reopens; a player who returns after the propositions closed may still vote, their late
answer gets a **409**. `RoundMaintenanceService` also re-broadcasts the round status, without editing
the game, when the present players of a running game changed.

**The sphinx** is drawn at random among the present players who are due (`RoundServiceImpl.selectSphinx`):
everybody has their turn before anybody has another one, and a new cycle does not begin with the previous
sphinx if somebody else is due. The first round waits for everybody present in the lobby, like later ones
for the players of the round before (`Game.allExpectedPlayersEntered`, with `round.continue-wait-duration`
as backstop), or else only the quickest devices could provide its sphinx.

**Extra time:** the vote never opens without the sphinx's answer. If it is missing when the time is up, the
sphinx alone gets `round.sphinx-extra-time` more (`Round.isInExtraTime`), once per round. An absent sphinx's
extra time starts as soon as nobody present has anything left to do. Their answer opens the vote at once,
with its full time. Without one, or as soon as they leave the game, the round is over without a vote or
points. `Round` works the extra time out from the clock; `Game.closeCompletedPhase` records and announces it.

**Latecomers:** who joins or comes back while a round is past its answers gets a **425** and so enters
the next one by themselves. They do not open it as long as a player of the last round may still be looking
at the results (`Game.mayOpenNextRound`), and it waits for exactly those players (`expectedToContinue`).
Who joins while a round holds an answer of somebody who has left is a latecomer as well
(`Game.canEnterCurrentRound`): it may be the same person, coming back for a second answer.

**End of the game:** a game lasts `Game.numberOfRounds` rounds, chosen at creation
(`GameCreationRequestDto.numberOfRounds`, 1–50, default `game.default-number-of-rounds`). In the last
round and on its results the host may add one round (`POST /games/{id}/extend`), which becomes the new
last one, so a double tap gets a **409** instead of a second round. Once the last round is over
(`Game.isAwaitingExtension`) nobody can start another; `RoundMaintenanceService` ends the game when the
host has not extended it within `round.extension-wait-duration` (`RoundStatusDto.extensionRemainingMs`).
Extending and ending take the same lock, so exactly one wins; after the end every request of a round,
and extending or starting, gets a **410** (`restart` leads back to the lobby). Votes of a round that is cut off do not count, and
`Game.getFinalStandings` freezes the ranking, so players who leave stay in it. A restart brings back the
chosen number of rounds.

**Presence and host handling:**
- Players are **connected**, or **disconnected but still present** for a 10 s grace period
  (`Game.DISCONNECT_GRACE`) — a short hiccup must not drop them from a round or the
  minimum-player check.
- Disconnect is detected two ways: the STOMP `SessionDisconnectEvent`
  (`WebSocketEventListener` → `PlayerSessionRegistry`) and a Beacon `POST
  /games/{id}/players/{playerId}/disconnect` (token as body) on `pagehide`. A (re)connecting
  socket registers via `/app/presence/register` with its token and clears the grace timer; a
  registration with an unknown token is ignored. `PlayerSessionRegistry` tracks live sessions per
  player (keyed on the public id the token resolved to): a socket close only disconnects the
  player when it was their last session for the game, and the Beacon is ignored while any
  session is still live.
- Leaving (`DELETE .../players/{id}`) removes the player and their points; marking absent keeps
  their seat so a reload can rejoin. The frontend deliberately marks absent, never leaves, on
  unload.
- The **host** creates the game, and is the only one who may start, extend, end, or restart it. The
  host role is reassigned to a random present player (of the current round if there is one, so not to somebody
  who has just joined: `Game.getHostCandidates`) when the host leaves or their grace period lapses,
  in the lobby (`LobbyMaintenanceService`), in a running game and on the final screen
  (`RoundMaintenanceService`). A host who returns later does not get it back.

**Real-time (STOMP):**
- Endpoint `/ws`, simple broker on `/topic`, app prefix `/app`. Besides the app's own origin only
  `WebSocketConfig.ALLOWED_ORIGINS` may connect; it must match `@CrossOrigin` on the controllers.
- Clients may only send to `/app/...`: `ClientDestinationInterceptor` silently drops every other
  client message on the inbound channel, since the simple broker would relay one sent to `/topic/...`
  to all subscribers (forged lobby and round messages). They may only subscribe to the exact topics
  `/topic/games/{gameId}/lobby`, `.../round` and `.../laughs` with a literal game id (letters and
  digits): the broker takes patterns, so `/topic/**` would receive every game's broadcasts. A new
  topic must be added to `ClientDestinationInterceptor`. It is always on, also with
  `rate-limit.enabled=false`, and runs after `StompRateLimitInterceptor`, so that dropped frames
  still count towards the limit. Server broadcasts use the broker channel and are not affected.
- `/topic/games/{gameId}/lobby` → `LobbyDto` (players present, host, started/ended, minimum).
- `/topic/games/{gameId}/round` → `RoundStatusDto` (phase, expected/completed counts, names still
  being waited for, host, round number and total, gameStarted, gameEnded, time left to extend, time
  left of the extra time, whether the round can still be entered).
- `/topic/games/{gameId}/laughs` → `LaughsDto` (counts of one finished round, named by `roundId`: players
  may be looking at different rounds). `AnswerRevealComponent` follows it while the results are open.
- Broadcasts carry the whole state, so the last one must be the newest: `GameNotifierImpl` reads and
  sends the state under a lock per game, and `setPreservePublishOrder` keeps the order on the way to each client.
- The service layer only depends on the `GameNotifier` interface; `GameNotifierImpl` in
  `websocket/` is the transport.
- A fresh subscription only receives future messages, so a client that subscribes also fetches an
  initial snapshot over REST. Messages sent while the socket is down are lost too, so
  `LobbyComponent` fetches `GET /games/{id}/lobby` again after every (re)connect
  (`WsService.getConnectedObservable()`); otherwise a missed start would strand the player there. It also
  does so every 10 s, since the removal of an idle game is not broadcast: a **404** takes the player back
  to the welcome page. Reading the lobby does not keep the game alive.
- `GameStatusService` (frontend) is the only subscriber of the round topic, for as long as the game
  container is on screen, with a `GET /games/{id}/rounds/status` snapshot at the start and after every
  (re)connect; the answer screen, the results and the final screen also poll it every 2 s. It moves the client to the
  final screen or back to the lobby, whatever it is doing. `OverlaySpinnerComponent` names the players a
  round is waiting for from it, `GameProgressComponent` shows the round number and the host's controls.

**HTTP polling:** endpoints that wait for other players answer **425 Too Early**; the frontend
interceptor retries after 1 s and flags the wait as "waiting for players". Round phases also have
server-side timers as a backstop. A state that waiting cannot change is a **409** instead (e.g.
asking for the propositions of a finished round), and a **410** means the game has ended: the
interceptor takes the player to the final screen, also if the broadcast was lost. A **429** is retried after `Retry-After`
(1–30 s, at most 5 times in a row), except for creating and joining a game
(`RETRY_WHEN_THROTTLED` = false), where the page shows `common.tooManyRequests`; a **503** on
creation shows `common.serverFull`. Requests of a running round, and the lobby
refresh after a reconnect, also carry `RETRY_UNREACHABLE`: they are repeated while the backend
cannot be reached (no response, 502–504), so they must stay idempotent.

**REST endpoints** (all under `/api`):

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/games` | Create game, register creator as host |
| POST | `/games/{gameId}/players` | Join |
| DELETE | `/games/{gameId}/players/{playerId}` | Leave (removes player + points) |
| POST | `/games/{gameId}/players/{playerId}/disconnect` | Mark absent (Beacon on `pagehide`) |
| POST | `/games/{gameId}/players/{playerId}/rejoin` | Rejoin after reload |
| GET | `/games/{gameId}/lobby` | Lobby snapshot |
| GET / POST | `/games/{gameId}/prompts` | Own custom prompts and the limits / add one (lobby only) |
| DELETE | `/games/{gameId}/prompts/{promptId}` | Remove an own custom prompt (lobby only) |
| POST | `/games/{gameId}/start` / `/extend` / `/end` / `/restart` | Host-only lifecycle |
| PUT | `/games/{gameId}/rounds` | Enter/continue into the current round (`?resume=true`: stay at the results of a finished one) |
| GET | `/games/{gameId}/rounds` | Current round for this player and their next step |
| GET | `/games/{gameId}/rounds/status` | What the round is waiting for |
| GET | `/games/{gameId}/results` | Overall ranking and awards |
| POST | `/rounds/{roundId}/propositions` | Submit proposition |
| GET | `/rounds/{roundId}/propositions` | Propositions to select from |
| POST | `/rounds/{roundId}/propositions/{propositionId}` | Select proposition |
| PUT / DELETE | `/rounds/{roundId}/propositions/{propositionId}/laugh` | Laugh about a proposition, or take it back |
| PUT | `/rounds/{roundId}/author-guesses` | Sphinx guesses the authors (optional) |
| GET | `/rounds/{roundId}/results` | Round results |

**Game flow:**
1. Create game (host) → others join via `?gameId=xyz` → **lobby** (live over WS) → host starts
2. Round: enter/continue → submit proposition → select proposition (the sphinx guesses the authors
   meanwhile) → reveal of the propositions one by one + ranking
3. Repeat for the chosen number of rounds, plus those the host adds, or until the host ends the game →
   final screen with the ranking and awards for everybody; `restart` puts the same players back in the lobby with
   scores reset (the prompt deck continues where it left off).

**Configuration** (`backend/src/main/resources/application.properties`; the `dev` profile in
`application-dev.properties` shortens the timers and lowers the player cap):
- `round.proposition-submission-duration=5m`, `round.selection-submission-duration=1m`
- `round.sphinx-extra-time=1m`
- `round.enter-limit-duration=3m`, `round.continue-wait-duration=45s`
- `round.extension-wait-duration=2m`, `game.default-number-of-rounds=10`
- `game.minimum-players=3`, `game.maximum-players=12`, `game.idle-time-before-removal=30m`,
  `game.idle-time-before-removal-while-connected=6h`
- `game.maximum-open-games=500` (global cap; 503 beyond it)
- `game.custom-prompts.maximum-per-player=2`, `game.custom-prompts.maximum-per-game=40`,
  `game.custom-prompts.maximum-gaps=3`; the maximum length (200) is in `api/`, like the 20 for names and the 42 for answers
- `clean-up-service.game-cleanup.interval=PT5M`, `lobby.host-check.interval=PT2S`,
  `round.phase-check.interval=PT2S`
- `rate-limit.enabled=true`, `rate-limit.trusted-proxies=127.0.0.0/8,::1/128,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,fc00::/7`,
  `rate-limit.shared-client-factor=10`, `rate-limit.max-tracked-clients=10000`, `rate-limit.eviction-interval=PT1M`
- Per client IP, as burst `capacity` refilled completely after `refill-period`:
  `rate-limit.create-game` 20 / 1h, `rate-limit.join-game` 60 / 10m, `rate-limit.api` 3000 / 1m
  (50 req/s sustained, everything else under `/api`), `rate-limit.websocket-handshake` 120 / 5m;
  per WebSocket session `rate-limit.websocket-messages` 30 / 30s
- The `dev` and `test` profiles raise all of these limits (and `game.maximum-open-games`) far above
  what a playtest or `GameIntegrationTest` sends; tests that need tight limits set them with
  `@SpringBootTest(properties = ...)` (see `RateLimitIntegrationTest`).
- `prompt.deck-en.location=classpath:deck_en.txt`, `prompt.deck-de.location=classpath:deck_de.txt`,
  `prompt.dirty-deck-en.location=classpath:deck_dirty_en.txt`, `prompt.dirty-deck-de.location=classpath:deck_dirty_de.txt`
- `app.https-redirect.enabled=true`, `server.request.header.forwarded.strategy=framework`
- `Game.MIN_PLAYERS_TO_CONTINUE` (3) is a constant in the model, not a property.

### Frontend (`frontend/src/app`)

```
app.module.ts            NgModule-based (no standalone components), bootstrapped from main.ts
component/
  initialization/        InitializationContainer, Welcome, Join, Lobby, CustomPrompts
  game/                  GameContainer, GameProgress, FinalScreen, Round (EnterProposition, SelectProposition,
                         AuthorGuess, SphinxDisplay), ShowRanking (ResultContainer, AnswerReveal,
                         RevealedAnswer, RankingDisplay, Awards), CurrentGameInfo, PromptDisplay
  count-down/ error/ info/ language-switch/ notification/ overlay-spinner/ qr-code/
service/    GameService (facade over @api), SessionService (join/resume/leave), StateService,
            GameStatusService (round topic, host actions), WsService (STOMP), CookieService, NotificationService, LoadingService,
            AppConfigService, HttpPollingInterceptor, LanguageService,
            WakeLockService, TurnSignalService, ShareService (phone features)
i18n/       en.ts / de.ts (interface texts), TranslatePipe (`t`)
model/      GameState enum (drives UI routing), AppState, InitializationState, WalterReplacement
shared/     util.ts, avatar.ts (deterministic initials/hue), settings.ts (input limits),
            prompt.ts (gaps in a sentence being typed), reveal-progress.ts
testing/    mock-services.ts (Jasmine spy factories used by the specs)
api/        GENERATED from api/openapi.yaml — git-ignored, never edit, import via '@api'
```

**Key behaviors:**
- `@angular/router` is imported but has **no routes** — the `GameState` enum in `StateService`
  decides which container is rendered.
- Two update channels: WebSocket pushes for lobby/round status, and the 425 long-poll retry for
  the request-driven game steps. The waiting overlay combines both: the 425 flag decides *that*
  it is a wait for others, the round status says *who* is missing and how far the phase has got.
  The interceptor re-raises that flag on every retry, so consumers must react to transitions
  (`distinctUntilChanged`) rather than to each emission.
- `StateService` is the single source of truth for player ID (public), player token (secret),
  game ID, player name and state. Components compare against the public id (host, sphinx); only
  `GameService`, the interceptor and `WsService` use the token.
- `SessionService` owns the player's seat: it keeps `StateService`, the `gameId` / `playerId` /
  `playerToken` / `playerName` cookies (`SameSite=Strict`, `Secure` on HTTPS), the WebSocket and the
  screen wake lock in sync; a remembered game without a token is not offered for resuming. After a reload the welcome page offers to
  resume the remembered game (lobby if not started yet, final screen if it has ended), and an attempt that fails forgets it
  only on a 403 or 404: after any other error the player can try again. The app bar offers to leave
  it, in the lobby as well. Entering a different game leaves the previous one.
- When the page goes away (`pagehide`; `unload` is blocked in current Chromium) the Beacon API
  marks the player **absent** (not "leave"), preserving seat and points. Not sent on
  `visibilitychange`: a backgrounded tab keeps its live socket, so the backend would ignore it.
- Countdowns do not trust the device's clock: the backend sends the time left (`submissionRemainingMs`,
  `selectionRemainingMs`), and `GameService` turns it into a deadline on the local clock when the
  response arrives (`withDeadline` in `model/timed.ts`). The `*InUtc` deadlines are no longer read
  by the frontend; they stay for pages loaded before this change.
- `RoundDto.nextStep` (propose / select / results) tells a client where the player left off, so a
  reload continues the running round in any phase. The first `enterRound` of a page load passes
  `resume=true`, or a reload at the results would already start the next round.
- `ResultContainerComponent` tells a player who is still at the results that the next round waits, has
  started or is under way (from the round status). It does not move them on: somebody who has put the phone
  down would hold up everybody in the round.
- `RoundComponent` follows the round status (polled too) while a player is writing, and moves them on when their
  answer is no longer accepted, e.g. because the sphinx has left. It keeps the sphinx on the answer screen when the
  time runs out without an answer, until the extra time starts (`extraTimeRemainingMs`), and when sending it failed.
- `AnswerRevealComponent` plays the reveal locally from the round results: least picked proposition
  first, the sphinx's last, then the projected ranking and "Continue". It can be skipped, is not played
  with `prefers-reduced-motion`, and its progress is kept in `sessionStorage` (`shared/reveal-progress.ts`)
  so that a reload goes on instead of starting over.
- `AwardsComponent` (`<www-awards [awards]="result.awards">`) shows the awards of
  `GameService.getResults` on the final screen; it renders nothing if there are none.
- `NotificationService` surfaces submissions that never reached the backend (shown as a toast by
  `NotificationComponent`); `GameService` retries
  a player's own proposition/selection twice before giving up.
- The UI is mobile-first and available in German and English. Its texts live in `i18n/en.ts` (which
  defines the keys) and `i18n/de.ts`; templates use the `t` pipe, code uses `LanguageService.t()`.
- The host picks the deck when creating a game (`GameCreationRequestDto.deck`: standard, mixed or dirty, always of the
  game's language). `LobbyDto.deck` shows everyone a badge in the lobby if it contains prompts for adults. The boolean
  `dirtyDeck` in both DTOs is deprecated and only there for pages loaded before `deck` existed.
- `CustomPromptsComponent` in the lobby adds and removes the player's own sentences, in a sheet (native `<dialog>`). It checks them while typing, but the
  server has the last word; the number of all sentences comes live with the lobby broadcast.
- The host picks the language of a game when creating it. It decides the prompt deck, and via
  `LobbyDto.language` every player's interface follows it. Outside a game `LanguageService` uses the
  player's own choice (`language` cookie), or else German.
- URL param `?gameId=xyz` enables direct joining. The lobby offers that link (`getJoinUrl`) as
  a QR code, which `QrCodeComponent` draws in the browser with `uqr` (small in the lobby, enlarged in a `<dialog>` on a tap), and behind a share icon:
  `ShareService` opens the device's share sheet; without `navigator.share` the icon copies the link.
- The site can be installed on a phone (`assets/manifest.json`, `assets/icons/`, tags in `index.html`): it then opens
  full screen from its icon, always at `/`. There is no service worker, so it needs a connection and always
  loads the deployed version.
- `WakeLockService` keeps the screen on from the lobby until the player leaves (`SessionService`
  holds and releases it). The browser drops the lock when the page is hidden; it is taken again when
  the page is back, or on the next tap if it was refused. Failures are silent.
- While the overlay waits for other players (`www-overlay--waiting`), the app bar and the rules stay above
  it, so that a player can leave at any time; during an ordinary request it covers them.
- An answer needs a visible character in at least one gap, a name in itself: `VisibleText` (backend) and
  `hasVisibleText` in `shared/util.ts` have the same list of invisible ones.
- `TurnSignalService` vibrates when a request that was held back for other players (425), or the wait
  in the lobby, ends with something to do: enter an answer or vote. Steps that are already open (after
  a reload or the player's own tap) stay still, and so does the sphinx's screen during the vote.
  Safari on iOS has no vibration API.
- These three need HTTPS (or localhost), except vibration, and no `Permissions-Policy` that forbids
  `screen-wake-lock` or `web-share`; `SecurityHeadersFilter` sends none, which allows them.

## Testing

- **Backend:** JUnit 5 + Mockito, `TestHelper` / `TimeHelper` (`InstantWrapper` makes time
  mockable). Jacoco `check` enforces a **5% line coverage minimum per package** (generated
  `dto/` and `api/`, `DomainApplication` and `ServletInitializer` excluded) — a low guard rail, not a target.
  `GameIntegrationTest` exercises full game flows; `OpenApiSpecTest` guards the API contract.
- **Frontend:** Jasmine + Karma; `npm run test-headless` for CI-style runs (needs Chrome, and
  regenerates `@api` first).
- Before merging: all public methods unit tested and documented with Javadoc (except
  getters/setters); small PRs, one feature per branch. See the `conventions` skill.

## Skills

`.claude/skills/` holds repo-specific skills (see [the index](.claude/skills/README.md)):
`conventions`, `api-change`, `playtest` (runs the app and opens a Safari tab per player),
`pr-ready`, `release`, `grill-me`.
