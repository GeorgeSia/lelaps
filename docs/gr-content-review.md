# Greek content: items for a human check (Phase 10)

Lelaps uses these facts in alerts and help screens. A mistake here can send a user to the wrong number. Please check each item and tick it.

Source file: `packs/src/region-gr.json`. After changes run `tools/sign-packs.sh`.

## 10.1 Premium-rate prefixes
- [ ] `+30901` (premium-rate services) — check in the EETT numbering plan.
- [ ] `+30909` (adult / premium) — check in the EETT numbering plan.
- [ ] Any other Greek prefix that costs a lot when called back? (e.g. 896, 8xx shared-cost ranges are usually NOT scams — do not add them.)

## 10.2 Scam message patterns
- Current test set: 27 scam texts (19 Greek, 8 English) and 18 normal texts, all correct (`core/text/src/test/.../TextRulesTest.kt`).
- [ ] Add at least 20 real Greek scam SMS / WhatsApp texts you or others received (remove names and numbers). Real texts make the patterns much better.
- [ ] Check that the 18 normal texts are typical messages for Greek users.

## 10.3 Bank apps, brands, contacts
Bank apps (found on Google Play GR, 2026-11-10):

| Bank | Package | Check |
|---|---|---|
| Eurobank | `com.EurobankEFG`, `com.EurobankBusiness` | [ ] |
| National Bank (NBG) | `mbanking.NBG`, `gr.nbg.corporatemb`, `gr.nbg.iauth` | [ ] |
| Piraeus (winbank) | `gr.winbank.mobile.redesign`, `gr.winbank.mobile` | [ ] |
| Alpha Bank | `gr.alpha.mbanking`, `com.mobileloft.alpha.droid`, `gr.alpha.corporatebanking` | [ ] |
| Optima bank | `gr.optimabank.mobile` | [ ] |
| CrediaBank (former Attica Bank?) | `eu.afse.omnia.attica` | [ ] Is Attica Bank now CrediaBank? If yes, update the brand and its domain. |
| Revolut | `com.revolut.revolut` | [ ] |

Contacts:
- [ ] Police: `100`
- [ ] Cyber Crime Division: phone `11188`, email `ccu@cybercrimeunit.gov.gr`
- [ ] Consumer helpline: `1520`
- [ ] Data Protection Authority: `https://www.dpa.gr`

No-call register:
- [ ] Article 11 register (Law 3471/2006): steps and the "30 days" rule.

Brand domains (lookalike check): see `brands` in the pack.
- [ ] Each domain is the real, current domain of that company.

## 10.4 Greek UI text
- [ ] A native speaker reads all `values-el/strings.xml` files (one per module) for clear, simple Greek.
- [ ] Words like "ιχνηλάτες" (trackers), "πρόσβαση χρήσης" (usage access) match what Greek Android phones show.
- [x] Battery guide, Samsung: menu names checked on the Greek Fold 3 (One UI) and corrected (2026-11-13).
- [ ] Battery guide, other makers (`battery_steps_xiaomi`, `_huawei`, `_oppo`, `_vivo`, `_other`): menu names must match the Greek phone menus, e.g. Xiaomi "Εξοικονόμηση μπαταρίας → Χωρίς περιορισμούς", "Αυτόματη εκκίνηση". Check on a Greek Xiaomi or Pixel if one is available.
