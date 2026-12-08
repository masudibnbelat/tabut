#!/usr/bin/env bash
# Publishes the current version as a GitHub Release:
# tags v<versionName> and pushes the tag, which starts the
# Release workflow (.github/workflows/release.yml). The workflow
# builds the APKs and attaches them to the release; phones with
# Tabut 3.0.9+ then download the update automatically.
#
# Before running: bump versionCode and versionName in
# app/build.gradle.kts and commit everything.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

VERSION="$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts | head -n 1)"
TAG="v$VERSION"

if [ -n "$(git status --porcelain)" ]; then
  echo "Working tree is not clean. Commit your changes first, then run this again."
  exit 1
fi

if git rev-parse "$TAG" >/dev/null 2>&1; then
  echo "Tag $TAG already exists. Bump versionName in app/build.gradle.kts first."
  exit 1
fi

echo "Publishing Tabut $VERSION as tag $TAG ..."
git push origin HEAD
git tag "$TAG"
git push origin "$TAG"
echo "Done. Watch the Release workflow in the GitHub Actions tab."
echo "When it finishes, phones download v$VERSION automatically."
