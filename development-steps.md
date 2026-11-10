# Lelaps — Development Steps

Lelaps (Λαίλαψ): the hound from Greek myth that always caught its prey.

Source: `plan.md` · Date: 2026-11-10 · Status: waiting for approval · Complexity: Large

## 0. Decisions

| Topic | Decision |
|---|---|
| App name | Lelaps. Package ID `eu.lelaps.app` (needs `lelaps.eu` domain). |
| DNS (Pi-hole style) | Custom DNS server + user-added lists in advanced settings. Not promoted as ad blocker. |
| V1 scope | All features in `plan.md`, except family mode (F27). |
| Distribution | Google Play only. No F-Droid build. |
| Family mode | Later (v1.2, Pro). |
| Builder | Claude (AI agent). Each step = 1 small, tested, reviewable commit. |
| Income | Pro subscription + EU grants. Core protection stays free. |
| AI scam text (F9) | Gemini Nano via AICore (ML Kit GenAI Prompt API). Fallback: rule patterns (F10). |
| License | GPL-3.0. |
| Static hosting | GitHub Pages + GitHub Releases (lists, region packs). |
| Pro server | EU host (Hetzner or OVH). Needed from v1.1 only. |

## 1. Plan changes caused by "Google Play only"

| Feature | Play limit | Change |
|---|---|---|
| F1–F3 DNS blocking | Play bans apps that block other apps' ads. | Built-in lists: scam, malware, phishing, tracker only (no ad parts of StevenBlack). Advanced settings (Pi-hole style): custom DNS server + user-added list URLs + own block/allow domains. Store text never says "ad blocker". |
| F2 per-app control | No full packet forwarding (too complex, battery cost). | Block per app at DNS level: find app with `getConnectionOwnerUid()`, return "blocked" for all its queries. |
| F5 call guard | `READ_CALL_LOG` restricted. | Use `CallScreeningService` + call screening role only. No call log access. |
| F7 SMS links | `READ_SMS` restricted. | Read SMS, WhatsApp, Viber text from notifications (notification listener). |
| Risky SMS option "Move to list" (§5) | Only the default SMS app can move SMS. | App keeps its own "Suspicious messages" list. Original SMS stays in SMS app. |
| F14, F15, F20, F21 | `QUERY_ALL_PACKAGES` needs Play declaration. | Declare as security app. Fill Play permission form. |
| F21 unused permissions | Apps cannot remove other apps' permissions. | One tap opens that app's permission screen. |
| F4 Wi-Fi warning | Android 10–11: network security type needs location permission. | Android 12+: full check. Android 10–11: check only if user gives location access. |
| `plan.md` §8 | F-Droid note. | Remove. Play-only decision. |

## 2. Data that leaves the phone (show in app + privacy policy)

| Data | Goes to | Why |
|---|---|---|
| DNS queries (not blocked) | Quad9 (default) or user's custom DNS server; if encrypted DNS is blocked: plain Quad9, then the network's DNS | Normal web use; keeps internet working on strict networks. |
| IP address | Host of each user-added list | Custom list download. |
| First 5 characters of password hash | HIBP | F18. Password never leaves phone. |
| Short link URL | Link short service | F8 expand short links. Only after user taps "Check". |
| IP address | GitHub | Daily list and pack download. |
| Email address (Pro only) | Pro server → HIBP | F19 auto checks. Server does not store it. |
| Hashed reported number (Pro only) | Pro server | F6 shared list. Opt-in. |

Not leaving: messages, call numbers, app list, APK hashes (compared to a downloaded list), photos.

## 3. Tech stack

- Kotlin, Android 10+ (`minSdk 29`), `targetSdk` = current Play requirement.
- UI: Jetpack Compose, Material 3.
- Architecture: MVVM + clean layers, Hilt (DI), Coroutines + Flow.
- Storage: Room (events, reports), DataStore (settings), memory-mapped binary files (blocklists).
- Background: WorkManager (daily update, weekly score), foreground protection service.
- Network: OkHttp (DoH to Quad9), kotlinx.serialization.
- Phone numbers: libphonenumber.
- QR: CameraX + ML Kit barcode (bundled).
- AI: ML Kit GenAI Prompt API (Gemini Nano).
- Billing (v1.1): Play Billing Library.
- Tests: JUnit, MockK, Turbine, Robolectric, Compose UI tests, emulator tests.
- Quality: ktlint, detekt, Android Lint, GitHub Actions CI.
- Pro server (v1.1): Kotlin + Ktor, Docker, EU host.

## 4. Module layout

```
app/                      app shell, navigation, onboarding
core/common               result types, dispatchers, time, logging
core/ui                   theme, alert cards (green/yellow/red), shared components
core/data                 Room, DataStore, settings repository
core/rules                region pack model, loader, signature check
core/lists                blocklist binary format, lookup, update worker
core/link                 link engine (F8): parse, lookalike, short link, verdict
core/text                 scam text engine: rule patterns (F10) + Gemini Nano (F9)
core/alerts               alert model, notification channels, actions
feature/dns               VPN service, DNS filter, per-app control, privacy report (F1–F3)
feature/wifi              F4
feature/calls             F5, F6, F13
feature/messages          F7, F11, F12
feature/device            F14–F17
feature/breach            F18, F19
feature/privacy           F20–F25
feature/help              F26, F28, F29
tools/list-builder        Kotlin CLI: builds and signs lists + packs (runs in GitHub Actions)
server/ (v1.1)            Pro server
```

## 5. Work rules

1. Write tests first (TDD). Each step has unit tests. Android parts also have emulator tests.
2. Make 1 commit per step. Use Conventional Commits.
3. Keep all user text in string resources (Greek + English). No technical words in UI.
4. Each alert has 1 level (🟢 🟡 🔴) and 1 clear action.
5. Run validation before each commit:
   - `./gradlew ktlintCheck detekt lint`
   - `./gradlew test`
   - `./gradlew connectedDebugAndroidTest` (emulator steps only)
6. Emulator test tools: `adb emu gsm call <number>`, `adb emu sms send <number> <text>`, `adb shell cmd notification post`.
7. Stop and ask the user when a step needs a real device, a real account, a payment, or a legal choice.

Note: no code exists yet. Patterns for naming, errors, logging, data access and tests are set in Phase 0 and Phase 1. Later steps must follow them.

Size: S = under 1 session · M = 1–2 sessions · L = 3+ sessions.

## 6. Steps

### Phase 0 — Setup

| ID | Step | Size | Done when |
|---|---|---|---|
| 0.1 | Check JDK 17, Android SDK, emulator (API 29 + latest). Ask user to install missing parts. | S | `sdkmanager --list_installed` shows both images. |
| 0.2 | `git init`. Add `.gitignore`, GPL-3.0 `LICENSE`, `README.md`. | S | First commit exists. |
| 0.3 | Create Gradle project, version catalog, empty modules from §4. | M | `./gradlew assembleDebug` passes. |
| 0.4 | Add ktlint, detekt, Lint config, Hilt, Compose. | S | `./gradlew ktlintCheck detekt lint` passes. |
| 0.5 | Add GitHub Actions CI: lint + unit tests + debug build. | S | CI green on push (needs user's GitHub repo). |
| 0.6 | Write `CLAUDE.md`: commands, module rules, code patterns. | S | File exists. |
| 0.7 | Optional: install quiet-output hook for Gradle output. Ask user first. | S | `/hooks` shows hook. |

### Phase 1 — Core foundation

| ID | Step | Size | Done when |
|---|---|---|---|
| 1.1 | `core/common`: `Result` type, error model, dispatcher injection, logger (no user data in logs). | S | Unit tests pass. |
| 1.2 | `core/ui`: theme, typography, alert card (🟢 🟡 🔴 + action button), large-text support. | M | Compose UI tests + screenshots pass. |
| 1.3 | `core/data`: DataStore settings with response choices from `plan.md` §5 and defaults. | S | Defaults test passes. |
| 1.4 | `core/data`: Room DB (events, reports, app stats). Migration tests. | M | Room tests pass. |
| 1.5 | `core/alerts`: notification channels, alert builder, action intents. | M | Robolectric tests pass. |
| 1.6 | Country detection from SIM (`TelephonyManager.simCountryIso`) + manual change. | S | Tests for GR, UK, no SIM. |
| 1.7 | Region pack format (JSON schema): premium prefixes, scam patterns, contacts, no-call guide, news feed, bank app list. | S | Schema + sample GR pack. |
| 1.8 | Pack signing: Ed25519. App checks signature with pinned public key. Rejects bad packs. | M | Tests: good, bad, old pack. |
| 1.9 | `core/rules`: pack loader, cache, fallback to built-in pack. | M | Unit tests pass. |
| 1.10 | i18n base: Greek + English resources, in-app language switch. | S | Lint shows no hard-coded strings. |
| 1.11 | App shell: home screen (protection status + score placeholder), bottom navigation. | M | UI tests pass. |
| 1.12 | Onboarding: simple questions for §5 choices, VPN slot notice (§6), permission requests in order. | L | Emulator test runs full setup. |

### Phase 2 — List pipeline (server side, static)

| ID | Step | Size | Done when |
|---|---|---|---|
| 2.1 | Check license of each list (Hagezi, URLhaus, OpenPhish, StevenBlack, MalwareBazaar). Record in `docs/lists.md`. Ask user if a license blocks paid use. | S | File exists, user OK. |
| 2.2 | `tools/list-builder`: download lists, clean, dedupe, remove ad-only domains. | M | Unit tests with fixture lists. |
| 2.3 | Binary format: sorted 64-bit domain hashes + header (version, count, date). | M | Format tests pass. |
| 2.4 | Build newly-registered-domain list (Hagezi NRD) for F8. | S | Output file exists. |
| 2.5 | Build Android malware hash list from MalwareBazaar (SHA-256). | S | Output file exists. |
| 2.6 | Sign outputs. Build daily diff files. | M | Diff apply test passes. |
| 2.7 | GitHub Actions cron (daily): build → sign → publish to GitHub Releases/Pages. | M | First daily release exists (needs signing key secret from user). |

### Phase 3 — Network protection (F1–F4)

| ID | Step | Size | Done when |
|---|---|---|---|
| 3.1 | `core/lists`: memory-mapped lookup, parent-domain match (`a.b.evil.com` → `evil.com`). | M | Tests + benchmark: 1.5M domains, <1 ms lookup. |
| 3.2 | `core/lists`: daily update worker (WorkManager, Wi-Fi or any network, diff first). | M | Worker tests pass. |
| 3.3 | DNS packet parser and builder (A, AAAA, blocked answer). | M | Unit tests with real packets. |
| 3.4 | DoH client to Quad9 with bootstrap IPs, timeout, retry. | M | Tests with mock server. |
| 3.5 | `VpnService`: DNS-only routes, fake DNS address, foreground service. | L | Emulator: blocked domain fails, normal domain works. |
| 3.6 | Block decision: scam/malware → block page notice; tracker → silent block. | S | Unit tests pass. |
| 3.7 | Other-VPN detection → 🟡 "Website protection is paused". Private DNS (strict) detection → guide. | M | Emulator tests pass. |
| 3.8 | F2: app UID per query (`getConnectionOwnerUid`). Per-app "no internet" and "no trackers" rules. | L | Emulator test with test app. |
| 3.9 | F2 UI: app list with simple switches. | M | UI tests pass. |
| 3.10 | F3: privacy report — app → tracker → count. Daily and weekly views. | M | UI + DAO tests pass. |
| 3.11 | F4: Wi-Fi callback, open-network check, 🟡 alert with action. | M | Tests for Android 10–11 and 12+ paths. |
| 3.12 | Battery test: 24 h VPN run on emulator. Record result. | S | Result in `docs/battery.md`. |
| 3.13 | Custom DNS server: Quad9 default; user can set DoH URL, DoT host or plain IP. Test button. Fallback to Quad9 on fail. | M | Tests with mock servers. |
| 3.14 | Custom lists: user adds list URL. Parse on phone (hosts, plain domains, Adblock `\|\|domain^`) → same binary format as 2.3. Update with daily worker. | L | Parser tests with Pi-hole/Hagezi samples. |
| 3.15 | Own domains: block list + allow list. Allow list wins over all lists. | S | Unit tests pass. |
| 3.16 | Advanced settings screen (hidden from main UI): DNS server, lists (on/off, last update, domain count), own domains, recent blocked queries. | M | UI tests pass. |
| 3.17 | CNAME check: block answer when any CNAME in the chain is a tracker or scam domain. | M | Tests with CNAME fixtures. |
| 3.18 | Quick Settings tile (on/off) + "Pause 5 min" with auto resume. | S | Emulator test passes. |

### Phase 4 — Link engine (F8)

| ID | Step | Size | Done when |
|---|---|---|---|
| 4.1 | URL extraction from free text (all languages, no `http` prefix too). | M | Tests with Greek and English samples. |
| 4.2 | Domain checks: blocklist, NRD list, IP-address links. | S | Unit tests pass. |
| 4.3 | Lookalike checks: edit distance to top brands + local banks/couriers (from pack), mixed-script Unicode, punycode. | L | Test set: 100 good, 100 bad links. |
| 4.4 | Short link expansion (HEAD request, max 5 hops, no cookies). Only on user action or opt-in. | M | Tests with mock server. |
| 4.5 | Verdict model: 🟢 🟡 🔴 + reason + action text. | S | Unit tests pass. |

### Phase 5 — Calls and messages (F5–F7, F9–F12)

| ID | Step | Size | Done when |
|---|---|---|---|
| 5.1 | Number normalizer (libphonenumber) + rules: premium prefixes (pack), Wangiri high-risk codes (global), user reports. | M | Unit tests with GR numbers. |
| 5.2 | F5: `CallScreeningService` + role request. Apply §5 choice (notify / silence / block). | L | Emulator: `adb emu gsm call` test numbers. |
| 5.3 | F6: Wangiri missed-call alert: "Do not call back." | S | Emulator test passes. |
| 5.4 | F6: "Report number" from alert and from app. Stored local. | S | DAO + UI tests. |
| 5.5 | Notification listener: read text from SMS apps, WhatsApp, Viber (package list in pack). | M | Emulator test with posted notifications. |
| 5.6 | F10: rule pattern engine (regex + keywords from pack): courier, bank, tax/gov, utility, "Mum, new number". | M | Test set: Greek + English samples. |
| 5.7 | F9: Gemini Nano check. Detect support (`FeatureStatus`). Prompt → label + reason. Timeout. Fallback to F10. | L | Tests with fake model. Real check needs supported device (ask user). |
| 5.8 | Message verdict = link engine + F10 + F9. F7 alert for risky message. "Suspicious messages" list. | M | Unit + UI tests. |
| 5.9 | F11: "Check this" share target (text, links, email text). Result screen. | M | Emulator share test. |
| 5.10 | F12: QR scanner (CameraX + ML Kit). Check link before open. | M | Test with QR images. |

### Phase 6 — Banking and device safety (F13–F17)

| ID | Step | Size | Done when |
|---|---|---|---|
| 6.1 | F13: call state (`TelephonyCallback`) + foreground app (`UsageStatsManager`). Bank app list from pack. | M | Unit tests with fake sources. |
| 6.2 | F13: heads-up alert: "Is someone on the phone telling you to do this?" + "Hang up" action. | S | Emulator test passes. |
| 6.3 | F14: audit Accessibility, overlay, device admin, notification access. Flag apps not from Play Store. | M | Tests with test app. |
| 6.4 | F15: SHA-256 of installed APKs vs downloaded malware hash list. Run on install + weekly. | M | Test with fake hash entry. |
| 6.5 | F15: install listener → check new app at once. | S | Emulator install test. |
| 6.6 | F16: SIM change (subscription listener) + long signal loss (not airplane mode) → 🔴 alert + bank call guide. | M | Unit tests with fake telephony. |
| 6.7 | F17: health checks — patch age, screen lock, unknown sources, USB debugging, root signs, Play Protect (check API availability). | M | Unit tests per check. |
| 6.8 | F17: fix screen per check (one tap to right settings page or guide). | M | UI tests pass. |
| 6.9 | §5 choice for risky apps: alert only / alert + uninstall guide. | S | UI test passes. |

### Phase 7 — Breach checks (F18–F19)

| ID | Step | Size | Done when |
|---|---|---|---|
| 7.1 | F18: SHA-1 on phone, send 5-char prefix to HIBP range API, compare on phone. Padding header on. | M | Tests with mock server. |
| 7.2 | F18 UI: password field (no save, no logs, secure flag on screen), clear result text. | S | UI test + log check. |
| 7.3 | F19 v1: buttons to HIBP "Notify me" and Mozilla Monitor. | S | UI test passes. |

### Phase 8 — Privacy tools (F20–F25)

| ID | Step | Size | Done when |
|---|---|---|---|
| 8.1 | F20: tracker signature list (Exodus-style class names), built by list-builder. Check its license. | M | Output file + license note. |
| 8.2 | F20: scan app DEX class names on phone. Show trackers per app. | L | Test with test APK. |
| 8.3 | F21: apps with camera/mic/location access + last use (`UsageStatsManager`). One tap → app permission page. | M | Unit + UI tests. |
| 8.4 | F22: share target for photos. Remove location (EXIF). Share clean copy. | M | Test: GPS tags gone. |
| 8.5 | F23: Advertising ID guide (per Android version). | S | UI test. |
| 8.6 | F24: GDPR letter builder: access (Art. 15) and delete (Art. 17), EU + UK text, Greek + English. Send via email app. | M | Snapshot tests of letters. |
| 8.7 | F25: no-call list guide from pack (GR Article 11 register first). | S | UI test. |

### Phase 9 — Help and engagement (F26, F28, F29)

| ID | Step | Size | Done when |
|---|---|---|---|
| 9.1 | F26: "I got scammed" flow: call bank, change passwords, report to police (GR 11188). Contacts from pack. | M | UI test. |
| 9.2 | F28: weekly score: inputs from F14–F17, F3, F18. Top 1–2 fixes. Weekly worker + notification. | M | Score unit tests. |
| 9.3 | F29: scam news from pack feed. Show new items, mark read. | S | UI test. |

### Phase 10 — Greek content (needs user help)

| ID | Step | Size | Done when |
|---|---|---|---|
| 10.1 | GR pack: premium-rate prefixes (EETT numbering plan, e.g. 90x). | S | User checks list. |
| 10.2 | GR pack: scam patterns from real samples (ELAS, banks, news). | M | ≥50 samples in test set. |
| 10.3 | GR pack: bank app list, courier/bank brand list, reporting contacts, news feed. | S | User checks list. |
| 10.4 | Greek UI text review by native speaker. | S | User OK. |

### Phase 11 — Hardening

| ID | Step | Size | Done when |
|---|---|---|---|
| 11.1 | Security review (code + permissions). Fix findings. | M | No high findings. |
| 11.2 | Accessibility review: TalkBack, large text, contrast. | M | Checks pass. |
| 11.3 | Performance + battery review. Fix hot spots. | M | Numbers in `docs/battery.md`. |
| 11.4 | Test on Android 10, 12, 14, latest emulators. Ask user for 1–2 real phones (Samsung, Xiaomi). | M | Test matrix done. |
| 11.5 | Privacy policy + in-app "What leaves my phone" screen (§2). | S | Page published on GitHub Pages. |

### Phase 12 — Play release, Greece (v1.0)

| ID | Step | Size | Done when |
|---|---|---|---|
| 12.1 | User creates Play developer account. Organization account recommended (no 12-tester rule; needs D-U-N-S). | S | Account ready (user task). |
| 12.2 | Release signing (Play App Signing), version scheme, release build with R8. | S | `./gradlew bundleRelease` passes. |
| 12.3 | Play forms: Data safety, `QUERY_ALL_PACKAGES`, VPN use, call screening, notification access, EU trader status. | M | Forms sent (user submits). |
| 12.4 | Store listing in Greek + English. Screenshots. | S | Listing ready. |
| 12.5 | Closed test → fix → open test → production (Greece only). | M | App live in Greece. |

### Phase 13 — Pro tier + server (v1.1)

| ID | Step | Size | Done when |
|---|---|---|---|
| 13.1 | Decide Pro price with user (suggested €1.99/month, €14.99/year). | S | Price fixed. |
| 13.2 | Play Billing: subscription, entitlement cache on phone, restore. No app account. | M | Tests with Play test cards. |
| 13.3 | Server: Ktor app, Docker, EU host, TLS, no request logs with user data. | M | Health check live. |
| 13.4 | Server: Play purchase token check (Google Play Developer API). | M | Integration test. |
| 13.5 | F19 auto: phone sends email weekly → server checks HIBP with paid key → result to phone. Server stores nothing. | M | Tests + log check. |
| 13.6 | F6 shared list: opt-in reports (keyed hash of number), min report count per country, daily export to phone. | L | Tests + legal note (GDPR) checked by user. |
| 13.7 | Update privacy policy + Data safety form. | S | Published. |

### Phase 14 — Family mode (v1.2, Pro)

| ID | Step | Size | Done when |
|---|---|---|---|
| 14.1 | Decide transport (E2E push relay) and open question: can trusted person set choices? | S | User decision. |
| 14.2 | Pairing (QR, no account), E2E keys, alert relay, trusted-person screen. | L | Two-emulator test. |

### Phase 15 — EU + UK rollout

| ID | Step | Size | Done when |
|---|---|---|---|
| 15.1 | Region packs: UK, DE, FR, ES, IT, then rest of EU. | L | Packs signed + tested. |
| 15.2 | UI languages: German, French, Spanish, Italian. | M | Native review done. |
| 15.3 | Play release in each country. | S | Live. |

### Parallel track — Funding

| ID | Step | When |
|---|---|---|
| G.1 | Check open NLnet / NGI Zero calls and other EU digital-safety funds. | After Phase 1. |
| G.2 | Write grant text from `plan.md` + this file. User submits. | After Phase 3 (working demo). |
| G.3 | Add "Support" info to README and app. | Phase 12. |

## 7. Free vs Pro

| Free (always) | Pro (v1.1+) |
|---|---|
| All on-phone protection: F1–F5, F7–F18, F20–F26, F28, F29 | F19 automatic weekly email breach checks |
| F6 local rules + own reports | F6 shared scam number list |
| F19 v1 buttons | F27 family mode (v1.2) |

Reason: Pro covers features with a running server cost. Safety for regular users stays free.

## 8. Order and dependencies

```
Phase 0 → 1 → 2 ─┬→ 3 (DNS)
                 └→ 4 (link engine) → 5 (calls + messages)
Phase 1 → 6, 7, 8, 9 (any order, after 1)
Phases 3–10 → 11 → 12 (v1.0) → 13 (v1.1) → 14 (v1.2) → 15
```

## 9. Risks

| Risk | Level | Mitigation |
|---|---|---|
| Play rejects DNS blocking as ad blocking. | Medium | No ad lists built in. Ad blocking only via user-added lists (same model as other DNS apps on Play). Store text: security + privacy, never "ad blocker". |
| Play rejects `QUERY_ALL_PACKAGES` or notification use. | High | Clear declarations. Each permission tied to 1 visible feature. |
| Gemini Nano works on few phones; Greek quality unknown. | High | F10 rules always on. F9 = extra layer. Test Greek on supported device. |
| List licenses forbid paid use (OpenPhish, tracker lists). | Medium | Step 2.1 + 8.1 check first. Swap lists if needed. |
| Apps with own DoH bypass DNS filter. | Medium | Known limit. Show in help. |
| Private DNS (strict) bypasses VPN DNS. | Medium | Detect + guide (3.7). |
| Phone vendors kill background service (Xiaomi, Samsung). | Medium | Battery-optimization guide per vendor in onboarding. |
| Hashed phone numbers are still personal data. | Medium | Keyed hash, min report count, legal check (13.6). |
| New personal Play account needs 12 testers for 14 days. | Low | Organization account (12.1). |
| GPL-3.0 + Google Play libraries. | Low | Add GPL linking exception for Play libraries in `LICENSE` notice. |

## 10. Open questions

1. ✓ Name = Lelaps, package ID = `eu.lelaps.app`. User checked: name free. Domains (`lelaps.eu`, `.gr`, `.app`): user buys after v1 is done, before Phase 12 (Play upload fixes package ID). Phase 0.3 can use `eu.lelaps.app` now. Checked 2026-11-10: Aspida ✗ (Play app "Aspida Metras", `com.aspida.app`, same field: DNS malware/phishing/tracker filter). Vigil ✗ (many Play apps, some security). Pausa ~ (breath-work apps use it). Prosexe ✓ on Play (no match). Wary not checked. Round 2: Fylakto ✓ (Play + `.eu/.app/.com/.gr` free), Proseho ✓ (Play + domains free), Pronoia ~ (Play free, all domains taken), Telamon ~ (Play free, domains taken), Wardly ✗. Round 3 (guardian myths): Lelaps ✓ (Play free; `.eu/.app/.gr` free), Molossos ✓ (Play free; `.eu/.app` free), Panoptis ~ (`.app` only), Akritas ~ (Akritas S.A. brand on Play), Orthros ✗ (Greek word for morning prayer), Ladon ✗ (domains taken), Kerberos ✗ (MIT auth protocol), ScamGuard ✗ (3+ Play apps with same name). Competitor details: `competitors.md`. Before final choice: check EUIPO TMview (class 9), Google Play, domain. Package ID = reverse of owned domain (e.g. `eu.aspida.app`). Package ID cannot change after first Play upload.
2. GitHub repo owner (user or organization).
3. Family mode: can trusted person set response choices? (Phase 14.)
4. Pro price (Phase 13.1).
5. Who reviews Greek text and Greek scam samples (Phase 10).

## 11. Done for v1.0

- [ ] All steps in Phases 0–12 done.
- [ ] Lint, unit tests and emulator tests pass in CI.
- [ ] Greek + English complete. No technical words in UI.
- [ ] Each alert has 1 level and 1 action.
- [ ] "What leaves my phone" screen matches §2.
- [ ] App live on Google Play in Greece.
