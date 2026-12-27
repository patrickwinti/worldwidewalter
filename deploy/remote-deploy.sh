#!/usr/bin/env bash
# Runs ON THE SERVER: switches the app to an image version that is already on GHCR.
#
#   bash ~/worldwidewalter/remote-deploy.sh 1.1.0
#
# The deploy workflow copies compose.yaml and this script into ~/worldwidewalter and runs it.
# By hand (e.g. GitHub is down): scp deploy/compose.yaml deploy/remote-deploy.sh walter:worldwidewalter/
# and then  ssh walter 'bash worldwidewalter/remote-deploy.sh 1.1.0'.
#
# All game state is in memory: restarting the app container ends every running game.
set -euo pipefail

VERSION="${1:?usage: remote-deploy.sh <version>}"
if [[ ! "$VERSION" =~ ^[0-9A-Za-z._-]+$ ]]; then
  echo "Version may only contain letters, digits, '.', '_' and '-' (got '$VERSION')." >&2
  exit 1
fi
cd "$(dirname "$0")"

# The version lives next to compose.yaml, so a plain `docker compose up -d` keeps running it.
echo "IMAGE_TAG=$VERSION" > .env
docker compose pull --quiet
# --remove-orphans drops containers of services that are no longer in compose.yaml
# (e.g. the Caddy that used to run here before it moved to patrickwinti/server).
docker compose up -d --remove-orphans
docker image prune -f > /dev/null

# Any HTTP answer means the app is up (the prod profile answers plain HTTP with a redirect).
for _ in $(seq 1 30); do
  if [ "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/)" != 000 ]; then
    echo "worldwidewalter $VERSION is up."
    exit 0
  fi
  sleep 2
done
echo "App did not answer within 60s; check: docker compose logs worldwidewalter" >&2
exit 1
