"""Copies the premium-rate prefixes of every country pack (packs/src and packs/drafts) into packs/src/global.json.

A call from a premium-rate number abroad is dangerous in every country, so the global pack keeps all of them.
Run after changing a country pack's premiumPrefixes, then tools/sign-packs.sh. PackValidatorTest checks it.

    python -I tools/region-drafts/premium.py [--version YYYYMMDDNN]
"""
import argparse
import datetime
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
GLOBAL = ROOT / "packs" / "src" / "global.json"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--version", type=int, help="new global pack version (default: today + 01 when changed)")
    args = ap.parse_args()

    prefixes = set()
    for folder in ("src", "drafts"):
        for f in sorted((ROOT / "packs" / folder).glob("region-*.json")):
            prefixes.update(json.loads(f.read_text(encoding="utf-8")).get("premiumPrefixes", []))

    pack = json.loads(GLOBAL.read_text(encoding="utf-8"))
    new = sorted(prefixes)
    if pack.get("premiumPrefixes") == new and not args.version:
        print("global.json already up to date")
        return 0

    # Keep the field next to the other calling-code list.
    out = {}
    for key, value in pack.items():
        if key == "premiumPrefixes":
            continue
        out[key] = value
        if key == "wangiriCallingCodes":
            out["premiumPrefixes"] = new
    out.setdefault("premiumPrefixes", new)
    today = datetime.date.today()
    out["version"] = args.version or int(today.strftime("%Y%m%d") + "01")
    out["issuedAt"] = today.isoformat()
    GLOBAL.write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"global.json: {len(new)} premium prefixes, version {out['version']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
