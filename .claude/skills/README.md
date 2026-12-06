# Repo skills

Skills Claude Code loads on demand while working in this repository. Each folder
holds a `SKILL.md`; the `description` in its front matter is what decides when it
gets pulled in.

| Skill | Use it for |
|---|---|
| [conventions](conventions/SKILL.md) | House rules for backend and frontend code, tests, docs |
| [api-change](api-change/SKILL.md) | Changing an endpoint or DTO: `api/openapi.yaml` → generated backend + Angular code |
| [playtest](playtest/SKILL.md) | Running the game and opening one Safari tab per player for manual testing |
| [pr-ready](pr-ready/SKILL.md) | The full verification chain and the team checklist before a PR |
| [release](release/SKILL.md) | Building, tagging and pushing the Docker image |
| [grill-me](grill-me/SKILL.md) | Being questioned about your change until you can defend it in review |
| [worktree](worktree/SKILL.md) | Creating git worktrees in the sibling `worktrees/` folder |

Ask for one by name (`/playtest`) or just describe the task — the descriptions are
written to trigger on their own.
