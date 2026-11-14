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
