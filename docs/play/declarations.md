# Play Console: answers and declarations (draft)

Prepared 2026-11-10 for the first release (Greece). Updated 2026-12-10 after a policy check (features up to Phase 24, current VPN, permission and foreground-service rules). Check each answer against the current Console wording before you submit. Items marked ⚠ need your decision or action.

## 0. Before you submit

| Item | Status |
|---|---|
| Developer account | ⏳ D-U-N-S applied for (2026-12-10). **Organization** account. Google lists apps that use the VPN API as organization apps, and that needs a **D-U-N-S** number (free, can take up to ~30 days). Then verify the account; details must match the Dun & Bradstreet record. A personal account would also need a closed test with 12+ testers for 14 days. |
| Target SDK | ✓ 36 (Android 16). |
| 16 KB memory pages | ✓ All native libraries are 16 KB aligned in the release APK (`zipalign -c -P 16`, 2026-12-10). Play's upload check is the final word. |
| Version | ⚠ The release build still says `versionName 1.0.0` / `versionCode 10000` although it contains phases up to v1.6. Set the real version before the first upload; every later upload needs a higher `versionCode`. |
| Privacy policy URL | ✓ **https://lelaps.gr/lelaps-app/politiki-aporritou/** (decided 2026-12-10; used in both listings and in the Console). Greek page, live. The page shows a developer contact. List updates stay on `lelaps.eu/data/` (working). |
| Privacy policy content | ⚠ Make sure the published policy lists every row of development-steps §2 (DNS, password hash prefix, short links, list downloads, donations). |
| Screenshots | ✓ Retaken 2026-12-10 (8 per language, see §4). |

## 1. App setup

| Console section | Answer |
|---|---|
| App or game | App |
| Free or paid | Free. In-app products: optional donations only (nothing unlocked). |
| Category | Tools |
| Ads | No, the app has no ads |
| App access | All features work without an account. Add the reviewer note in §6. |
| Content rating (IARC) | Utility app. No violence, sexual content, gambling, user-generated content or sharing of location with others. Expected: PEGI 3 / Everyone. |
| Target audience | 18 and over (not designed for children; keeps the app outside the Families policy) |
| News app | No |
| Government app | No |
| Financial features | None. Lelaps gives scam warnings and official company phone numbers; it moves no money and gives no financial advice. |
| Health | None |
| Countries | Greece first. Add EU + UK later (development-steps Phase 21). |
| Privacy policy URL | https://lelaps.gr/lelaps-app/politiki-aporritou/ |
| ⚠ Trader status (EU DSA) | The app sells in-app products (donations) → declare as **trader**. Your name/company, address, email and phone become public on the listing. |

## 2. Data safety form

Play definition: "collected" = sent off the device. Data that never leaves the phone is not declared.

| Question | Answer | Why |
|---|---|---|
| Does the app collect or share user data? | Yes | Website names go to the DNS server; short links (optional) go to the short-link service; feedback (optional) goes to the developer. |
| Web browsing → Web browsing history | **Collected**, not shared | Website names that apps look up go to Quad9 (or the user's DNS server) to resolve them. Quad9 acts as a service provider. |
| Is it processed ephemerally? | Yes | Lelaps does not store it off the device; it is only used to answer the lookup. |
| Required or optional? | Optional | User can turn website protection off. |
| Purpose | App functionality; Fraud prevention, security, and compliance | Blocking scam and malware sites. |
| ⚠ Short links (Check screen) | **Collected**, optional, ephemeral, not shared. Purpose: fraud prevention / security. | Only when the user ticks "Also open short links to see where they go" on the Check screen (off by default; the choice is remembered) and taps Check: the short link is sent to its own short-link service to see where it leads. Pick the Console data type that fits best (web browsing or other user-generated content) and keep the same wording in the privacy policy. |
| Messages, contacts, call logs, photos, app list, location, keyboard | Not collected | All processed on the device only. "Who can see what" and the keyboard check read the app list and permissions on the phone only. |
| Message text and on-device AI | Not collected | The text check (rules and Gemini Nano through Android AICore) runs on the phone. Nothing is sent to Lelaps or Google. |
| ⚠ Feedback (Phase 25) | **Collected**, optional, not shared, not ephemeral (it arrives as email). Data types: "Other user-generated content" (the text), "Email address" (only if given), "Diagnostics" (app/Android version, phone model, only if ticked). Purpose: Developer communications. | Only when the user taps Send in "Send feedback". Pick the closest Console types; keep the privacy policy in step. |
| Passwords (breach check) | Not collected | Only 5 characters of a SHA-1 hash leave the phone (k-anonymity). This is not the password and cannot identify it. |
| Device or other IDs | Not collected | No advertising ID, no analytics. ML Kit's usage logging to Google is switched off: the datatransport upload services are removed in the app manifest (checked: no upload events after the change). |
| Is all user data encrypted in transit? | **Yes** (Phase 25, 2026-12-10) | Lookups go only over https or TLS (no plain fallback). Feedback, password check, short links, list downloads: https only. |
| Can users request data deletion? | Not applicable / No account | Nothing is stored on a server. Users delete local data by clearing app storage or uninstalling. |
| Independent security review | No (optional MASA review later) | |
| ⚠ Purchase history (donations) | Check current Console help: payment data handled only by Google Play billing is normally not declared by the app. Lelaps keeps no purchase data except an on-phone "thank you" flag. | |
| Shared number list (Phase 19a) | Not in this release (no server). | ⚠ If "Protect the community" is switched on later: declare the reported number, reason and random app ID as collected (optional, fraud prevention) and update the privacy policy first. |

## 3. Sensitive permissions

### 3.1 QUERY_ALL_PACKAGES (Permissions declaration form)
- **Use case:** Anti-malware / device security.
- **Text:** "Lelaps is a security app. It checks all installed apps for dangerous access (accessibility service, screen overlay, device administrator, notification access), compares installed apps with a list of known malware, finds tracking libraries inside apps, lists apps that keep camera, microphone or location access while unused, shows which apps can see the user's location, camera, microphone, contacts, messages, call history, photos, notifications and screen, and warns when the keyboard in use could send what the user types. These checks need the list of all installed apps. The list is processed only on the device and is never sent off the device."

### 3.2 VpnService (VPN declaration)
- **Core functionality / category:** ⚠ choose **device security** (firewall / anti-malware). Never a category about ads. Lelaps creates a local VPN that routes only DNS traffic to the app. Scam, phishing and malware domains and tracker domains are blocked on the device. Other traffic does not go through the VPN. Users can also block internet for single apps (firewall), e.g. from the keyboard warning.
- **Data:** no traffic is sent to a Lelaps server. DNS lookups that are not blocked are sent to Quad9 (or the user's chosen server).
- **Encryption (policy: "encrypt data from the device to the VPN tunnel endpoint"):** the tunnel endpoint is Lelaps itself on the same phone, so tunnel data never leaves the device. Lookups sent on to Quad9 or the user's own server are always encrypted (https, or TLS as a backup). Since Phase 25 (2026-12-10) there is no plain fallback and own servers must be encrypted; a network that blocks all encrypted routes gets a notice with "Pause on this network".
- **Ads:** the VPN does not block, change or redirect ads of other apps. Built-in lists contain only security domains, app tracker / attribution SDK domains and phone-maker telemetry (Hagezi native.*). No ad-network list is used (StevenBlack rejected for this reason). Fold 3 check 2026-12-10: `doubleclick.net` and `pagead2.googlesyndication.com` resolve normally.
- ⚠ **Risk — user lists:** users may add their own block lists in Advanced settings, which could be ad lists. If a reviewer treats this as ad blocking, hide "Add list" in the Play build (keep own allow / block domains).
- **Disclosure:** onboarding screen shows: "Android will ask to allow a VPN. Lelaps uses the phone's VPN slot only for this check. Your traffic does not go to any Lelaps server…" before the system VPN dialog. The listings say the same (not only the privacy policy, as the policy requires).

### 3.3 Foreground service type: systemExempted
- **Service:** `eu.lelaps.feature.dns.service.LelapsVpnService`
- **Why:** the VPN service must keep running to block dangerous websites; Android's foreground-service docs list VPN apps (set in Settings → VPN) as allowed to use systemExempted. Checked working: emulator API 36 and Galaxy Z Fold 3.
- **Console:** declare the foreground service type under App content.
- ⚠ **Video:** the Console may ask for a short screen recording: open Lelaps → turn on website protection → show the "Lelaps is protecting you" notification → open a blocked test site in a browser.

### 3.4 Other permissions (no Console form, but reviewers may ask)
| Permission | Use | Shown to user |
|---|---|---|
| Call screening role | Check calls from numbers not in contacts | Onboarding step "Check unknown callers" |
| Notification listener | Read new message notifications from messaging apps to check for scams | Onboarding step "Check your messages" with notice that messages stay on the phone |
| READ_PHONE_STATE | Call state (bank-app warning), SIM change, signal loss | Onboarding step "Bank and SIM protection" |
| PACKAGE_USAGE_STATS | Which app is open during a call; unused-access review | Onboarding step + system settings page |
| SYSTEM_ALERT_WINDOW | Optional: the "Is someone on the phone telling you to do this?" warning appears over a bank app opened during a call. Without it the warning is a notification. Never covers other apps for any other reason. | Optional onboarding step "Show warnings over apps" + system settings page |
| CAMERA | QR scanner | Asked when the scanner opens |
| POST_NOTIFICATIONS | Alerts | First onboarding step |
| RECEIVE_BOOT_COMPLETED | Restart protection after reboot | — |
| AICore `BIND_SERVICE` | On-device text check with Gemini Nano (ML Kit GenAI) on supported phones. Used only to classify a message (scam / not scam); no generated text is shown to the user, so the AI-generated content policy does not apply. | No switch: runs automatically on supported phones, nothing leaves the phone |
| BILLING | Optional donations | Donate tab |
| QUERY_ADVANCED_PROTECTION_MODE (normal, Phase 27) | Read whether Android's Advanced Protection is on, to suggest it in the phone check | "Extra protection" row |
| Android Keystore key attestation (no permission, Phase 27) | "Original system" row: a throw-away key; the security chip's signed report is checked on the phone against Google's roots. Nothing is sent. | "Original system" row |

Not used: READ_SMS, RECEIVE_SMS, READ_CALL_LOG, CALL_PHONE, ACCESS_FINE_LOCATION, accessibility service. "Call the real number" (Phase 23) only opens the phone app with the number filled in; the user presses call.

## 4. Store listing assets

| Asset | File | Spec |
|---|---|---|
| App icon | `docs/play/assets/icon-512.png` | 512×512 PNG |
| Feature graphic | `docs/play/assets/feature-graphic-el.png`, `feature-graphic-en.png` | 1024×500 PNG, one per language |
| Phone screenshots (Greek) | `docs/play/assets/screens-el/01…08*.png` | 1200×2400 (2:1, Play limit; 8 is the Play maximum), upload in file order |
| Phone screenshots (English) | `docs/play/assets/screens-en/01…08*.png` | 1200×2400 |
| Texts | `listing-el.md`, `listing-en.md` | within limits (checked) |

Icon and feature graphics use the Lelaps lynx shield (`docs/brand/`, 2026-11-12).

Screenshots retaken 2026-12-10 (build with Phases 23–24), in this order: 1 Check screen with the ΔΕΗ payment scam and "Call ΔΕΗ", 2 suspicious messages with "Call ΕΛΤΑ / Eurobank", 3 calls, 4 Home (score 75), 5 "Who can see what", 6 phone check, 7 Privacy tab, 8 "I got scammed". The English set uses the same test SMS (Greek text, English app), and an English ΔΕΗ message on the Check screen.

⚠ The listing texts do not yet mention payment-scam warnings, "call the real number", the keyboard warning or "Who can see what". Add them, keeping within the length limits, and never call the app an "ad blocker".

Screenshots come from the emulator (Android 16, light mode) with test data: test SMS, simulated calls, a temporary screen lock and call screening turned on. Home shows "Security updates" 🔴 and "USB debugging" 🟡 because the emulator has an old patch level and adb on; this is real app behaviour. The status bar is painted over by the tool. Regenerate: `tools/play-assets.py` (icon, feature graphics) and `tools/play-screens.py` (padding of raw screenshots).

## 5. Release notes (first release)

**el-GR:** Πρώτη έκδοση του Lelaps: προστασία από κλήσεις, μηνύματα και συνδέσμους απάτης, μπλοκάρισμα επικίνδυνων ιστοσελίδων και ιχνηλατών, έλεγχος κινητού και εφαρμογών, βοήθεια αν πέσετε θύμα απάτης.

**en-GB:** First release of Lelaps: protection from scam calls, messages and links, blocking of dangerous websites and trackers, phone and app check, and help if you were scammed.

## 6. Note for app reviewers (App access)

"No login is needed. To see the features: 1) Open Lelaps and follow the setup; allow notifications, the VPN request, the caller ID & spam role and notification access. 2) Website protection: open http://malware.wicar.org or any domain from the built-in threat list in a browser — Lelaps shows 'Lelaps blocked a dangerous website'. 3) Message check: send the test SMS 'ΕΛΤΑ: Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,50€ εδώ: elta-gr.top/p' to the device. 4) Check tab: paste the same text and tap Check. 5) Payment scam and 'call the real company': paste 'ΔΕΗ: Ο λογαριασμός σας είναι ληξιπρόθεσμος. Εξοφλήστε 87,40€ στο IBAN LT12 1000 0111 0100 1000 σήμερα.' in the Check tab — Lelaps warns and offers to call ΔΕΗ's official number (opens the phone app only). 6) Call guard warns for calls from +216 numbers (Wangiri test). 7) Home → 'Who can see what' lists which apps can see location, camera, messages and more; all on the device."

⚠ Confirm the test domain is in the threat list on review day, or replace it with one that is. (2026-12-10: `malware.wicar.org` was blocked on the Fold 3.)

## 7. Testing track (before production)
- Organization account: internal test → closed test → production.
- Personal account (created after Nov 2023): closed test with **12+ testers for 14 days** is required before production.

## 8. Open review risks (2026-12-10)

| Risk | Plan |
|---|---|
| ~~Plain-DNS fallback vs the VPN encryption rule~~ | ✓ Solved in Phase 25: no plain lookups at all. |
| User-added block lists look like ad blocking | Explain (§3.2). If rejected: hide "Add list" in the Play build. |
| Wrong VPN category | Choose device security (§3.2). |
| Brand names in "call the real number" | Only official numbers from each company's own site, shown only when a message names or copies the company; no logos. ⚠ Numbers still need your check (`docs/gr-content-review.md` §23.5). |
