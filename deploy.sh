#!/usr/bin/env bash
set -euo pipefail

# Builds, pushes and deploys a version of Worldwide Walter to the server.
#
#   DEPLOY_HOST=walter ./deploy.sh                   # release the version in pom.xml
#   DEPLOY_HOST=walter ./deploy.sh 1.0.3 --no-build  # (re)deploy an existing tag, e.g. a rollback
#
# A release takes its version from pom.xml (bump it with the change that warrants it), needs a
# clean working tree and a version that has not been released yet, and ends by setting and
# pushing the git tag v<version> on the deployed commit.
#
# Environment:
#   DEPLOY_HOST  ssh target of the server (required); put user and port in ~/.ssh/config
#   DEPLOY_DIR   folder on the server, relative to the login's home (default worldwidewalter)
#
# deploy/compose.yaml is copied there on every deploy, so the repo is the source of truth for
# the app's setup. TLS and routing live in patrickwinti/server (the server's one Caddy, which
# reaches the app on the Docker network "web"). One-time server setup: Docker with the compose
# plugin, the login user in the docker group, the network "web" (patrickwinti/server's
# bootstrap.sh), and `docker login ghcr.io` with a read:packages token unless the package is
# public.
#
# All game state is in memory: restarting the app container ends every running game.

usage() {
  sed -n '4,22p' "$0" | sed 's/^# \{0,1\}//'
}

VERSION=""
BUILD=1
while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-build) BUILD=0; shift ;;
    -h|--help) usage; exit 0 ;;
    -*) echo "unknown option: $1" >&2; exit 1 ;;
    *) VERSION="$1"; shift ;;
  esac
done

cd "$(dirname "$0")"

if [[ "$BUILD" == "1" ]]; then
  if [[ -n "$VERSION" ]]; then
    echo "A release takes its version from pom.xml; bump it there instead of passing '$VERSION'." >&2
    echo "Only a redeploy of an existing tag takes a version: ./deploy.sh $VERSION --no-build" >&2
    exit 1
  fi
  VERSION="$(mvn -q -N help:evaluate -Dexpression=project.version -DforceStdout)"
  FRONTEND_VERSION="$(sed -n 's/^  "version": "\(.*\)",$/\1/p' frontend/package.json)"
  if [[ "$FRONTEND_VERSION" != "$VERSION" ]]; then
    echo "pom.xml says $VERSION but frontend/package.json says $FRONTEND_VERSION; bump both." >&2
    exit 1
  fi
  if ! git diff --quiet HEAD; then
    echo "Uncommitted changes: a release must be built from a commit. Commit or stash them first." >&2
    exit 1
  fi
  if git rev-parse -q --verify "refs/tags/v$VERSION" >/dev/null \
     || git ls-remote --exit-code --tags origin "refs/tags/v$VERSION" >/dev/null 2>&1; then
    echo "v$VERSION is already released. Bump the version in pom.xml and frontend/package.json." >&2
    exit 1
  fi
elif [[ -z "$VERSION" ]]; then
  usage >&2
  exit 1
fi
if [[ ! "$VERSION" =~ ^[0-9A-Za-z._-]+$ ]]; then
  echo "Version may only contain letters, digits, '.', '_' and '-' (got '$VERSION')." >&2
  exit 1
fi
if [[ -z "${DEPLOY_HOST:-}" ]]; then
  echo "Set DEPLOY_HOST to the server's ssh target, e.g. DEPLOY_HOST=walter" >&2
  exit 1
fi
DEPLOY_DIR="${DEPLOY_DIR:-worldwidewalter}"
if [[ ! "$DEPLOY_DIR" =~ ^[0-9A-Za-z._/-]+$ ]]; then
  echo "DEPLOY_DIR may only contain letters, digits, '.', '_', '-' and '/' (got '$DEPLOY_DIR')." >&2
  exit 1
fi

if [[ "$BUILD" == "1" ]]; then
  # Build for the server's CPU, not this machine's.
  case "$(ssh "$DEPLOY_HOST" uname -m)" in
    x86_64) PLATFORM=linux/amd64 ;;
    aarch64|arm64) PLATFORM=linux/arm64 ;;
    *) echo "Unknown server architecture." >&2; exit 1 ;;
  esac
  echo "Building worldwidewalter:$VERSION for $PLATFORM"
  GIT_REVISION="$(git rev-parse --short HEAD)" DOCKER_PLATFORM="$PLATFORM" \
    ./build-image.sh "worldwidewalter:$VERSION" --push
fi

echo "Deploying $VERSION to $DEPLOY_HOST:$DEPLOY_DIR"
# Keep the hand-made setup that was there before the first deploy, once.
ssh "$DEPLOY_HOST" "set -e
  mkdir -p '$DEPLOY_DIR'
  cd '$DEPLOY_DIR'
  for f in compose.yaml; do
    if [ -e \"\$f\" ] && [ ! -e \"\$f.orig\" ]; then cp \"\$f\" \"\$f.orig\"; fi
  done"
scp -q deploy/compose.yaml "$DEPLOY_HOST:$DEPLOY_DIR/"
ssh "$DEPLOY_HOST" "set -e
  cd '$DEPLOY_DIR'
  echo 'IMAGE_TAG=$VERSION' > .env
  docker compose pull --quiet
  # --remove-orphans drops containers of services that are no longer in compose.yaml
  # (e.g. the Caddy that used to run here before it moved to patrickwinti/server).
  docker compose up -d --remove-orphans
  docker image prune -f > /dev/null
  # Any HTTP answer means the app is up (the prod profile answers plain HTTP with a redirect).
  for i in \$(seq 1 30); do
    if [ \"\$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/)\" != 000 ]; then
      echo 'App is up.'
      exit 0
    fi
    sleep 2
  done
  echo 'App did not answer within 60s; check: docker compose logs worldwidewalter' >&2
  exit 1"

echo "Deployed worldwidewalter:$VERSION"

if [[ "$BUILD" == "1" ]]; then
  # Only a successful deploy gets a tag, so every v<version> names a commit that actually ran.
  git tag -a "v$VERSION" -m "Release $VERSION"
  git push origin "v$VERSION"
  echo "Tagged and pushed v$VERSION"
fi
