# Lelaps — Privacy Policy

Last updated: 11 December 2026 · Published at https://lelaps.gr/lelaps-app/politiki-aporritou/

## Summary

Lelaps protects you from scams. It does all checks on your phone. You do not need an account. Lelaps has no server that receives your messages, calls, contacts, apps or browsing.

## What stays on your phone

- Your messages (SMS, WhatsApp, Viber and other messaging apps) — Lelaps reads new message notifications only to check them. Risky messages are kept in a "Suspicious messages" list on your phone. You can delete them.
- Phone numbers that call you (only numbers not in your contacts) and the numbers you report.
- The list of your apps and their permissions, and tracker results.
- Statistics about blocked websites and trackers (per app, per day; kept 30 days).
- Your settings.
- Photos you clean with "Remove location" (a temporary copy in the app cache).
- The message check model (a list of letter-group weights, updated with the website lists). It holds no messages.
- Test versions only: "Trial of the message check" results (day, time, kind of app, level, reason; no text, no
  sender, no app name), if you turn the trial on.

This data is not included in cloud backups.

## What leaves your phone, and why

| Data | Sent to | Why |
|---|---|---|
| Website names that apps look up (not blocked ones) | Quad9 (Switzerland), or the DNS server you choose | To open websites. Quad9 does not log IP addresses. Always encrypted (https, or TLS as a backup); never sent unencrypted. If a network blocks encrypted lookups, websites do not open and Lelaps tells you, so you can pause protection on that network. Blocking happens on your phone first. |
| The first 5 characters of a code made from a password you type | Have I Been Pwned (Pwned Passwords) | To check if the password was leaked. The password itself never leaves your phone. |
| A short link (e.g. bit.ly/…) | The short-link service | Only if you allow "open short links", to see where it leads. |
| Your IP address | GitHub Pages (lelaps.eu) | When Lelaps downloads updated scam lists and country rules once a day. No other data is sent. |
| Block list addresses you add yourself | The website of that list | When Lelaps downloads your extra lists. |
| Your feedback: the text you write, your email if you give it, and (if you leave the box ticked) app version, Android version and phone model | lelaps.gr, which emails it to info@lelaps.gr | Only when you tap "Send" in "Send feedback". Sent encrypted. The website does not keep the message; it keeps only a one-hour counter (under a scrambled form of your internet address) to stop spam. |
| Text of a message for the AI check | Nowhere | Gemini Nano runs on your phone (only on supported phones). |

Lelaps does not use analytics, advertising or crash-reporting services. The Google ML Kit libraries (QR scanner, on-device AI) can send usage statistics to Google; Lelaps switches this off.

## Permissions

| Permission | Used for |
|---|---|
| VPN (local) | Block dangerous websites and trackers on the phone. Your traffic does not go to a Lelaps server. |
| Caller ID and spam app (call screening) | Check calls from unknown numbers. |
| Notification access | Check new messages for scams. |
| Phone state | Notice calls (for the bank-app warning), SIM changes and signal loss. Lelaps does not read your call history. |
| Usage access | Know if a bank app opens during a call; find apps you did not use for months. |
| See all apps | Find risky apps, trackers and unused permissions. |
| Camera | Scan QR codes. Images stay on your phone. |
| Notifications | Warn you. |
| Advanced Protection status | Suggest Android's strongest protection if it is off. Read only. |

## Your rights (GDPR)

Lelaps does not hold your personal data on any server, so there is nothing for us to give or delete. To delete all data on your phone: uninstall Lelaps or clear its storage in Android settings.

## Donations

Lelaps is free. Every feature is free. You can donate in the Donate tab. Google Play handles the payment: Lelaps does not get your name, card or account details. Google Play's privacy policy applies to the payment. Lelaps keeps only a "thank you" note on your phone.

## Data sources

The website lists come from the Hagezi DNS Blocklists (GPL-3.0). The message check model was trained on our own
computer with two public research sets, the SMS Phishing Dataset (S. Mishra and D. Soni, Mendeley Data, CC BY 4.0)
and the SMS Spam Collection (T. A. Almeida and J. M. Gómez Hidalgo, UCI Machine Learning Repository, CC BY 4.0), and
with Greek example messages we wrote ourselves from public warnings. Your messages are never used for training and
never leave your phone.

## Shared number list ("Protect the community")

Draft for v1.3 — becomes active only when the Lelaps server starts (see `docs/legal/shared-numbers.md`).

- **Only if you tap "Protect the community"** for a number that called you, Lelaps sends to the Lelaps server
  (EU): that phone number, the reason you chose, a company name if you gave one, your country, and a random code
  made by the app (the server keeps only a scrambled form of it). Google Play checks that the report comes from the
  real Lelaps app; Lelaps does not get your name, account or phone number. The server keeps no record of your
  internet address.
- When several different phones report the same number, it goes on a shared list. Every Lelaps phone downloads
  this list and checks calls **on the phone**. Numbers that call you are never sent to check them.
- Reports and list entries are deleted 1 year after the last report.
- **If your number is on the list** and you think it should not be, contact us (address below) and we remove it.

## Future features with a server

Later versions will add automatic email breach checks. They will stay free. They need a server, so they will be off until you turn them on, and this policy will be updated before they start.

## Contact

[Developer name, address and email — required for Google Play and the EU Digital Services Act trader rules.]
