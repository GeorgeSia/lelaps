# Progress

Step IDs from `development-steps.md`. ✓ done · ~ partly · ⏸ waiting for user · – skipped

## ⏰ Reminders

| Date | What | Steps |
|---|---|---|
| ~~2026-11-28~~ | Done 2026-12-02: Fold trial read over the cable, 5 alerts checked by the user (all false alarms), see 22.12. | 22.9, 22.12 |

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
| 1.8 | ✓ | Ed25519 envelopes (BouncyCastle). Dev key `dev1`; private key in `lelaps-env/keys`. Release keys `rel1` / `srv1` added in 12.5. |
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

## Phase 3 — Network protection
| ID | Status | Note |
|---|---|---|
| 3.1 | ✓ | In Phase 2 (`core/lists`). |
| 3.2 | ✓ | `ListStore` (core/data): signed manifest, diffs, SHA-256 check, atomic swap; daily via `DailyUpdateWorker`. |
| 3.3 | ✓ | `DnsMessage`, `IpPacket` (IPv4 + IPv6, checksums). |
| 3.4 | ✓ | `DohResolver` (Quad9, bootstrap IPs), `DotResolver`, `PlainResolver`; chain with `CircuitResolver` → plain Quad9 → network DNS (internet keeps working where DoH is blocked). |
| 3.5 | ✓ | `LelapsVpnService`: DNS-only routes, own app excluded, foreground notice. Emulator: threat domain blocked, normal names resolve. |
| 3.6 | ✓ | Threat → alert (1/h per domain) + event; tracker → silent count. WARN mode forwards + alerts. |
| 3.7 | ✓ | `onRevoke` → OTHER_VPN (🟡). Private DNS strict → 🟡 + settings link. |
| 3.8 | ✓ | UID via `getConnectionOwnerUid`; no-internet and tracker exceptions per app. |
| 3.9 | ✓ | Apps screen (launcher apps; `<queries>` only). |
| 3.10 | ✓ | Privacy report (7 days, per app, top trackers). |
| 3.11 | ✓ | Wi-Fi guard (API 31+: security type; API 29–30: scan result if location granted). Emulator: open Wi-Fi detected. |
| 3.12 | ⏸ | Battery test moved to Phase 11.3 (needs long emulator run / real phone). |
| 3.13 | ✓ | Custom DNS (DoH/DoT/IP) + Test button + fallback. |
| 3.14 | ✓ | Custom list URLs (hosts / plain / Adblock), built on phone into `custom.bin`. |
| 3.15 | ✓ | Own block/allow; allow wins. |
| 3.16 | ✓ | Advanced screen from Settings. |
| 3.17 | ✓ | CNAME chain check. |
| 3.18 | ✓ | Quick Settings tile: pause 5 min / resume. |

Emulator note: Avast on the dev PC intercepts HTTPS, so DoH fails inside the emulator. The fallback chain covers it. Real phones are not affected.

## Phase 4 — Link engine
| ID | Status | Note |
|---|---|---|
| 4.1 | ✓ | `UrlExtractor`: with/without scheme, www, Unicode hosts, IPs, ports; skips emails and "file.txt". |
| 4.2 | ✓ | Blocklist, new-domain Bloom, IP links. |
| 4.3 | ✓ | Typos (edit distance, min 6 letters), homoglyphs (Greek/Cyrillic/digits skeleton), mixed script, brand name on other domains. Test set: 50 real sites → 0 false alarms; 25 scam links → all caught. |
| 4.4 | ✓ | `HttpShortLinkExpander`: HEAD, no cookies, max 5 hops; only when the user allows it. |
| 4.5 | ✓ | Verdict + reasons + action (`DO_NOT_TAP_LINK`). |

## Phase 5 — Calls and messages
| ID | Status | Note |
|---|---|---|
| 5.1 | ✓ | `NumberRules` (libphonenumber): premium prefixes, Wangiri codes (never own country), reported numbers. |
| 5.2 | ✓ | `LelapsCallScreeningService` + role request; §5 choice (notify / silence / block); 1.5 s time limit. |
| 5.3 | ✓ | Wangiri alert "Do not call back". |
| 5.4 | ✓ | "Report as scam" on the alert + Calls screen (recent unknown callers, add number, remove). |
| 5.5 | ✓ | `MessageListenerService`: MessagingStyle / big text; only apps in global pack list; dedupe. |
| 5.6 | ✓ | `TextRules` (core/text): Greek accent/sigma normalization, pack patterns. Test: 12 scam texts caught, 10 normal texts safe. |
| 5.7 | ~ | `GeminiNanoClassifier` (ML Kit GenAI Prompt API beta5, AICore). Falls back to rules when not available. Real check needs a supported phone (Pixel 8+/Galaxy S24+). |
| 5.8 | ✓ | `MessageVerdict` joins links + patterns + AI; alert; "Suspicious messages" list. |
| 5.9 | ✓ | Check tab + share target "Check with Lelaps". |
| 5.10 | ✓ | QR scanner (CameraX + ML Kit barcode, bundled model). |

Phase 5 emulator check: call from +216 → 🟡 "Suspicious call"; Greek fake-parcel SMS with elta-gr.top link → 🔴 "Scam message".

## Phase 6 — Banking and device safety
| ID | Status | Note |
|---|---|---|
| 6.1 | ✓ | `PhoneMonitor`: call state (TelephonyCallback / PhoneStateListener) + `UsageStatsManager` events. Bank apps: pack list + name rule (bank, τράπεζ, winbank, revolut…). |
| 6.2 | ✓ | Heads-up 🔴 "Is someone on the phone telling you to do this?" once per call. |
| 6.3 | ✓ | `AppAudit`: accessibility, overlay (AppOps), device admin, notification access, installer (Play or not). |
| 6.4 | ~ | APK SHA-256 check works with `lists/apk-malware.bin`; list itself waits for 2.5 (abuse.ch key). |
| 6.5 | ✓ | New installs → scan at once (dynamic PACKAGE_ADDED receiver) + daily `AppScanWorker`. |
| 6.6 | ✓ | SIM change (subscription fingerprint) + 15 min signal loss (not airplane mode) → 🔴. |
| 6.7 | ✓ | Patch age, screen lock, USB debugging, root signs, apps allowed to install apps, Play Protect guide. (Play Protect state has no public API → guide only.) |
| 6.8 | ✓ | Phone check screen with one-tap fixes. Emulator shows 🔴 (no lock, USB debugging, test-keys) as expected. |
| 6.9 | ✓ | §5 risky-app choice: alert only / alert + "Remove app" button. |

## Phase 7 — Breach checks
| ID | Status | Note |
|---|---|---|
| 7.1 | ✓ | `PwnedPasswords`: SHA-1 on phone, 5-char prefix, `Add-Padding`, compare on phone. Tested with mock server. |
| 7.2 | ✓ | Password field: no save, no log, FLAG_SECURE while on screen. |
| 7.3 | ✓ | Buttons to HIBP "Notify me" and Mozilla Monitor. |

## Phase 8 — Privacy tools
| ID | Status | Note |
|---|---|---|
| 8.1 | ✓ | 46 tracker SDK signatures (package names; own list, no Exodus data copied). |
| 8.2 | ✓ | DEX string-table reader → tracker list per app, with progress. |
| 8.3 | ✓ | Camera/mic/location granted + not used for 90 days (UsageStats) → "Remove access" opens app page. |
| 8.4 | ✓ | Share target "Remove location (Lelaps)": strips GPS + device EXIF tags, shares clean copy via FileProvider. |
| 8.5 | ✓ | Advertising ID guide (Android 12+ and older) + open ad settings. |
| 8.6 | ✓ | GDPR letters: Art. 15 / Art. 17, EU / UK, Greek / English, via email app. |
| 8.7 | ✓ | No-call guide from pack (GR Article 11 register). |

## Phase 9 — Help and engagement
| ID | Status | Note |
|---|---|---|
| 9.1 | ✓ | "I got scammed": 6 steps; police / cyber crime / consumer contacts from pack (tap to call). |
| 9.2 | ✓ | Score = 100 − 10 per 🟡 − 25 per 🔴 over all home components; top 2 fixes; weekly notification. |
| 9.3 | ✓ | Scam news from pack. |

## Phase 10 — Greek content
| ID | Status | Note |
|---|---|---|
| 10.1 | ⏸ | +30901, +30909 in pack; user must confirm with EETT plan (`docs/gr-content-review.md`). |
| 10.2 | ~ | 27 scam + 18 normal texts in tests (all correct). Needs ≥20 real Greek samples from the user. |
| 10.3 | ~ | Bank app IDs from Google Play GR added (13 apps). Contacts in pack; user check (Attica Bank → CrediaBank?). |
| 10.4 | ⏸ | Native-speaker review of all `values-el/strings.xml`. |

## Phase 11 — Hardening
| ID | Status | Note |
|---|---|---|
| 11.1 | ✓ | Independent security review: 3 HIGH, 6 MEDIUM, 7 LOW. All fixed (userinfo link trick, DoT hostname check, safe custom DNS, pack type binding, list rollback guard, size caps, safe short-link expansion, photo metadata, message expiry, answer ID check, bounded DNS work, regex fix, device-transfer rules). DNS plain fallback kept and documented. |
| 11.2 | ~ | Android Lint passes; text scales with system font; risk colors AA. Full TalkBack walk-through needs a real phone. |
| 11.3 | ~ | Battery: VPN reads only DNS packets; DB writes batched (30 s); home statuses poll only while visible. 24 h battery measurement needs a real phone. |
| 11.4 | ~ | Debug build on API 36 and **release build on API 29 (Android 10)**: onboarding, VPN blocking, normal browsing, suspicious call, scam SMS all work. Lint clean in all modules (fixed 2 real Android 10 API bugs found by lint). R8: ML Kit keep rules added. Real phones (Samsung, Xiaomi) not tested yet. |
| 11.5 | ✓ | `docs/privacy-policy.md` (draft; needs developer contact) + in-app "What leaves my phone". |

## Phase 12 — Release build
| ID | Status | Note |
|---|---|---|
| 12.1 | ⏸ | User: Google Play developer account (organization recommended). |
| 12.2 | ✓ | Release APK/AAB builds with R8 + resource shrinking. Upload key: `C:/Users/giorg/lelaps-env/keys/upload.jks`, passwords in `keystore.properties` (not in git). **Back them up.** 2026-11-18: `bundleRelease` fixed (configuration cache; local-server guard now stops before packaging). Version 1.0.0, versionCode = MAJOR·10000 + MINOR·100 + PATCH (only `appVersion` in `app/build.gradle.kts` changes). |
| 12.3 | ⏸ | Play forms (Data safety, QUERY_ALL_PACKAGES, VPN, call screening, notification access, trader status) — user submits. |
| 12.4 | ⏸ | Store listing text + screenshots. |
| 12.5 | ⏸ | Closed test → production. 2026-11-18 release signing keys done: `rel1` (packs, lists, text model; built-in packs re-signed) and `srv1` (community number files only, so a broken-into server cannot sign rules). Play builds trust only these; `dev1` only in debug and local-server builds. Server production refuses any key id but `srv1`. Private keys: `C:/Users/giorg/lelaps-env/keys/rel1.key`, `srv1.key` — **back them up** (losing rel1 = no list updates until a new app version). Still open: GitHub secrets (`LELAPS_SIGNING_KEY` = rel1, `LELAPS_SIGNING_KEY_ID` = `rel1`), buy `lelaps.eu`. |

## v1.1 — user review 2026-11-11

## Phase 13 — Fewer false alarms in app check
| ID | Status | Note |
|---|---|---|
| 13.1 | ✓ | App signed with the key of a preinstalled app = phone-maker app → safe (Galaxy Buds / Galaxy Watch plugins). Platform key excluded; test-keys builds trust nothing. |
| 13.2 | ✓ | Preinstalled maker stores (Galaxy Store, AppGallery, GetApps, …) count like Play. List in global pack (`makerStores`), built-in default. |
| 13.3 | ✓ | Unknown source + notification access or overlay only → 🟡; + accessibility / device admin → 🔴. |
| 13.4 | ✓ | "I trust this app" (package + signing key) on Home and Phone check; "Apps you trust" list with undo on Phone check. Known malware still alerts. |
| 13.5 | ✓ | Alerts for apps that became safe are cleared; they alert again only if they become dangerous again. |

## Phase 14 — Dashboard home
| ID | Status | Note |
|---|---|---|
| 14.1 | ✓ | `ComponentStatus.findings` (`Finding`, `UiText`, `FindingAction`); app check and phone check fill them; other protections give one finding from their status. |
| 14.2 | ✓ | `ScoreRing` (Canvas, one slice per protection, animated, TalkBack text). |
| 14.3 | ✓ | "Needs your attention": first 3 + "Show all". App cards: Remove / Open app settings / I trust this app. |
| 14.4 | ✓ | "Your protection" grid (2 columns, 3 on wide screens such as an unfolded Fold); tap opens the protection's screen. |
| 14.5 | ✓ | Help tab removed. Home has "I got scammed" and the latest scam warning. Score screen removed (score is on Home). |

## Phase 15 — Donations
| ID | Status | Note |
|---|---|---|
| 15.1 | ✓ | `feature/donate`, Donate tab. User types any whole amount 1–100 €, or taps €2/5/10/20/50. |
| 15.2 | ✓ | Play Billing 8.3.0, consumable product per amount `donate_eur_N`; consumed after payment; pending payments handled. No name collected (would need a server). `tools/play-donation-products.py` creates the 100 products. |
| 15.3 | ✓ | Docs: no Pro anywhere, privacy policy "Donations", Play declarations (trader status, purchase note). |
| 15.4 | ⏸ | User: create products (script or Console) after 12.1, test with license testers. Until then the tab says donations are not available. |

## Phase 16 — Ad ID guide + website filter
| ID | Status | Note |
|---|---|---|
| 16.1 | ✓ | Ad ID guide shows both paths (delete button / only a switch, e.g. Galaxy Z Fold 3) + Samsung "Customization Service" tip. |
| 16.2 | ✓ | Website filter reachable from the Home protection tile, the Privacy tab and Settings. |
| 16.3 | ✓ | Server quick choices: Quad9, Cloudflare Security, AdGuard, Mullvad, My Pi-hole (IP). Ready lists: fake shops/scams, gambling (Hagezi). No one-tap ad lists (Play rule); users can paste any Pi-hole list link. |

## Phase 17 — v1.1 check
| ID | Status | Note |
|---|---|---|
| 17.1 | ✓ | `ktlintCheck lintDebug test` pass (only older warnings). Debug on API 36: Home, Donate, website filter. Release (R8) on API 29: onboarding, Home dashboard, Donate ("not available" until Play products exist), ad ID guide; no crashes. |
| 17.2 | ✓ | 2026-11-13 Galaxy Z Fold 3: App check "No risky apps found"; Galaxy Buds / Watch apps are no longer red. |

## Phase 18 — Tracker details in the privacy report (v1.2)
| ID | Status | Note |
|---|---|---|
| 18.1 | ✓ | `TrackerCompany` / `TrackerKind` / `CollectedData` in `core/rules`, `GlobalPack.trackerCompanies`. Validator: unique ids, https source, domains or SDK packages, collected data, no domain in two companies. |
| 18.2 | ✓ | 48 companies (46 + Samsung, Xiaomi after the phone check) in `packs/src/global.json` (own list, no third-party tracker database). Source links checked: 36 load; Adjust answered "too many requests"; 7 could not be checked from the dev PC because its network blocks those sites (Criteo, Mixpanel, AppLovin, mParticle, Outbrain, Taboola, Chartboost). "Collects" uses coarse kinds; the card says "usually collect" and links each company's own page. |
| 18.3 | ✓ | `TrackerCatalog.companyFor` (longest parent-address match) and `sdksIn`. |
| 18.4 | ✓ | SDK scan (F20) uses the pack's list via `RulesProvider.trackers()`; the built-in code list is removed (the built-in pack is the fallback). |
| 18.5 | ✓ | `AppAccess` + `AppAccessReader` in `core/data` (granted permissions only). |
| 18.6 | ✓ | Report card: companies with counts (name links to its page), "These companies usually collect", "This app can see", one action (Open app permissions). Yellow only for ad/attribution trackers + personal access, or blocked dangerous sites. Plurals for counts. el/en. |
| 18.7 | ✓ | `ktlintCheck lintDebug test` pass (only older warnings). Emulator API 36 with sample rows. Galaxy Z Fold 3 with real data (2026-11-12): Viber and Box yellow (ad trackers + personal access), others green; dark theme readable. Fix after the phone check: blocked addresses shown again under each company (top 3); added Samsung (usage data), Xiaomi (messages) and the TikTok US address (48 companies). |

## Brand — new app icon (2026-11-12)
| Item | Status | Note |
|---|---|---|
| Launcher icon | ✓ | Lelaps lynx shield (bronze `#C08A4A` on navy `#0F1B2A`), adaptive icon + round icon. Sources in `docs/brand/`. No legacy PNGs (minSdk 29 always uses the adaptive icon). |
| Themed icon (Android 13+) | ✓ | `ic_launcher_monochrome` layer. Checked on emulator API 36 with "Themed icons" on (home screen). |
| Play assets | ✓ | `tools/play-assets.py` now uses `docs/brand/lelaps_icon_512.png`; icon and feature graphics (el/en) regenerated. |
| In-app colours | ✓ | Branch `brand-polish`: light = navy primary, bronze accents, warm off-white; dark = navy background, bronze primary. All text pairs ≥ 5.6:1. Risk colours unchanged. Backup: tag `before-brand-polish` + `backups/lelaps-before-brand-polish.apk`. |
| Status bar icon | ✓ | Protection notification uses the lynx shield (`ic_stat_lelaps`); alerts keep their level icons. |
| Play screenshots | ⏸ | Retake after the wording patch (texts on screen will change). |

## Phase 18b — QA fixes (v1.2.1, from the QA run 2026-11-12)
| Step | Status | Note |
|---|---|---|
| 18b.1 | ✓ | **B21** Root cause: `VpnService.prepare()` silently took the VPN slot back from other VPN apps (eduVPN) on every app open. Automatic starts now never ask Android while another VPN app is active or within 15 s of losing the slot. Home: "another app took its place" + Turn on again. Tile and notice follow the real state. Emulator with a test VPN app: other VPN stays, button brings Lelaps back. |
| 18b.2 | ✓ | **B19** Notice during pause: "Website protection is paused · on again at HH:MM". Emulator checked. |
| 18b.3 | ✓ | **B20** Private DNS watched while running (default-network callback). Emulator: warning + Open settings appear live, go away when turned off. |
| 18b.4 | ✓ | **G3** App check runs when accessibility settings change. |
| 18b.5 | ✓ | **L2** Hidden "Alerts" check: Home card when alerts or the danger channel are off. |
| 18b.6 | ✓ | **N1** Message alert opens the suspicious list through the main app (allow-listed route). |
| 18b.7 | ✓ | **F3** Open Wi-Fi alert once per 6 h (time + name fingerprint on the phone). |
| 18b.8 | ✓ | **C5** "Advertising companies" reason only with an ad/attribution company. |
| 18b.9 | ✓ | **B14** Invalid own server shows the error text. |
| 18b.10 | ✓ | Short-link failures logged (error type only). |
| 18b.11 | ✓ | **A39** Samsung Email + 8 other mail apps in the global pack (2026111203). |
| 18b.12 | ✓ | **N4** Home tiles wrap; one column from font size 1.5. |
| 18b.13 | ✓ | **B9 / J6** Whole radio rows tappable; GDPR letter languages on own rows. |
| 18b.14 | ✓ | **B8** "Blocked today": each address once with its total. |
| 18b.15 | ✓ | **M2** Donate button asks for an amount instead of "0 €". **D7** Blocked-call text. **B1** notice re-posted on app open. |
| 18b.16 | ✓ | Advanced filter shows "Lists updated: <date>". Home warning for old lists waits for the update server. |
| 18b.17 | ✓ | Test plan expectations fixed (A16, A39, A40, B19, B21, C10, D9, D10, F5, G3, H5, L2, N7). |
| 18b.18 | ~ | 2026-11-13. `ktlintCheck lintDebug test` pass. Release build on emulator API 36: S1–S5, S7–S10, B8, B9, B14, B19, B20, B21, C5, D7, F3, J6, L2 (+ B1), M2, N1, N4 pass. **Found and fixed 2 bugs:** (1) Advanced filter crashed after "Allow" in "Blocked today" (same key twice in the list); (2) Donate turned "2.5" into "Donate €25". Fold 3 (Greek, dark, cover screen, release over the old one, data kept): S1–S7, S10 pass; S8/S9 seen in daily use (system theme and language not changed by the test). Not done: G3 (no app from outside Play with an accessibility service). Emulator lost its internet after 4 h (also with Lelaps stopped); a restart fixed it. |

## Phase 19a — Shared number list "Protect the community" (v1.3, user request 2026-11-12)
| Step | Status | Note |
|---|---|---|
| 19a.1 | ✓ | `core/community`: reasons, report checks + request hash, listing rules (3 phones scam / 5 any, 1 year), protected numbers, exact list file (gaps as varints, CRC; 20k numbers < 5 bytes each). 24 tests. |
| 19a.2 | ✓ | `server/`: Ktor + SQLite, health, no request logs, Dockerfile + compose + Caddy (HTTPS, /admin blocked from outside). Ran locally with Java (health, 3 reports → export → signed `numbers-30.bin` download). Docker image built and run (2026-11-13): health, 3 reports → export → download, runs as non-root user `lelaps`, data kept after restart. |
| 19a.3 | ✓ | Token bound to the report (request hash), Play-recognized app, device integrity, 10-min age, optional certificate check. Google decode via service account. `local-test:` tokens refused in production config. |
| 19a.4 | ✓ | `POST /v1/reports`: 202/400/401/429; 10 per phone per day; protected numbers silently ignored. |
| 19a.5 | ✓ | Export every 6 h + on demand: per country code and per-region "abroad" lists, old files rewritten so expired numbers vanish. `admin.sh`: names / approve / reject / remove / export. 23 server tests. |
| 19a.6 | ✓ | Calls screen: "Protect the community" button (only numbers that called this phone), reason dialog (scam / advertising / company with Greek quick picks or typed name / other), "Sending…" / "Sent", background send with retry, Play Integrity token (or `local-test:` token in `-Plelaps.localServer=true` builds). Off in builds without `-Plelaps.cloudProject`. |
| 19a.7 | ✓ | Daily download of `numbers-<code>.bin` + `numbers-abroad-<country>.bin`, signature + version check, kept on the phone. Call guard: shared scam → "Known scam call" setting; advertising / company / other → new "Advertising or unwanted call" setting; alert shows the company name. |
| 19a.8 | ✓ | §2 row, "What leaves my phone" card, privacy policy draft section, `docs/legal/shared-numbers.md` (for the lawyer). QA rows D15–D19. |
| 19a.9 | ✓ | `ktlintCheck lintDebug test` all pass. Emulator (API 36, local-test release build, server on the PC): call → Report → dialog → Scam → Send → "Sent to the community"; daily update downloaded `numbers-30.bin` + `numbers-abroad-GR.bin`; calls then warned from the shared list: +30 scam → "Scam call", +225 (abroad list) → "Scam call" (was only "Suspicious" before), +30 210… → "Call from Cosmote"; already-sent number cannot be sent twice; new Settings group shown. Fold 3: normal release installed over the old one; database upgrade kept the call history; Home, Calls (no share button, as expected without the server), new Settings group and "What leaves my phone" card all shown in Greek. |

## Phase 18c — Battery guide, fake sender names, UI tests (v1.3.1, user request 2026-11-13)
| Step | Status | Note |
|---|---|---|
| 18c.1 | ✓ | `SenderCheck` in `core/text` (uses the pack brands and the link engine's look-alike skeleton). 12 tests: E1TA, Eur0bank, PayPa1, ΕLΤA (mixed), Cosmоte (Cyrillic о), Eurobamk, Cosrnote; 30 common Greek names and 22 real SMS senders give no alarm. Emulator: chat notification from "E1TA" → 🟡 with the new reason, same text from "Maria" → nothing; Fold 3: "Ύποπτο μήνυμα από E1TA" with the Greek reason; SMS from 6955512345 naming Eurobank with a fake link → 🔴 incl. "comes from a personal phone number". Emulator SMS keeps only the digits of a letter sender, so letter senders are tested with `cmd notification post -S messaging`. |
| 18c.2 | ✓ | `BatteryGuide` + `BatteryStep` in `feature/device`; 3 tests. Emulator (Google): row 🟢, step done. Fold 3: 🟡 "Εξοικονόμηση μπαταρίας" on Home and Phone check; Fix opens Lelaps app info. Greek Samsung menu names checked on the Fold and corrected ("Χωρίς περιορισμό", "Όριο χρήσης στο παρασκήνιο", "Εφαρμογές σε αδράνεια" / "σε πλήρη αδράνεια"); Lelaps is in neither sleeping list. Xiaomi / Huawei / OPPO / vivo wording still unchecked. |
| 18c.3 | ✓ | 10 emulator UI tests (`MainFlowsTest`, `SettingsFlowsTest`, base `LelapsUiTest`), all pass on API 36 incl. onboarding on a fresh install. CI job `ui-tests` (reactivecircus/android-emulator-runner, API 34) runs after the first push. Test names are camelCase (Android 10 does not allow spaces in method names). The website-filter test checks block → allow → remove; the crash itself needs a blocked hit from the running protection, which CI cannot start. |
| 18c.4 | ✓ | `ktlintCheck lintDebug test` + UI tests pass. |
| 18c.5 | ✓ | User report 2026-11-13: Public (shop) newsletter in Gmail got 🟡 "do not tap the link". Cause: the footer abbreviation "Αρ. Γ.Ε.ΜΗ." (business register) was read as the address "γ.ε.μη"; any non-Latin ending was accepted without http. Now a bare address needs a common ending or a real non-Latin one (.ελ, .ευ, .ею, .бг, .рф, .срб); with http any ending still counts. Tests with the real email text and Greek abbreviations (Α.Ε., Ο.Τ.Ε.Π.Α., π.χ., Α.Φ.Μ.). Fold 3: footer → no alert; E1TA control → 🟡. |

## Phase 18d — QA fixes (v1.3.2, user report 2026-11-13, Fold 3)
| Step | Status | Note |
|---|---|---|
| 18d.1 | ✓ | **C11** Android's own parts (user id below 10000 in any phone user: system, Shell…) → `AppAccessRules.isAndroidPart`; report card says "Part of Android", shows no "can see" list, no ads reason, no permission button; trackers alone never make it 🟡, blocked dangerous sites still do. New for every card: "Blocked: <address>" (top 3) under dangerous sites. 9 tests. Emulator API 36: `adb shell ping secure.eicar.org` → card "Shell · Part of Android", "Blocked: secure.eicar.org", note, no list. Fold 3 not checked yet. |
| 18d.2 | ✓ | **H9** Cause: Home keeps its status flows for 5 s after leaving (`WhileSubscribed(5_000)`); a quick fix in Android settings (< 5 s) waited for the next 30 s phone-health poll. Fix: `StatusRefresh.request()` in `MainActivity.onResume` → every `pollingStatus` checks once at once. Poll rate unchanged (30 s health, 3 s others): no extra battery or CPU while the app is open; one cheap check per return. 2 tests. Emulator: screen lock on/off while away 3 s, 4 returns → Home updated within 2 s each time (USB debugging itself not toggled: it cuts adb on the emulator). Fold 3 USB check not done yet. |
| 18d.3 | ✓ | `ktlintCheck lintDebug test` pass; emulator C11 + H9 pass. Fold 3 (release over the old one, data kept, 2026-11-14): C11 card "Shell · Μέρος του Android", "Μπλοκαρίστηκε: secure.eicar.org" (= our QA test), note, no list, no button. H9 tested with "Εξοικονόμηση μπαταρίας" (USB debugging cannot be turned off over USB): Lelaps allowed to run in the background while away 1 s → card gone within 2 s of return; undone → card back; 2 rounds; setting restored. |

## Phase 22 — Reliable message check (v1.4, user request 2026-11-14)
Trigger: a real Wordfence security alert email → 🟡 only because the plain IP `34.106.191.72` counted as a link (replayed 2026-11-13: 0 text patterns, 0 sender signs, 6 other links 🟢). Plan approved 2026-11-14; no code yet.
| Step | Status | Note |
|---|---|---|
| 22.1 | ✓ | `docs/message-data.md`: Mishra & Soni (CC BY 4.0) and UCI SMS Spam (CC BY 4.0) at pinned SHA-256; SpamShield not used (gated login, no Greek); Smishtank not used (licence unclear). No public Greek scam dataset exists (searched 2026-11-14). |
| 22.2 | ✓ | `tools/msg-corpus`: downloads + dedupe + fixed splits; Greek seed set written in our own words: 50 scams from 47 public reports (helper agent collected campaign facts, no copied texts), 72 + 40 normal messages in real formats, 2 user reports (personal data removed). |
| 22.3 | ✓ | `MessageCheck` (core/text) shared by app and harness; `evaluateMessages` report + `alerts.tsv`; CI step fails when false alarms rise or catches fall. Baseline v1.3.2: 5.2 false alarms / 1,000, 27.3 % caught. |
| 22.4 | ✓ | Evidence model: proof / strong / weak / against, requests; plain IP without http = text; new sign "link downloads an app (.apk)". False alarms 4 → 0; 3 English scams with one weak link sign lost on purpose. |
| 22.5 | ✓ | 210 generated Greek / Greeklish training variants (train items only). Hand check of 70 items found and fixed 3 generation bugs. |
| 22.6 | ✓ | Text model: hashed 3–5 letter groups, logistic regression (pure Kotlin), 512 KB. First try learned "Greek = scam" (8/33 Greek false alarms) → per-language balance, 40 hard Greek normal messages, limits chosen out-of-fold (0.55 / sure 0.80). |
| 22.7 | ✓ | Model ships as signed list file `text-model.bin` (built-in asset + daily manifest update, "file" format in list builder); ListStore uses the newest valid copy. Scoring < 1 ms per long message (JVM test). |
| 22.8 | ✓ | App uses the model (notifications, Check tab, share target, QR); Gemini Nano capped at 🟡. Emulator: Wordfence alert, newsletter, bank one-time code 🟢; fake ELTA 🔴; prize SMS 🟡 with the model reason. |
| 22.9 | ✓ | Trial mode (debug builds only): counts only, no warnings, no text/sender/app. Emulator: 5 chats counted, 1 danger listed, no warning; off → warnings return. Fold 3 trial: user chose option 1 (2026-11-14). Release uninstalled (Lelaps data on the Fold lost, user OK), debug build of `1b6dec2` installed. User finishes onboarding and turns the trial on; runs 14 days without a cable (results stay in `trial.json` on the phone), review ~2026-11-28. During the trial message warnings are off; calls and websites stay protected. |
| 22.10 | ✓ | Sources section on "What leaves my phone" (el/en), privacy policy "Data sources", QA rules + rows A51–A58 and updated old rows. Rule refinement after QA: model alone needs a sensitive request or a link; urgency never backs it up; lone links keep their link result. Test split: 0 false alarms / 792, 54.5 % caught (Greek 63.6 %). |
| 22.11 | ✓ | 2026-11-14. `ktlintCheck lintDebug test` pass; 10 emulator UI tests pass (API 36); quality gate passes. Fold 3 (release over the old one, data kept, Greek): shortened Wordfence alert at first still 🟡 (model alone + link) → 30 hard normal e-mails added and **the model never counts alone** (it needs another sign); after that: Wordfence (short), newsletter, bank one-time code, "Urgent! Call me back", Cloudflare notice 🟢; fake ELTA and Eurobank lock 🔴; `cheap-shoes.top` alone 🟡; "Πηγές" section shown. Model version 202611140825 (date + time). Test split final: **0 false alarms in 808 normal messages (was 5.2 per 1,000), 44.4 % of scams caught (was 27.3 %), Greek 63.6 % (was 59.1 %)**. Open: Fold trial (needs a debug build → uninstall of the release, user decision); real Greek scam samples would make the Greek numbers solid. |
| 22.12 | ✓ | 2026-12-02. Fold trial results (18 days): 758 messages (388 chat, 341 e-mail, 29 SMS), 4 × 🟡 e-mail (courier rule) + 1 × 🔴 chat (Nova payment reminder: bank rule + model). User checked each by time: **all 5 false alarms**, no scam arrived. Fixed: courier rule needs a pay / fix-address request; bank-lock rule needs lock words or requests, not "επιβεβαίωση" or "αναστολή υπηρεσιών"; sender "ΕΛΤΑ Courier" no longer a look-alike; `\p{L}` for Greek. 12 replicas in `fold-trial.jsonl` (test) + `FoldTrialTest`. Test split: 0 false alarms / 820, 44.4 % caught, Greek 63.6 % (same as before). Packs 2026120201 signed with rel1. Details: `docs/message-data.md` §3. |

## Phase 23 — Payment scams and "call the real number" (v1.5, user request 2026-12-10)
| Step | Status | Note |
|---|---|---|
| 23.1 | ✓ | A pattern with an unknown category is skipped, not the whole pack; `Brand.phone`, `Brand.ibanCountries`. 3 tests. Note: app 1.0.0 (Fold) predates this, so it refuses packs ≥ 2026121001 until it is updated. |
| 23.2 | ✓ | `payment_method` patterns (el, Greeklish, en): method + request, weight 3, counts as a request, action "Do not pay". 11 scams 🔴, 12 everyday texts 🟢. Gate: 0 false alarms / 820, caught 45 (was 44), Greek 15 (was 14); baseline updated. |
| 23.3 | ✓ | `Iban` (country length + mod 97). Local company + account abroad = 2 strong signs (🔴); other account abroad = weak sign only with "act fast" words (friends' Revolut / N26 stay 🟢). Home country from the region pack. 6 tests. |
| 23.4 | ✓ | Claimed company (sender name → look-alike link → company in text); action "Call <company> yourself at <number>"; Call button on the Check result, the alert notification and the suspicious list (opens the phone app, no permission). 4 tests. |
| 23.5 | ⏸ | 17 GR numbers from the companies' own sites in the pack; sources + open points in `docs/gr-content-review.md` §23.5. User checks the numbers and the "paid only into GR accounts" list. Not set: Γενική Ταχυδρομική (domain unclear), gov.gr and Skroutz (no phone line). Validator rejects bad phones. |
| 23.6 | ✓ | 2026-12-10. `ktlintCheck lintDebug test` pass; gate passes; packs 2026121001 signed with rel1. Emulator API 36 (debug, via Share → Lelaps): fake ΔΕΗ + LT IBAN 🔴 "Call ΔΕΗ yourself at 800 900 1000" (en) / "Καλέστε εσείς: ΔΕΗ, στο 800 900 1000" (el), Call button opens the phone app with the number; Google Play cards request 🔴 "Do not pay"; friend's LT IBAN for a gift 🟢. Alert notification (same day, notification access granted by adb, SMS sent with `adb emu sms send` from 6912345678): Lelaps posted 🔴 "Μήνυμα απάτης από …" with "Καλέστε εσείς: ΔΕΗ, στο 800 900 1000" on its own; the "Κλήση: ΔΕΗ" button (shown when the alert is expanded) opened the phone app with the number. Fold 3 (same day): release build of `2471152` installed over 1.0.0 (same key, data kept, notification access kept). Share → Lelaps: fake ΔΕΗ + LT IBAN 🔴 "Καλέστε εσείς: ΔΕΗ, στο 800 900 1000" + "Κλήση: ΔΕΗ". Test chat notification (`cmd notification post -S messaging`): Lelaps alert 🔴 "Μήνυμα απάτης από +30 691 234 5678" above the message; "Κλήση: ΔΕΗ" opened the Samsung phone app with 800 900 1000 (no call placed). Real SMS on the Fold not tried. |

## Phase 23a — QA fix: "Pause 5 min" (user report 2026-12-10, Fold 3)
| Step | Status | Note |
|---|---|---|
| 23a.1 | ✓ | **Cause:** the pause kept the VPN connected and only let queries through. The key icon stayed, and because the VPN network never changed, Android kept the DNS answers from the pause. **Fix:** `PauseRule` + `LelapsVpnService.applyPause()`: the pause closes the VPN (the service stays in the foreground with "turns on again at …") and a new VPN opens when the pause ends (checked every 5 s on the wall clock, so phone sleep does not stretch it) or is cancelled from the tile. A service started during a pause stays closed until it ends. Greek notice lost its double dot ("μ.μ.."). 7 tests. Fold 3 (release): pause → no VPN network; tile again → VPN back; timer → VPN back at 14:55:46 for a pause ending 14:55:45. Emulator API 36 (debug): `secure.eicar.org` blocked → paused: resolves → resumed: blocked again. The old build was not re-checked with a blocked site (the Fold test used a site not on the list), so the cache leak is from the code, not seen. Message checks are not paused (the tile is for websites only). |

## Phase 24 — Keyboard warning and "Who can see what" (v1.6, user request 2026-12-10)
| Step | Status | Note |
|---|---|---|
| 24.1 | ✓ | `KeyboardRule` + `KeyboardReader` + `KeyboardComponent` (Home finding only when wrong). Preinstalled, maker, trusted, no internet, internet blocked, Gboard / SwiftKey / Samsung from Play → no alert; other Play / maker-store keyboard with internet → 🟡 "Block its internet"; from outside → 🔴 "Change keyboard". 11 tests. Emulator API 36 (test keyboard "QA Keys" built in the scratchpad, `ime set`): installed by adb → 🔴 with 3 reasons; "Block its internet" → finding gone; reinstalled with `-i com.android.vending` + internet on → 🟡, main button "Block its internet"; "I trust this keyboard" → gone. **Found and fixed:** "Apps and internet" listed only apps with a home-screen icon, so a blocked keyboard could not be unblocked; blocked / changed apps are now always listed (2 tests). |
| 24.2 | ✓ | `AccessSummary` + `AccessReader` (user apps + preinstalled apps with an icon; not Lelaps) + Home section "Ποιος βλέπει τι" + one screen per group + Privacy tab entry. "Change" opens app settings; notifications / screen open Android's own lists. 8 tests. Emulator (Greek): 8 rows (location always 2, in use 3, camera 4, microphone 5, contacts 8, SMS 3, call log 3, photos 4); "Location, all the time" → Google, Personal Safety; "Change" opens Android app settings. |
| 24.3 | ✓ | 2026-12-10. `ktlintCheck lintDebug test` pass. Fold 3 (release over the old one, data kept, Greek): "Ποιος βλέπει τι" location always 2, in use 29, camera 26, microphone 20, contacts 18, SMS 8, call log 9, photos 22, notifications 2 (Galaxy Buds Live, Galaxy Watch7 Manager); no screen row. "Change" opens Samsung's notification access list / the app page. Keyboard with the same test keyboard: from adb → 🔴; "Change keyboard" opens Samsung's keyboard list; "Block its internet" → gone; reinstalled as from Play + internet on again in "Apps and internet" (listed without icon) → 🟡; "I trust" → gone. Then Samsung Keyboard set back, test keyboard removed. A trust entry for the removed test keyboard stays in settings (harmless). |

## Phase 25 — Encrypted lookups only, "Rate Lelaps", feedback (v1.7, user request 2026-12-10)

| Step | Status | Note |
|---|---|---|
| 25.1 | ✓ | No plain DNS anywhere: own server → Quad9 https → Quad9 TLS (`SecureChain`). `WatchedResolver` + `NetworkBlockRule`: 5 failures in a row on a network Android marks as working → 🟡 Home card + notice "This network blocks safe checks" with "Pause on this network"; the pause (`pausedNetwork`) ends when the default network changes. Saved plain servers → Quad9. Emulator 2026-12-10: the PC's antivirus (Avast) breaks encrypted lookups from the emulator, so this was a real blocked network: notice shown after 5 failures; "Pause on this network" from Home and from the notice closed the VPN and sites loaded; Home said "paused on this network"; mobile data off/on (new network 100 → 116) ended the pause and the VPN opened again. Wi-Fi off did not end it, correctly: the emulator's only network was mobile. Note: before Phase 25 the plain fallback hid this on the emulator. |
| 25.2 | ✓ | Own server screen: no plain / Pi-hole choice; `ServerCheck` refuses unencrypted or invalid servers, and a server must answer a test before it is saved. Emulator: `http://…` → "not encrypted, nothing saved"; AdGuard → "does not answer" (antivirus on the PC); Quad9 → saved. Own lists were already https only; short links already contacted https only. |
| 25.3 | ✓ | `ReviewRule` (14 days, once, not within a day of a 🔴 alert; `AlertHistory` keeps only the time of the last 🔴) + Play in-app review on Home + Settings "Rate Lelaps" → Play page (browser if no Play Store). Emulator: button opened the browser (no Play Store). The in-app window itself can only be seen in a Play-installed build (internal test track). |
| 25.4 | ~ | Feedback screen (text, optional email, device line shown and optional) → https POST to `lelaps.gr/wp-json/lelaps/v1/feedback`; email-app fallback. WordPress plugin in `server/wordpress/lelaps-feedback` (rate limit 5/hour, `wp_mail` to info@lelaps.gr, no message stored). Emulator: empty → "write a few words"; send → failed (plugin not installed yet + antivirus) → "Open email app" opened Gmail. Open: owner installs the plugin, then one real email must arrive. |
| 25.5 | ✓ | §2 table, in-app "What leaves my phone" (DNS text + feedback row), privacy policy draft, Play checklist (encrypted in transit: Yes; feedback data types). `ktlintCheck lintDebug test` pass (two old time-limit tests, `TextModelTest` speed and `ServerTest`, failed once under load and passed on rerun). ⚠ The live policy on lelaps.gr must get the same two changes (DNS row, feedback row). |

## Phase 26 — Spyware links: Greek news look-alikes, new sites from strangers (v1.7, user request 2026-12-11)

| Step | Status | Note |
|---|---|---|
| 26.1 | ✓ | 16 Greek news sites in `region-gr.json` (version 2026121101, re-signed with rel1) with `Brand.linksOnly`; `SenderCheck` skips them. Tests: real sites safe, `kathimerlni.gr` / `pr0tothema.gr` 🔴, `protothema-news.com` flagged, `edition.cnn.com` / `news24.com` safe, a stranger sharing a Kathimerini article is not "a company from a personal number". |
| 26.2 | ✓ | `SenderMatch.personalNumber`; `MessageVerdict`: new site + personal number = proof (🔴). Tests: number → 🔴 + "Do not tap"; contact name, short code, pasted → 🟡; older site → 🟢. The old test "new site + personal number = 🟡" now expects 🔴. |

| 26.3 | ✓ | 2026-12-11. `ktlintCheck lintDebug test` pass. Emulator SMS from unknown numbers: `kathimerlni.gr/...` → 🔴 "Do not tap the link"; a real `kathimerini.gr` article → no alert. The new-site rule could not run on the emulator (the PC's antivirus blocks list downloads, so no new-sites list there): unit tests only; check on the Fold. |

## Phase 27 — Deeper phone checks: original system, traffic readers, Advanced Protection (v1.7, user request 2026-12-11)

| Step | Status | Note |
|---|---|---|
| 27.1 | ✓ | `SystemCheck.kt`: DER parser for the attestation KeyDescription, `SystemRules`, `GoogleRoots` (RSA + EC root key hashes from android.googleapis.com/attestation/root, 2026-12-11), `SystemAttestation` (cached per app run). 9 tests incl. Google's real root certificates. Emulator: the chip cannot get its keys from Google's provisioning server (antivirus on the PC) → `ProviderException` → no row, as planned. Fold: 🟢 (see 27.4). |
| 27.2 | ✓ | `TrafficCheck.kt`: user certificates (`AndroidCAStore` "user:"), wireless debugging (`adb_wifi_enabled`, readable), proxies (every network + global). Emulator: global proxy 10.0.2.2:8888 → 🟡 row with the address; no added certificates → 🟢. Wireless debugging cannot stay on without Wi-Fi on the emulator. |
| 27.3 | ✓ | `Hardening.kt`: Android 16 `AdvancedProtectionManager` (permission readable, no `SecurityException`); Samsung → Auto Blocker tip. Tips are 🟢 rows with "Open settings", never Home findings. Emulator (API 36): tip shown. |
| 27.4 | ✓ | `ktlintCheck lintDebug test` pass (lint wanted `ACCESS_NETWORK_STATE` in feature/device; the app already had it). Play checklist and privacy policy permission lists updated; nothing new leaves the phone. Fold 3 (release over the old one, data kept, Greek, 2026-12-11): "Αυθεντικό σύστημα" 🟢 (chip report chains to a Google root, verified + locked, chip patch matches 2026-08-05); "Πρόσθετα πιστοποιητικά" 🟢; no proxy or wireless debugging rows; "Επιπλέον προστασία" shows the Samsung Auto Blocker tip and "Άνοιγμα ρυθμίσεων" opens Samsung "Ασφάλεια και απόρρητο". |

