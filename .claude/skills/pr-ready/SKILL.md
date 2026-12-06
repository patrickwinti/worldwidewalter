---
name: pr-ready
description: Use before opening or updating a pull request in this repo, or when the user asks "is this ready", "can I open the PR", "check my branch". Runs the full verification chain (build, tests, OpenAPI drift) and walks the team's PR checklist.
---

# Getting a branch PR-ready

There is no CI in this repo — nothing runs these checks for you after you push. Run
them here.

## 1. See what changed

```bash
git status
git diff main...HEAD --stat
```

Read the actual diff, not only the file list: leftover debug logging, commented-out
code and stray `console.log` are the most common review comments.

## 2. Verify

Run from the repo root, in this order — each step is cheap enough to be worth it,
and later steps depend on earlier ones:

```bash
mvn -pl backend -am test                 # backend tests + OpenAPI drift + Jacoco
cd frontend && npm run test-headless     # regenerates @api, then Karma
mvn clean package                        # full build, frontend bundled into the jar
```

If `OpenApiSpecTest` fails, `api/openapi.yaml` was changed without regenerating the
committed `openapi.json` bundle, or a controller serves an operation the spec does
not declare — see the `api-change` skill.

For anything touching the game flow, also play it: the `playtest` skill starts the
app and opens a tab per player. Unit tests do not catch a round that never advances.

## 3. Team checklist

From [the PR template](../../../docs/pull_request_template.md) and
[guidelines.md](../../../docs/decisions/guidelines.md):

- [ ] All acceptance criteria of the Jira story are met
- [ ] Tests added for every public method the branch introduces
- [ ] Javadoc on all public methods (getters/setters excepted)
- [ ] `docs/diagrams/*.plantuml` updated if the structure changed
- [ ] New domain terms added to `docs/decisions/Glossary.md`
- [ ] If the API changed: `api/openapi.yaml` updated and the `openapi.json` bundle regenerated
- [ ] Branch is small enough to review — if not, say so in the description

## 4. Self-review before the humans

Two reviewers have to sign this off (one less experienced, one experienced), so
spend the effort here rather than in review round two:

- Does the change fit the layering (`Controller → Service → Repository → Model`)
  and the frontend rules in the `conventions` skill?
- Is anything in the diff unrelated to the story? Split it out.
- Would `grill-me` find a question about this change you cannot answer? Run it.

## 5. Only then

Staging, committing and pushing happen **only when the user explicitly asks**
(the "Create PR" flow counts as asking). Write the PR description from the story
and the diff, and keep the template checklist in it.
