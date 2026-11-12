"""Builds the QA checklist page (HTML) from docs/qa/test-plan.md.

The page is published as a claude.ai Artifact. Test results are not in the page:
they live in the Artifact's database (runs/<runId>/results/<testId>).
Run:  python tools/qa-page.py <out.html>
"""
import html
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PLAN = ROOT / "docs" / "qa" / "test-plan.md"
TEMPLATE = Path(__file__).resolve().parent / "qa-page.template.html"

# Section A has no priority column: these are must-pass (P1), the rest P2.
A_P1 = {"A1", "A4", "A5", "A6", "A8", "A9", "A12", "A20", "A21", "A23", "A28", "A29", "A30",
        "A33", "A34", "A39", "A40", "A43", "A44", "A46"}


def inline(text: str) -> str:
    """Markdown inline: `code`, **bold**, *italic*. Escapes HTML first."""
    parts = re.split(r"(`[^`]+`)", text)
    out = []
    for p in parts:
        if p.startswith("`") and p.endswith("`") and len(p) > 1:
            out.append("<code>" + html.escape(p[1:-1]) + "</code>")
        else:
            e = html.escape(p)
            e = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", e)
            e = re.sub(r"(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])", r"<em>\1</em>", e)
            out.append(e)
    return "".join(out)


def cells(line: str) -> list[str]:
    inner = line.strip().strip("|")
    # split on pipes that are not inside backticks
    res, cur, tick = [], "", False
    for ch in inner:
        if ch == "`":
            tick = not tick
        if ch == "|" and not tick:
            res.append(cur.strip())
            cur = ""
        else:
            cur += ch
    res.append(cur.strip())
    return res


def md_block(lines: list[str]) -> str:
    """Small Markdown → HTML for prose: paragraphs, lists, tables, ### headings."""
    out, i = [], 0
    while i < len(lines):
        line = lines[i]
        s = line.strip()
        if not s:
            i += 1
            continue
        if s.startswith("### "):
            out.append("<h4>" + inline(s[4:]) + "</h4>")
            i += 1
        elif s.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].strip().startswith("|"):
                rows.append(cells(lines[i]))
                i += 1
            head, body = rows[0], [r for r in rows[2:]]
            t = ["<div class=\"tablewrap\"><table><thead><tr>"]
            t += ["<th>" + inline(c) + "</th>" for c in head]
            t.append("</tr></thead><tbody>")
            for r in body:
                t.append("<tr>" + "".join("<td>" + inline(c) + "</td>" for c in r) + "</tr>")
            t.append("</tbody></table></div>")
            out.append("".join(t))
        elif re.match(r"^(- |\d+\. )", s):
            ordered = bool(re.match(r"^\d+\. ", s))
            items = []
            while i < len(lines) and re.match(r"^\s*(- |\d+\. )", lines[i]):
                item = re.sub(r"^\s*(- |\d+\. )", "", lines[i])
                indent = len(lines[i]) - len(lines[i].lstrip())
                if indent >= 2 and items:
                    items[-1] += "<br>" + inline(item)
                else:
                    items.append(inline(item))
                i += 1
            tag = "ol" if ordered else "ul"
            out.append(f"<{tag}>" + "".join("<li>" + it + "</li>" for it in items) + f"</{tag}>")
        else:
            para = []
            while i < len(lines) and lines[i].strip() and not re.match(r"^\s*(\||- |\d+\. |### )", lines[i]):
                para.append(lines[i].strip())
                i += 1
            out.append("<p>" + inline(" ".join(para)) + "</p>")
    return "".join(out)


def qr_payload(case_cols: dict) -> str | None:
    """Text worth showing as a QR code: the first `code` in the input / QR / steps column."""
    for key in ("QR content", "Input", "Text"):
        v = case_cols.get(key)
        if v:
            m = re.search(r"`([^`]+)`", v)
            if m and not m.group(1).startswith("adb "):
                return m.group(1)
    return None


def parse():
    text = PLAN.read_text(encoding="utf-8")
    title_line, body = text.split("\n", 1)
    parts = re.split(r"^## ", body, flags=re.M)
    preface = parts[0]
    sections = []
    for part in parts[1:]:
        head, rest = part.split("\n", 1)
        lines = rest.split("\n")
        sec = {"title": head.strip(), "intro": [], "groups": [], "info": ""}
        m = re.match(r"^([A-N]|\d+)\.\s+(.*)$", sec["title"])
        if m:
            sec["key"], sec["name"] = m.group(1), m.group(2)
        else:
            sec["key"] = "gaps" if sec["title"].startswith("Known gaps") else "auto"
            sec["name"] = sec["title"]
        # Section names without code paths: "App check (`feature/...`)" -> "App check"
        sec["name"] = re.sub(r"\s*\(`[^`]*`\)", "", sec["name"]).replace("`", "").strip()
        group = None
        note = []
        in_how = False
        i = 0
        while i < len(lines):
            line = lines[i]
            if line.startswith("### "):
                heading = line[4:].strip()
                if heading.startswith("How Lelaps decides"):
                    in_how = True  # explanation: goes to the section intro, not to a test group
                    group = None
                else:
                    in_how = False
                    group = {"title": heading, "note": "", "cases": []}
                note = []
                i += 1
                continue
            if line.strip().startswith("| ID |"):
                header = cells(line)
                i += 2
                if group is None:
                    group = {"title": "", "note": "", "cases": []}
                    if in_how:
                        sec["intro"].extend(note)
                        note = []
                        in_how = False
                group["note"] = md_block(note)
                note = []
                while i < len(lines) and lines[i].strip().startswith("|"):
                    row = cells(lines[i])
                    cols = dict(zip(header, row))
                    cid = cols.get("ID", "").strip()
                    pri = cols.get("Pri") or ("P1" if sec["key"] == "1" else ("P1" if cid in A_P1 else "P2"))
                    shown = [(k, inline(v)) for k, v in cols.items() if k not in ("ID", "Pri")]
                    case = {"id": cid, "pri": pri, "cols": shown, "qr": qr_payload(cols)}
                    if sec["key"] == "A" and group and group["title"].startswith("Test cases — QR"):
                        case["qrSection"] = True
                    group["cases"].append(case)
                    i += 1
                sec["groups"].append(group)
                group = {"title": "", "note": "", "cases": []}
                continue
            if group is None or in_how:
                sec["intro"].append(line)
            else:
                note.append(line)
            i += 1
        sec["groups"] = [g for g in sec["groups"] if g["cases"]]
        sec["how"] = any("decides" in x for x in sec["intro"]) or sec["key"] in ("A", "B", "D", "G")
        sec["introHtml"] = md_block(sec["intro"])
        del sec["intro"]
        sections.append(sec)
    meta = {"title": title_line.lstrip("# ").strip(), "prefaceHtml": md_block(preface.split("\n"))}
    return meta, sections


def main():
    out = Path(sys.argv[1])
    meta, sections = parse()
    data = {"meta": meta, "sections": sections}
    tpl = TEMPLATE.read_text(encoding="utf-8")
    payload = json.dumps(data, ensure_ascii=False).replace("</", "<\\/")
    out.write_text(tpl.replace("/*__QA_DATA__*/null", payload), encoding="utf-8")
    n = sum(len(g["cases"]) for s in sections for g in s["groups"])
    print(f"{out}: {len(sections)} sections, {n} tests")


if __name__ == "__main__":
    main()
