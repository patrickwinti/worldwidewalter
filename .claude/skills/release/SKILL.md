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
