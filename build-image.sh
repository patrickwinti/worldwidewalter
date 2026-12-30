#!/usr/bin/env bash
set -euo pipefail

# example usage:
# ./build-image.sh worldwidewalter:1.0.1 --push

GHCR_IMAGE="ghcr.io/patrickwinti/worldwidewalter"

PUSH=0
POSITIONAL=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --push) PUSH=1; shift ;;
    -h|--help)
      echo "Usage: $0 [--push] [image:tag]"
      echo "  Default tag: worldwidewalter:local"
      echo "  --push: also tag and push to ${GHCR_IMAGE}:<version>"
      echo "  DOCKER_PLATFORM=linux/amd64 builds for another CPU architecture (the Deploy workflow builds linux/arm64)"
      echo "  GIT_REVISION=<sha> overrides the commit recorded in the jar and image (default: HEAD)"
      exit 0
      ;;
    *) POSITIONAL="$1"; shift ;;
  esac
done

IMAGE_TAG="${POSITIONAL:-worldwidewalter:local}"
VERSION="${IMAGE_TAG##*:}"

cd "$(dirname "$0")"

# The commit goes into the jar (GET /api/version, footer) and into the image labels, so a
# running container can be traced back to its source.
REVISION="${GIT_REVISION:-$(git rev-parse --short HEAD 2>/dev/null || echo unknown)}"
if [[ "$REVISION" != unknown ]] && ! git diff --quiet HEAD 2>/dev/null; then
  REVISION="${REVISION}-dirty"
fi

mvn clean package -Dgit.revision="$REVISION"
# The image is built for this machine's architecture unless DOCKER_PLATFORM says otherwise:
# an Apple Silicon Mac builds arm64, which an x86 server cannot run.
docker build ${DOCKER_PLATFORM:+--platform "$DOCKER_PLATFORM"} \
  --build-arg VERSION="$VERSION" --build-arg REVISION="$REVISION" \
  -t "$IMAGE_TAG" .

LATEST_TAG="${IMAGE_TAG%:*}:latest"
docker tag "$IMAGE_TAG" "$LATEST_TAG"

echo
echo "Built $IMAGE_TAG and $LATEST_TAG"

if [[ "$PUSH" == "1" ]]; then
  REMOTE_TAG="${GHCR_IMAGE}:${VERSION}"
  REMOTE_LATEST="${GHCR_IMAGE}:latest"
  docker tag "$IMAGE_TAG" "$REMOTE_TAG"
  docker tag "$IMAGE_TAG" "$REMOTE_LATEST"
  docker push "$REMOTE_TAG"
  docker push "$REMOTE_LATEST"
  echo "Pushed $REMOTE_TAG and $REMOTE_LATEST"
else
  echo "Run with: docker run --rm -p 8080:8080 -e SPRING_PROFILES_ACTIVE=dev $IMAGE_TAG"
fi
