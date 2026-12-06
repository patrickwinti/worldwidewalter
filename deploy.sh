#!/usr/bin/env bash
set -euo pipefail

# Builds, pushes and deploys a version of Worldwide Walter to the server.
#
#   DEPLOY_HOST=root@worldwidewalter.ch ./deploy.sh 1.0.3             # build, push, deploy 1.0.3
#   DEPLOY_HOST=root@worldwidewalter.ch ./deploy.sh 1.0.2 --no-build  # (re)deploy an existing tag, e.g. a rollback
#
# Environment:
#   DEPLOY_HOST  ssh target of the server (required)
#   DEPLOY_DIR   directory holding compose.yaml on the server (default /opt/worldwidewalter)
#
# One-time server setup: Docker with the compose plugin, and `docker login ghcr.io` with a
# token that has read:packages (unless the package is public).
#
# All game state is in memory: restarting the container ends every running game.

usage() {
  sed -n '4,15p' "$0" | sed 's/^# \{0,1\}//'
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
  echo "Set DEPLOY_HOST to the server's ssh target, e.g. DEPLOY_HOST=root@worldwidewalter.ch" >&2
  exit 1
fi
DEPLOY_DIR="${DEPLOY_DIR:-/opt/worldwidewalter}"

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
ssh "$DEPLOY_HOST" "mkdir -p '$DEPLOY_DIR'"
scp -q deploy/compose.yaml "$DEPLOY_HOST:$DEPLOY_DIR/compose.yaml"
ssh "$DEPLOY_HOST" "set -e
  cd '$DEPLOY_DIR'
  echo 'IMAGE_TAG=$VERSION' > .env
  docker compose pull --quiet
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
  echo 'App did not answer within 60s; check: docker compose logs' >&2
  exit 1"

echo "Deployed worldwidewalter:$VERSION"
