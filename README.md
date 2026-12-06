# Worldwide Walter

Worldwide Walter is a game that requires players to make witty and convincing responses to various prompts, with the
objective of fooling the other players into selecting their response as the one coming from the Sphinx. The role of the
Sphinx is assigned to one of the players and changes throughout the game.

## Development

### Links

* Latest version of the game: [Worldwide Walter](http://wwww.worldwidewalter.ch)
* Swagger: http://localhost:8080/swagger-ui.html
* All decisions made up during team meetings can be found in the [guidelines](docs/decisions/guidelines.md)
* Generic testing list: [Testing checklist](GameDevelopmentTestingChecklist.md)
* All diagrams: [UML diagrams](docs/diagrams)

The development will be done in two week iterations. Developers will need two reviewers to pass a PR, and no code can be
merged without having proper testing implemented.

### To deploy the web app

**For IntellJ**

1. Select `clean install` configuration
2. Select either `run fat jar` or `run World Wide Walter` configurations
3. Open in browser [Worldwide Walter](http://localhost:8080)

**Without IntellJ**

1. Run maven target `clean install -f pom.xml`
2. Run in your terminal in the project directiory `java -jar backend/target/backend-{VERSIOn}-SNAPSHOT.jar`

### API contract

The REST API is **spec-first**: `api/openapi.yaml` and the files it references are the single
source of truth, hand-maintained and split by concern (one file per path under `api/paths/`,
one per schema, parameter and response under `api/components/`). Both sides generate from it
during the build, into directories that are git-ignored because nothing there is written by
hand:

| Side     | Generated                                                          | Into                            |
|----------|--------------------------------------------------------------------|---------------------------------|
| backend  | DTOs (`ch.zhaw.www.dto`) and controller interfaces (`ch.zhaw.www.api`) | `backend/target/generated-sources/openapi` |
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

## Project Management

* JIRA: https://worldwidewalter.atlassian.net/jira/software/projects/WWW/boards/1
* Estimation guidelines for JIRA story points can be found
  here: [JIRA story points guidelines](docs/decisions/jira_estimation.md)
