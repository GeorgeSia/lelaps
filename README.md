# Lelaps

Lelaps is a free, open-source Android app that protects you from phone scams and protects your privacy.
It checks calls, messages, links and apps, and tells you in plain words what to do.

All checks run on your phone. No account, no ads, no analytics. Your messages, calls and contacts never leave your phone.

Every alert has one level, 🟢 **Safe** · 🟡 **Be careful** · 🔴 **Danger**, and one clear action, such as "Hang up" or "Do not tap the link".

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

### 💬 Message check
- Checks new SMS, WhatsApp and Viber messages for scams: fake parcel fees, bank and tax messages, "Mum, this is my new number", prizes and investment offers
- Finds dangerous links in messages and keeps risky messages in a list on your phone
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

- **Website lists** are built every day from public threat feeds (mainly [HaGeZi's lists](https://github.com/hagezi/dns-blocklists)) plus our own additions. Main sites, such as banks and government services, can never be blocked by mistake.
- **Country packs and the worldwide pack** are kept in this repository, in [`packs/src`](packs/src).
- **Shared scam numbers** (coming soon) will hold only numbers that users report themselves with "Protect the community". A number joins the list after reports from 3 different phones, and leaves it a year after the last report.

Every list and pack is signed. The app rejects any file without the release signature, and it ships with built-in copies, so it protects you from the first start, even offline.

## Privacy

- Lelaps uses Android's VPN function only to check website names on your phone. Your traffic does not go to any Lelaps server.
- Website names are looked up with Quad9, encrypted, or with the server you choose.
- Nothing about your messages, calls, apps or photos leaves your phone, unless you report a number or send feedback yourself.

## Download

Get the latest APK from [Releases](https://github.com/GeorgeSia/lelaps/releases). Needs Android 10 or newer.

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
