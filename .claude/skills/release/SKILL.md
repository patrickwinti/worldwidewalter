---
name: release
description: Use when building, tagging, or publishing a Worldwide Walter Docker image, bumping the app version, or deploying — "build the image", "push to ghcr", "cut a release", "how do I deploy this".
---

# Building and publishing the image

There is no CI: images are built locally with
[build-image.sh](../../../build-image.sh) and pushed to
`ghcr.io/patrickwinti/worldwidewalter`.

## Build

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
`DOCKER_PLATFORM=linux/amd64` to build for an x86 server (`deploy.sh` does this
automatically).

## Deploy to the Hetzner server

[deploy.sh](../../../deploy.sh) asks the server for its CPU architecture, builds and
pushes the image for it, copies [deploy/compose.yaml](../../../deploy/compose.yaml)
to `~/worldwidewalter` on the server, pins the version in the `.env` there, pulls and
restarts the app, and waits until it answers.

```bash
DEPLOY_HOST=walter ./deploy.sh 1.0.4             # build, push, deploy
DEPLOY_HOST=walter ./deploy.sh 1.0.3 --no-build  # rollback to an existing tag
```

`DEPLOY_HOST` is an ssh target; keep the server's address, user and port in an
entry of `~/.ssh/config` (here `Host walter`) rather than in the command.
`DEPLOY_DIR` defaults to `worldwidewalter` in the login's home.

That compose file runs only the app (port 8080 bound to localhost). TLS is terminated
by the server's one Caddy from `patrickwinti/server` (`~/proxy`), which reaches the app on
the Docker network `web` by the alias `worldwidewalter` — keep that alias. A new domain
or route is a change to that repo's Caddyfile, not to this one. **The repo is the source
of truth** — a change made by hand on the server is overwritten by the next deploy (the
setup from before the first deploy is kept once as `*.orig`).

One-time server setup: Docker with the compose plugin, the login user in the
`docker` group, the Docker network `web` (`bootstrap.sh` in `patrickwinti/server`), and `docker login ghcr.io` with a `read:packages` token unless the
package is public.

**Every deploy ends all running games** — state is in memory only. Deploy when
nobody is playing, and confirm with the user before running it: it is outward-facing.

## Version bump

The version (currently `1.0.2`) is repeated in three places and they must stay in
sync: the root `pom.xml`, the `<parent>` block of `backend/pom.xml`, and
`frontend/package.json`. Bump all three in the same commit as the change that
warrants it, and use that number as the image tag so a running container can be
traced back to a commit.

## Before pushing an image

- `mvn clean test package` is green (the `pr-ready` skill covers the full chain).
- The change has actually been played, not only unit tested (`playtest` skill).
- The user asked for the push. Publishing an image is outward-facing — confirm the
  tag and that `--push` is wanted before running it.
