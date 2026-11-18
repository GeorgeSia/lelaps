# Play Console: answers and declarations (draft)

Prepared 2026-11-10 for the first release (Greece). Check each answer against the current Console wording before you submit. Items marked ⚠ need your decision.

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
| Financial features | None |
| Health | None |
| Countries | Greece first. Add EU + UK later (development-steps Phase 21). |
| Privacy policy URL | https://lelaps.eu/privacy (publish `docs/privacy-policy.md` there first; add developer contact) |
| ⚠ Trader status (EU DSA) | The app sells in-app products (donations) → declare as **trader**. Your name/company, address, email and phone become public on the listing. |

## 2. Data safety form

Play definition: "collected" = sent off the device. Data that never leaves the phone is not declared.

| Question | Answer | Why |
|---|---|---|
| Does the app collect or share user data? | Yes | Website names go to the DNS server. |
| Web browsing → Web browsing history | **Collected**, not shared | Website names that apps look up go to Quad9 (or the user's DNS server) to resolve them. Quad9 acts as a service provider. |
| Is it processed ephemerally? | Yes | Lelaps does not store it off the device; it is only used to answer the lookup. |
| Required or optional? | Optional | User can turn website protection off. |
| Purpose | App functionality; Fraud prevention, security, and compliance | Blocking scam and malware sites. |
| Messages, contacts, call logs, photos, app list, location | Not collected | All processed on the device only. |
| Passwords (breach check) | Not collected | Only 5 characters of a SHA-1 hash leave the phone (k-anonymity). This is not the password and cannot identify it. |
| Device or other IDs | Not collected | No advertising ID, no analytics. ML Kit's usage logging to Google is switched off: the datatransport upload services are removed in the app manifest (checked: no upload events after the change). |
| Is all user data encrypted in transit? | ⚠ **No** | Normally encrypted (DoH). If a network blocks encrypted DNS, Lelaps falls back to plain DNS so the internet keeps working. If you want to answer "Yes", the plain fallback must be removed first (then some networks lose internet while protection is on). |
| Can users request data deletion? | Not applicable / No account | Nothing is stored on a server. Users delete local data by clearing app storage or uninstalling. |
| Independent security review | No (optional MASA review later) | |
| ⚠ Purchase history (donations) | Check current Console help: payment data handled only by Google Play billing is normally not declared by the app. Lelaps keeps no purchase data except an on-phone "thank you" flag. | |

## 3. Sensitive permissions

### 3.1 QUERY_ALL_PACKAGES (Permissions declaration form)
- **Use case:** Anti-malware / device security.
- **Text:** "Lelaps is a security app. It checks all installed apps for dangerous access (accessibility service, screen overlay, device administrator, notification access), compares installed apps with a list of known malware, finds tracking libraries inside apps, and lists apps that keep camera, microphone or location access while unused. These checks need the list of all installed apps. The list is processed only on the device and is never sent off the device."

### 3.2 VpnService (VPN declaration)
- **Core functionality:** device security / network filtering (local DNS filter). Lelaps creates a local VPN that routes only DNS traffic to the app. Scam, phishing and malware domains and tracker domains are blocked on the device. Other traffic does not go through the VPN.
- **Data:** no traffic is sent to a Lelaps server. DNS lookups that are not blocked are sent to Quad9 (or the user's chosen server).
- **Ads:** the VPN does not block, change or redirect ads of other apps. Built-in lists contain only security and tracker domains. Users may add their own lists in Advanced settings.
- **Disclosure:** onboarding screen shows: "Android will ask to allow a VPN. Lelaps uses the phone's VPN slot only for this check. Your traffic does not go to any Lelaps server…" before the system VPN dialog.

### 3.3 Foreground service type: systemExempted
- **Service:** `eu.lelaps.feature.dns.service.LelapsVpnService`
- **Why:** the VPN service must keep running to block dangerous websites; systemExempted is the type for VPN apps.
- ⚠ **Video:** the Console may ask for a short screen recording: open Lelaps → turn on website protection → show the "Lelaps is protecting you" notification → open a blocked test site in a browser.

### 3.4 Other permissions (no Console form, but reviewers may ask)
| Permission | Use | Shown to user |
|---|---|---|
| Call screening role | Check calls from numbers not in contacts | Onboarding step "Check unknown callers" |
| Notification listener | Read new message notifications from messaging apps to check for scams | Onboarding step "Check your messages" with notice that messages stay on the phone |
| READ_PHONE_STATE | Call state (bank-app warning), SIM change, signal loss | Onboarding step "Bank and SIM protection" |
| PACKAGE_USAGE_STATS | Which app is open during a call; unused-access review | Onboarding step + system settings page |
| CAMERA | QR scanner | Asked when the scanner opens |
| POST_NOTIFICATIONS | Alerts | First onboarding step |
| RECEIVE_BOOT_COMPLETED | Restart protection after reboot | — |

Not used: READ_SMS, RECEIVE_SMS, READ_CALL_LOG, ACCESS_FINE_LOCATION, accessibility service.

## 4. Store listing assets

| Asset | File | Spec |
|---|---|---|
| App icon | `docs/play/assets/icon-512.png` | 512×512 PNG |
| Feature graphic | `docs/play/assets/feature-graphic-el.png`, `feature-graphic-en.png` | 1024×500 PNG, one per language |
| Phone screenshots (Greek) | `docs/play/assets/screens-el/01…07*.png` | 1200×2400 (2:1, Play limit), upload in file order |
| Phone screenshots (English) | `docs/play/assets/screens-en/01…07*.png` | 1200×2400 |
| Texts | `listing-el.md`, `listing-en.md` | within limits (checked) |

Icon and feature graphics use the Lelaps lynx shield (`docs/brand/`, 2026-11-12).

⚠ The screenshots are from 2026-11-10, before the Home dashboard (Phase 14), the new colours and later wording changes. Retake them before the first upload.

Screenshots come from the emulator (Android 16) with test data. The home screen shows 🔴 because the emulator has no screen lock and an old patch level; this is real app behaviour. Regenerate: `tools/play-assets.py` (icon, feature graphics) and `tools/play-screens.py` (padding of raw screenshots).

## 5. Release notes (first release)

**el-GR:** Πρώτη έκδοση του Lelaps: προστασία από κλήσεις, μηνύματα και συνδέσμους απάτης, μπλοκάρισμα επικίνδυνων ιστοσελίδων και ιχνηλατών, έλεγχος κινητού και εφαρμογών, βοήθεια αν πέσετε θύμα απάτης.

**en-GB:** First release of Lelaps: protection from scam calls, messages and links, blocking of dangerous websites and trackers, phone and app check, and help if you were scammed.

## 6. Note for app reviewers (App access)

"No login is needed. To see the features: 1) Open Lelaps and follow the setup; allow notifications, the VPN request, the caller ID & spam role and notification access. 2) Website protection: open http://malware.wicar.org or any domain from the built-in threat list in a browser — Lelaps shows 'Lelaps blocked a dangerous website'. 3) Message check: send the test SMS 'ΕΛΤΑ: Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,50€ εδώ: elta-gr.top/p' to the device. 4) Check tab: paste the same text and tap Check. 5) Call guard warns for calls from +216 numbers (Wangiri test)."

⚠ Confirm the test domain is in the threat list on review day, or replace it with one that is.

## 7. Testing track (before production)
- Organization account: internal test → closed test → production.
- Personal account (created after Nov 2023): closed test with **12+ testers for 14 days** is required before production.
