#!/usr/bin/env bash
# Tabut local release — everything from this terminal, no GitHub
# Actions wait:
#
#   1. checks GitHub push access FIRST (so a login problem is
#      found before the long build, not after it)
#   2. bumps the version (patch +1; patch rolls over at 9, so
#      3.4.9 -> 3.5.0) and versionCode +1
#   3. builds the optimized release APKs (R8 minify + resource
#      shrinking are already on in app/build.gradle.kts)
#   4. renames them into dist/:
#        Tabut.apk               (universal, works everywhere)
#        Tabut-arm64-v8a.apk     (small, most modern phones)
#        Tabut-armeabi-v7a.apk   (small, older 32-bit phones)
#   5. commits everything, tags v<version>, pushes to GitHub
#   6. creates the GitHub Release with the 3 APKs attached, so
#      phones on Tabut 3.0.8+ auto-update from it
#
# Usage:
#   bash release.sh            # auto-bump version and release
#   bash release.sh 3.5.0      # release exactly this version
#
# If a run stops after the build (for example a push problem),
# just run the script again: it detects the existing tag and the
# built APKs in dist/ and finishes the push + release WITHOUT
# rebuilding.
#
# One-time needs: the GitHub CLI logged in (`gh auth login`).
# The script runs `gh auth setup-git` itself so plain `git push`
# uses that login. Without gh the script still pushes the tag
# and GitHub Actions publishes the release as a fallback.
set -euo pipefail

cd "$(dirname "$0")"

GRADLE_FILE="app/build.gradle.kts"
APK_DIR="app/build/outputs/apk/release"
DIST="dist"

die() { echo "ERROR: $*" >&2; exit 1; }
step() { echo; echo "== $* =="; }

# ---------- checks ----------
step "Checking tools and GitHub access"
command -v git >/dev/null || die "git is not installed."
command -v java >/dev/null || die "java is not installed (JDK 17 needed)."
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || die "This folder is not a git repository. Run the script inside the Tabut project."
git remote get-url origin >/dev/null 2>&1 || die "No git remote 'origin'. Add your GitHub repo first: git remote add origin <repo-url>"

HAS_GH=0
if command -v gh >/dev/null && gh auth status >/dev/null 2>&1; then
  HAS_GH=1
  # Make plain `git push` use the gh login. Without this, HTTPS
  # remotes ask for a password, which GitHub no longer accepts.
  # If this fails, stop now instead of after the long build.
  gh auth setup-git >/dev/null 2>&1 || die "gh auth setup-git failed, so git push would ask for a password GitHub no longer accepts. Run: gh auth login  (then run this script again)"
  echo "GitHub CLI: logged in, git push will use it."
else
  echo "GitHub CLI not logged in: the tag will be pushed and GitHub"
  echo "Actions will publish the release instead (slower fallback)."
  echo "For instant local releases run: gh auth login"
fi

# Prove push access now, before spending minutes on the build.
# A dry-run push really checks the login and permission without
# sending anything. (A plain ls-remote only proves read access,
# which is how a login problem once slipped through to after
# the build.)
if ! git push --dry-run origin HEAD >/dev/null 2>&1; then
  die "Cannot push to GitHub. Run: gh auth login  (then run this script again). If it still fails, run git fetch and check git status — the remote branch may have moved."
fi
echo "GitHub push access: OK (dry-run push passed)"

# ---------- version ----------
step "Version"
CURRENT="$(grep -oP 'versionName = "\K[^"]+' "$GRADLE_FILE" | head -n 1)"
CODE="$(grep -oP 'versionCode = \K[0-9]+' "$GRADLE_FILE" | head -n 1)"
[ -n "$CURRENT" ] && [ -n "$CODE" ] || die "Could not read versionName/versionCode from $GRADLE_FILE"

if [ "${1:-}" != "" ]; then
  VERSION="$1"
else
  IFS='.' read -r MAJOR MINOR PATCH <<< "$CURRENT"
  PATCH=$((PATCH + 1))
  if [ "$PATCH" -gt 9 ]; then
    PATCH=0
    MINOR=$((MINOR + 1))
  fi
  VERSION="$MAJOR.$MINOR.$PATCH"
fi
NEW_CODE=$((CODE + 1))
TAG="v$VERSION"

# Resume path: a previous run already built and tagged this exact
# version but stopped before/while pushing. Finish without
# rebuilding. This also applies when the same version is named
# again (bash release.sh 3.5.4 after a push failure), not only
# when the script is run with no argument.
RESUME=0
if { [ "${1:-}" = "" ] || [ "${1:-}" = "$CURRENT" ]; } && git rev-parse "v$CURRENT" >/dev/null 2>&1 \
   && [ -f "$DIST/Tabut.apk" ] && [ -f "$DIST/Tabut-arm64-v8a.apk" ] && [ -f "$DIST/Tabut-armeabi-v7a.apk" ] \
   && ! git ls-remote --exit-code --tags origin "v$CURRENT" >/dev/null 2>&1; then
  RESUME=1
  VERSION="$CURRENT"
  TAG="v$VERSION"
  echo "Found the finished build for $TAG from the previous run."
  echo "Skipping the rebuild — finishing push + release only."
fi

if [ "$RESUME" = "0" ]; then
  if git rev-parse "$TAG" >/dev/null 2>&1 || git ls-remote --exit-code --tags origin "$TAG" >/dev/null 2>&1; then
    die "Tag $TAG already exists. Run with a higher version, e.g.: bash release.sh 3.5.0"
  fi

  echo "Version: $CURRENT (code $CODE) -> $VERSION (code $NEW_CODE), tag $TAG"
  sed -i "s/versionName = \"$CURRENT\"/versionName = \"$VERSION\"/" "$GRADLE_FILE"
  sed -i "s/versionCode = $CODE/versionCode = $NEW_CODE/" "$GRADLE_FILE"
  grep -E "versionCode|versionName" "$GRADLE_FILE" | head -n 2

  # If anything fails before the commit, put the version back so
  # a rerun retries the same version instead of skipping one.
  restore_version() {
    sed -i "s/versionName = \"$VERSION\"/versionName = \"$CURRENT\"/" "$GRADLE_FILE"
    sed -i "s/versionCode = $NEW_CODE/versionCode = $CODE/" "$GRADLE_FILE"
  }
  trap 'restore_version; echo; echo "Stopped before commit — version restored to $CURRENT. Fix the problem and run again." >&2' ERR

  # ---------- signing ----------
  # Release APKs must carry the same signature as the installed
  # app or Android refuses the update. CI signs with the debug
  # keystore from repo secrets, so locally we sign with the same
  # debug keystore file when it exists.
  step "Signing"
  if [ -z "${TABUT_KEYSTORE_FILE:-}" ] && [ -f "$HOME/.android/debug.keystore" ]; then
    export TABUT_KEYSTORE_FILE="$HOME/.android/debug.keystore"
    export TABUT_KEYSTORE_PASSWORD="${TABUT_KEYSTORE_PASSWORD:-android}"
    export TABUT_KEY_ALIAS="${TABUT_KEY_ALIAS:-androiddebugkey}"
    export TABUT_KEY_PASSWORD="${TABUT_KEY_PASSWORD:-android}"
    echo "Signing with $TABUT_KEYSTORE_FILE (same key CI uses)."
  else
    echo "Signing with the Gradle debug key (same result)."
  fi

  # ---------- build ----------
  step "Building release APKs (optimized: R8 + resource shrinking)"
  chmod +x gradlew
  ./gradlew clean :app:assembleRelease

  # ---------- rename ----------
  step "Renaming APKs into $DIST/"
  rm -rf "$DIST"
  mkdir -p "$DIST"
  cp "$APK_DIR/app-universal-release.apk"    "$DIST/Tabut.apk"
  cp "$APK_DIR/app-arm64-v8a-release.apk"    "$DIST/Tabut-arm64-v8a.apk"
  cp "$APK_DIR/app-armeabi-v7a-release.apk"  "$DIST/Tabut-armeabi-v7a.apk"
  ls -lh "$DIST"
  echo
  echo "SHA-256:"
  (cd "$DIST" && sha256sum *.apk)

  # ---------- commit + tag ----------
  step "Commit and tag"
  git add -A
  git commit -m "Tabut $TAG"
  git tag "$TAG"
  trap - ERR
fi

# ---------- push ----------
step "Push to GitHub"
git push origin HEAD
git push origin "$TAG"

# ---------- GitHub release ----------
step "GitHub Release $TAG"
NOTES="Tabut $VERSION

Phones running Tabut 3.0.8 or newer download this update automatically in the background and offer the install when it is ready.

Manual install: Tabut-arm64-v8a.apk for most modern phones, Tabut-armeabi-v7a.apk for older 32-bit phones, Tabut.apk (universal) works everywhere."

if [ "$HAS_GH" = "1" ]; then
  if gh release view "$TAG" >/dev/null 2>&1; then
    gh release upload "$TAG" "$DIST"/*.apk --clobber
  else
    gh release create "$TAG" "$DIST"/*.apk --title "Tabut $TAG" --notes "$NOTES"
  fi
  echo
  echo "Release published: $(gh release view "$TAG" --json url --jq .url)"
else
  echo "Tag $TAG pushed. GitHub Actions will build and publish the"
  echo "release in a few minutes (watch the Actions tab)."
fi

echo
echo "Done. Tabut $VERSION is out — phones will offer the update."
