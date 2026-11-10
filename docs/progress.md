# Progress

Step IDs from `development-steps.md`. ✓ done · ~ partly · ⏸ waiting for user · – skipped

## Phase 0 — Setup
| ID | Status | Note |
|---|---|---|
| 0.1 | ✓ | Isolated env at `C:\Users\giorg\lelaps-env` (JDK 21, SDK, AVDs api29 + api36). See `docs/dev-env.md`. |
| 0.2 | ✓ | git repo, GPL-3.0, README. |
| 0.3 | ✓ | Gradle 9.9, AGP 9.5.1, Kotlin 2.4.21, all modules. `assembleDebug` passes. |
| 0.4 | ~ | ktlint + Android Lint on. detekt not added: detekt 1.23 does not support Kotlin 2.4; detekt 2 is still alpha. Add when stable. |
| 0.5 | ~ | `.github/workflows/ci.yml` written. Runs after first push to GitHub. |
| 0.6 | ✓ | `CLAUDE.md`. |
| 0.7 | – | quiet-output hook not installed (changes Claude settings; ask user). |

## Phase 1 — Core foundation
| ID | Status | Note |
|---|---|---|
| 1.1 | ✓ | `Outcome`, `AppError`, `RiskLevel`/`Verdict`/`ReasonCode`/`UserAction`, `Log` + `Redact`, `DispatcherProvider`, `Clock`. |
| 1.2 | ✓ | Theme + risk colors (AA contrast), `AlertCard`, `StatusHeader`, larger base text. |
| 1.3 | ✓ | `AppSettings` (JSON in DataStore), §5 defaults tested. |
| 1.4 | ✓ | Room v1: events, reported numbers, domain stats, suspicious messages. Schema exported. |
| 1.5 | ✓ | 4 notification channels, `AlertNotifier`. |
| 1.6 | ✓ | `CountryDetector` (override → SIM → network → locale; fallback GR). |
| 1.7 | ✓ | Pack schema (`RegionPack`, `GlobalPack`); `packs/src/region-gr.json`, `global.json`. |
| 1.8 | ✓ | Ed25519 envelopes (BouncyCastle). Dev key `dev1`; private key in `lelaps-env/keys`. |
| 1.9 | ✓ | `PackRepository` (cache → built-in, rollback guard), `RulesProvider`, `DailyUpdateWorker`. |
| 1.10 | ✓ | Greek + English resources, in-app language (AppCompat), locale config. |
| 1.11 | ✓ | Home (status + feature cards), bottom tabs, settings. |
| 1.12 | ~ | Onboarding: welcome, language, §5 choices, setup steps, done. Features add their setup steps in later phases. Checked on API 36 emulator. |

Data URL: `https://lelaps.eu/data/` (domain bought after v1; until then app uses built-in packs).

## Phase 2 — List pipeline
| ID | Status | Note |
|---|---|---|
| 2.1 | ✓ | `docs/lists.md`. OpenPhish dropped (non-commercial). URLhaus/MalwareBazaar free exports gone (410). Main source: Hagezi TIF (GPL-3.0). |
| 2.2 | ✓ | `build-lists`: download, parse (hosts/adblock/plain), never-block list, min-entry guard. |
| 2.3 | ✓ | `HashSetFile`: sorted 64-bit SHA-256-prefix hashes, mmap lookup (<1 ms at 1.5M). |
| 2.4 | ✓ | NRD 7 days as Bloom filter (2.8M → 3.3 MB, 1% FP). |
| 2.5 | ⏸ | APK malware hashes need abuse.ch Auth-Key (user: free account → secret `ABUSE_CH_AUTH_KEY`). |
| 2.6 | ✓ | Signed `manifest.pack` (SHA-256 per file) + daily diffs. |
| 2.7 | ~ | `.github/workflows/data.yml` (daily cron → gh-pages). Needs GitHub repo + secret `LELAPS_SIGNING_KEY` (user). |

Built-in lists in app assets: `threats-medium.bin` (367k), `trackers.bin`, `shorteners.bin`. Full `threats.bin` and `nrd.bloom` download daily.
