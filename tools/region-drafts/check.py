"""Checks country packs against their sources (run after every change to a pack).

Usage: python -I tools/region-drafts/check.py [CC ...]   (no args = every country with a sources file)

A pack is packs/src/region-<cc>.json (published) or packs/drafts/region-<cc>.json (not published) plus
packs/sources/<cc>.json, which gives an official https page for every fact a user may act on:
  {
    "country": "DE",
    "brands":   {"<brand name>": {"phone": "https://...", "domains": "https://..."}},
    "bankApps": {"<package>": "https://play.google.com/store/apps/details?id=<package>"},
    "contacts": {"police": "https://...", "cyberCrime": "https://...", "consumer": "...", "dataProtection": "..."},
    "premiumPrefixes": "https://...",
    "noCallRegister": "https://...",
    "notes": ["anything the reviewer should know"]
  }
Only packs/src/region-*.json is published (the daily build signs it); drafts never are.
"""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DRAFTS = os.path.join(ROOT, "packs", "drafts")
PUBLISHED = os.path.join(ROOT, "packs", "src")
SOURCES = os.path.join(ROOT, "packs", "sources")


def pack_path(cc):
    """A country pack: a draft (packs/drafts) or published (packs/src)."""
    draft = os.path.join(DRAFTS, f"region-{cc.lower()}.json")
    return draft if os.path.exists(draft) else os.path.join(PUBLISHED, f"region-{cc.lower()}.json")


def countries():
    """Countries with a sources file (all but Greece, which was checked by hand before this tool)."""
    return sorted(f[:-len(".json")] for f in os.listdir(SOURCES) if f.endswith(".json"))

E164_PREFIX = re.compile(r"^\+[1-9][0-9]{1,14}$")
DOMAIN = re.compile(r"^([a-z0-9-]+\.)+[a-z]{2,}$")
PHONE = re.compile(r"^\+?[0-9]+( [0-9]+)*$")
PACKAGE = re.compile(r"^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$")
CATEGORIES = {"courier", "bank", "gov_tax", "utility", "family_new_number", "prize", "investment", "urgency",
              "payment_method"}
CALLING = {
    "AT": "+43", "BE": "+32", "BG": "+359", "CY": "+357", "CZ": "+420", "DE": "+49", "DK": "+45", "EE": "+372",
    "ES": "+34", "FI": "+358", "FR": "+33", "GB": "+44", "GR": "+30", "HR": "+385", "HU": "+36", "IE": "+353",
    "IT": "+39", "LT": "+370", "LU": "+352", "LV": "+371", "MT": "+356", "NL": "+31", "PL": "+48", "PT": "+351",
    "RO": "+40", "SE": "+46", "SI": "+386", "SK": "+421",
}


def https(url):
    return isinstance(url, str) and url.startswith("https://")


def text_map(m, where, problems):
    if not isinstance(m, dict) or not m.get("en") or not m.get("el"):
        problems.append(f"{where}: needs English (en) and Greek (el) text")


def check(cc):
    problems = []
    path = pack_path(cc)
    spath = os.path.join(SOURCES, f"{cc.lower()}.json")
    try:
        pack = json.load(open(path, encoding="utf-8"))
    except (OSError, ValueError) as e:
        return [f"pack unreadable: {e}"]
    try:
        src = json.load(open(spath, encoding="utf-8"))
    except (OSError, ValueError) as e:
        return [f"sources unreadable: {e}"]

    if pack.get("type") != "region" or pack.get("schema") != 1:
        problems.append("type must be region, schema 1")
    if pack.get("country") != cc.upper():
        problems.append("country does not match file name")
    if pack.get("callingCode") != CALLING.get(cc.upper()):
        problems.append(f"callingCode must be {CALLING.get(cc.upper())}")
    if not re.fullmatch(r"20\d{8}", str(pack.get("version", ""))):
        problems.append("version must look like 2026121401")
    for p in pack.get("premiumPrefixes", []):
        if not E164_PREFIX.match(p) or not p.startswith(pack.get("callingCode", "?")):
            problems.append(f"bad premium prefix {p}")
    if pack.get("premiumPrefixes") and not https(src.get("premiumPrefixes")):
        problems.append("premium prefixes need a source")

    ids = set()
    for pat in pack.get("scamPatterns", []):
        pid = pat.get("id", "?")
        if pid in ids:
            problems.append(f"duplicate pattern id {pid}")
        ids.add(pid)
        if not pid.startswith(cc.lower() + "-"):
            problems.append(f"{pid}: id must start with '{cc.lower()}-'")
        if pat.get("category") not in CATEGORIES:
            problems.append(f"{pid}: bad category {pat.get('category')}")
        if pat.get("weight", 1) not in (1, 2, 3):
            problems.append(f"{pid}: weight must be 1, 2 or 3")
        if not pat.get("all") and not pat.get("any"):
            problems.append(f"{pid}: needs 'all' or 'any'")
        for rx in pat.get("all", []) + pat.get("any", []):
            if rx != rx.lower():
                problems.append(f"{pid}: write patterns in lower case: {rx}")
            if any(ord(ch) > 127 and ch.isalpha() and ch != ch.lower() for ch in rx):
                problems.append(f"{pid}: upper-case letter in {rx}")
            try:
                re.compile(rx)
            except re.error as e:
                problems.append(f"{pid}: bad regex {rx}: {e}")

    names = set()
    for b in pack.get("brands", []):
        name = b.get("name", "?")
        names.add(name)
        if not b.get("domains"):
            problems.append(f"{name}: no domains")
        for d in b.get("domains", []):
            if not DOMAIN.match(d):
                problems.append(f"{name}: bad domain {d}")
        for k in b.get("keywords", []):
            if k != k.lower():
                problems.append(f"{name}: keyword must be lower case: {k}")
        if b.get("phone") is not None:
            ph = b["phone"]
            if not PHONE.match(ph) or sum(c.isdigit() for c in ph) < 4:
                problems.append(f"{name}: bad phone {ph}")
            if not https(src.get("brands", {}).get(name, {}).get("phone")):
                problems.append(f"{name}: phone needs a source page")
        for c in b.get("ibanCountries", []):
            if not re.fullmatch(r"[A-Z]{2}", c):
                problems.append(f"{name}: bad bank account country {c}")
    for name in src.get("brands", {}):
        if name not in names:
            problems.append(f"sources name a brand that is not in the pack: {name}")

    for app in pack.get("bankApps", []):
        if not PACKAGE.match(app):
            problems.append(f"bad bank app package {app}")
        if not https(src.get("bankApps", {}).get(app)):
            problems.append(f"bank app {app} needs a source page")

    contacts = pack.get("contacts", {})
    police = contacts.get("police")
    if not police or not police.get("phone"):
        problems.append("police phone missing")
    for key, c in contacts.items():
        text_map(c.get("name"), f"contacts.{key}.name", problems)
        if c.get("phone") and not PHONE.match(c["phone"]):
            problems.append(f"contacts.{key}: bad phone {c['phone']}")
        for field in ("url",):
            if c.get(field) and not https(c[field]):
                problems.append(f"contacts.{key}.{field} must be https")
        if not https(src.get("contacts", {}).get(key)):
            problems.append(f"contacts.{key} needs a source page")

    reg = pack.get("noCallRegister")
    if reg:
        text_map(reg.get("name"), "noCallRegister.name", problems)
        steps = reg.get("steps", {})
        if not steps.get("en") or not steps.get("el"):
            problems.append("noCallRegister.steps needs en and el")
        if not https(src.get("noCallRegister")):
            problems.append("noCallRegister needs a source page")
    if pack.get("news"):
        problems.append("news must be empty in a draft")
    return problems


def main():
    codes = sys.argv[1:] or countries()
    bad = 0
    for cc in codes:
        problems = check(cc)
        print(f"{cc.upper()}: {'OK' if not problems else str(len(problems)) + ' problem(s)'}")
        for p in problems:
            print("   -", p)
        bad += bool(problems)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
