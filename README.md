# Lelaps

[![Latest release](https://img.shields.io/github/v/release/GeorgeSia/lelaps?label=download&color=c08a4a)](https://github.com/GeorgeSia/lelaps/releases/latest)
[![CI](https://github.com/GeorgeSia/lelaps/actions/workflows/ci.yml/badge.svg)](https://github.com/GeorgeSia/lelaps/actions/workflows/ci.yml)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84?logo=android&logoColor=white)
[![Website](https://img.shields.io/badge/web-lelaps.gr-0f1b2a)](https://lelaps.gr)

Lelaps is a free, open-source Android app that protects you from phone scams and protects your privacy.
It checks calls, messages, links and apps, and tells you in plain words what to do.

All checks run on your phone. No account, no ads, no analytics. Your messages, calls and contacts never leave your phone.

Every alert has one level, 🟢 **Safe** · 🟡 **Be careful** · 🔴 **Danger**, and one clear action, such as "Hang up" or "Do not tap the link".

> 🇬🇷 **Ελληνικά:** Το Lelaps είναι δωρεάν εφαρμογή ανοιχτού κώδικα για κινητά Android που σας προστατεύει από απάτες: ελέγχει κλήσεις, SMS, μηνύματα WhatsApp και Viber, συνδέσμους και εφαρμογές, και σας λέει με απλά λόγια τι να κάνετε. Όλοι οι έλεγχοι γίνονται στο κινητό σας, χωρίς λογαριασμό, χωρίς διαφημίσεις. Η εφαρμογή είναι στα ελληνικά και στα αγγλικά. Περισσότερα στο [lelaps.gr](https://lelaps.gr).

<p>
  <img src="docs/screenshots/home.png" width="250" alt="Home: security score and the things that need your attention">
  &nbsp;
  <img src="docs/screenshots/protection.png" width="250" alt="Home: the state of each protection">
  &nbsp;
  <img src="docs/screenshots/website-filter.png" width="250" alt="Website filter: DNS server choice and extra block lists">
</p>

## Features

### 📊 Dashboard
- A security score out of 100, with the most important fixes first
- Your protections at a glance: website protection, call guard, message check, phone check, app check and Wi-Fi check
- "Who can see what": which apps can see your location, camera, microphone, contacts, messages and photos
- Send feedback straight from the Home screen

### 📞 Call guard
- Warns you about calls from numbers you reported as scams
- Warns you about expensive premium-rate numbers, from your own country and from abroad
- Warns you about "missed call" tricks from far countries: do not call back
- You choose: let it ring, make it silent, or block it
- "Someone needs me": if a person you choose calls twice within a few minutes while your phone is on silent, the second call rings. Do Not Disturb stays as you set it

### 💬 Message check
- Checks new SMS, WhatsApp and Viber messages for scams: fake parcel fees, bank and tax messages, "Mum, this is my new number", prizes and investment offers
- Finds dangerous links in messages and keeps risky messages in a list on your phone
- A dangerous message stays flagged: its own notification is replaced by Lelaps' red warning, a red banner shows each time you open the app that got it, and its link is stopped for 7 days, with "Open anyway" if you are sure
- Stays quiet for everyday messages and ordinary marketing

### 🔗 Link and QR check
- Spots fake websites that copy banks, couriers and government sites, including look-alike letters and hidden addresses
- "Check this": share any message, email or link to Lelaps
- Scan a QR code and check the link before you open it

### 🌐 Website protection
- Blocks known scam, phishing and malware websites in all apps, on your phone
- Blocks trackers that collect data about you, and shows which apps tried to contact them
- Choose which apps may use the internet
- Advanced: pick an encrypted DNS server (Quad9, Cloudflare Security, AdGuard, Mullvad, or your own DNS over HTTPS / DNS over TLS server) and add your own block lists (hosts files, plain domain lists or Adblock-style lists)

### 🏦 Bank and phone safety
- Warns you if a banking app opens during a phone call: "Is someone on the phone telling you to do this?"
- Finds apps with dangerous access (screen reading, overlays, device admin)
- Alerts you when your SIM card changes or your phone has no signal for a long time
- Phone check: security updates, screen lock, USB debugging and more, with one-tap fixes

### 🔑 Passwords and privacy
- Check if a password was leaked: only 5 characters of its hash leave your phone, never the password
- Find trackers inside your apps, and apps with camera, microphone or location access that you no longer use
- Remove the location from photos before you share them
- Write GDPR letters: "show me my data" or "delete my data"

### 🆘 Help
- "I got scammed": clear steps to call your bank, change passwords and report to the police
- Scam news and the right contacts for your country

<p>
  <img src="docs/screenshots/check.png" width="250" alt="Checking a fake electricity bill message">
  &nbsp;
  <img src="docs/screenshots/messages.png" width="250" alt="Suspicious messages found by Lelaps">
  &nbsp;
  <img src="docs/play/assets/screens-en/03-calls.png" width="250" alt="Unknown callers and reported numbers">
</p>

## Countries

Lelaps works in Greece, every EU country and the United Kingdom. Each country has its own pack with:

- official phone numbers and websites of banks, couriers, mobile networks and public services
- premium-rate number prefixes
- police, cybercrime, consumer and data-protection contacts
- scam wording in the local language

The app picks your country from your SIM card, and you can change it in Settings. The country packs are built from official sources, listed in [`packs/sources`](packs/sources). If you find a wrong number or a missed scam, please tell us with the feedback button in the app or in [Issues](https://github.com/GeorgeSia/lelaps/issues).

## Where the data comes from

- **Website lists** are built every day from public threat feeds (mainly [HaGeZi's lists](https://github.com/hagezi/dns-blocklists)) plus our own additions. Main sites, such as banks and government services, can never be blocked by mistake. Established sites, from the [Majestic Million](https://majestic.com/reports/majestic-million) (CC BY 3.0) and our own list, are kept from being called "new" by accident.
- **Country packs and the worldwide pack** are kept in this repository, in [`packs/src`](packs/src).
- **Shared scam numbers** (coming soon) will hold only numbers that users report themselves with "Protect the community". A number joins the list after reports from 3 different phones, and leaves it a year after the last report.

Every list and pack is signed. The app rejects any file without the release signature, and it ships with built-in copies, so it protects you from the first start, even offline.

## Privacy

- Lelaps uses Android's VPN function only to check website names on your phone. Your traffic does not go to any Lelaps server.
- Website names are looked up with Quad9, encrypted, or with the server you choose.
- Nothing about your messages, calls, apps or photos leaves your phone, unless you report a number or send feedback yourself.

## Download

Get the latest APK from [Releases](https://github.com/GeorgeSia/lelaps/releases/latest). Needs Android 10 or newer. Each release lists the APK's SHA-256.

To get updates automatically, add Lelaps to [Obtainium](https://github.com/ImranR98/Obtainium): [add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/GeorgeSia/lelaps).

The GitHub version and the Google Play version cannot update each other. To switch, uninstall the one you have first.

**If Android blocks the install.** Lelaps needs notification access to check your messages for scams. In some countries, Google Play Protect blocks apps that ask for this access when you install them from a browser or file manager, even safe ones. Lelaps is open source, and each release lists the APK's SHA-256 so you can check it. Lelaps is coming to Google Play, where this block does not apply.

**Install with Obtainium (Play Protect stays on).** [Obtainium](https://github.com/ImranR98/Obtainium) is a free, open-source app that installs apps straight from their GitHub releases and keeps them updated. Installing Lelaps through it is not blocked (tested on Android 15).
1. On your phone, open [Obtainium's latest release](https://github.com/ImranR98/Obtainium/releases/latest) and install the APK for your phone (for most phones `app-arm64-v8a-release.apk`).
2. Open Obtainium → **Add app**, paste `https://github.com/GeorgeSia/lelaps` and tap **Add**. Or tap [add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/GeorgeSia/lelaps) on your phone.
3. Tap **Install**. If Android asks, allow Obtainium to install apps.

> 🇬🇷 **Αν το Android μπλοκάρει την εγκατάσταση:** το Lelaps χρειάζεται πρόσβαση στις ειδοποιήσεις για να ελέγχει τα μηνύματά σας για απάτες. Σε ορισμένες χώρες, το Google Play Protect μπλοκάρει εφαρμογές που ζητούν αυτή την πρόσβαση όταν εγκαθίστανται από πρόγραμμα περιήγησης ή διαχείριση αρχείων, ακόμα και ασφαλείς. Το Lelaps είναι ανοιχτού κώδικα και κάθε έκδοση δείχνει το SHA-256 του APK για να το ελέγξετε. Το Lelaps έρχεται σύντομα στο Google Play, όπου αυτό το μπλοκάρισμα δεν ισχύει.
>
> **Εγκατάσταση με το Obtainium (το Play Protect μένει ανοιχτό):** το [Obtainium](https://github.com/ImranR98/Obtainium) είναι δωρεάν εφαρμογή ανοιχτού κώδικα που εγκαθιστά εφαρμογές απευθείας από το GitHub και τις ενημερώνει. Η εγκατάσταση του Lelaps μέσα από αυτό δεν μπλοκάρεται.
> 1. Στο κινητό, ανοίξτε την [τελευταία έκδοση του Obtainium](https://github.com/ImranR98/Obtainium/releases/latest) και εγκαταστήστε το APK για το κινητό σας (για τα περισσότερα `app-arm64-v8a-release.apk`).
> 2. Ανοίξτε το Obtainium → **Add app**, επικολλήστε `https://github.com/GeorgeSia/lelaps` και πατήστε **Add**.
> 3. Πατήστε **Install**. Αν το ζητήσει το Android, επιτρέψτε στο Obtainium να εγκαθιστά εφαρμογές.

## Support Lelaps

Lelaps is free and every feature stays free. If you like the work, you can support it on [GitHub Sponsors](https://github.com/sponsors/GeorgeSia).

## Build

You need JDK 21 and the Android SDK.

```bash
./gradlew assembleDebug                    # build the app
./gradlew ktlintCheck lintDebug test       # style, lint and unit tests
./gradlew :app:connectedDebugAndroidTest   # UI tests on a running emulator
```

| Folder | What is inside |
|---|---|
| `app` | Navigation, setup and the Android services that join the features |
| `feature/*` | One feature area each: calls, messages, website protection, privacy, device, help and more |
| `core/*` | Shared code. The rules for links, text, lists and packs are plain Kotlin with fast tests |
| `packs` | Country packs, the worldwide pack, their sources and the list recipe |
| `tools` | The list builder that signs packs and lists, and the message-quality check |
| `server` | The server for shared scam numbers |

## License

GPL-3.0-only. See [LICENSE](LICENSE).

Additional permission under GPL-3.0 section 7: you may link this program with the Google Play services, Google Play Billing and ML Kit libraries and distribute the result, as long as you follow the license of those libraries for those parts.
