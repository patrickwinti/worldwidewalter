#!/usr/bin/env bash
set -euo pipefail

# Opens a release pull request: bumps the version on a branch release/<version>, commits
# "Release <version>", pushes the branch and opens a PR to main. Merging that PR releases:
# the Deploy workflow sees a version on main without a tag, builds, deploys, then tags v<version>.
#
#   ./release.sh patch    # 1.0.5 -> 1.0.6  fixes
#   ./release.sh minor    # 1.0.5 -> 1.1.0  features
#   ./release.sh major    # 1.0.5 -> 2.0.0  breaking changes to how the game is played or hosted
#
# Needs a clean working tree on main, in step with origin/main, plus Maven and npm (they bump
# the version files). The PR is opened with the gh CLI if it is installed, otherwise the script
# prints the link. The "Release" workflow on GitHub runs this same script.
#
# pom.xml is the single source of the version; the module parents and frontend/package.json
# (+ lock file) are kept in step with it.

usage() {
  sed -n '4,17p' "$0" | sed 's/^# \{0,1\}//'
}

case "${1:-}" in
  patch|minor|major) BUMP="$1" ;;
  -h|--help) usage; exit 0 ;;
  *) usage >&2; exit 1 ;;
esac

cd "$(dirname "$0")"

if ! git diff --quiet HEAD; then
  echo "Uncommitted changes: commit or stash them first." >&2
  exit 1
fi
BRANCH="$(git rev-parse --abbrev-ref HEAD)"
if [[ "$BRANCH" != main ]]; then
  echo "Release PRs are cut from main (you are on $BRANCH)." >&2
  exit 1
fi
git fetch -q --tags origin main
if [[ "$(git rev-parse HEAD)" != "$(git rev-parse origin/main)" ]]; then
  echo "main is not in step with origin/main: pull first." >&2
  exit 1
fi

VERSION="$(mvn -q -N help:evaluate -Dexpression=project.version -DforceStdout)"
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
RELEASE_BRANCH="release/$NEXT"

if git rev-parse -q --verify "refs/tags/v$NEXT" >/dev/null; then
  echo "v$NEXT is already released." >&2
  exit 1
fi
if git ls-remote --exit-code --heads origin "$RELEASE_BRANCH" >/dev/null; then
  echo "$RELEASE_BRANCH already exists on GitHub: merge or close its PR first." >&2
  exit 1
fi
command -v npm >/dev/null || { echo "npm is needed to bump frontend/package.json." >&2; exit 1; }

echo "Bumping $VERSION -> $NEXT on $RELEASE_BRANCH"
git checkout -q -b "$RELEASE_BRANCH"
# Back on main whatever happens; the release branch stays (it is the PR).
trap 'git checkout -q main' EXIT
mvn -q versions:set -DnewVersion="$NEXT" -DgenerateBackupPoms=false -DprocessAllModules=true
(cd frontend && npm version "$NEXT" --no-git-tag-version --allow-same-version >/dev/null)
git add pom.xml backend/pom.xml frontend/pom.xml frontend/package.json frontend/package-lock.json
git commit -q -m "Release $NEXT"
git push -q -u origin "$RELEASE_BRANCH"

TITLE="Release $NEXT"
BODY="Bumps the version $VERSION → $NEXT. Merging this builds, deploys and tags v$NEXT (Deploy workflow). Every deploy ends the games in progress."
if command -v gh >/dev/null; then
  URL="$(gh pr create --base main --head "$RELEASE_BRANCH" --title "$TITLE" --body "$BODY")"
  echo "Opened $URL - merge it to release."
else
  REPO_URL="$(git remote get-url origin | sed -e 's#^git@github.com:#https://github.com/#' -e 's#\.git$##')"
  URL="$REPO_URL/compare/main...$RELEASE_BRANCH?expand=1"
  echo "Open the PR here, then merge it to release: $URL"
fi

if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  { echo "version=$NEXT"; echo "url=$URL"; } >> "$GITHUB_OUTPUT"
fi
