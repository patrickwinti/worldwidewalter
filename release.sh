#!/usr/bin/env bash
set -euo pipefail

# Cuts a release: bumps the version, commits it, tags it v<version> and pushes. The tag starts
# the "Deploy" workflow, which builds the image on GitHub and deploys it - nothing is built here.
#
#   ./release.sh patch    # 1.0.5 -> 1.0.6  fixes
#   ./release.sh minor    # 1.0.5 -> 1.1.0  features
#   ./release.sh major    # 1.0.5 -> 2.0.0  breaking changes to how the game is played or hosted
#   ./release.sh          # release the version already in pom.xml (if it has no tag yet)
#
# Needs a clean working tree on main, in step with origin/main. Maven and npm are used to bump
# the version files; the "Release" workflow on GitHub runs this same script (no local tools needed).
#
# pom.xml is the single source of the version; the module parents and frontend/package.json
# (+ lock file) are kept in step with it.

usage() {
  sed -n '4,17p' "$0" | sed 's/^# \{0,1\}//'
}

BUMP=""
case "${1:-}" in
  patch|minor|major) BUMP="$1" ;;
  "") ;;
  -h|--help) usage; exit 0 ;;
  *) usage >&2; exit 1 ;;
esac

cd "$(dirname "$0")"

if ! git diff --quiet HEAD; then
  echo "Uncommitted changes: a release is made from a commit. Commit or stash them first." >&2
  exit 1
fi
BRANCH="$(git rev-parse --abbrev-ref HEAD)"
if [[ "$BRANCH" != main ]]; then
  echo "Releases are made from main (you are on $BRANCH)." >&2
  exit 1
fi
git fetch -q --tags origin main
if [[ "$(git rev-parse HEAD)" != "$(git rev-parse origin/main)" ]]; then
  echo "main is not in step with origin/main: pull (or push your commits) first." >&2
  exit 1
fi

VERSION="$(mvn -q -N help:evaluate -Dexpression=project.version -DforceStdout)"

if [[ -n "$BUMP" ]]; then
  if [[ ! "$VERSION" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
    echo "Can only bump a plain MAJOR.MINOR.PATCH version (pom.xml has '$VERSION')." >&2
    exit 1
  fi
  MAJOR="${BASH_REMATCH[1]}"; MINOR="${BASH_REMATCH[2]}"; PATCH="${BASH_REMATCH[3]}"
  case "$BUMP" in
    patch) PATCH=$((PATCH + 1)) ;;
    minor) MINOR=$((MINOR + 1)); PATCH=0 ;;
    major) MAJOR=$((MAJOR + 1)); MINOR=0; PATCH=0 ;;
  esac
  NEXT="$MAJOR.$MINOR.$PATCH"
  command -v npm >/dev/null || { echo "npm is needed to bump frontend/package.json." >&2; exit 1; }
  echo "Bumping $VERSION -> $NEXT"
  mvn -q versions:set -DnewVersion="$NEXT" -DgenerateBackupPoms=false -DprocessAllModules=true
  (cd frontend && npm version "$NEXT" --no-git-tag-version --allow-same-version >/dev/null)
  VERSION="$NEXT"
fi

FRONTEND_VERSION="$(sed -n 's/^  "version": "\(.*\)",$/\1/p' frontend/package.json)"
if [[ "$FRONTEND_VERSION" != "$VERSION" ]]; then
  echo "pom.xml says $VERSION but frontend/package.json says $FRONTEND_VERSION." >&2
  exit 1
fi
if git rev-parse -q --verify "refs/tags/v$VERSION" >/dev/null; then
  echo "v$VERSION is already released. Release the next one with: ./release.sh patch|minor|major" >&2
  exit 1
fi

if [[ -n "$BUMP" ]]; then
  git add pom.xml backend/pom.xml frontend/pom.xml frontend/package.json frontend/package-lock.json
  git commit -q -m "Release $VERSION"
fi
git tag -a "v$VERSION" -m "Release $VERSION"
# Atomic: either main and the tag both arrive, or neither does.
git push -q --atomic origin HEAD:main "v$VERSION"
echo "Released v$VERSION - the Deploy workflow builds and deploys it."

# Hand the version to the next job when running in GitHub Actions.
if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  echo "version=$VERSION" >> "$GITHUB_OUTPUT"
fi
