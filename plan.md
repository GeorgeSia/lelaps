# Anti-Scam & Privacy App for Android — Plan

Status: brainstorm complete, before development.

## 1. Goal
An Android app that protects regular users from scams (calls, messages, links, malicious apps) and protects their privacy (trackers, telemetry, data leaks). Pi-hole-style blocking plus scam call detection, in one app.

## 2. Target
- Users: regular, non-technical people.
- Region: Europe (EU + UK). Rollout starts in Greece.

## 3. Principles
- All checks run on the phone. No user data leaves the phone (exceptions are stated clearly).
- No account. Open source.
- All protection is on by default. All rules are inside the app.
- Simple alerts: 🟢 safe, 🟡 careful, 🔴 danger.
- Each alert gives one clear action ("Hang up." "Do not tap the link.").
- No technical words in the UI (no "DNS", "VPN", "hash").
- Languages: Greek and English first, then German, French, Spanish, Italian.

## 4. Features

### 4.1 Network protection
1. **Scam / malware / tracker blocking (Pi-hole style).** Local VPN (`VpnService`, no root), queries forwarded to Quad9 (DoH/DoT), local blocklists: Hagezi, URLhaus, OpenPhish, StevenBlack. Daily update.
2. **Per-app internet control.** Block internet for each app. Block tracker domains (Firebase Analytics, Facebook SDK, etc.).
3. **Privacy report.** Which app contacts which tracker, and how often.
4. **Wi-Fi warning.** Warn on open networks without a password.

### 4.2 Calls and messages
5. **Call guard.** `CallScreeningService` (Android 10+). Checks incoming numbers against local lists and rules.
6. **Built-in number rules (per country).** Premium-rate prefixes, Wangiri missed calls from high-risk country codes, numbers that the user reports. Later: a shared anonymous list.
7. **Link check in SMS, WhatsApp, Viber notifications.**
8. **Lookalike link check.** Typosquatting, Unicode tricks, short links (expanded first), new domains.
9. **On-device AI scam text detection.** Multilingual model for SMS and notifications.
10. **Local scam patterns (per country).** Fake courier, bank, tax/gov, utility bills, "Mum, new number".
11. **"Check this" button.** Share an email, message or link to the app for a check.
12. **QR scanner** with link check before opening.

### 4.3 Banking and device safety
13. **Call + bank app warning.** A bank app opens during a call → "Is someone on the phone telling you to do this?"
14. **Dangerous permission audit.** Apps with Accessibility, screen overlay, device admin, notification access — mostly apps from outside the Play Store.
15. **APK check.** Hashes of installed APKs compared to MalwareBazaar.
16. **SIM swap alert.** SIM change or unexplained signal loss → alert.
17. **Phone health check.** Old security patch, no screen lock, Play Protect off, unknown sources on, USB debugging on, root. One-tap fix or guide.

### 4.4 Breach checks
18. **Password leak check.** HIBP Pwned Passwords with k-anonymity: the app hashes the password and sends only the first 5 characters of the hash; the comparison happens on the phone. Free. The user types the password (the app cannot read other apps' passwords).
19. **Email breach alerts.**
    - Version 1: button that opens HIBP "Notify me" or Mozilla Monitor. No server, no cost.
    - Later: automatic weekly checks through a small server that holds a paid HIBP API key. The email goes to the server and HIBP — tell the user clearly; do not store emails.

### 4.5 Privacy tools
20. **Tracker scan of installed apps** (like Exodus Privacy).
21. **Unused permission review.** Apps with camera, microphone or location access that the user did not open for months. One tap removes access.
22. **Photo location remover** before sharing.
23. **Advertising ID guide** (how to delete it).
24. **GDPR request generator.** "Show me my data" / "Delete my data" letters for any company. EU and UK.
25. **No-call list guide (per country).** Examples: Greece Article 11 register, UK TPS, France Bloctel, Spain Lista Robinson.

### 4.6 Help and engagement
26. **"I got scammed" button.** Steps: call the bank, change passwords, report to police (per country, e.g. Greece Cyber Crime Division 11188).
27. **Family mode.** A trusted person gets alerts when a parent gets a high-risk call or installs a risky app.
28. **Weekly security score.** One number plus the top 1–2 fixes.
29. **Scam news (per country).** Short alerts about new scam waves.

## 5. User choices (response settings)
Asked once at setup with simple questions. Changeable later.

| Case | Options | Suggested default |
|---|---|---|
| 🔴 Known scam call | Notify only / Silence + notify / Block | Silence + notify |
| 🟡 Suspicious call | Notify only / Silence + notify / Block | Notify only |
| Dangerous link | Warn / Block | Block |
| Risky SMS | Mark / Move to "suspicious" list | Mark |
| Risky app found | Alert only / Alert + uninstall guide | Alert + uninstall guide |

## 6. VPN conflict
- Setup screen tells the user: "This app uses the phone's VPN slot. It cannot block scam sites when another VPN is on."
- The app detects another active VPN and shows: 🟡 "Website protection is paused because another VPN is on."
- All other protections continue (call guard, message checks, permission audit, health check, breach checks).
- Later option: help guide for users who must use a work VPN.

## 7. Region packs (Europe)
- The app detects the country from the SIM. The user can change it.
- Each country has a small rule pack, downloaded from a static server (no user data sent).
- Pack contents: premium-rate prefixes, local scam message patterns, reporting contacts, no-call list guide, scam news feed.
- Global (no pack needed): phishing/malware lists, Wangiri high-risk country codes.
- Shared scam number list: separate per country, hashed numbers only, minimum number of reports before a number is listed (phone numbers are personal data under GDPR).

## 8. Known limits
- Android permits only one VPN at a time.
- Some apps use their own DoH resolver and go around the DNS filter.
- Google Play limits call log and SMS permissions → F-Droid may be necessary.
- Scammers spoof numbers; number lists catch only part of scam calls.
- No open scam number lists for most European countries.
- The app cannot read passwords stored by other apps.
- Background apps cannot read the clipboard (Android 10+), so no clipboard monitoring.

## 9. Removed ideas
- Remote-access app alert (AnyDesk, TeamViewer).
- Fake bank app check.
- Full email inbox scanning (Gmail/Outlook API restrictions) → replaced by "Check this" and the DNS filter.
- Clipboard / password-copy monitoring (not possible on Android) → replaced by breach checks.

## 10. Tech base
- Kotlin, Android 10+.
- `VpnService` (local DNS filter), `CallScreeningService` (call guard), notification listener (message link checks).
- All lists stored on the phone, updated daily.

## 11. Rollout
1. Greece.
2. EU and UK.

## 12. Open decisions
- Which features go into version 1.
- Can the trusted person in family mode set the response choices for a parent?
- Distribution: Google Play, F-Droid, or both.