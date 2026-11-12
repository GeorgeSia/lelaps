# Shared number list ("Protect the community") — GDPR note for legal review

Status: draft by the developer for a lawyer to check before the server goes live (Phase 19a). Not legal advice.

## 1. What the feature does
- A Lelaps user who received an unwanted call can tap **"Protect the community"** and choose a reason:
  scam, advertising/sales, a company (optional name), other unwanted call.
- The phone sends the report to the Lelaps server (EU host). When enough **different phones** report the same
  number (3 for scam, 5 for any reason) within one year, the number goes on a public list that all Lelaps phones
  download daily. Phones check incoming calls against the list **on the phone**; incoming numbers are never sent.
- Entries leave the list **1 year after the last report**. The operator can remove a number at once and block it
  from being listed again.

## 2. Personal data involved
| Data | Whose | Where | How long |
|---|---|---|---|
| Reported phone number | The **caller** (may be a private person, a business line, or a number faked by a scammer) | Server database + public lists on all phones | Until 1 year after the last report |
| Reason, company name (optional, free text moderated before shown) | About the caller | Server + lists (name only after approval) | Same |
| Random app ID, stored only as a keyed code (HMAC with a server secret) | The **reporter** (pseudonymous) | Server database | With the report (max 1 year) |
| Reporter's country (2 letters) | Reporter | Server database | With the report |
| IP address | Reporter | Seen by the server for the connection only; **not logged** (no access logs) | Not stored |
| Play Integrity verdict | Reporter's device | Checked, not stored | Not stored |

Phone numbers are personal data when they relate to an identifiable natural person. The list is public
(any Lelaps phone can read it), so it is treated as **published** data; hashing does not help because the app
is open source and phone numbers can be guessed.

## 3. Proposed legal basis
- **Art. 6(1)(f) legitimate interest**: protecting users from fraud and unwanted calls (Recital 47 names fraud
  prevention as a legitimate interest). Balancing test points:
  - Narrow purpose; minimum data (number + reason, no caller name unless a company name is approved).
  - Threshold of several independent reports; Play Integrity against fake reports; daily limit per phone.
  - Limited time (1 year after the last report); fast removal on request; protected numbers (emergency, short numbers).
  - Expected effect on a listed person: their call shows a warning or is blocked on Lelaps phones only.
- Reporters: Art. 6(1)(a) consent — each report is an explicit tap with a clear text of what is sent.
- Questions for the lawyer: is a **DPIA** needed (Art. 35: public list, possible innocent spoofed numbers)?
  Is legitimate interest enough in Greece (Law 4624/2019, Hellenic DPA practice on caller-ID / spam apps)?
  Is the ePrivacy Directive (Art. 12 directories) relevant? Is Art. 9/10 data ever involved (no, by design)?

## 4. Rights of listed people
- **Information (Art. 14)**: public page (e.g. lelaps.eu/numbers) explaining the list, criteria, retention,
  how to object.
- **Objection / erasure (Art. 17, 21)**: removal request by email/web form → operator runs
  `admin.sh remove <number>`; reports deleted and the number protected. Target: within 72 hours.
  Open point: how to verify the requester owns the number without collecting more data (e.g. a call-back or SMS code).
- **Access (Art. 15)**: operator can tell whether a number is listed and with which reason and report count.

## 5. Technical and organisational measures
- EU server, HTTPS only, admin endpoints not reachable from the internet, secrets outside git.
- No request or access logs; app logs contain no numbers.
- Reporter app IDs stored only as HMAC codes; reports purged after 1 year.
- Signed lists (Ed25519) so phones accept only lists from Lelaps.
- Typed company names shown only after manual approval (no defamation or personal names).

## 6. Before launch (checklist)
- [ ] Lawyer review of this note; DPIA if advised.
- [ ] Privacy policy updated (draft section added in `docs/privacy-policy.md`).
- [ ] Public "numbers on the list" information page + removal contact.
- [ ] Google Play Data safety form: "Phone number (of others)" and "App ID" collected, optional, not shared, fraud prevention.
- [ ] Records of processing (Art. 30).
