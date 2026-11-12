# Lelaps server (Phase 19a: shared number list)

Small Kotlin/Ktor server with one SQLite file. It receives "Protect the community" reports and builds the
signed number lists that phones download. Design and rules: `development-steps.md`, Phase 19a.

## What it stores
Per report: phone number, reason, company name (optional), reporting phone's country, time, and a keyed code
(HMAC) of the app's random ID. No IP addresses, no request logs, nothing else. Reports older than 1 year are deleted.

## Endpoints
| Path | Who | What |
|---|---|---|
| `GET /health` | anyone | `ok` |
| `POST /v1/reports` | the app | JSON `ReportRequest` + header `X-Integrity-Token` (Play Integrity, request hash = `ReportRequest.requestHash()`). 202 / 400 / 401 / 429. |
| `GET /data/numbers/numbers-<code>.bin` | phones | signed list for a country code (e.g. `numbers-30.bin`) |
| `GET /data/numbers/numbers-abroad-<REGION>.bin` | phones | foreign numbers reported by phones in that region |
| `/admin/*` | operator | see `admin.sh`; blocked from the internet by Caddy |

## Local test (dev PC + emulator)
```bash
source /c/Users/giorg/lelaps-env/env.sh
./gradlew :server:installDist
cd server && ./local-env.sh && docker compose up -d --build
curl http://127.0.0.1:8080/health
```
Emulator reaches it at `http://10.0.2.2:8080`. A phone over USB: `adb reverse tcp:8080 tcp:8080`, then
`http://127.0.0.1:8080`. Local mode accepts test tokens `local-test:<request hash>` instead of Play Integrity.

## Going live (needs the owner)
1. EU server (Hetzner/OVH) with Docker; DNS `api.lelaps.eu` → server.
2. Google Cloud project linked to the app in Play Console → enable Play Integrity API → service account JSON
   in `server/secrets/play-integrity.json`.
3. Release signing key for the lists in `server/secrets/signing.key`; its public key in the app (`TrustedKeys`).
4. `.env` from `.env.example` (production, `google` integrity, app certificate digest from Play Console).
5. `./gradlew :server:installDist && docker compose --profile production up -d --build`.
