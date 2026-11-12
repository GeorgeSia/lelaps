#!/usr/bin/env bash
# Operator commands. Run on the server (or the dev PC) where the server listens on 127.0.0.1:8080.
#   ./admin.sh names                 company names waiting for approval, and approved ones
#   ./admin.sh approve "Cosmote"     show this typed company name on phones
#   ./admin.sh reject "Some name"    never show this name
#   ./admin.sh remove +306912345678  owner asked for removal: delete reports, never list again
#   ./admin.sh export                build the phone lists now (also runs every 6 hours)
set -euo pipefail
cd "$(dirname "$0")"
TOKEN="$(grep '^LELAPS_ADMIN_TOKEN=' .env | cut -d= -f2-)"
URL="${LELAPS_URL:-http://127.0.0.1:8080}"
json() { python3 -c 'import json,sys; print(json.dumps({sys.argv[1]: sys.argv[2]}))' "$1" "$2"; }
call() { curl -fsS -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$@"; echo; }
case "${1:-}" in
  names) call "$URL/admin/names" ;;
  approve) call -X POST -d "$(json name "$2")" "$URL/admin/names/approve" ;;
  reject) call -X POST -d "$(json name "$2")" "$URL/admin/names/reject" ;;
  remove) call -X POST -d "$(json number "$2")" "$URL/admin/remove" ;;
  export) call -X POST "$URL/admin/export" ;;
  *) sed -n '2,8p' "$0"; exit 1 ;;
esac
