---
name: playtest
description: Use when the user wants to manually play or test Worldwide Walter end to end with several players — "let me play a round", "open four tabs", "start the game for manual testing", "test the game flow with 4 players". Starts the app and opens one Safari tab per player.
---

# Manual playtest with several players

The game needs at least 3 players (`game.minimum-players`), so real testing means
several browser sessions at once. One Safari window with one tab per player is the
fastest way to do that on macOS.

## 1. Start the app

**Always use the `dev` Spring profile for playtesting.** It shortens the round
timers (proposition 1m, selection 40s, continue 20s instead of 5m/1m/45s) and turns
off the HTTPS redirect. Without it, `http://localhost:8080` answers `301 → https://`
and Safari caches that redirect — a confusing dead end.

**In a fresh clone or worktree, do this once** — otherwise the frontend fails with
`openapi-generator-cli: command not found` (no `node_modules`) and the backend cannot
resolve the `ch.worldwidewalter:frontend` artifact it depends on:

```bash
mvn install -DskipTests
cd frontend && npm ci
```

Two ways to run it:

**A — dev servers (use this while changing frontend code).** Frontend on `:4200`
with hot reload, backend on `:8080`; `environment.dev.ts` points the frontend at
`http://localhost:8080/api` and `ws://localhost:8080/ws`, and that origin is in the
controllers' `@CrossOrigin` list.

Start the backend (`.claude/launch.json` has a `backend` entry, so
`preview_start` can run it), or by hand:

```bash
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

Then the frontend (`preview_start` with the `frontend` entry, or
`cd frontend && npm run start`). Play at `http://localhost:4200`.

**B — packaged jar (use this to test what actually ships).** One origin, frontend
served from the jar's static folder:

```bash
mvn clean package && java -jar backend/target/backend-*.jar --spring.profiles.active=dev
```

Play at `http://localhost:8080`.

## 2. Open the tabs

The host tab has to exist first — the 4-character game id only exists once the host
has created the game.

```bash
.claude/skills/playtest/open-players.sh                 # host tab (welcome screen)
.claude/skills/playtest/open-players.sh ABCD            # 3 more tabs joining ABCD
.claude/skills/playtest/open-players.sh --players 4 ABCD
.claude/skills/playtest/open-players.sh --url http://localhost:8080 ABCD
```

The first run opens a fresh Safari window; create the game there, read the id from
the lobby, then run it again with that id. The joining tabs open
`?gameId=ABCD`, which lands directly on the join screen with the id filled in — each
tab still needs its own player name (duplicate names are rejected with 422).

The first `osascript` call makes macOS ask for permission to control Safari; the
user has to approve that once.

Note: the `dev` profile caps a game at **5** players (`game.maximum-players`), so
host + 3 joiners fits, host + 5 does not.

## 3. Play a round

1. Host: enter name → create game → lobby shows joining players.
2. Joiners: name → join. All tabs show the same lobby.
3. Host: start. Everyone gets the prompt; the Sphinx tab sees the real answer, the
   others invent one.
4. Everyone submits a proposition, then selects one (the Sphinx watches).
5. Results and ranking, then continue to the next round.

## Gotcha: shared cookies

`gameId`, `playerId`, `playerToken` and `playerName` are stored in **cookies**, which every tab in
the same Safari profile shares. Each tab keeps its own player in `StateService` (in
memory), so during a session that is mostly harmless:

- Joining the **same** game in another tab does not remove the earlier player.
- **Reloading** a tab lands on the welcome page, which offers "Back to the game" for
  whichever player was written to the cookies last — so two tabs can end up as the
  same player. Do not reload a plain tab mid-game.
- Entering a **different** game in one tab leaves the game saved in the cookies, and
  so removes that tab's neighbour from its game.

So: to test reconnect/rejoin behaviour, or two games at once, give each player its
own cookie jar — a separate Safari profile (Safari → Settings → Profiles), or a
different browser per player.

## What to look at while playing

- Backend log for stack traces and the `INFO` lines on create/start/end.
- Safari Web Inspector console for STOMP disconnects and failed requests.
- The [testing checklist](../../../GameDevelopmentTestingChecklist.md) for what to
  probe: empty and over-long answers, a player closing their tab mid-round, all
  timers running out, two games at once.
- Timer edges are the usual bug source: let the proposition timer expire with one
  player silent, and close a tab during the selection phase (that player should be
  marked *absent*, not removed, and the round must still advance).
