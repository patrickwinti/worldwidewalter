# Worldwide Walter

Worldwide Walter is a game that requires players to make witty and convincing responses to various prompts, with the
objective of fooling the other players into selecting their response as the one coming from the Sphinx. The role of the
Sphinx is assigned to one of the players and changes throughout the game.

Play it at [worldwidewalter.ch](https://worldwidewalter.ch).

## Development

Spring Boot backend and Angular frontend in one Maven build, packaged as a single jar. Needs **JDK 25**; Maven downloads
its own Node for the frontend.

### Links

* Swagger UI (local, `dev` profile only): http://localhost:8080/swagger-ui.html
* Generic testing list: [Testing checklist](GameDevelopmentTestingChecklist.md)
* Game terms: [Glossary](docs/glossary.md)

### Run locally

**Dev servers** (for working on the code): backend on 8080 with the `dev` profile (short round timers, no HTTPS
redirect), frontend with hot reload on 4200.

```bash
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev
cd frontend && npm start
```

Then open http://localhost:4200. A game needs at least three players, so use several browser windows.

**Packaged jar** (what actually ships):

```bash
mvn clean install
java -jar backend/target/backend-*.jar --spring.profiles.active=dev
```

Then open http://localhost:8080.

**IntelliJ:** the shared run configurations (`clean install`, `run fat jar`, `run WorldWideWalter`,
`run local angular app`, `test headless`) do the same.

### Release and deploy

```bash
./release.sh minor     # 1.0.5 -> 1.1.0 on release/1.1.0, opens PR "Release 1.1.0"
```

Merging the release PR starts the **Deploy** workflow: it builds and tests the jar, pushes the
arm64 image to `ghcr.io/patrickwinti/worldwidewalter`, deploys it to the Hetzner server and
tags the commit `v1.1.0`. From the phone: Actions → **Release** → patch / minor / major, then
merge the PR it opens. Rollback: Actions → **Deploy** → enter an older version. Every pull
request is tested by the **CI** workflow.

Day to day: branch → PR (CI green) → merge to `main`; release whenever you like. One-time
repository setup and what to do when a run fails: see the `release` skill.

The workflow copies `deploy/compose.yaml` and `deploy/remote-deploy.sh` to
`~/worldwidewalter` on the server, so the app's setup lives in this repo. TLS and routing
(the server's one Caddyfile) live in `patrickwinti/server`. All game state is in memory, so a deploy ends every running game.

### API contract

The REST API is **spec-first**: `api/openapi.yaml` and the files it references are the single
source of truth, hand-maintained and split by concern (one file per path under `api/paths/`,
one per schema, parameter and response under `api/components/`). Both sides generate from it
during the build, into directories that are git-ignored because nothing there is written by
hand:

| Side     | Generated                                                          | Into                            |
|----------|--------------------------------------------------------------------|---------------------------------|
| backend  | DTOs (`ch.worldwidewalter.dto`) and controller interfaces (`ch.worldwidewalter.api`) | `backend/target/generated-sources/openapi` |
| frontend | models and Angular HTTP services                                    | `frontend/src/app/api`          |

`GameController` and `RoundController` implement the generated interfaces, so a controller
that drifts from the contract does not compile. To change the API, edit the spec first, then
follow the compiler.

`openapi.json` at the repo root is the single-file bundle of that tree, committed for Swagger
UI and other tools. Regenerate it after every spec change and commit it:

```bash
cd backend && mvn -Dopenapi.generate=true test -Dtest=OpenApiSpecTest
```

`OpenApiSpecTest` fails the build if that bundle is out of date, or if the running application
serves a different set of operations than the contract declares.
