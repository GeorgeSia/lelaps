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
| Family mode | Later (Phase 20, free). |
| Builder | Claude (AI agent). Each step = 1 small, tested, reviewable commit. |
| Income | Donations (Google Play billing) + EU grants. Everything free, no subscription (user decision 2026-11-11). |
| AI scam text (F9) | Gemini Nano via AICore (ML Kit GenAI Prompt API). Fallback: rule patterns (F10). |
| License | GPL-3.0. |
| Static hosting | GitHub Pages + GitHub Releases (lists, region packs). |
| Source + lists | All public (user decision 2026-11-14): 1 public git repo with app, server, tools and list sources (`packs/src`). Built lists on a public host. Secrets stay out of git. |
| Server | EU host (Hetzner or OVH). Needed for Phase 19 only. |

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
| DNS queries (not blocked) | Quad9 (default) or user's own encrypted server; always encrypted (https, or TLS as backup). Never plain (Phase 25). | Normal web use. |
| IP address | Host of each user-added list | Custom list download. |
| First 5 characters of password hash | HIBP | F18. Password never leaves phone. |
| Short link URL | Link short service | F8 expand short links. Only after user taps "Check". |
| IP address | GitHub | Daily list and pack download. |
| Email address (Phase 19, opt-in) | Lelaps server → HIBP | F19 auto checks. Server does not store it. |
| Reported number + reason (+ company name) + random app ID, only when the user taps "Protect the community" (Phase 19a) | Lelaps server | Shared number list. |
| Feedback text, optional email, optional app/Android version and phone model (Phase 25) | lelaps.gr (WordPress plugin) → email to info@lelaps.gr; not stored on the site | Only when the user taps "Send". |
| Donation payment | Google Play | Donate tab. Google handles payment; Lelaps gets no name or card data. |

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
- Billing (v1.1): Play Billing Library (donations only).
- Tests: JUnit, MockK, Turbine, Robolectric, Compose UI tests, emulator tests.
- Quality: ktlint, detekt, Android Lint, GitHub Actions CI.
- Server (Phase 19): Kotlin + Ktor, Docker, EU host.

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
server/ (Phase 19)        server for opt-in features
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

### Phase 13 — Fewer false alarms in app check (v1.1, user review 2026-11-11)

| ID | Step | Size | Done when |
|---|---|---|---|
| 13.1 | Phone-maker apps: app signed with the same key as a preinstalled system app (not the platform key, leaked 2022) → trusted, "Made by your phone maker". | M | Unit tests (Samsung Galaxy Buds / Watch plugin cases). |
| 13.2 | Phone-maker stores (Galaxy Store, AppGallery, GetApps, …) count as trusted source when the store is a system app. List in global pack. | S | Unit tests. |
| 13.3 | Calmer levels: 🔴 only known malware or unknown source + accessibility/device admin. Notification access alone → 🟡. | S | Rule tests. |
| 13.4 | "I trust this app": user allowlist (package + signing key) on phone; undo in Settings; known malware still alerts. | M | Tests. |
| 13.5 | Re-check apps alerted before; clear alerts for apps now safe. | S | Test. |

### Phase 14 — Dashboard home (v1.1)

| ID | Step | Size | Done when |
|---|---|---|---|
| 14.1 | Status contract carries precise findings (which app/setting, reasons, actions). Features fill them. | M | Tests. |
| 14.2 | Score ring chart (Compose Canvas), split per protection area, TalkBack text. | M | Screen test. |
| 14.3 | "Needs your attention": precise cards with main action + "I trust it" + "Why?". Calm wording. | M | Screen test. |
| 14.4 | "All protections" grid. | S | Screen test. |
| 14.5 | Help tab content moves to Home ("I got scammed", latest scam news, score). Help tab removed. | S | Emulator check. |

### Phase 15 — Donations (v1.1). No subscription, no Pro.

| ID | Step | Size | Done when |
|---|---|---|---|
| 15.1 | `feature/donate`: "Donate" tab, text, amount chosen by user (whole euros 1–100). | M | Screen test. |
| 15.2 | Play Billing: consumable product per euro amount (`donate_eur_1` … `donate_eur_100`), script to create them via Play Developer API. Google Play checkout (Google Wallet, cards, PayPal). Nothing unlocked. No name collected (no server). | M | Unit tests with fake billing. |
| 15.3 | Docs: remove Pro/subscription; privacy policy + Data safety (purchase handled by Google Play). | S | Docs updated. |
| 15.4 | User creates products in Play Console (after 12.1) and tests with license testers. | S | User task. |

### Phase 16 — Ad ID guide + website filter (v1.1)

| ID | Step | Size | Done when |
|---|---|---|---|
| 16.1 | Ad ID guide: two paths (delete button / only a switch, e.g. Samsung Galaxy Z Fold 3). | S | Strings el/en. |
| 16.2 | Website filter entry also on Home card and Privacy tab. | S | Emulator check. |
| 16.3 | One-tap presets: servers (Quad9, Cloudflare Security, AdGuard, Mullvad, own Pi-hole IP) and lists (Hagezi, StevenBlack, OISD). | M | Tests. |

### Phase 17 — v1.1 check

| ID | Step | Size | Done when |
|---|---|---|---|
| 17.1 | `ktlintCheck lintDebug test`, emulators API 29 + 36, release build. | S | All pass. |
| 17.2 | Real phone (Galaxy Z Fold 3): Galaxy Buds / Watch apps no longer red. | S | User check. |

### Phase 18 — Tracker details in the privacy report (v1.2, user review 2026-11-11)

The report cannot show what an app tried to send: blocked requests send nothing, and other traffic is encrypted.
Instead it shows who the tracker company is, what that company says it collects, and which data the app can reach.

| ID | Step | Size | Done when |
|---|---|---|---|
| 18.1 | Tracker companies in the global pack: name, kind, web domains, SDK packages, data it collects, source link (company's own page). Pack validator: every company has an https source, domains and data. | S | Tests. |
| 18.2 | Fill the list (~45 companies, same as the SDK scan), own words from each company's own documents. No third-party tracker database copied. | M | Validator passes. |
| 18.3 | Matcher (pure Kotlin): blocked domain → company (longest suffix). Unknown → "Other tracker". | S | Tests. |
| 18.4 | SDK scan (F20) uses the company list from the pack; built-in list only as fallback. | S | Tests. |
| 18.5 | Sensitive access per app (granted only): location, contacts, microphone, camera, SMS, call log, calendar, photos/files, nearby devices. | M | Tests. |
| 18.6 | Privacy report card: companies + counts, "usually collects", "this app can see", one level (CAUTION only for ads/attribution trackers + sensitive access), one action (open app permissions), source link. el/en. | M | Emulator check. |
| 18.7 | v1.2 check: lint + tests, emulator, Galaxy Z Fold 3. Privacy policy unchanged (no new data collected or sent). | S | All pass. |

### Phase 18b — QA fixes (v1.2.1, QA run 2026-11-12)

From the manual QA run (`docs/qa/test-plan.md`, 168 of 179 tests done). TDD: failing test first, one commit per step.
No new data leaves the phone; privacy policy unchanged.

**A. Protection must never say "on" when it is off (safety first)**

| ID | Step | Size | Done when |
|---|---|---|---|
| 18b.1 | **B21** Another VPN takes over: reproduce with a small test VPN app on the emulator (+ the user's VPN app on the Fold). Home, Quick Settings tile and notice all follow the real protection state (tile reads the status, not only the setting). Home: 🟡 "Another app is using the protection slot" + "Turn on again". | M | Unit tests (status → tile/Home) + emulator with test VPN app. |
| 18b.2 | **B19** Pause: the ongoing notice changes to "Paused. Back on at 15:42." and back to "protecting you" after. Key icon stays (protection stays connected and only stops blocking; no new consent needed). | S | Test + emulator. |
| 18b.3 | **B20** Private DNS turned on *while* protection runs: watch the network's private DNS state, switch to the Private DNS warning on Home within seconds; back to normal when turned off. | M | Pure rule test + emulator. |
| 18b.4 | **G3 gap** An app gets accessibility or device admin *after* install: watch those settings and run the app check at once → 🔴 alert within seconds (today: up to a day later). | S | Emulator with test accessibility app. |
| 18b.5 | **L2 gap** Alerts turned off (permission or the danger channel): Home shows 🟡 "Alerts are off. Lelaps cannot warn you." + "Turn on". | S | Test + emulator. |

**B. Wrong behaviour**

| ID | Step | Size | Done when |
|---|---|---|---|
| 18b.6 | **N1** Tapping a "Scam message" alert opens Suspicious messages: open the main screen with a destination, so it works whether the app is open or closed. | S | Intent test + emulator (app open and closed). |
| 18b.7 | **F3** Wi-Fi alert once per Wi-Fi per 6 h, remembered by the Wi-Fi's identity (hash of its name, kept on the phone), not by the connection object that changes on every reconnect. | S | Unit test. |
| 18b.8 | **C5** Report reason "talks to advertising companies" only when an ads/attribution company is among the app's trackers; analytics-only apps get "sends usage data to analytics companies". Reason chosen in `PrivacyReportRules`, not in the screen. | S | Unit tests. |
| 18b.9 | **B14** Invalid own server address: show "Η διεύθυνση δεν είναι έγκυρη", keep showing the server really in use. | S | Test. |
| 18b.10 | Short-link check: log failures (no link in the log) instead of dropping them silently (code rule). | S | Test. |
| 18b.11 | **A39** Email apps: add Samsung Email and other common mail apps (Outlook is there) to the message-app list in the global pack; re-sign. | S | Pack validator + Fold check with Samsung Email. |

**C. Screens and wording**

| ID | Step | Size | Done when |
|---|---|---|---|
| 18b.12 | **N4** Home protection tiles wrap their text at the largest font (no "…"). | S | Emulator font 2.0 screenshot. |
| 18b.13 | **B9 / J6** Whole radio rows tappable (label too); GDPR "Letter in English" on its own row. | S | Screen test. |
| 18b.14 | **B8** "Blocked today": each address once, with a count. | S | Test. |
| 18b.15 | **M2 / D7 / B1** Donate button never shows "0 €"; blocked-call alert drops "If you answered, hang up"; protection notice appears when alerts are allowed later (no restart). | S | Tests + emulator. |
| 18b.16 | Lists date: Advanced website filter shows "Lists updated: <date>". Home warning for old lists waits for the update server (Phase 19 / §0), else every phone would warn after 14 days. | S | Test. |

**D. QA documents and check**

| ID | Step | Size | Done when |
|---|---|---|---|
| 18b.17 | Test plan: fix steps/expectations A40 (select text → Share), G3 vs G7, H5, D10, F5, D9 (second phone dials `#31#`), A16 (`bit.ly/github`), B19 (key icon stays), C10, N7 (offline now / update after server). Regenerate the QA page; new runs "v1.2.1". | S | Page published. |
| 18b.18 | v1.2.1 check: `ktlintCheck lintDebug test`, emulator + Fold 3; re-run B14, B19, B20, B21, C5, F3, N1, N4, G3, L2, B8, B9, J6, M2, D7 + smoke S1–S10. | M | All pass. |

### Phase 18c — Battery guide, fake sender names, emulator UI tests (v1.3.1, user request 2026-11-13)

No new data leaves the phone; privacy policy unchanged.

| ID | Step | Size | Done when |
|---|---|---|---|
| 18c.1 | Fake sender names (pure Kotlin, `core/text/SenderCheck`): sender copies a pack brand with look-alike characters, mixed scripts or one typo → strong sign (🟡 alone, 🔴 with any other sign); message names a brand but comes from a personal number (8+ digits) → weak sign. Reasons el/en. | M | Unit tests incl. common Greek names and real SMS senders without false alarms; emulator check. |
| 18c.2 | Battery guide (plan §9 risk): phone check item "Battery saving" (🟡 on Samsung, Xiaomi, Huawei/Honor, OPPO/realme/OnePlus, vivo until Lelaps may run), steps per phone maker, Fix opens Lelaps app info; onboarding step "Keep Lelaps running". No `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (Play-restricted). | M | Unit tests + emulator; Fold 3 check. |
| 18c.3 | Emulator UI tests (`app/src/androidTest`, Compose test rule on the real app) for the main flows + CI job with an emulator (API 34). | M | Tests pass on the API 36 emulator; CI job written (runs after first push). |
| 18c.4 | Check: `ktlintCheck lintDebug test`, UI tests, emulator. | S | All pass. |

### Phase 18d — QA fixes (v1.3.2, user report 2026-11-13, Galaxy Z Fold 3)

No new data leaves the phone; privacy policy unchanged.

| ID | Step | Size | Done when |
|---|---|---|---|
| 18d.1 | **C11** Privacy report shows Android's own "Shell" (`com.android.shell`, UID 2000) as a normal app: 🟡 card with "1 dangerous website blocked" and a long "This app can see" list (location, contacts, SMS, call history, camera…). Shell holds those permissions on every phone for USB debugging tools, so the list scares users for nothing. Fix: system UIDs (< 10000) and preinstalled system packages get the label "Part of Android"; no "can see" list and no "Open app permissions"; blocked dangerous sites still shown (with the address). Same rule for any report row whose UID has no app. | S | Unit tests (report rules); emulator with a blocked lookup from `adb shell`; Fold 3 check. |
| 18d.2 | **H9** Turning off USB debugging (or fixing another phone-check item) in Android settings: Home keeps the old 🟡 until the app is restarted. Likely cause: Home phone-health status polls every 30 s and only re-checks at once after > 5 s in the background (`WhileSubscribed(5_000)`); Phone check screen already refreshes on resume. Fix: re-check all Home statuses at once on resume (no faster polling: battery). A settings observer is not needed: the fix happens in Android settings, so Lelaps always resumes after it. | S | Unit test for the refresh trigger; emulator + Fold 3: Home 🟢 within 2 s of returning, no restart. |
| 18d.3 | Check: `ktlintCheck lintDebug test`, UI tests, emulator; Fold 3 C11 + H9. | S | All pass. |

### Phase 22 — Reliable message check (v1.4, user request 2026-11-14)

**Why.** Two false alarms in 2 days on real emails: a shop newsletter (Γ.Ε.ΜΗ. read as a link, 18c.5) and a
Wordfence security alert (plain IP address `34.106.191.72` read as a link → 🟡 alone). Root causes in today's
engine (`MessageVerdict`, `LinkChecker`, `TextRules`):
- One weak sign is enough for 🟡 (a 🟡 link alone gives a 🟡 message).
- Signs only add risk; nothing lowers it (link site = sender site, no clickable link, well-known site).
- The link finder guesses links in plain text (plain IPs, plain names) that apps do not make clickable.
- 21 hand-written patterns (13 el, 8 en) with hand-picked weights, never measured; tests are tiny (27 scam + 18 normal texts).
- Built for SMS; emails are long, with many links, footers and security words ("blocked", "IP", "account").

**Goal.** Very few false alarms with a measured catch rate. Target on the real-message test set:
≤ 1 false alarm per 1,000 normal messages (≈ 1 per 3 weeks at 50 messages a day), catch rate not lower than today.

**Method.**
1. Evidence levels. *Proof* (link on a scam list, look-alike of a known company site, "@" trick, sender copies a
   company name) → 🔴. *Strong signs* (new site + company name; link site ≠ company named in the text).
   *Text model* (wording). *Signs against* (link site = sender site; no clickable link; well-known site).
2. Alert rule. 🔴 = proof, or strong sign + text model. 🟡 = text model + the message **asks for an action**
   (pay, tap a link, give a code or card, call a number, IBAN). One weak sign alone never alerts.
3. Text model: letter groups (3–5 characters, hashed) + linear weights (logistic regression), trained on the PC,
   shipped as a signed pack file (≤ 3 MB), runs in Kotlin on the phone (< 1 ms). Works for Greek, Greeklish,
   English and spelling tricks. Reasons = the letter groups with the most weight → mapped to plain reasons.
   Gemini Nano stays as an extra on supported phones. A larger AI model only if this one misses the targets.
4. Data without user scam samples (licences checked in 22.1):
   - English, scam + normal: Mishra & Soni SMS phishing (Mendeley, CC BY 4.0, 5,971 messages);
     UCI SMS Spam Collection (CC BY 4.0, 5,574).
   - Scam only: Smishtank (1,062; licence not stated → test only until confirmed).
   - Multilingual: SpamShield (Hugging Face, CC BY 4.0, 23 languages, no Greek, ~20 % generated).
   - Greek scams: no public dataset. Collect the scam texts quoted in official warnings (AADE, e-EFKA, ELTA,
     gov.gr, banks, Hellenic Police, news reports quoting them), with the source URL per item. Goal ~100.
   - Greek normal messages: written from public templates (bank one-time codes, courier notices, appointment
     reminders, newsletters, security alerts) + the user's reported false alarms (personal data removed).
   - Training only, never testing: generated Greek variants of the collected scams, translated English sets.
5. Measurement in CI on every rule or model change, per channel (SMS, chat, email) and language.
6. Trial mode on a real phone: checks without alerts, keeps only counts (no text).

No new data leaves the phone. Training and data download happen on the PC only. Privacy policy: add data credits.

| ID | Step | Size | Done when |
|---|---|---|---|
| 22.1 | `docs/message-data.md`: every source with URL, version, licence, credit text, use (train / test), personal-data check. Confirm Smishtank licence (ask the authors if unclear). CC BY sources are fine with GPL-3.0 code; credits go in the app and privacy policy. | S | Doc written; no source with an unclear licence used for training. |
| 22.2 | `tools/msg-corpus` (JVM, not in the app): download public sets at pinned versions (SHA-256), convert to one JSONL format `{text, label, lang, channel, source, split, synthetic}`, remove duplicates and near-duplicates, fixed train / validation / test split. Greek seed files (scam + normal) kept in `tools/msg-corpus/data/` with source URLs. Test split = real messages only. | M | Unit tests (parsers, dedupe, split is stable); `./gradlew :tools:msg-corpus:build` makes the files. |
| 22.3 | Evaluation harness: runs the real engine (`MessageVerdict` + `LinkChecker` + `TextRules` + `SenderCheck`, built-in lists) on the test split. Report: false alarms per 1,000 normal, catch rate, per channel and language, plus the worst false alarms. CI job fails if a change makes false alarms or catch rate worse. Record today's baseline. | M | Baseline numbers in `docs/message-data.md`; CI job written. |
| 22.4 | Evidence model in `core/text` (TDD): signs with a type (proof / strong / model / against); "asks for an action" detector (el + en, pay / tap / code / card / call / IBAN); new alert rule (§ Method 2); link finder: a plain IP without `http(s)://` is text, not a link; a link whose site = the sender's site or the company site in the text counts against. Tests: the Wordfence email and the Γ.Ε.ΜΗ. newsletter give no alert; all current scam tests still alert. | L | Unit tests; harness: false alarms lower, catch rate not lower than 22.3. |
| 22.5 | Training data: generated Greek variants of the collected scams (different amounts, names, links, Greeklish) and translations of the English sets; marked `synthetic`; 50 random items read by hand. Never in the test split. | M | Files + hand check note in `docs/message-data.md`. |
| 22.6 | Train the text model in `tools/msg-corpus`: hashed letter groups (3–5), logistic regression, probability calibration, Greek weighted up (less data). Pick the limit on the validation split for ≤ 1 false alarm per 1,000. Export `text-model.bin` (version, hashing settings, weights, limit). | M | Harness on the test split: targets met or numbers recorded with the reason they are not. |
| 22.7 | Model file in the pack: signed like the lists (`manifest.pack`), built-in copy in assets, daily update, version and size checks. `TextModel` loader + scorer in `core/text` (pure Kotlin); reason = plain category of the top letter groups. | M | Unit tests (load, score = PC score for the same text, bad file refused); ≤ 3 MB; < 1 ms per message on the emulator. |
| 22.8 | Use the model in `MessageAnalyzer`, the Check tab and the share target; reasons el + en (no technical words); Gemini Nano stays an extra that can only raise to 🟡. | M | Unit + emulator tests: scam SMS 🔴/🟡 as before, the 2 reported emails 🟢. |
| 22.9 | Trial mode (debug builds only; needs the user's OK per phone): messages are checked but no alert is shown; Lelaps keeps only date, channel, level and reason codes (no text, no sender, no app name); Settings → Trial results shows counts and lets the user open the matching message app to look. 14 days on the Galaxy Z Fold 3. | M | Trial screen works on the emulator; Fold results (counts only) in `docs/message-data.md`; each 🟡/🔴 reviewed by the user. |
| 22.10 | Credits: licences screen + privacy policy list the CC BY data sources; "What leaves my phone" unchanged. QA rows for the new rule (A section) and the trial mode. | S | Texts el + en; test plan updated. |
| 22.11 | Check: harness targets, `ktlintCheck lintDebug test`, UI tests, emulator, Fold trial reviewed; tune limits if needed and re-run. | M | Targets met or a written decision by the user. |

Risks: Greek catch rate rests on ~100 public examples (measure it, show it in the doc, grow it with real reports
later); English data dominates (weight Greek up, report per language); scam wording changes over time (model
in the daily pack, re-train when the harness shows a drop); generated data can teach the model its own style
(training only, real test set).

### Phase 23 — Payment scams and "call the real number" (v1.5, user request 2026-12-10)

No server, no cost. All checks run on the phone; nothing new leaves the phone.

- **Untraceable payment** (idea 4): the text asks to pay with gift cards, Paysafecard, Google Play / Apple cards,
  crypto or a Bitcoin ATM, Western Union / MoneyGram → 🔴. Needs the payment method **and** a request
  (buy / pay / send the code…), so "I bought a Google Play card for my son" stays 🟢.
- **Foreign bank account** (idea 5): a valid IBAN (check digits) whose country is not the phone's country is a weak
  sign (Revolut LT, N26 DE, Wise BE are normal for friends). A message that names a local company marked
  "paid only into GR accounts" plus a foreign IBAN is a strong sign ×2 → 🔴.
- **Call the real number** (idea 3): local brands get their official phone number in the region pack. When a
  🟡/🔴 message names or copies such a company, the one action becomes "Call <company> yourself at <number>"
  (opens the dialer, no call permission). Numbers only from the company's own site; user checks them.

| ID | Step | Size | Done when |
|---|---|---|---|
| 23.1 | Packs: a pattern with an unknown category is skipped, not the whole pack (old apps keep working when new categories come). | S | Unit test. |
| 23.2 | Idea 4: category `payment_method`, patterns el / Greeklish / en (method + request, weight 3), counts as a request; reason text el + en. | S | Rule tests (scams 🔴, everyday 🟢); harness not worse. |
| 23.3 | Idea 5: `Iban` (find + mod-97, pure Kotlin), `Brand.ibanCountries`, home country from the region pack; reasons el + en. | S | Unit tests; harness not worse. |
| 23.4 | Idea 3: `Brand.phone`, claimed brand (sender name, look-alike sender, company named in text, look-alike link), `UserAction.CALL_COMPANY`; Check result button, notification action, suspicious list. | M | Unit tests; emulator: fake ΔΕΗ SMS → "Call ΔΕΗ" opens the dialer. |
| 23.5 | Official numbers for the GR brands from each company's own site; list with sources in `docs/gr-content-review.md`. | S | User checks the list. |
| 23.6 | Check: `ktlintCheck lintDebug test`, msg-corpus gate, packs re-signed (rel1), emulator. | S | All pass. |

### Phase 24 — Keyboard warning and "Who can see what" (v1.6, user request 2026-12-10)

No server, no cost, no new permission. Everything is read on the phone; nothing leaves it.

- **Keyboard warning** (privacy idea 1): the keyboard in use sees everything typed (passwords, card numbers,
  messages). Preinstalled keyboards, ones the user trusts, ones without internet and well-known keyboards from
  Google Play (Gboard, SwiftKey) are fine. Another keyboard from Play with internet → 🟡 "Block its internet"
  (per-app blocking, F2; typing keeps working). From outside Play / a maker store → 🔴 "Change keyboard".
  Shown on Home only when something is wrong.
- **Who can see what** (privacy idea 6): Home section with one row per kind of access and how many apps have it:
  location all the time, location while in use, camera, microphone, contacts, SMS, call log, photos and files,
  notifications, screen (accessibility). A row opens the apps in that group, each with "Change" (app settings).
  Apps the user can open plus all installed apps; not Android's own parts and not Lelaps.

| ID | Step | Size | Done when |
|---|---|---|---|
| 24.1 | Keyboard: `KeyboardRule` (pure), reader (default keyboard, installer, internet permission, signer), Home finding with "Block its internet" / "Change keyboard" / "I trust this keyboard"; el + en. | S | Unit tests; emulator with a test keyboard. |
| 24.2 | Who can see what: `AccessSummary` (pure), reader, Home section, group screen, Privacy tab entry; el + en. | M | Unit tests; emulator + Fold counts look right. |
| 24.3 | Check: `ktlintCheck lintDebug test`, emulator, Fold. | S | All pass. |

### Phase 25 — Encrypted lookups only, "Rate Lelaps", feedback (v1.7, user request 2026-12-10)

- **Encrypted lookups only** (user decision 2026-12-10): unencrypted DNS can be read or changed by anyone on the
  network, so Lelaps never sends a lookup unencrypted. The "own server: plain DNS" choice goes away (a saved plain
  server becomes Quad9). An own server must be encrypted (https or TLS) and must answer a test before it is saved;
  otherwise the screen says why and does not save. Chain: chosen server → Quad9 (https) → Quad9 (TLS, port 853) → stop.
  If the network has working internet but blocks all encrypted routes, websites stop loading and Lelaps shows one
  🟡 notice "This network blocks safe checks" with one action "Pause on this network". The pause ends by itself when
  the phone moves to another network. Other requests that leave the phone also use https only (own lists, short links).
- **Rate Lelaps**: Settings button opens the Play Store page. Google's in-app rating window is asked once, after 14 days
  of use, on Home, never within a day of a 🔴 alert.
- **Feedback**: Settings → "Send feedback": a text box, an optional email for an answer, and "Send". The app sends it
  with https to a small WordPress plugin on lelaps.gr, which emails info@lelaps.gr and stores nothing. App version,
  Android version and phone model are added only if the user leaves that box ticked. If sending fails, the user can
  open the email app with the same text instead.

| ID | Step | Size | Done when |
|---|---|---|---|
| 25.1 | Engine: remove plain resolvers; add Quad9 TLS backup; `NetworkBlockRule` (pure) decides "network blocks safe checks" from failures + validated internet; notice + "Pause on this network" (pause ends on network change); saved plain server → Quad9; el + en. | M | Unit tests; emulator with encrypted routes blocked. |
| 25.2 | Own server screen: no plain choice; test before save, clear message for unencrypted or failing servers. Own lists and short-link checks use https only. | S | Unit tests; emulator. |
| 25.3 | Rate Lelaps: `ReviewRule` (pure), Play in-app review on Home, Settings button → Play page; el + en. | S | Unit tests; emulator (button opens Play page). |
| 25.4 | Feedback: screen, `FeedbackRule` (pure: length, email, device info), sender (https POST, no logging of text), email-app fallback; WordPress plugin `server/wordpress/lelaps-feedback` (rate limit, wp_mail, stores nothing); el + en. | M | Unit tests; emulator; plugin installed by the owner and one real email received. |
| 25.5 | Docs: §2 table, privacy policy, Play data safety (encrypted in transit: yes; feedback). Check: `ktlintCheck lintDebug test`, emulator. | S | All pass. |

### Phase 26 — Spyware links: Greek news look-alikes, new sites from strangers (v1.7, user request 2026-12-11)

Spyware such as Predator reached people in Greece through SMS links that copied news sites. Once such a link opens,
no app can see the spyware (it takes over the system), so the link is the one place Lelaps can help.

- 26.1 Greek news sites in the region pack, marked `linksOnly`: copies of their sites count like copies of company
  sites (one letter changed, look-alike letters, the name on another site), but their names in a message or sender
  are not a sign (people share news all the time). Names that match real foreign sites are left out (cnn, star, in,
  liberal, news247, newsit, ertnews ~ artnews).
- 26.2 A link to a site made in the last 7 days (NRD list), sent by a personal number (8+ digits shown, so not a
  saved contact and not a company short code) → 🔴 "Do not tap the link". A saved contact, a short code or a pasted
  text keep 🟡.
- 26.3 Check, emulator test, progress.

### Phase 27 — Deeper phone checks: original system, traffic readers, Advanced Protection (v1.7, user request 2026-12-11)

No app can see spyware that runs inside the system (Pegasus, Predator). These checks use what a Play app may read,
all on the phone (nothing is sent), to catch lasting changes and side routes, and to push hardening.

- 27.1 **Original system** (phone check): Android key attestation. Lelaps makes a throw-away key with a random
  challenge; the phone's security chip (TEE / StrongBox) signs a report with the boot state, the bootloader lock and
  the real security patch. The chain must end at a Google hardware attestation root (2 keys, SHA-256 of the public
  key, from https://android.googleapis.com/attestation/root, checked 2026-12-11) and carry our challenge.
  - Verified + locked → 🟢 "confirmed original; a restart clears programs that live only in memory".
  - Locked but another maker's system (self-signed, e.g. GrapheneOS) → 🟡.
  - Unlocked, unverified or failed → 🔴.
  - Report not from Google's root, or wrong challenge → 🟡 "could not confirm".
  - Real patch older than the patch the phone shows → 🟡.
  - Software-only report (emulator, no chip) → no row. Result kept in memory until the app restarts (Home polls
    every 30 s). Not checked: Google's list of revoked keys (would need a request to Google).
- 27.2 **Traffic readers** (phone check): user-added certificates (`AndroidCAStore` "user:" entries; name shown) → 🟡;
  wireless debugging on → 🟡; a proxy on any network or a global proxy → 🟡 (host shown). Each with one fix.
- 27.3 **Advanced Protection** (phone check, tip): Android 16+ `AdvancedProtectionManager` (permission
  `QUERY_ADVANCED_PROTECTION_MODE`). On → 🟢 "on"; off → 🟢 tip "for people at higher risk" + "Turn on". Samsung
  without it → tip for Auto Blocker (maximum restrictions). Tips never count as findings on Home.
- 27.4 Check, emulator + Fold test, progress, Play notes (no new data leaves the phone; no new sensitive permission).

### Phase 19a — Shared number list "Protect the community" (v1.3, user request 2026-11-12)

Replaces 19.3 and brings the needed part of 19.1 forward. User decisions (2026-11-12): real numbers (not codes:
the app is open source, so codes could be reversed); exact list on the phone (offline, instant, no "maybe");
one list per country code; reasons = fixed list + free text; every entry expires 1 year after its last report;
build app + server and test locally; Play Integrity now. Plan approved.

**How it works**
- The user blocks or reports a number → button **"Protect the community"** → picks a reason → Send.
- Reasons: Scam / Sales or advertising / Company (pick a name from the country list, e.g. Cosmote, ΔΕΗ, or type one) / Other unwanted.
- Only numbers that really called this phone can be shared (Lelaps already keeps the screened calls on the phone).
- The phone sends: the reported number (E.164), reason, company name (optional), the phone's country, a random app ID
  (made on the phone, not linked to the person; the server keeps only a keyed code of it) and a Play Integrity token.
  No name, no contacts, no other numbers, no IP address stored.
- Server checks the Play Integrity token (real Lelaps app from Play, real device, token made for this exact report).
  Limit: 10 reports per app ID per day.
- A number joins the shared list when ≥ 3 different phones report it as Scam, or ≥ 5 for the other reasons, within
  1 year. Reason = the most-reported one. A typed company name shows on other phones only after the operator approves it.
  Entries leave the list 1 year after the last report. The operator can remove a number at once (owner request).
  Protected numbers (emergency, short numbers, numbers the operator adds) can never be listed.
- Every day the server makes signed files: one per country code (`+30` list, `+44` list…) and, per country, a small
  "calls from abroad" list (foreign numbers reported by phones in that country). A phone downloads its own country's
  two lists with the daily update. Format: sorted numbers stored as gaps (2–4 bytes each), exact.
- Incoming calls are checked **on the phone** (binary search, microseconds, offline). Incoming numbers are never sent.
- Incoming call on the list: Scam → "Known scam call" group (existing choices). Sales / Company / Other →
  new group "Sales call" (ring + warn / silent + notify / block); warning shows the company name when approved.

| ID | Step | Size | Done when |
|---|---|---|---|
| 19a.1 | `core/community` (pure Kotlin, used by app and server): reasons, report format, listing rules (thresholds, majority reason, 1-year window, approved names, protected numbers), list file format (write + exact lookup). | M | Unit tests. |
| 19a.2 | `server/`: Ktor app, config, health check, no logging of request bodies or IP addresses, database, Dockerfile + compose. | M | Tests + `docker compose up` health check. |
| 19a.3 | Server: Play Integrity check (standard request: token bound to the report by its request hash; Google decode; package/app/device/age checks). Local test mode only in the local config, refused in production config. | M | Tests with fake Google responses. |
| 19a.4 | Server: `POST /v1/reports` (validation, daily limit, store code + reason + name). | M | Tests. |
| 19a.5 | Server: daily signed export per country; operator commands: approve/reject company names, remove a number. | M | Tests + signature checked by the app's pack verifier. |
| 19a.6 | App: "Protect the community" button (Calls screen + after reporting), reason sheet, first-time explanation of what is sent, send with retry (WorkManager), Play Integrity client. el + en. | L | Tests + emulator. |
| 19a.7 | App: download the shared list with the daily update; call guard uses it; new "Sales call" settings group; company name in the call warning. | M | Tests + emulator call. |
| 19a.8 | Privacy: §2 row, "What leaves my phone" screen, privacy policy text, `docs/legal/shared-numbers.md` (GDPR note for the user's lawyer). | S | User reviews. |
| 19a.9 | Check: `ktlintCheck lintDebug test`; emulator end to end against the server on this PC (3 test phones report → list → call warns); Fold 3 smoke. | M | All pass. |

Needs from the user before going live (not for local tests): Google Cloud project linked to the app in Play Console
(Play Integrity), a service account key for the server, an EU server + domain (§0).

### Phase 19 — Server features (free, later)

All features stay free. Server cost paid by donations and grants.

| ID | Step | Size | Done when |
|---|---|---|---|
| 19.1 | Server: Ktor app, Docker, EU host, TLS, no request logs with user data. | M | Health check live. |
| 19.2 | F19 auto: phone sends email weekly → server checks HIBP with paid key → result to phone. Server stores nothing. Opt-in. | M | Tests + log check. |
| 19.3 | F6 shared list: moved to Phase 19a. | — | — |
| 19.4 | Update privacy policy + Data safety form. | S | Published. |

### Phase 20 — Family mode (free, later)

| ID | Step | Size | Done when |
|---|---|---|---|
| 20.1 | Decide transport (E2E push relay) and open question: can trusted person set choices? | S | User decision. |
| 20.2 | Pairing (QR, no account), E2E keys, alert relay, trusted-person screen. | L | Two-emulator test. |

### Phase 21 — EU + UK rollout

| ID | Step | Size | Done when |
|---|---|---|---|
| 21.1 | Region packs: UK, DE, FR, ES, IT, then rest of EU. | L | Packs signed + tested. |
| 21.2 | UI languages: German, French, Spanish, Italian. | M | Native review done. |
| 21.3 | Play release in each country. | S | Live. |

### Parallel track — Funding

| ID | Step | When |
|---|---|---|
| G.1 | Check open NLnet / NGI Zero calls and other EU digital-safety funds. | After Phase 1. |
| G.2 | Write grant text from `plan.md` + this file. User submits. | After Phase 3 (working demo). |
| G.3 | Donate tab in app (Phase 15) + "Support" info in README. | Phase 15. |

## 7. Free for everyone

All features are free. No subscription, no Pro tier, nothing locked. Income: voluntary donations (Google Play billing) and EU grants. Server features (Phase 19) start when funding covers the server.

## 8. Order and dependencies

```
Phase 0 → 1 → 2 ─┬→ 3 (DNS)
                 └→ 4 (link engine) → 5 (calls + messages)
Phase 1 → 6, 7, 8, 9 (any order, after 1)
Phases 3–10 → 11 → 12 (v1.0) → 13–17 (v1.1) → 18 (v1.2) → 18b (v1.2.1) → 19a (v1.3) → 18c (v1.3.1) → 19 → 20 → 21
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
| Hashed phone numbers are still personal data. | Medium | Keyed hash, min report count, legal check (19.3). |
| New personal Play account needs 12 testers for 14 days. | Low | Organization account (12.1). |
| GPL-3.0 + Google Play libraries. | Low | Add GPL linking exception for Play libraries in `LICENSE` notice. |

## 10. Open questions

1. ✓ Name = Lelaps, package ID = `eu.lelaps.app`. User checked: name free. Domains (`lelaps.eu`, `.gr`, `.app`): user buys after v1 is done, before Phase 12 (Play upload fixes package ID). Phase 0.3 can use `eu.lelaps.app` now. Checked 2026-11-10: Aspida ✗ (Play app "Aspida Metras", `com.aspida.app`, same field: DNS malware/phishing/tracker filter). Vigil ✗ (many Play apps, some security). Pausa ~ (breath-work apps use it). Prosexe ✓ on Play (no match). Wary not checked. Round 2: Fylakto ✓ (Play + `.eu/.app/.com/.gr` free), Proseho ✓ (Play + domains free), Pronoia ~ (Play free, all domains taken), Telamon ~ (Play free, domains taken), Wardly ✗. Round 3 (guardian myths): Lelaps ✓ (Play free; `.eu/.app/.gr` free), Molossos ✓ (Play free; `.eu/.app` free), Panoptis ~ (`.app` only), Akritas ~ (Akritas S.A. brand on Play), Orthros ✗ (Greek word for morning prayer), Ladon ✗ (domains taken), Kerberos ✗ (MIT auth protocol), ScamGuard ✗ (3+ Play apps with same name). Competitor details: `competitors.md`. Before final choice: check EUIPO TMview (class 9), Google Play, domain. Package ID = reverse of owned domain (e.g. `eu.aspida.app`). Package ID cannot change after first Play upload.
2. GitHub repo owner (user or organization).
3. Family mode: can trusted person set response choices? (Phase 20.)
4. ✓ No Pro. Donations only (2026-11-11).
5. Who reviews Greek text and Greek scam samples (Phase 10).

## 11. Done for v1.0

- [ ] All steps in Phases 0–12 done.
- [ ] Lint, unit tests and emulator tests pass in CI.
- [ ] Greek + English complete. No technical words in UI.
- [ ] Each alert has 1 level and 1 action.
- [ ] "What leaves my phone" screen matches §2.
- [ ] App live on Google Play in Greece.
