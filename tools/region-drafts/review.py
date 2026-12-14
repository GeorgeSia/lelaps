"""Writes a checklist per draft country for a human review: docs/review/<cc>.md (local only, not in git).

Usage: python -I tools/region-drafts/review.py [CC ...]   (no args = every draft)
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DRAFTS = os.path.join(ROOT, "packs", "drafts")
OUT = os.path.join(ROOT, "docs", "review")


def link(url):
    return f"[source]({url})" if url else "**no source**"


def write(cc):
    pack = json.load(open(os.path.join(DRAFTS, f"region-{cc}.json"), encoding="utf-8"))
    src = json.load(open(os.path.join(DRAFTS, "sources", f"{cc}.json"), encoding="utf-8"))
    c = pack["country"]
    lines = [
        f"# {c}: items to check before publishing",
        "",
        "Tick each item after you open the source and see the same fact on the official page.",
        f"When everything is ticked: move `packs/drafts/region-{cc}.json` to `packs/src/` (the daily build then",
        "signs and publishes it). A wrong phone number can send a victim to a scammer, so when in doubt delete it.",
        "",
        f"Calling code `{pack['callingCode']}` · languages {', '.join(pack.get('languages', []))}",
        "",
        "## Premium-rate prefixes",
    ]
    lines += [f"- [ ] `{p}` {link(src.get('premiumPrefixes'))}" for p in pack.get("premiumPrefixes", [])] or ["- none"]
    lines += ["", "## Contacts"]
    for key, ct in pack.get("contacts", {}).items():
        facts = " · ".join(x for x in [ct.get("phone"), ct.get("url"), ct.get("email")] if x)
        lines.append(f"- [ ] **{key}**: {ct['name'].get('en')} — {facts} {link(src.get('contacts', {}).get(key))}")
    reg = pack.get("noCallRegister")
    lines += ["", "## No-call register"]
    if reg:
        lines.append(f"- [ ] {reg['name'].get('en')} — {reg.get('url', '')} {link(src.get('noCallRegister'))}")
        lines += [f"  - {s}" for s in reg["steps"].get("en", [])]
    else:
        lines.append("- none in this pack")
    lines += ["", "## Company phone numbers (shown on a \"Call\" button)"]
    phones = [b for b in pack.get("brands", []) if b.get("phone")]
    for b in phones:
        lines.append(f"- [ ] **{b['name']}**: `{b['phone']}` {link(src.get('brands', {}).get(b['name'], {}).get('phone'))}")
    if not phones:
        lines.append("- none")
    lines += ["", "## Brands (domains used to spot fake websites)"]
    for b in pack.get("brands", []):
        lines.append(f"- [ ] {b['name']}: {', '.join(b['domains'])}")
    lines += ["", "## Bank apps"]
    lines += [f"- [ ] `{a}` {link(src.get('bankApps', {}).get(a))}" for a in pack.get("bankApps", [])] or ["- none"]
    lines += ["", "## Scam message patterns", "Check that each would match real scam texts and not normal messages.", ""]
    for p in pack.get("scamPatterns", []):
        rules = []
        if p.get("all"):
            rules.append("all of: " + " · ".join(f"`{r}`" for r in p["all"]))
        if p.get("any"):
            rules.append("any of: " + " · ".join(f"`{r}`" for r in p["any"]))
        lines.append(f"- [ ] `{p['id']}` ({p['category']}, weight {p.get('weight', 1)}): " + "; ".join(rules))
    lines += ["", "## Companies offered when reporting a call", ", ".join(pack.get("companies", [])) or "none"]
    notes = src.get("notes", [])
    if notes:
        lines += ["", "## Notes from the research"] + [f"- {n}" for n in notes]
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, f"{cc}.md"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    return len(phones)


def main():
    codes = [c.lower() for c in sys.argv[1:]] or sorted(
        f[len("region-"):-len(".json")] for f in os.listdir(DRAFTS) if f.startswith("region-") and f.endswith(".json")
    )
    for cc in codes:
        n = write(cc)
        print(f"docs/review/{cc}.md ({n} phone numbers to check)")


if __name__ == "__main__":
    main()
