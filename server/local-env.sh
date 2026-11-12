#!/usr/bin/env bash
# Writes server/.env for LOCAL tests (emulator / phone over USB). Never use this on the real server.
# Uses the local dev signing key (dev1), which the debug and test apps trust.
set -euo pipefail
cd "$(dirname "$0")"
KEY_FILE="${LELAPS_SIGNING_KEY_FILE:-/c/Users/giorg/lelaps-env/keys/dev1.key}"
rand() { head -c "$1" /dev/urandom | base64 | tr -d '\n'; }
cat > .env <<EOF
LELAPS_ENV=local
LELAPS_INTEGRITY=local-test
LELAPS_REPORTER_SECRET=$(rand 32)
LELAPS_SIGNING_KEY=$(tr -d '\r\n' < "$KEY_FILE")
LELAPS_SIGNING_KEY_ID=dev1
LELAPS_ADMIN_TOKEN=$(rand 32 | tr -dc 'A-Za-z0-9')$(rand 32 | tr -dc 'A-Za-z0-9')
LELAPS_PACKAGE=eu.lelaps.app
EOF
mkdir -p secrets
echo "server/.env written (local test mode)."
