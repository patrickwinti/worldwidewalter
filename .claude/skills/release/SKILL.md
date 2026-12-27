---
name: release
description: Use when building, tagging, or publishing a Worldwide Walter Docker image, bumping the app version, or deploying — "build the image", "push to ghcr", "cut a release", "how do I deploy this".
---

# Releasing, building and deploying

Releases run in GitHub Actions and go through a pull request (`main` accepts nothing else).
`./release.sh patch|minor|major` (or Actions → **Release**) opens a release PR; merging it
starts the **Deploy** workflow, which builds the image
with [build-image.sh](../../../build-image.sh), pushes it to
`ghcr.io/patrickwinti/worldwidewalter`, deploys it and tags `v<version>`. Building locally is for trying an
image out.

## Build locally

```bash
./build-image.sh                        # worldwidewalter:local (+ :latest), no push
./build-image.sh worldwidewalter:1.0.3  # explicit version tag
./build-image.sh worldwidewalter:1.0.3 --push
```

The script runs `mvn clean package` first, so the frontend is built and bundled
into the jar; `--push` also tags and pushes `<version>` and `latest` to GHCR (needs
a `docker login ghcr.io` with a token that has `write:packages`).

Run it locally before pushing:

```bash
docker run --rm -p 8080:8080 worldwidewalter:local
```

or `docker-compose up --build -d`, then open `http://localhost:8080`.

Note that the default profile has `app.https-redirect.enabled=true`: over plain
HTTP the container answers `301 → https://…`. That is correct behind the TLS proxy
(see [tls-www-setup.md](../../../docs/tls-www-setup.md)) but confusing locally —
add `--spring.profiles.active=dev`, or expect the redirect.

An Apple Silicon Mac builds an arm64 image by default. Set
`DOCKER_PLATFORM=linux/amd64` to build for another CPU (the Deploy workflow sets
`linux/arm64` for the CAX11).

## Release and deploy

```bash
./release.sh patch     # fixes      1.0.5 -> 1.0.6
./release.sh minor     # features   1.0.5 -> 1.1.0
./release.sh major     # breaking changes to how the game is played or hosted
```

`release.sh` refuses a dirty tree, a branch other than `main`, a `main` out of step with
`origin/main`, a version that is already tagged or a `release/<version>` branch that already
exists. It bumps every version file (see Versioning) on `release/<version>`, commits
`Release x.y.z`, pushes the branch and opens the PR (with `gh`, or prints the link). It builds
and tags nothing. From the phone: Actions → **Release** (runs the same script on `main`; needs
Settings → Actions → "Allow GitHub Actions to create and approve pull requests").

Merging the PR pushes to `main`, which starts
[.github/workflows/deploy.yml](../../../.github/workflows/deploy.yml). On every push to `main`
it reads the `pom.xml` version; when `v<version>` is already tagged it stops (an ordinary
merge). Otherwise:

1. `build-image.sh` on an x86 runner: `mvn clean package` with all tests (Chrome for Karma
   is preinstalled there), image for `linux/arm64`, push `<version>` and `latest`;
2. copies [deploy/compose.yaml](../../../deploy/compose.yaml) and
   [deploy/remote-deploy.sh](../../../deploy/remote-deploy.sh) to `~/worldwidewalter` and
   runs the script: pins `IMAGE_TAG` in `.env`, pulls, `up -d --remove-orphans`, waits until
   the app answers;
3. reads `https://worldwidewalter.ch/api/version` into the run summary;
4. tags the commit `v<version>` — only a version that really ran gets a tag. A failed run
   leaves it untagged: re-run the workflow, or fix it in a PR (the next push retries).

**Rollback:** Actions → **Deploy** → Run workflow → a released (tagged) version, "build" unticked.
Without GitHub: `scp deploy/compose.yaml deploy/remote-deploy.sh walter:worldwidewalter/`
and `ssh walter 'bash worldwidewalter/remote-deploy.sh 1.0.5'`.

Deploys never run in parallel (concurrency group `deploy-production`).

Repository setup (done once, in place since the first release 1.0.5 on 2026-12-27):
- secrets `HETZNER_HOST`, `HETZNER_USER`, `HETZNER_SSH_KEY` (the deploy key, not a personal
  one), `HETZNER_PORT`;
- the GHCR package gives this repository **Write** access (package settings → Manage Actions
  access);
- Settings → Actions → General → "Allow GitHub Actions to create and approve pull requests"
  (only for the Release workflow; `./release.sh` with `gh` opens the PR as the user);
- the `production` environment is created by the first deploy.

When a run fails:

| Error | Cause / fix |
|---|---|
| `GH013 … Changes must be made through a pull request` | Something pushed to `main` directly. Only PRs reach `main`; releases go through `release.sh`. |
| `GitHub Actions is not permitted to create or approve pull requests` | The Actions setting above is off. The branch `release/<version>` was already pushed: open its PR by hand, or delete the branch before running Release again (`release.sh` refuses an existing one). |
| `permission_denied: write_package` (build job) | GHCR Manage Actions access is missing. Fix it, then **Re-run failed jobs** — the version is not tagged yet. |
| scp/ssh step fails | A `HETZNER_*` secret is wrong (port 2222, user `patrick`). |
| Deploy says "nothing to deploy for this push" | Expected for every merge that does not change the version. |

That compose file runs only the app (port 8080 bound to localhost). TLS is terminated
by the server's one Caddy from `patrickwinti/server` (`~/proxy`), which reaches the app on
the Docker network `web` by the alias `worldwidewalter` — keep that alias. A new domain
or route is a change to that repo's Caddyfile, not to this one. **The repo is the source
of truth** — a change made by hand on the server is overwritten by the next deploy (the
setup from before the first deploy is kept once as `*.orig`).

One-time server setup: Docker with the compose plugin and `curl`, the login user in the
`docker` group, the Docker network `web` (`bootstrap.sh` in `patrickwinti/server`), and `docker login ghcr.io` with a `read:packages` token unless the
package is public.

**Every deploy ends all running games** — state is in memory only. Deploy when
nobody is playing, and confirm with the user before running it: it is outward-facing.

## Versioning

`pom.xml` is the **single source** of the version. It is repeated in the `<parent>`
blocks of `backend/pom.xml` and `frontend/pom.xml` and in `frontend/package.json`
(+ its lock file); `release.sh` keeps them in step:

```bash
mvn versions:set -DnewVersion=1.0.6 -DgenerateBackupPoms=false -DprocessAllModules=true
cd frontend && npm version 1.0.6 --no-git-tag-version              # package.json + lock
```

Bump with `release.sh`, not by hand: it runs exactly those two commands. SemVer: patch for
fixes, minor for features, major for breaking changes to how the game is played or hosted.

Where to see which version runs:
- the footer of the page (`v1.0.5 · abc1234`), from `GET /api/version`;
- `cat ~/worldwidewalter/.env` on the server (`IMAGE_TAG`);
- `docker inspect --format '{{json .Config.Labels}}' <container>` — the
  `org.opencontainers.image.version` and `.revision` labels set by `build-image.sh`.

## Before releasing

- `mvn clean test package` is green (the `pr-ready` skill covers the full chain).
- The change has actually been played, not only unit tested (`playtest` skill).
- The user asked for the release. `release.sh` and the Release/Deploy workflows push to
  `main`, publish an image and restart the live app — confirm the bump before running them.
