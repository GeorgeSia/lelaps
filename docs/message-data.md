# Message check data (Phase 22)

Data used to build and measure the message check (F7, F9, F10). Everything here is used **on the PC only**
(`tools/msg-corpus`). The app ships only the trained model weights in the signed pack; no message text from
these sources is in the app.

## 1. Sources

| Source | Version / file | Licence | Credit text | Use | Personal data |
|---|---|---|---|---|---|
| SMS Phishing Dataset for Machine Learning and Pattern Recognition (Mishra, S., Soni, D.), Mendeley Data | v1, `Dataset_5971.zip`, SHA-256 `9bbf3188fdad81495d8e82825648b9b63b53fc86841a3d26c02629990b233cc3`, 5,971 rows: 4,844 ham, 638 smishing, 489 spam | CC BY 4.0 | "SMS Phishing Dataset, S. Mishra and D. Soni, Mendeley Data, v1, doi:10.17632/f45bkkt8pr.1, CC BY 4.0" | train + test (smishing = scam, ham = normal, spam = dropped: advertising is not a scam) | Public research set; texts already published. We do not add anything. |
| SMS Spam Collection (Almeida, T., Hidalgo, J.), UCI Machine Learning Repository | `sms+spam+collection.zip`, SHA-256 `1587ea43e58e82b14ff1f5425c88e17f8496bfcdb67a583dbff9eefaf9963ce3`, 5,574 rows: 4,827 ham, 747 spam | CC BY 4.0 | "SMS Spam Collection, T. A. Almeida and J. M. Gómez Hidalgo, UCI Machine Learning Repository, doi:10.24432/C5CC84, CC BY 4.0" | ham only (normal). Its "spam" mixes advertising and scams, so it is dropped. Most of its ham is also in Mishra & Soni: duplicates removed. | Same as above. |
| Lelaps Greek seed set (`tools/msg-corpus/data/gr-*.jsonl`) | written in this repo | GPL-3.0 (repo) | — | scam + normal, Greek and Greeklish; test split = only the items marked `from_report` (one real campaign each, source URL per item) and the normal templates | Written by us from public reports and common message formats. No real person's data. Message texts are written in our own words, not copied from articles. |
| User reports (false alarms) | 2 emails, 2026-11-13: shop newsletter (Γ.Ε.ΜΗ. footer), website security alert (plain IP address) | — | — | test only (normal) | Names, addresses, links with personal tokens and the e-mail address removed. |

### Not used (and why)

| Source | Reason |
|---|---|
| SpamShield Datasets (Hugging Face, CC BY 4.0, 149k messages, 23 languages) | Gated: needs a Hugging Face login and an access request (user decision). No Greek. ~20 % generated text. |
| Smishtank dataset (1,062 smishing messages, smishtank.com) | Licence of the data not stated (paper is CC BY-NC-SA). Not used until the authors confirm. |
| Other Mendeley sets (LLM-generated smishing, Bangla) | Generated or wrong language. |
| Public phishing e-mail corpora | Licences unclear or mixed; e-mail is measured with the written Greek/English set + user reports for now. |

No public, openly licensed Greek SMS or e-mail scam dataset was found (searched 2026-11-14).

## 2. Labels and splits

- Labels: `scam` (asks the victim to pay, give data or a code, tap a link, call, install) or `normal`.
  Advertising "spam" is not a scam: dropped, not labelled normal.
- Split: fixed by a hash of the normalised text (70 % train, 15 % validation, 15 % test), so the same text
  always lands in the same split and duplicates cannot leak across splits.
- Our written Greek set is small, so it splits 50 % train / 50 % test (no validation), to give the test enough Greek.
- User reports are always test.
- `synthetic` items (generated variants, translations) are **train only**, and are made only from train items
  (a variant of a test item would leak the test into training).

Seed files (`tools/msg-corpus/data/`): `gr-scam.jsonl` (50 scams written from 47 public reports: courier, customs,
tax, fines, Fuel Pass, e-ΕΦΚΑ, ΕΟΠΥΥ, tolls, banks, Viber/WhatsApp takeover, "new number", jobs, romance, fake police,
sextortion, Netflix, marketplace, Booking, Power Pass, Wangiri, investment), `gr-normal.jsonl` (72 normal messages in
real formats: one-time codes, bank notices, couriers with official sites, public services, chats, newsletters,
security alerts), `reports.jsonl` (2 user reports).

### Generated training items (22.5)

`Augment` makes variants of our **train-split** Greek items only: 6 random variants each (other amounts; in scams
also another company of the same kind and another made-up link) plus a Greeklish copy of the item and of each
variant. 210 items after duplicates are removed (2026-11-14), all `synthetic`, train only. Not used: translations of
the English sets (no offline translator; sending texts to an online one is not wanted).

Hand check, 2026-11-14 (50 random items, then 20 more after the fixes):
- Fixed: "Δήμος Θεσσαλονίκης" became "AADE Θεσσαλονίκης" (Δήμος removed from the company list).
- Fixed: normal bills got another company's name next to the real company's site (e.g. "ΕΥΔΑΠ … mydei.dei.gr"),
  which teaches the model that a name/site mismatch is normal. Company names and links now change only in scams.
- Fixed: "10.000€" was split into "10.77,70€" (amount pattern).
- After the fixes: Greek and Greeklish read naturally; labels unchanged; no item copies a test item.

## 3. Baseline and results

Run: `./gradlew :tools:msg-corpus:buildCorpus :tools:msg-corpus:evaluateMessages` → `build/msg-corpus/report.md`.
`-PmsgArgs=--check` fails when false alarms rise or caught scams fall against `tools/msg-corpus/baseline.json`
(CI does this); `-PmsgArgs=--write-baseline` records a new baseline after an accepted change.
"Alert" = any level above 🟢. Built-in packs and lists only (the downloaded lists catch more on phones).

### Baseline: engine v1.3.2 (2026-11-14, 22.3)

| group | normal | false alarms | per 1,000 | scams | caught | catch rate | caught 🔴 |
|---|---|---|---|---|---|---|---|
| all | 775 | 4 | 5.2 | 99 | 27 | 27.3 % | 9 |
| Greek (el + Greeklish) | 33 | 2 | 60.6 | 22 | 13 | 59.1 % | 8 |
| English | 742 | 2 | 2.7 | 77 | 14 | 18.2 % | 1 |
| e-mail | 12 | 1 | 83.3 | 6 | 0 | 0.0 % | 0 |

False alarms: a bank one-time code that says "we never ask for this code" (bank pattern), a planned ΕΥΔΑΠ water
cut (utility pattern), the Wordfence alert (plain IP address), one English SMS (tax pattern).
Missed: most English misses are old prize / premium-rate texts ("call 09061…", "you have won"); no link, no Greek
pattern applies. Far from the goal (≤ 1 false alarm per 1,000).

### Evidence model (22.4)

| group | normal | false alarms | per 1,000 | scams | caught | catch rate | caught 🔴 |
|---|---|---|---|---|---|---|---|
| all | 775 | 0 | 0.0 | 99 | 24 | 24.2 % | 8 |
| Greek (el + Greeklish) | 33 | 0 | 0.0 | 22 | 13 | 59.1 % | 7 |
| English | 742 | 0 | 0.0 | 77 | 11 | 14.3 % | 1 |

All 4 false alarms are gone (both user reports, the one-time code, the planned water cut). Greek catch unchanged.
New sign "link downloads an app (.apk)" won back one English scam. 3 English scams are lost on purpose: each had
exactly one weak link sign (a short link or a risky ending) and nothing else, which the old rule alerted on and which
many normal shop SMS also have. The text model (22.6–22.8) is the planned way to catch such texts. Accepted as the
new baseline (user decision recorded in the Phase 22 plan: one weak sign alone never alerts).

### Text model (22.6), version 2026111400

`./gradlew :tools:msg-corpus:trainTextModel` → `build/msg-corpus/text-model.bin` (512 KB: 2^18 weights as 16-bit
integers). Letter groups of 3–5 characters, logistic regression (AdaGrad, 12 passes), scam/normal balanced inside
each language, Greek weighs half of English in total.

Two limits, chosen without the test split (validation split + train split scored out-of-fold in two halves):
from **0.55** the model is a strong sign next to any other sign; from **0.80** it also counts alone. Either way an
alert still needs a request. Chosen = the pair that catches most while staying ≤ 1 false alarm per 1,000 and 0 on
Greek normal messages (out-of-fold: 315 of 398 caught).

First try (one limit, chosen on the English-only validation split) gave 8 false alarms on 33 Greek normal test
messages: Greek training had more scams than normal messages, so the model learned "Greek = scam". Fixed with the
per-language balance, 40 more Greek normal messages with scam-like words (`gr-normal-hard.jsonl`: codes, IBAN,
payments, accounts, couriers) and the out-of-fold limits.

Test split (never used for training or limits):

| group | normal | false alarms | per 1,000 | scams | caught | catch rate | caught 🔴 |
|---|---|---|---|---|---|---|---|
| all | 792 | 1 | 1.3 | 99 | 72 | 72.7 % | 20 |
| Greek (el + Greeklish) | 49 | 1 | 20.4 | 22 | 14 | 63.6 % | 10 |
| English | 743 | 0 | 0.0 | 77 | 58 | 75.3 % | 10 |

Before the model (22.4): 0 false alarms, 24.2 % caught. The one false alarm: a Speedex SMS "the courier visits
today; to change the day call 210…" (model sure + "call"). Small test numbers: 1 false alarm in 792 is not yet
proof of ≤ 1 per 1,000; the trial on a real phone (22.9) measures more normal messages.

### Final rule (22.10), shipped

QA rows showed one more false alarm: "Urgent! Call me back immediately" (a normal message) → 🟡 (model sure +
"call"). Two refinements, then the limits were chosen again (same values, 0.55 / 0.80; same model file):
- Requests are *sensitive* (pay, tap / log in / verify, code, card, IBAN, install, transfer, invest) or *everyday*
  (call, reply, vote, write to me). The model alone needs a sensitive request or a link.
- "Act fast" words never back up the model.
- A link pasted or scanned alone keeps its own link result (QA A12/A13/A45/A50 unchanged).

| group | normal | false alarms | per 1,000 | scams | caught | catch rate | caught 🔴 |
|---|---|---|---|---|---|---|---|
| all | 792 | 0 | 0.0 | 99 | 54 | 54.5 % | 20 |
| Greek (el + Greeklish) | 49 | 0 | 0.0 | 22 | 14 | 63.6 % | 10 |
| English | 743 | 0 | 0.0 | 77 | 40 | 51.9 % | 10 |

Trade-off (precision first, the user's main complaint): English catch 75 % → 52 %. The lost English scams are old
UK premium-rate texts that only say "call 0906…" / "text WIN to 8xxxx" — not how scams in Greece work today. Greek catch
is unchanged; no false alarm left on the test split (0 of 792, both user reports included).

| Step | false alarms / 1,000 | caught | Greek caught |
|---|---|---|---|
| v1.3.2 rules (baseline) | 5.2 | 27.3 % | 59.1 % |
| 22.4 evidence model | 0.0 | 24.2 % | 59.1 % |
| 22.6 + text model | 1.3 | 72.7 % | 63.6 % |
| 22.10 final rule | 0.0 | 54.5 % | 63.6 % |

### Final rule after the Fold check (22.11)

On the Galaxy Z Fold 3 a shortened Wordfence alert ("…blocked IP… Click here to upgrade… https://www.wordfence.com/…")
still gave 🟡, only from the model ("sure" + a link). 30 hard normal e-mails / app notices were added
(`normal-email-hard.jsonl`: security alerts, upgrade offers, newsletters of other products); one of them (a
Cloudflare certificate notice) was still flagged by the model alone. Decision: **the model never counts alone**
(it needs another sign); every false alarm found so far came from that path, and e-mails are outside its training
data. Limit chosen again out-of-fold: 0.50. Out-of-fold cost: catch 48 % → 31 % (almost all English), Greek 80 % → 76 %.

| group | normal | false alarms | per 1,000 | scams | caught | catch rate | caught 🔴 |
|---|---|---|---|---|---|---|---|
| all | 808 | 0 | 0.0 | 99 | 44 | 44.4 % | 20 |
| Greek (el + Greeklish) | 50 | 0 | 0.0 | 22 | 14 | 63.6 % | 10 |
| English | 758 | 0 | 0.0 | 77 | 30 | 39.0 % | 10 |
| e-mail | 32 | 0 | 0.0 | 6 | 0 | 0.0 % | 0 |

Summary v1.3.2 → v1.4 on the test split: false alarms 5.2 → 0 per 1,000; caught 27.3 % → 44.4 %; Greek 59.1 % → 63.6 %.

Limits of these numbers: 99 test scams and 49 Greek normal messages are few; Greek items are written by us from
public reports (not real messages). The real-phone trial (22.9) is the next measurement.

### Real-phone trial on the Fold 3 (22.9 → 22.12)

Galaxy Z Fold 3, debug build with trial mode (counts only, no text), 2026-11-14 → 2026-12-02 (18 days of normal use).
Read over the cable from `files/trial.json`.

| channel | checked | 🟡 | 🔴 |
|---|---|---|---|
| chat | 388 | 0 | 1 |
| e-mail | 341 | 4 | 0 |
| SMS | 29 | 0 | 0 |
| **all** | **758** | **4** | **1** |

The user looked at each alert by its time (2026-12-02): **all 5 were false alarms, no scam arrived** in the 18 days.
- 4 × 🟡 e-mail, only `TEXT_PATTERN_COURIER`: real delivery e-mails (shop orders, courier updates). The courier
  rule fired on any delivery word plus "ενημέρωση", "διεύθυνση", "κόστος", "επιβεβαίωση" (EN: "confirm", "update",
  "address"), and an everyday request ("επικοινωνήστε") or a link was enough for 🟡.
- 1 × 🔴 chat, `TEXT_PATTERN_BANK` + `TEXT_MODEL`: a Nova (internet provider) payment reminder. "λογαριασμός" is
  both a bank account and a bill; "αναστολή των υπηρεσιών" (services suspended if unpaid) counted as a bank lock.

Rate on the phone: 5 false alarms / 758 = 6.6 per 1,000 (the test split said 0 per 1,000: e-mail and company
notices were under-represented). The texts were never stored, so 12 messages in the same formats were written by
us (`fold-trial.jsonl`, made-up details, always test); the old rules flag 4 of them, matching the trial.

Changes (22.12):
- Courier rule (EL + EN) needs a request to pay (imperative, fees, customs duties) or to fix / confirm the address
  or details. Status words ("ενημέρωση αποστολής", "διεύθυνση παράδοσης", "κόστος αποστολής: 0€") no longer count.
- Bank-lock rule: "επιβεβαίωση/επαλήθευση" count only as requests ("επιβεβαιώστε"); "ακυρώ-" only as "was cancelled";
  "αναστολή/απενεργοποίηση" not when followed by services / connection / line (bill reminders).
- Sender name: whole words in two alphabets ("ΕΛΤΑ Courier") are a real company name, not a look-alike (it gave 🔴
  in the new tests). Mixing inside a word ("ΕLΤA", "Ε1ΤΑ") is still a trick.
- Pattern regexes use `\p{L}` (Java `\w` does not match Greek letters).

| group | normal | false alarms | per 1,000 | scams | caught | catch rate | caught 🔴 |
|---|---|---|---|---|---|---|---|
| all | 820 | 0 | 0.0 | 99 | 44 | 44.4 % | 20 |
| Greek (el + Greeklish) | 59 | 0 | 0.0 | 22 | 14 | 63.6 % | 10 |

One Greek customs scam ("…μέχρι να πληρωθούν οι δασμοί…") was lost by the first version of the courier change;
"δασμ" and "πληρωθεί/πληρωθούν" were added and it is caught again. No real scam was seen on the phone, so the
catch side is still measured only on public and written sets.
