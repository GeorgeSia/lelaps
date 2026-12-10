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

## 23.5 Official company numbers ("Call the real number", Phase 23)
A risky message that names or copies one of these companies shows **"Call <company> yourself at <number>"** and a
Call button. A wrong number here would send a scam victim to the wrong place, so please check each one.
Collected on 2026-12-10, only from each company's own website. **Checked by the owner on 2026-12-10: all numbers and the GR-accounts rule are correct.**

| Company (pack name) | Number in the pack | What the line is | Source (official site) | Check |
|---|---|---|---|---|
| ΕΛΤΑ | 212 0000 800 | ΕΛΤΑ customer service from mobiles (landline: 800 11 82000), Mon–Fri 08–18 | https://e-stamp.elta.gr/ (elta.gr/contact did not load) | ✓ |
| ACS | 210 8190000 | Customer service | https://www.acscourier.net/el/exypiretisi/kentro-pliroforisis/e-klisi-courier/ | ✓ |
| Speedex | 210 3407000 | Customer service (also 801 11 000 11) | https://www.speedex.gr/content.asp?id=27 | ✓ |
| BOX NOW | 211 1005333 | Phone line, Mon–Fri 08–20, Sat 10–18 | https://track.boxnow.gr/consumer-services-map | ✓ |
| Εθνική Τράπεζα | 210 4848484 | 24/7 line, also fraud ("απάτη") | https://www.nbg.gr/el/footer/ola-osa-xreiazeste-gia-tin-asfaleia-twn-sunallagwn-sas | ✓ |
| Eurobank | 210 9555000 | EuroPhone Banking, 24/7, also suspected scams | https://www.eurobank.gr/en/contact-phone-numbers | ✓ |
| Τράπεζα Πειραιώς | 210 3288000 | All services; security issues 24h | https://www.piraeusbank.gr/en/support/contact-us | ✓ |
| Alpha Bank | 210 3260000 | Individuals, every day 08–23 (no 24h line on the page) | https://www.alpha.gr/en/personal/support-center/communication | ✓ |
| Attica Bank | 210 3669000 | atticabank.gr is gone; number from **CrediaBank** (the new name) | https://www.crediabank.com/exupiretisi/psifiaki-trapeziki/upostirixi/faqs/ | ✓ (optional later: add CrediaBank name and crediabank.com) |
| Viva Wallet | 211 7604000 | Greece support | https://www.viva.com/en-gr/resources/contact | ✓ |
| ΑΑΔΕ | 1521 | my1521, weekdays 07–20 | https://www.aade.gr/en/contact-0 | ✓ |
| e-ΕΦΚΑ | 1555 | Citizen service, 24/7 | https://www.e-efka.gov.gr/epikoinonia | ✓ |
| ΔΕΗ | 800 900 1000 | Call centre, free, 24h (**11770 is no longer listed**) | https://www.dei.gr/el/gia-to-spiti/ypostiriksi-epikoinonia/tilefoniko-kentro/ | ✓ |
| ΕΥΔΑΠ | 1022 | Customer centre, 24h (also 210 2144444) | https://www.eydap.gr/CustomerService/CustomerContactOffice/ | ✓ |
| Cosmote | 13888 | Customer service; **Cosmote is now Telekom** (cosmote.gr → telekom.gr) | https://www.telekom.gr/new-era/index.html | ✓ (optional later: add Telekom name and telekom.gr) |
| Vodafone | 13830 | Consumer service | https://www.vodafone.gr/en/epikoinonia | ✓ |
| Nova | 13800 | Customer service (old 13831 only on an outdated page) | https://nova.gr/eksipiretisi-pelatwn/epikoinonia | ✓ |

Not set (no "Call" button; the alert keeps its normal action):
- [ ] **Γενική Ταχυδρομική**: site shows (+30) 210 4851100 on https://taxydromiki.com/en/our-company/epikoinonia/, but it is not clear if taxydromiki.com or taxydromiki.gr is the main site. Confirm, then add.
- **gov.gr**: no general phone line (support is the online form at support.gov.gr).
- **Skroutz**: no phone line (forms and chat only).

### Bank accounts (IBAN) — assumption to confirm
These companies are marked "paid only into Greek accounts" (`ibanCountries: ["GR"]`). A message that names one of
them and asks for payment to a foreign account (LT…, IE…) is 🔴. None of the sites says this in so many words; it is
how Greek banks, couriers, utilities, telecoms and public bodies work today.
- [x] ΕΛΤΑ, ACS, Γενική Ταχυδρομική, Speedex, BOX NOW, Εθνική, Eurobank, Πειραιώς, Alpha, Attica, ΑΑΔΕ, gov.gr,
  e-ΕΦΚΑ, ΔΕΗ, ΕΥΔΑΠ, Cosmote, Vodafone, Nova are paid only into GR accounts. (Not marked: Viva Wallet, Skroutz.)
