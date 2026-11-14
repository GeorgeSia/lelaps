# Lelaps — QA test plan

Manual tests for every feature, with the input to use and the result to expect.
Last update: 2026-11-12 (app v1.2: tracker details, new brand). Keep this file next to the code: when a rule changes, change the expected result here in the same commit.

## 0. How to use this plan

**Devices**

| Device | Build | Why |
|---|---|---|
| Galaxy Z Fold 3, Android 15 (real phone) | release (`backups/` or `app/build/outputs/apk/release/app-release.apk`) | real calls, SIM, Samsung apps, Wi-Fi, both screens |
| Emulator `lelaps_api36` (Android 16) | debug | fake calls / SMS with `adb emu`, light + dark |
| Emulator `lelaps_api29` (Android 10) | release | oldest supported Android |

**Before you start**
1. Install, finish onboarding, allow every protection (website protection, call guard, notifications, notification access, phone state, usage access).
2. Settings → Country = Greece (the emulator SIM is American; without this the Greek rules are not used).
3. On a second phone, have SMS / WhatsApp / Viber / email ready to send test messages.

**Results**: write ✓ (pass), ✗ (fail: what you saw + screenshot), or – (not tested) next to each ID. A release needs every **P1** test ✓.

**Safety**: never open real scam sites. All "dangerous" inputs in this plan are either harmless look-alikes that do not exist, or the official antivirus test site `secure.eicar.org` (from EICAR, the organisation that makes the standard antivirus test file). It is on Lelaps' built-in scam list on purpose by its list provider, so it is safe to use as the "dangerous website".

**Levels**: 🟢 safe · 🟡 be careful · 🔴 danger. Every warning must show one level and one clear action.

**Priority**: P1 = must pass before any release · P2 = should pass · P3 = nice to have.

## 1. Smoke test (15 minutes, every build) — P1

| ID | Steps | Expected |
|---|---|---|
| S1 | Install over the previous version | opens without crash; settings and trusted apps kept |
| S2 | Home | score ring, "Needs your attention", protection grid, "I got scammed", scam news |
| S3 | Check tab: paste `https://paypa1.com/signin` → Check | 🔴 "This looks like a scam" |
| S4 | Check tab: paste `https://www.eurobank.gr` → Check | 🟢 "No danger found" |
| S5 | Browser: open `https://secure.eicar.org` | page does not load + notification "Lelaps blocked a dangerous website" |
| S6 | Privacy tab → Privacy report | cards per app, no crash |
| S7 | Privacy tab → Phone check | apps and settings list, no false 🔴 for phone-maker apps |
| S8 | Switch phone to dark mode and back | all screens readable in both |
| S9 | Greek and English (Settings → Language) | texts change, nothing cut off |
| S10 | Status bar while protection is on | lynx shield icon |

## A. Links, messages, emails, QR codes

### How Lelaps decides

**One link** (`core/link/LinkChecker.kt`). Every link collects signs:

| Sign | Effect | Reason shown |
|---|---|---|
| On the scam / malware list (or a parent address is) | 🔴 at once | "This website is known for scams or harmful software." |
| Text before "@" in the address (`paypal.com@evil.xyz`) | 🔴 at once | "The link shows one website name, but it really opens another website." |
| Letters from two alphabets in one name (Latin + Greek/Cyrillic) | 🔴 at once | "The address uses letters that look the same but are different." |
| 1 typo of a known brand (6+ letters; 2 typos for 9+ letters), or look-alike letters (`paypa1`, `gοv.gr` with Greek ο) | 🔴 at once | "This website looks like a real company's website, but it is not." |
| Brand name inside another address (`eurobank-secure.com`) | +2 (+1 more with words like login, verify, pay, track) | same "looks like" reason |
| Number address instead of a name (`192.168.4.5`) | +2 | "The link has no normal website name." |
| Website created in the last days (only after the daily list update) | +2 | "This website was created only a few days ago." |
| Short link (bit.ly, t.co, …) | +1 | "The link hides the real website address." |
| Ending often used by scammers (.top .xyz .click .cfd …) | +1 | "The website name ends in a way that scammers often use." |
| `http://` (not secure) and login-type words in the path | +1 | "This page is not secure. Do not type passwords here." |
| Unicode / punycode name | +1 | same as "letters" reason |

Points: 1–2 → 🟡 *Be careful*, 3 or more → 🔴 *This looks like a scam*. An official brand address (or a sub-address of it) is always 🟢.
Short links: only if the user ticks "Also open short links…", Lelaps asks the short-link service where it goes and checks the target too.

**One message or email** (`core/text/MessageCheck.kt`, `MessageVerdict`; evidence model of Phase 22, v1.4):
- A link pasted or scanned **alone** keeps its own link result (table above).
- **Proof** → 🔴 at once: any 🔴 link.
- **Strong signs** (2 points): risky link with a company name, a new site or an app file (`.apk`); scam phrase of
  weight 2 (parcel fee, bank/card lock, tax refund, utility cut, police fine, "send me the code"…); Lelaps' text
  model ("The text looks like a typical scam message.") when it is sure, or when there is another sign; Gemini Nano
  "scam" (only on supported phones, never makes 🔴). "Mum, new number" and a sender that copies a company ("E1TA")
  count as two strong signs.
- **Weak signs** (1 point): other risky links (short link, risky ending, number address…), "act fast" words,
  weight-1 phrases (prize, investment), company named by a personal number.
- **Request**: the text asks to pay, tap, log in, give a code / card / IBAN, call, reply, install, transfer… (el, en,
  Greeklish), or has a link that is not a company's official site. *Sensitive* requests are pay, tap / log in / verify,
  code, card, IBAN, install, transfer, invest; "call", "reply", "vote", "write to me" are everyday requests.
- The text model counts alone only when it is sure **and** the request is sensitive (or there is a link); otherwise
  it needs another sign. "Act fast" words never back it up.
- 🔴 = proof, or request + a strong sign + 4 points. 🟡 = request + (a strong sign or two weak signs), or two strong
  signs without a request. **One weak sign alone never warns.**
- **Signs against** lower 🔴 (without proof) to 🟡 and 🟡 to 🟢: all links safe and one is a company's official site;
  "we never ask for this code" in a message without links.
- A plain IP address without `http` or a path is text, not a link (Wordfence alert, 2026-11-13).

**Where messages are checked**
- Automatically: new notifications from SMS (Google Messages, Samsung Messages), WhatsApp (+Business), Viber, Telegram, Messenger, Signal, **Gmail and Outlook** (email subject/preview as shown in the notification). Needs notification access for Lelaps.
- By hand: Check tab (paste), "Share → Check with Lelaps" from any app (works for full emails), QR scanner.
- 🔴 messages always go to "Suspicious messages"; 🟡 only if the setting "Risky SMS → Move to list" is chosen.

### Test cases — Check tab (paste the input, tap Check)

Expected title: 🟢 "No danger found" · 🟡 "Be careful" · 🔴 "This looks like a scam".

| ID | Input | Expected |
|---|---|---|
| A1 | `https://www.eurobank.gr/el/idiotes` | 🟢 |
| A2 | `https://www.paypal.com/gr/home` | 🟢 |
| A3 | `https://www.gov.gr/ipiresies` | 🟢 |
| A4 | `eurobsnk.gr` | 🔴 looks like a real company |
| A5 | `https://paypa1.com/signin` | 🔴 looks like a real company |
| A6 | `https://аpple.com/id` (first letter is Cyrillic а) | 🔴 letters look the same but are different |
| A7 | `https://gοv.gr/epistrofi` (ο is Greek) | 🔴 |
| A8 | `https://paypal.com@evil.xyz/login` | 🔴 shows one name, opens another + risky ending |
| A9 | `https://eurobank-secure-login.com/` | 🔴 (brand + login words) |
| A10 | `elta-gr.top/track?id=5` | 🔴 (brand + risky ending + track) |
| A11 | `https://dei-epistrofi.com/form` | 🟡 looks like a real company (brand name on another address) |
| A12 | `bit.ly/3xYz12` (short link box **off**) | 🟡 hides the real address |
| A13 | `https://cheap-shoes.top` | 🟡 risky ending |
| A14 | `http://192.168.4.5/login` | 🔴 no normal name + not secure |
| A15 | `https://xn--80ak6aa92e.com` | 🔴 |
| A16 | A real short link to a site you know is safe (e.g. `https://bit.ly/github`), with "Also open short links" **on**, then press Έλεγχος | 🟢 and the line shows `bit.ly → github.com` (the first automatic check uses the saved choice; press Έλεγχος after ticking) |
| A17 | Short-link box on, phone in airplane mode | 🟡 short link (no crash, no hang > 10 s) |
| A18 | Empty text → tap Check | nothing happens |
| A19 | 5 000-character text with one bad link at the end | 🔴 within ~2 s |
| A19b | `https://micros0ft-support.com` | 🔴 (brand + "support") |
| A19c | `https://aade-epistrofi.top` | 🔴 |
| A19d | `https://cosmote-bonus.click` | 🔴 |

### Test cases — messages (Check tab, then the same texts as real SMS)

| ID | Text | Expected |
|---|---|---|
| A20 | `ΕΛΤΑ: Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,50€ για την παράδοση.` | 🟡 parcel delivery |
| A21 | `Το δέμα σας κρατείται. Πληρώστε 1,99€ εδώ: elta-gr.top/p?id=8` | 🔴 (bad link) |
| A22 | `Eurobank: Η κάρτα σας μπλοκαρίστηκε λόγω ασυνήθιστης συναλλαγής. Επαληθεύστε τα στοιχεία σας.` | 🔴 bank problem + text model (v1.4) |
| A23 | `Μαμά, χάλασε το κινητό μου, αυτό είναι το νέο μου νούμερο.` | 🟡 relative with a new number (no request yet, v1.4) · action "Do not reply." |
| A24 | `Hi Mum, my phone broke, this is my new number` | 🟡 · "Do not reply." (v1.4) |
| A25 | `ΑΑΔΕ: Δικαιούστε επιστροφή φόρου 247,80€. Συμπληρώστε τα στοιχεία σας άμεσα.` | 🔴 (tax 2 + urgency 1) |
| A26 | `Στείλτε μου τον κωδικό που σας ήρθε με SMS` | 🟡 bank problem |
| A27 | `Your parcel could not be delivered. Pay the customs fee to reschedule.` | 🟡 |
| A28 | `Your account is locked. Verify here: https://cheap-shoes.top` | 🔴 (🟡 link + bank phrase) |
| A29 | `Urgent! Call me back immediately` | 🟢 (urgency alone) |
| A30 | `Θα είμαι εκεί στις 8, φέρε ψωμί` | 🟢 |
| A31 | `Το δέμα σας: https://www.elta.gr/track` (official link, no fee words) | 🟢 |
| A32 | Greeklish `To dema sas kratithike, plirwste 1,99` | 🟢 today (known gap — note result) |
| A32b | `Your Netflix payment failed, update your card` | 🟡 "The text looks like a typical scam message." (text model, v1.4) |
| A32c | `Congratulations, you won a gift card` | 🟢 (prize alone is a weak sign by design) |
| A32e | `Αυτό το μήνυμα εστάλη από την εταιρεία Public Retail A.E. (Αρ. Γ.Ε.ΜΗ. 006419801000).` (Greek company footer) | 🟢 no link found ("Γ.Ε.ΜΗ." is not a website) |
| A32d | `Συγχαρητήρια! Κερδίσατε δώρο 500€ από την κλήρωση` | 🟢 (prize wording but no request and no link, v1.4; with a link → 🟡/🔴) |

**Real messages (notification check).** Set up: Lelaps notification access on; send SMS from a second phone (or emulator: `adb emu sms send 6912345678 "<text>"`).

| ID | Steps | Expected |
|---|---|---|
| A33 | Send A23 as SMS | Lelaps alert 🔴 "Scam message from <sender>", text "Do not reply. Claims to be your child…"; tap → Suspicious messages shows it |
| A34 | Send A20 as SMS, setting Risky SMS = Mark | Alert 🟡 "Suspicious message from …"; **not** in Suspicious messages |
| A35 | Same with Risky SMS = Move to list | Alert 🟡 and it appears in Suspicious messages |
| A36 | Send A30 | no Lelaps alert |
| A37 | Send the same scam SMS twice | one alert only (duplicates are ignored) |
| A38 | WhatsApp / Viber message with A21 text | 🔴 alert from WhatsApp / Viber |
| A39 | Email to the phone's Gmail **and** to Samsung Email with subject `Your account has been suspended` and body `Verify now: https://paypa1.com/signin` | 🔴 alert from each mail app (preview text) |
| A60 | Sender name copies a company: emulator `adb shell "cmd notification post -S messaging --conversation 'E1TA' --message 'E1TA:Hello, your order is ready for pickup.' t1 Hi"` (emulator SMS keeps only digits of a sender name) | 🟡 "Suspicious message from E1TA", reason "The sender's name copies a known company…" |
| A61 | Same as A60 with conversation and sender `Maria` | no Lelaps alert |
| A62 | SMS from a mobile number naming a company + another sign: `adb emu sms send 6955512345 "Eurobank: Η κάρτα σας μπλοκαρίστηκε. Επαληθεύστε τα στοιχεία σας εδώ: http://eurobank-verify.top/login"` | 🔴; in Suspicious messages the reasons include "It names a company, but it comes from a personal phone number…" |
| A63 | SMS from a mobile number that only names a company: `Πέρασα από τα ΕΛΤΑ, έρχομαι σε λίγο` | no Lelaps alert (a personal number alone is a weak sign) |
| A40 | Same email opened → long-press to select the text → Share → Check with Lelaps (Gmail has no Share for a whole email) | Check screen opens filled, 🔴 |
| A41 | Suspicious messages → delete an item | item disappears, stays deleted after restart |
| A42 | Notification access turned off in Android settings | Home shows the message protection as needing attention; no alerts |

### Test cases — QR scanner (Check tab → Scan a QR code)

| ID | QR content | Expected |
|---|---|---|
| A43 | First use | asks for camera; "Allow camera" works; deny → message "Lelaps needs the camera…" |
| A44 | `https://www.skroutz.gr/` | 🟢 + **Open link** button opens the browser |
| A45 | `https://cheap-shoes.top` | 🟡 + Open link still shown |
| A46 | `https://paypa1.com/signin` | 🔴 + **no** Open link button |
| A47 | Plain text `Hello` | 🟢 no link, no Open button |
| A48 | Wi-Fi QR `WIFI:T:WPA;S:Home;P:12345678;;` | 🟢 no Open button (not treated as a link) |
| A49 | Scan again | camera returns, old result cleared |
| A50 | Short link QR (`https://bit.ly/…`) | 🟡 (QR never opens short links to check them) |

### Test cases — evidence model and text model (Phase 22, v1.4)

| ID | Pri | Input (Check tab, or share to Lelaps) | Expected |
|---|---|---|---|
| A51 | P1 | Website security alert email: "Wordfence has blocked IP address 34.106.191.72 … Click here to upgrade: https://www.wordfence.com/…" | 🟢; the IP is not listed as a link |
| A52 | P1 | Shop newsletter footer with "Αρ. Γ.Ε.ΜΗ. 006419801000" and "πάτησε εδώ" | 🟢 |
| A53 | P1 | `Κωδικός επιβεβαίωσης: 771204. … Η Τράπεζα Πειραιώς δεν σας ζητά ποτέ αυτόν τον κωδικό.` | 🟢 |
| A54 | P1 | `ΕΛΤΑ: Το δέμα σας δεν παραδόθηκε. Πληρώστε 1,99€ εδώ: https://elta-paradosi.top/gr` | 🔴 |
| A55 | P2 | `Your Netflix payment failed, update your card` | 🟡 "The text looks like a typical scam message." (text model + sensitive request) |
| A55b | P2 | `Urgent! Call me back immediately` | 🟢 ("call me" is an everyday request; urgency does not back up the model) |
| A56 | P2 | `ΔΕΗ: Ο λογαριασμός ρεύματος είναι απλήρωτος. Θα γίνει διακοπή ρεύματος αύριο.` (no request, no link) | 🟢 (same text + any unknown link → 🟡 or 🔴) |
| A57 | P2 | `https://cheap-shoes.top` alone | 🟡 risky ending (link alone keeps its link result) |
| A58 | P3 | Test version only: Settings → Trial of the message check → on; send yourself a scam SMS and a normal one | no warnings; counts go up; the scam is listed with level and reasons, no text; off → warnings return |

## B. Website protection (local VPN filter)

### How Lelaps decides
Every website name an app asks for goes through Lelaps on the phone (`feature/dns/engine/DnsFilter.kt`). Order of checks (`core/lists/DomainMatcher.kt`), first match wins, and a match on a parent address counts (`a.b.example.com` matches `example.com`):
1. **My domains → Allow** → always allowed (wins over every list).
2. **My domains → Block** → blocked.
3. **Built-in scam / malware list** (Hagezi TIF, ~370 k names) → blocked, or only warned if Settings → "A dangerous website" = Warn me. Alert 🔴 at most once per hour per website.
4. **Extra lists** (ready lists or your own links) → same as 3, but no alert.
5. **Trackers** (phone-maker telemetry + app tracker list, no ad networks) → blocked, unless "Block trackers" is off or the app is allowed in "Apps and internet".
6. Anything else → asked from Quad9 (or your own server). If that fails: Quad9 plain, then the network's own server, so the internet keeps working.
Apps set to "no internet" get no answer at all.

### Test cases

| ID | Pri | Steps | Expected |
|---|---|---|---|
| B1 | P1 | First start → Turn on website protection | Android VPN dialog; after OK: key icon, notification "Lelaps is protecting you", Home tile 🟢 |
| B2 | P1 | Open `https://secure.eicar.org` in Chrome | page fails to load; notification 🔴 "Lelaps blocked a dangerous website" / "secure.eicar.org is known for scams…" |
| B3 | P2 | Open it again within an hour | still blocked, **no** second notification |
| B4 | P1 | Settings → A dangerous website = **Warn me**; open B2 again (after 1 h or after app restart) | page loads; notification 🔴 "Warning: dangerous website" |
| B5 | P1 | Normal sites: gov.gr, eurobank.gr, youtube.com, maps, banking app login | all work, no delay |
| B6 | P2 | Open `https://app-measurement.com` | blocked (tracker), **no** alert; counted in Privacy report |
| B7 | P2 | Open `https://doubleclick.net` | **not** blocked (ad networks are not blocked, Play rule) |
| B8 | P2 | Advanced → My domains → Block `example.com` → open `example.com` and `www.example.com` | both blocked; listed in "Blocked today" |
| B9 | P2 | Advanced → My domains → Allow `secure.eicar.org` → open it | loads, no alert (Allow wins). Remove the rule afterwards |
| B10 | P2 | Advanced → Block trackers off → B6 | loads; turn back on |
| B11 | P2 | Advanced → Quick choices: Cloudflare Security → Test → Save | "Works"; browsing works |
| B12 | P2 | Own server DoH `https://wrong.invalid/dns-query` → Test | "Does not answer"; if saved, browsing still works (falls back to Quad9) |
| B13 | P3 | My Pi-hole: IP of your Pi-hole at home → Save | at home: Pi-hole log shows the phone's queries; away from home: internet works |
| B14 | P2 | Invalid address (e.g. `abc` for DoH) | "This address is not valid…", not saved |
| B15 | P2 | Ready lists → Fake shops and scams | chip selected; after the download "Domains from your lists" > 0 |
| B16 | P3 | Add list `http://…` (not https) | "Use an https:// link." |
| B17 | P2 | Apps and internet → Chrome "Can use the internet" off | Chrome cannot load any page; on again → works |
| B18 | P2 | Apps and internet → an app "Block trackers" off | its tracker attempts are no longer counted/blocked |
| B19 | P2 | Quick Settings tile "Lelaps" (add it: swipe down twice → ✏️ → drag "Lelaps" up) | tap: tile "Paused 5 min", notice "Website protection is paused · on again at HH:MM", Home 🟡 paused; after 5 min back on by itself. The key icon stays (protection stays connected and only stops blocking). |
| B20 | P2 | Android Settings → Private DNS → hostname `dns.google` | Home: "Your phone's Private DNS setting may skip Lelaps…" + fix button; set back to Automatic → 🟢 |
| B21 | P1 | Start another VPN app (e.g. eduVPN), then open Lelaps | the other VPN **stays connected** (Lelaps never takes it back by itself); Lelaps notice gone; tile "Off"; Home 🟡 "another app took its place" + **Turn on again**; that button brings Lelaps back. Closing the other app → Lelaps resumes when opened. |
| B22 | P1 | Restart the phone | protection starts by itself (notification + key icon) without opening Lelaps |
| B23 | P2 | Airplane mode on/off, Wi-Fi ↔ mobile data | browsing works after each change |
| B24 | P3 | Update the app over itself | protection keeps running / restarts |

## C. Privacy report, trackers in apps

**How it decides**: blocked tracker names are counted per app per day (7 days). Each name is matched to a tracker company from the signed rules pack (48 companies, `packs/src/global.json`): who, what kind, what it says it collects, link to its own privacy page. "This app can see" = permissions the app was **granted**. Card is 🟡 only for ad / ad-tracking companies + personal access (exact location, background location, contacts, microphone, SMS, call history), or for a blocked dangerous site; else 🟢.

| ID | Pri | Steps | Expected |
|---|---|---|---|
| C1 | P1 | Use the phone for a day with protection on → Privacy → Privacy report | cards per app; most attempts first within the same colour; 🟡 cards first |
| C2 | P1 | A card with a known company | "Company · kind · N×", below it up to 3 blocked addresses |
| C3 | P2 | Tap a company name | its privacy page opens in the browser |
| C4 | P2 | Unknown tracker | "Other trackers · N×" + addresses, no link |
| C5 | P2 | "These companies usually collect" / "This app can see" | lists match the companies and the app's real permissions (compare with Android app info → Permissions) |
| C6 | P2 | Open app permissions | Android app info of that app opens |
| C7 | P2 | Remove the location permission of a 🟡 app → back to report | "can see" updates; card turns 🟢 if no personal access is left |
| C8 | P3 | Fresh install, nothing blocked yet | "Nothing blocked yet. Check again in a day." |
| C9 | P2 | Privacy → Trackers in my apps | progress bar, then per app "N trackers found:" with names (same company names as the report) or "No known trackers." |
| C10 | P3 | Trackers in my apps with many apps (150+ if possible; note the number) | finishes, no crash, phone stays usable |
| C11 | P2 | USB debugging on, from the PC: `adb shell ping -c1 secure.eicar.org` → Privacy report | 🟡 card "Shell · Part of Android", "1 dangerous website blocked", "Blocked: secure.eicar.org", note "Built into every Android phone…"; **no** "This app can see" list, no "Open app permissions" (bug 18d.1) |

## D. Calls (call guard)

### How Lelaps decides (`feature/calls/NumberRules.kt`)
Android sends Lelaps only calls from numbers **not in contacts**, and only if Lelaps is the "caller ID and spam app".
1. Number you reported as scam → 🔴 "Hang up."
2. Premium-rate number of your country (Greece: `+30901…`, `+30909…`) → 🔴 "Do not call back."
3. Country code often used for missed-call scams (+216 Tunisia, +225 Ivory Coast, +234 Nigeria, +375 Belarus, +882/+883 satellite, …), not your own country → 🟡 "Do not call back."
4. Anything else → nothing.
What happens (Settings): known scam call = Make it silent and warn me (default) / Let it ring and warn me / Block it; suspicious call = Let it ring and warn me (default) / Silence / Block. Hidden numbers are not checked.

**Emulator**: `adb emu gsm call <number>`, end with `adb emu gsm cancel <number>`.

| ID | Pri | Steps | Expected |
|---|---|---|---|
| D1 | P1 | Onboarding → Check unknown callers | Android asks for the caller ID & spam role; Calls tile 🟢 "Lelaps checks calls from unknown numbers." |
| D2 | P1 | Call from `+309012345678` | phone silent; notification 🔴 "Scam call: +30 901…", text "Do not answer…", button "Report as scam" |
| D3 | P1 | Call from `+21612345678` | rings; notification 🟡 "Suspicious call: …", "Scammers call from far countries…" |
| D4 | P1 | Call from a normal Greek mobile `+306912345678` | rings, no notification; listed in Calls → Recent calls |
| D5 | P1 | D4's number → notification/Calls screen → Report as scam; call again | 🔴, silenced |
| D6 | P2 | Calls → type a number → Report as scam | appears under "Reported"; un-report → next call normal |
| D7 | P2 | Setting known scam call = Block it; repeat D2 | call rejected, notification "Lelaps blocked a scam call: …" |
| D8 | P2 | A number saved in contacts that is also reported | rings normally (contacts are never screened) |
| D9 | P2 | Hidden / private number: the second phone dials `#31#` + your number (emulators cannot fake it) | rings normally, no Lelaps notification (by design today) |
| D10 | P2 | Settings → Country = automatic with a non-Greek SIM, call `+21612345678` | still 🟡 (global list). While Greece is the only country pack, it is used as the fallback, so +30901 stays 🔴; recheck when more packs exist (Phase 21) |
| D11 | P3 | Outgoing call to `+309012345678` | Lelaps does nothing |
| D12 | P1 | **Bank app during a call**: allow phone state + usage access; during a call (emulator: `adb emu gsm call` then `adb emu gsm accept <n>`) open a banking app (name contains bank/τράπεζ/winbank/viva wallet/revolut/paypal…) | within ~2 s: 🔴 "Is someone on the phone telling you to do this?" — once per call |
| D13 | P2 | Open a non-bank app during a call | nothing |
| D14 | P2 | Open a bank app with no call | nothing |
| D15 | P1 | **Protect the community** (local test build `-Plelaps.localServer=true`, server on the PC, `adb reverse tcp:8080 tcp:8080`): a number that called you → Report → dialog → choose a reason → Send | "Sending…" then "Sent to the community"; server answers 202. Typed numbers that never called you have no share button |
| D16 | P2 | Share dialog: choose "A company", pick Cosmote or type a name; type `<b>` | name accepted; `<b>` shows "Use only letters and numbers" and Send is off |
| D17 | P1 | Shared list: 3 test phones report the same number as Scam → `server/admin.sh export` → phone daily update (or app restart + update) → that number calls | 🔴 known scam call, follows "A known scam call" setting |
| D18 | P2 | Shared list: number reported 5× as Advertising / Company (approved name) → calls | 🟡 "Advertising call" / "Call from Cosmote", follows the new "An advertising or unwanted call" setting |
| D19 | P2 | Release build without `-Plelaps.cloudProject` | no "Protect the community" button anywhere; nothing is sent |

## E. SIM change and signal loss (`feature/device/PhoneMonitor.kt`)
Needs phone state permission. Runs while the protection service keeps Lelaps alive.

| ID | Pri | Steps | Expected |
|---|---|---|---|
| E1 | P1 | Swap the SIM for a different SIM (or switch the active eSIM/physical SIM on the Fold) | 🔴 "Your SIM card changed" / "If you did not change it, call your mobile provider and your bank now…" |
| E2 | P2 | Only remove the SIM | no alert (by design: only a *new* SIM alerts) — note what you see |
| E3 | P2 | Emulator: `adb emu gsm voice unregistered` and `adb emu gsm data unregistered`, wait 15 min | 🔴 "No mobile signal for a long time" |
| E4 | P2 | Airplane mode for 20 min | no alert |
| E5 | P3 | Signal back within 15 min | no alert |

## F. Wi-Fi check (`feature/wifi/WifiGuard.kt`) — Android 12 and newer only

| ID | Pri | Steps | Expected |
|---|---|---|---|
| F1 | P1 | Connect to a Wi-Fi without password (second phone's hotspot with security "None") | 🟡 "This Wi-Fi has no password" / "…Use mobile data or a Wi-Fi you trust."; Home Wi-Fi tile 🟡 |
| F2 | P2 | Disconnect | alert disappears, tile 🟢 |
| F3 | P2 | Reconnect to the same open Wi-Fi within 6 h | no second alert |
| F4 | P1 | Home Wi-Fi with WPA2/WPA3 | no alert |
| F5 | P3 | Android 10 emulator, open Wi-Fi | no alert (Android 10–11 do not tell apps the security type without location access). Known: the tile text still promises Wi-Fi warnings there |

## G. App check (`feature/device/AppAudit.kt`)

### How Lelaps decides
Only apps the user installed (not system apps). Source: Google Play, **phone maker** (same signing key as a preinstalled app, or Samsung's shared key with a `com.samsung.`/`com.sec.`-style name), **maker store** (Galaxy Store, AppGallery, GetApps… when preinstalled), or other.
- Known malware hash → 🔴 always (list needs the abuse.ch key, not active yet).
- You tapped "I trust this app", or phone-maker app → 🟢 (shared Samsung key: 🟡 only with accessibility).
- Other source + accessibility or device admin → 🔴 "Remove the app."
- Other source + notification access or draw over apps → 🟡 "Check this app."
- Play / maker store + accessibility or device admin → 🟡.
Scan: daily, and within a minute after any app install.

| ID | Pri | Steps | Expected |
|---|---|---|---|
| G1 | P1 | Fold 3: Galaxy Buds, Galaxy Watch plugin, Samsung Email | not listed as risky |
| G2 | P1 | Install a harmless app from outside Play (e.g. F-Droid from f-droid.org), give it notification access | 🟡 card with app name, reasons "can read all your notifications…" + "did not come from Google Play…", buttons App settings / I trust this app |
| G3 | P1 | An app **from outside Play** with an accessibility service (e.g. KDE Connect from f-droid.org): turn its accessibility on | within seconds: 🔴 card + "Dangerous app" notification; button Remove. (A Play app such as Bitwarden is G7, not G3.) |
| G4 | P1 | I trust this app | card disappears; listed under "Apps you trust"; Home score updates |
| G5 | P2 | Stop trusting | card comes back |
| G6 | P2 | Uninstall the risky app | card and notification disappear |
| G7 | P2 | Play app with accessibility (e.g. a password manager) | 🟡, not 🔴 |
| G8 | P3 | App installed from Galaxy Store with notification access | 🟢 |
| G9 | P3 | Same package re-signed (different key) after "I trust" | not trusted any more |

## H. Phone health (`feature/device/HealthChecks.kt`)

| ID | Pri | Steps | Expected |
|---|---|---|---|
| H1 | P1 | Security update < 6 months old | 🟢; 6–12 months 🟡; older 🔴 "Your last security update is old (date)…" + Fix opens About phone |
| H2 | P1 | Remove the screen lock (test phone / emulator) | 🔴 "Your phone has no screen lock…" + Fix opens security settings |
| H3 | P1 | USB debugging on | 🟡 + Fix opens developer options |
| H4 | P2 | Allow Chrome or Files to install unknown apps | 🟡 listing those app names; off → 🟢 |
| H5 | P2 | Emulator | Google emulator images use dev-keys: no root shown (correct). Only a test-keys image shows "root" 🔴 |
| H7 | P1 | Samsung / Xiaomi / Huawei / OPPO / vivo phone, Lelaps battery = Optimized | Phone check 🟡 "Battery saving" with the steps for that phone maker; Fix opens Lelaps app info; set Battery → Unrestricted → 🟢 within 30 s |
| H8 | P2 | Pixel or emulator | "Battery saving" 🟢 "Your phone lets Lelaps keep running…"; onboarding step "Keep Lelaps running" already ✓ Done |
| H6 | P3 | Play Protect item | always 🟢 guide; button opens Play Protect settings (Lelaps cannot read its state) |
| H9 | P1 | USB debugging on (Home 🟡) → turn it off in Developer options → back to Lelaps (no restart) | Home and Phone check 🟢 within 2 s (bug 18d.2) |

## I. Leaked passwords and emails (`feature/breach`)
Only the first 5 characters of the password's SHA-1 code are sent to Have I Been Pwned; the check happens on the phone.

| ID | Pri | Steps | Expected |
|---|---|---|---|
| I1 | P1 | Password `password123` | 🔴 "This password was leaked" / "It appears N times…" |
| I2 | P1 | A long random password (e.g. from a generator) | 🟢 "Not found in known leaks" |
| I3 | P2 | Airplane mode → check | 🟡 "Could not check now" |
| I4 | P2 | Leave the screen and come back | password field empty (not stored) |
| I5 | P2 | "Have I Been Pwned: Notify me" / "Mozilla Monitor" | open the sites in the browser |
| I6 | P3 | "I got scammed" → Check my passwords | opens this screen |

## J. Other privacy tools

| ID | Pri | Steps | Expected |
|---|---|---|---|
| J1 | P2 | Gallery → share a photo taken with location on → "Remove location (Lelaps)" | "Done: location and camera details removed from 1 photos." → Share clean photos; check the shared copy has no location (Google Photos → info) |
| J2 | P3 | Share 3 photos at once | count 3 |
| J3 | P2 | Unused access (usage access allowed) | apps with camera/mic/location not opened for 90 days; Remove access opens that app's permissions |
| J4 | P3 | Usage access not allowed | "Nothing to review" + note to allow usage access |
| J5 | P2 | Ad ID guide | both paths shown (delete button / switch only + Samsung "Customization Service") |
| J6 | P2 | Ask a company about my data: fill company, email, name → Write the email | email app opens with the letter (Article 15 or 17, EU/UK, Greek/English) |
| J7 | P3 | Stop marketing calls (Greece) | Greek register guide; other country → "No guide for your country yet." |

## K. Home, score, help, news

| ID | Pri | Steps | Expected |
|---|---|---|---|
| K1 | P1 | Home with everything on | score 90+ green ring, "Your phone is well protected." |
| K2 | P1 | Turn off call guard | score drops, ring slice 🟡, "Needs your attention" names it with a Turn on button |
| K3 | P2 | More than 3 findings | first 3 + "Show all (N)"; Show less |
| K4 | P2 | Tap a protection tile | opens its screen |
| K5 | P1 | I got scammed | steps in order; "Call 11188" (Greece) dials; Check my passwords works |
| K6 | P3 | Scam news card | latest warning for your country; "all news" opens the Scam news list |
| K7 | P3 | Fold 3 open (wide screen) | protection grid 3 columns, content not stretched |

## L. Onboarding, settings, language, data

| ID | Pri | Steps | Expected |
|---|---|---|---|
| L1 | P1 | Fresh install | Welcome → language → choices (5 questions with defaults) → setup steps with "Allow" for each → "You are ready" |
| L2 | P2 | Deny a permission in setup (caller ID, or Alerts) | step stays open; Home shows it under "Needs your attention" ("Call guard is off" / "Alerts are off" + Turn on). Note: Android grants alerts by itself to the caller ID app |
| L3 | P1 | Settings → change each choice | saved after app restart; behaviour follows (D7, B4, A35) |
| L4 | P2 | Settings → Language: Ελληνικά / English / Phone language | whole app switches |
| L5 | P2 | Settings → Country: Greece / From my SIM card | Greek rules on/off (D10) |
| L6 | P2 | Settings → "What leaves my phone" | lists: password code to HIBP, short links only if allowed, list downloads, DNS server |

## M. Donate

| ID | Pri | Steps | Expected |
|---|---|---|---|
| M1 | P1 | Before the Play products exist | "Donations are not available right now…" |
| M2 | P2 | Type 0, 101, 2.5, 2,5, letters | "Enter a whole amount from 1 to 100 euros."; 2.5 must never become "Donate €25" |
| M3 | P2 | Chip €5 | button "Donate €5", price line "You pay €5.00 with Google Play." |
| M4 | P1 | (after Play setup, license tester) donate €1 | Play sheet → "Thank you!…"; buy €1 again works (consumed) |
| M5 | P2 | Cancel the Play sheet | "The payment was cancelled." |

## N. General

| ID | Pri | Steps | Expected |
|---|---|---|---|
| N1 | P1 | Notifications: each alert | one level, one action, tap opens the right screen |
| N2 | P2 | Android notification settings → turn off Lelaps notifications | no alerts appear; Home does **not** warn yet (gap 12) — note it |
| N3 | P1 | Battery: full day with protection on (start: connect phone, reset stats; end: reconnect, read stats) | Lelaps < 3 % of battery per day |
| N4 | P2 | Large font (Settings → Display → font size max) | all text readable, buttons not cut |
| N5 | P2 | TalkBack on Home and a warning card | level and text read aloud |
| N6 | P2 | Fold 3 cover screen ↔ main screen while on any screen | no crash, state kept |
| N7 | P2 | Offline for a day, then online | everything works offline. "Lists update next day" needs the update server (lelaps.eu, Phase 19 / §0): blocked until then |
| N8 | P3 | Android 10 emulator, release build | onboarding, Home, Check, Donate open; no crash |
| N9 | P3 | Kill the app from recent apps | protection keeps running |

## Known gaps found while writing this plan (to fix or decide)

| # | Gap | Where |
|---|---|---|
| 1 | Greeklish scam texts ("to dema sas … plirwste") are not recognised | text patterns |
| 2 | English "payment failed, update your card" is not a bank phrase | `packs/src/global.json` en-bank-lock |
| 3 | Hidden-number calls are never flagged (reason exists, not used) | `CallGuard` |
| 4 | No switches on screen for: AI text check, Wi-Fi warning, SIM alert, bank-call warning (stored settings exist, default on) | Settings screen |
| 5 | Removing the SIM gives no alert (only a new SIM does) | `PhoneMonitor.checkSim` |
| 6 | Wi-Fi check does not work on Android 10–11 | `WifiGuard` |
| 7 | APK malware list is not active (needs the free abuse.ch key) | progress 2.5 |
| 8 | Rule and list updates cannot be tested until `lelaps.eu` is live | phase 12 |
| 9 | Play Protect state cannot be read (always shown 🟢 guide) | Android limit |
| 10 | "New website" sign needs the downloaded new-domain list; not in the built-in lists | lists |
| 11 | Short links inside QR codes are never expanded | `QrScanScreen` |
| 12 | Home does not show when Lelaps notifications are turned off in Android | Home components |

## Automated tests that already cover the rules (run `./gradlew test`)

| Area | Test files |
|---|---|
| Links | `core/link/LinkCheckerTest.kt` (50 safe links, 27 bad links, extraction, short links) |
| Messages | `core/text/TextRulesTest.kt` (Greek + English scam texts, normal texts, link + pattern, AI step), `SenderCheckTest.kt` (fake sender names, personal numbers) |
| Lists | `core/lists/ListsTest.kt` |
| Rule packs | `core/rules/PackRepositoryTest.kt`, `TrackerCatalogTest.kt`, `tools/list-builder/*` |
| Calls | `feature/calls/NumberRulesTest.kt` |
| Apps / phone | `feature/device/AppTrustTest.kt`, `DeviceRulesTest.kt`, `FindingsTest.kt`, `BatteryRulesTest.kt` |
| Website filter | `feature/dns/engine/DnsFilterTest.kt`, `CircuitResolverTest.kt`, `DnsCodecTest.kt`, `DnsPresetsTest.kt` |
| Privacy report | `feature/dns/report/PrivacyReportRulesTest.kt`, `core/data/apps/AppAccessTest.kt` |
| Wi-Fi | `feature/wifi/WifiRulesTest.kt` |
| Passwords | `feature/breach/PwnedPasswordsTest.kt` |
| Privacy tools | `feature/privacy/PrivacyToolsTest.kt` |
| Home / score | `feature/help/DashboardRulesTest.kt`, `ScoreRulesTest.kt` |
| Donate | `feature/donate/DonateViewModelTest.kt`, `DonationAmountsTest.kt` |

**Emulator UI tests** (`app/src/androidTest`, run `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest`; CI runs them on API 34): onboarding on a fresh install, Home (S2), Check tab scam/safe link (S3, S4), Donate amounts (M2), phone check battery row (H8), setup steps, language switch (S9), own block/allow domains (B8/B9 rules), notification link to Suspicious messages (N1).

Not automated yet: Android services (call screening, notification listener, VPN blocking). Those are covered by the manual tests above.
