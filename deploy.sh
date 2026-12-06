#!/usr/bin/env bash
set -euo pipefail

# Builds, pushes and deploys a version of Worldwide Walter to the server.
#
#   DEPLOY_HOST=walter ./deploy.sh 1.0.4             # build, push, deploy 1.0.4
#   DEPLOY_HOST=walter ./deploy.sh 1.0.3 --no-build  # (re)deploy an existing tag, e.g. a rollback
#
# Environment:
#   DEPLOY_HOST  ssh target of the server (required); put user and port in ~/.ssh/config
#   DEPLOY_DIR   folder on the server, relative to the login's home (default worldwidewalter)
#
# deploy/compose.yaml and deploy/Caddyfile are copied there on every deploy, so the repo is
# the source of truth for the server setup. One-time server setup: Docker with the compose
# plugin, the login user in the docker group, and `docker login ghcr.io` with a read:packages
# token unless the package is public.
#
# All game state is in memory: restarting the app container ends every running game.

usage() {
  sed -n '4,18p' "$0" | sed 's/^# \{0,1\}//'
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

if [[ -z "$VERSION" ]]; then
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

cd "$(dirname "$0")"

if [[ "$BUILD" == "1" ]]; then
  # Build for the server's CPU, not this machine's.
  case "$(ssh "$DEPLOY_HOST" uname -m)" in
    x86_64) PLATFORM=linux/amd64 ;;
    aarch64|arm64) PLATFORM=linux/arm64 ;;
    *) echo "Unknown server architecture." >&2; exit 1 ;;
  esac
  echo "Building worldwidewalter:$VERSION for $PLATFORM"
  DOCKER_PLATFORM="$PLATFORM" ./build-image.sh "worldwidewalter:$VERSION" --push
fi

echo "Deploying $VERSION to $DEPLOY_HOST:$DEPLOY_DIR"
# Keep the hand-made setup that was there before the first deploy, once.
ssh "$DEPLOY_HOST" "set -e
  mkdir -p '$DEPLOY_DIR'
  cd '$DEPLOY_DIR'
  for f in compose.yaml Caddyfile; do
    if [ -e \"\$f\" ] && [ ! -e \"\$f.orig\" ]; then cp \"\$f\" \"\$f.orig\"; fi
  done"
scp -q deploy/compose.yaml deploy/Caddyfile "$DEPLOY_HOST:$DEPLOY_DIR/"
ssh "$DEPLOY_HOST" "set -e
  cd '$DEPLOY_DIR'
  echo 'IMAGE_TAG=$VERSION' > .env
  docker compose pull --quiet
  # --remove-orphans drops containers of services that are no longer in compose.yaml.
  docker compose up -d --remove-orphans
  # The Caddyfile is a bind mount: Caddy keeps the old config until it is told to reload.
  # A Caddy that was just (re)created has read it already, so a failed reload is only a warning.
  docker compose exec -T caddy caddy reload --config /etc/caddy/Caddyfile \
    || echo 'Warning: Caddy reload failed; check: docker compose logs caddy' >&2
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
