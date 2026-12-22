#!/usr/bin/env bash
# Prepares a clean TABUT_KEYSTORE_BASE64 value and proves it works
# before you paste it into GitHub.
#
# What it does:
#   1. Encodes ~/.android/debug.keystore as one-line base64 into
#      ~/tabut-key.txt (no newline at the end, no quotes).
#   2. Decodes that file back and opens it with keytool, so you
#      know the text is complete and the password/alias are right.
#   3. Prints the character count. After pasting into GitHub, the
#      Release workflow prints the same count in its
#      "Decode the signing keystore" step — if the two counts
#      differ, the paste was cut off.
#
# Then: open ~/tabut-key.txt, select all (Ctrl+A), copy, and paste
# it into GitHub -> tabut repo -> Settings -> Secrets and
# variables -> Actions -> TABUT_KEYSTORE_BASE64 -> Update secret.
# Do not add quotes or spaces around it. Delete ~/tabut-key.txt
# afterwards and never commit it.
set -euo pipefail

KEYSTORE="${1:-$HOME/.android/debug.keystore}"
OUT="$HOME/tabut-key.txt"

if [ ! -f "$KEYSTORE" ]; then
  echo "Keystore not found: $KEYSTORE"
  echo "Pass its path as an argument: bash scripts/check-keystore-secret.sh /path/to/debug.keystore"
  exit 1
fi

base64 -w0 "$KEYSTORE" > "$OUT"

# Round-trip proof: the text in the file must decode back into a
# keystore that keytool can open with the debug password/alias.
TMP="$(mktemp)"
trap 'rm -f "$TMP"' EXIT
base64 -d "$OUT" > "$TMP"
if ! keytool -list -keystore "$TMP" -storepass android -alias androiddebugkey > /dev/null 2>&1; then
  echo "FAILED: the encoded text does not open as the debug keystore."
  echo "Check that $KEYSTORE is the keystore your installed Tabut was signed with."
  exit 1
fi

CHARS="$(wc -c < "$OUT" | tr -d ' ')"
echo "OK: $OUT is ready."
echo "Characters: $CHARS  (the GitHub workflow must print this same number)"
echo "Next: open $OUT, Ctrl+A, copy, paste into the TABUT_KEYSTORE_BASE64 secret, Update secret."
echo "Then re-run the Release workflow in the Actions tab. Delete $OUT when done."
