#!/usr/bin/env bash
# Tabut app only: build + GitHub push + GitHub Release, in one command.
#
# Usage:
#   bash build-push.sh            # publish the versionName in app/build.gradle.kts
#   bash build-push.sh v4.1.6     # stamp versionName 4.1.6 (versionCode +1), then publish
#
# What it does, in order:
#   1. Checks GitHub access BEFORE building, so a login problem
#      fails in seconds instead of after a long build.
#   2. Builds the release APKs (universal + arm64-v8a + armeabi-v7a)
#      and copies them to dist/ as Tabut.apk, Tabut-arm64-v8a.apk
#      and Tabut-armeabi-v7a.apk.
#   3. Commits everything, pushes to GitHub, tags v<version> and
#      pushes the tag.
#   4. Creates the GitHub Release with the 3 APKs attached (needs
#      the gh CLI logged in once: gh auth login). Without gh, the
#      pushed tag starts the Release workflow on GitHub, which
#      builds and publishes the same APKs, just slower.
#
# If the build fails, nothing is committed or pushed. Fix the
# error and run the same command again.
set -euo pipefail

cd "$(dirname "$0")"
export GIT_TERMINAL_PROMPT=0

fail() { echo "ERROR: $*" >&2; exit 1; }

[ -f app/build.gradle.kts ] || fail "app/build.gradle.kts not found. Run this script from the Tabut project folder."
[ -f gradlew ] || fail "gradlew not found. Run this script from the Tabut project folder."
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || fail "This folder is not a git project. Keep the old .git folder when you extract a new Tabut zip over the project."
git remote get-url origin >/dev/null 2>&1 || fail "No git remote named origin. Add it first: git remote add origin https://github.com/masudibnbelat/tabut.git"

BRANCH="$(git branch --show-current)"
[ -n "$BRANCH" ] || fail "You are not on a branch (detached HEAD). Run: git checkout main"

# A leftover conflict around the version lines in
# app/build.gradle.kts is safe to heal automatically: keep the
# side with the higher versionCode, drop the markers. This also
# handles Windows CRLF line endings, which a plain sed misses.
if grep -q '^<<<<<<<' app/build.gradle.kts && command -v perl >/dev/null 2>&1; then
  perl -0777 -i -pe 's/<<<<<<<[^\n]*\n(.*?)=======\r?\n(.*?)>>>>>>>[^\n]*\n/ my ($a,$b)=($1,$2); my ($ca)=$a=~\/versionCode = (\d+)\/; my ($cb)=$b=~\/versionCode = (\d+)\/; (($ca\/\/0) >= ($cb\/\/0)) ? $a : $b /se' app/build.gradle.kts
  if ! grep -q '^<<<<<<<' app/build.gradle.kts; then
    echo "==> Fixed a leftover git conflict in app/build.gradle.kts (kept the higher versionCode)."
  fi
fi

# Any other leftover git conflict markers break the build minutes
# in; catch them now and name the files instead.
CONFLICTS="$(grep -rInE '^(<<<<<<<|>>>>>>>) ' --exclude-dir=.git --exclude-dir=build --exclude-dir=dist . || true)"
if [ -n "$CONFLICTS" ]; then
  echo "$CONFLICTS" >&2
  fail "Git conflict markers (<<<<<<< / >>>>>>>) are still inside the files above.
Resolve the conflict in those files first, then run this script again.
Nothing was built or pushed."
fi

# --- Preflight: WebRTC JNI keep rule -------------------------------------
# The WebRTC AAR ships no consumer rules, and
# only its native library references org.jni_zero. If
# this keep rule is ever lost, R8 strips jni_zero and every
# call crashes the whole app ~2s in (v4.3.9). Fail fast here
# instead of publishing a crashing build.
grep -q '^-keep class org\.jni_zero\.' app/proguard-rules.pro || \
  fail "app/proguard-rules.pro is missing the org.jni_zero keep rule.
Without it every call crashes the app. Restore this line, then run again:
  -keep class org.jni_zero.** { *; }"

# --- Version -------------------------------------------------------------
CURRENT_VERSION="$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts | head -n 1)"
[ -n "$CURRENT_VERSION" ] || fail "Could not read versionName from app/build.gradle.kts"

VERSION="${1:-$CURRENT_VERSION}"
VERSION="${VERSION#v}"
echo "$VERSION" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$' || fail "Version must look like 4.1.6 or v4.1.6, got: ${1:-}"
TAG="v$VERSION"

# --- Preflight: GitHub access, before the long build ---------------------
echo "==> Checking GitHub access ..."
if ! git ls-remote origin HEAD >/dev/null 2>&1; then
  fail "Cannot reach GitHub with your current git login, so nothing was built or pushed.
Fix it once, then run this script again:
  gh auth login
  gh auth setup-git"
fi

if git rev-parse "$TAG" >/dev/null 2>&1 || [ -n "$(git ls-remote --tags origin "refs/tags/$TAG")" ]; then
  IFS=. read -r MAJOR MINOR PATCH <<< "$VERSION"
  PATCH=$((PATCH + 1))
  if [ "$PATCH" -gt 9 ]; then PATCH=0; MINOR=$((MINOR + 1)); fi
  fail "Tag $TAG already exists, so v$VERSION was already published.
Give the next version instead, for example: bash build-push.sh v$MAJOR.$MINOR.$PATCH"
fi

if [ -z "$(git config user.name || true)" ] || [ -z "$(git config user.email || true)" ]; then
  fail "git does not know your name/email yet. Set them once:
  git config --global user.name \"Your Name\"
  git config --global user.email \"you@example.com\""
fi

if [ ! -f local.properties ] && [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  fail "Android SDK not found: no local.properties and ANDROID_HOME is not set.
Open the project in Android Studio once, or create local.properties with:
  sdk.dir=/path/to/Android/Sdk"
fi

# --- Stamp the requested version -----------------------------------------
if [ "$VERSION" != "$CURRENT_VERSION" ]; then
  CODE="$(grep -oP 'versionCode = \K[0-9]+' app/build.gradle.kts | head -n 1)"
  [ -n "$CODE" ] || fail "Could not read versionCode from app/build.gradle.kts"
  NEW_CODE=$((CODE + 1))
  sed -i "s/versionName = \"$CURRENT_VERSION\"/versionName = \"$VERSION\"/" app/build.gradle.kts
  sed -i "s/versionCode = $CODE/versionCode = $NEW_CODE/" app/build.gradle.kts
  echo "==> Version stamped: $CURRENT_VERSION -> $VERSION (versionCode $CODE -> $NEW_CODE)"
fi

# --- Android SDK licenses (one-time per machine) ---------------------------
# A fresh machine stops the build with "licences have not been
# accepted". Accept them up front when sdkmanager is available.
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_DIR" ] && [ -f local.properties ]; then
  SDK_DIR="$(grep -E '^sdk\.dir=' local.properties | head -n 1 | cut -d= -f2- | tr -d '\r' | sed 's/\\:/:/g; s/\\\\/\//g')"
fi
if [ -n "$SDK_DIR" ] && command -v cygpath >/dev/null 2>&1; then
  SDK_DIR="$(cygpath -u "$SDK_DIR" 2>/dev/null || echo "$SDK_DIR")"
fi
if [ -n "$SDK_DIR" ] && [ -d "$SDK_DIR" ] && [ ! -f "$SDK_DIR/licenses/android-sdk-license" ]; then
  SDKM=""
  for candidate in \
    "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" \
    "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager.bat" \
    "$SDK_DIR/tools/bin/sdkmanager" \
    "$SDK_DIR/tools/bin/sdkmanager.bat"; do
    if [ -f "$candidate" ]; then SDKM="$candidate"; break; fi
  done
  if [ -n "$SDKM" ]; then
    echo "==> Accepting Android SDK licenses (one-time on this machine) ..."
    yes | "$SDKM" --licenses >/dev/null 2>&1 || true
  fi
fi

# --- Build ----------------------------------------------------------------
echo "==> Building Tabut v$VERSION (release APKs) ..."
chmod +x gradlew
./gradlew :app:assembleRelease

OUT="app/build/outputs/apk/release"
mkdir -p dist
cp "$OUT/app-universal-release.apk"   "dist/Tabut.apk"
cp "$OUT/app-arm64-v8a-release.apk"   "dist/Tabut-arm64-v8a.apk"
cp "$OUT/app-armeabi-v7a-release.apk" "dist/Tabut-armeabi-v7a.apk"
echo "==> APKs ready:"
ls -lh dist/Tabut.apk dist/Tabut-arm64-v8a.apk dist/Tabut-armeabi-v7a.apk

# --- Commit + push ---------------------------------------------------------
echo "==> Committing and pushing to GitHub ..."
git add -A -- . ':(exclude)*.keystore' ':(exclude)*.jks' ':(exclude)key.properties'
if git diff --cached --quiet; then
  echo "    Nothing new to commit."
else
  git commit -m "Tabut v$VERSION"
fi
git push origin "$BRANCH"
git tag "$TAG"
git push origin "$TAG"

# --- GitHub Release ---------------------------------------------------------
APKS=(dist/Tabut.apk dist/Tabut-arm64-v8a.apk dist/Tabut-armeabi-v7a.apk)
if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
  echo "==> Creating GitHub Release $TAG with the 3 APKs ..."
  if gh release view "$TAG" >/dev/null 2>&1; then
    gh release upload "$TAG" "${APKS[@]}" --clobber
  else
    gh release create "$TAG" "${APKS[@]}" --title "Tabut v$VERSION" --notes "Tabut v$VERSION"
  fi
  echo "==> Done. Release: $(gh release view "$TAG" --json url --jq .url)"
else
  echo "==> Code and tag $TAG are pushed."
  echo "    gh is not logged in, so the GitHub Release workflow will"
  echo "    build and publish the APKs itself (a few minutes)."
  echo "    For instant releases next time, run once: gh auth login"
fi
echo "Phones will now offer the v$VERSION update by themselves."
