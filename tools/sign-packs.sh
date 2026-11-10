#!/usr/bin/env bash
# Signs packs/src/*.json into the app's built-in assets.
# Needs: LELAPS_SIGNING_KEY_FILE (base64 Ed25519 private key), LELAPS_SIGNING_KEY_ID.
# Local default key: C:/Users/giorg/lelaps-env/keys/dev1.key (never in git).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${LELAPS_SIGNING_KEY_FILE:=/c/Users/giorg/lelaps-env/keys/dev1.key}"
: "${LELAPS_SIGNING_KEY_ID:=dev1}"
export LELAPS_SIGNING_KEY_FILE LELAPS_SIGNING_KEY_ID
cd "$ROOT"
./gradlew -q :tools:list-builder:installDist --console=plain
BIN="$ROOT/tools/list-builder/build/install/list-builder/bin/list-builder"
OUT="$ROOT/app/src/main/assets/packs"
mkdir -p "$OUT"
"$BIN" sign-pack global packs/src/global.json "$OUT/global.pack"
for f in packs/src/region-*.json; do
  name="$(basename "$f" .json)"
  "$BIN" sign-pack region "$f" "$OUT/$name.pack"
done
