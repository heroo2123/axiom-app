"""python3 report.py DIR: all report.json below DIR in one readable page, REPORT.md."""
import collections
import json
import sys
from pathlib import Path

d = Path(sys.argv[1])
out = ["# The app on the emulator", ""]
app = next(d.glob("*/app.txt"), None) or next(d.glob("app.txt"), None)
out += [f"Built from: `{app.read_text().strip()}`", ""] if app else []
for x in sorted(p for p in d.iterdir() if p.is_dir() and not (p / "report.json").exists()):
    out += [f"## {x.name}", "Did not run. The end of its log:", "```", (x / "log.txt").read_text(errors="replace")[-3000:] if (x / "log.txt").exists() else "no log", "```", ""]
for f in sorted(d.rglob("report.json")):
    r = json.loads(f.read_text())
    out += [f"## {r['name']}", f"Android {r['android']}, {r['screen']}, {r['minutes']} minutes. Crashes: {len(r.get('crash', []))}, freezes: {len(r.get('freeze', []))}."]
    out += [f"- Android's own window ({x['package']}): {' / '.join(x['words'])[:600]}; {x['did']} {x['file']}" for x in r.get("system", [])]
    if r.get("broke"):
        out += ["The walk itself broke off:", "```", r["broke"], "```"]
    for c in r.get("crash", []) + r.get("freeze", []):
        out += ["```", c, "```"]
    if r["mode"] == "walk" and "pages" in r:
        all_ = collections.defaultdict(list)
        for p in r["pages"]:
            for x in p["problems"]:
                all_[x].append(p["n"])
        out += [f"{len(r['pages'])} pictures, {sum(bool(p['problems']) for p in r['pages'])} with a finding, {len(r['not reached'])} touches not reached, {r['from the start again']} times from the start.", ""]
        out += [f"- {x} (picture {', '.join(map(str, n[:6]))}{' …' if len(n) > 6 else ''})" for x, n in sorted(all_.items())[:400]]
        out += ["", "Not reached:"] + [f"- {' > '.join(x)[:160]}" for x in r["not reached"][:200]] if r["not reached"] else []
    if r["mode"] == "life" and "rows" in r:
        for x in r["rows"]:
            out += [f"- {'ok' if x['ok'] else 'FAILED'}: {x['name']}: {x['note']} ({x['file']})"] + [f"```\n{c}\n```" for c in x["crash"] + x["freeze"]]
    if r["mode"] == "monkey" and "events" in r:
        out += [f"Seed {r['seed']}: {r['events']} random touches."]
    out.append("")
(d / "REPORT.md").write_text("\n".join(out))
