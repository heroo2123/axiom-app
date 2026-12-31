"""python3 report.py DIR: all report.json below DIR in one readable page, REPORT.md."""
import collections
import json
import re
import sys
from pathlib import Path

d = Path(sys.argv[1])
out = ["# The app on the emulator", ""]
app = next(d.glob("*/app.txt"), None) or next(d.glob("app.txt"), None)
out += [f"Built from: `{app.read_text().strip()}`", ""] if app else []
# what was found, by its cause, over all runs: a cause that stands on every page is one thing to repair
runs = [json.loads(f.read_text()) for f in sorted(d.rglob("report.json"))]
gone = sorted(p.name for p in d.iterdir() if p.is_dir() and not (p / "report.json").exists())
bad = [f"- {n}: did not run" for n in gone] + [f"- {r['name']}: {x}" for r in runs for x in r.get("red", [])]
out += ["## No success", ""] + (bad or ["Everything ran to its end."]) + [""]
causes, where = collections.Counter(), collections.defaultdict(set)
for f in sorted(d.rglob("report.json")):
    r = json.loads(f.read_text())
    for p in r.get("pages", []):
        for x in p["problems"]:
            kind, _, what = x.partition(": ")
            k = (re.sub(r"[\d.]+", "N", kind), re.sub(r"[\d.,]+", "N", what)[:60])
            causes[k] += 1
            where[k].add(f"{r['name']}/{p['n']}")
if causes:
    out += ["## By cause", ""] + [f"- {n} x {a}: {b} ({', '.join(sorted(where[a, b])[:4])})" for (a, b), n in causes.most_common(120)] + [""]
for x in sorted(p for p in d.iterdir() if p.is_dir() and not (p / "report.json").exists()):
    out += [f"## {x.name}", "Did not run. The end of its log:", "```", (x / "log.txt").read_text(errors="replace")[-3000:] if (x / "log.txt").exists() else "no log", "```", ""]
for f in sorted(d.rglob("report.json")):
    r = json.loads(f.read_text())
    out += [f"## {r['name']}", f"Android {r['android']}, {r['screen']}, {r['minutes']} minutes. Crashes: {len(r.get('crash', []))}, freezes: {len(r.get('freeze', []))}."]
    out += [f"- Android's own window ({x['package']}): {' / '.join(x['words'])[:600]}; {x['did']} {x['file']}" for x in r.get("system", [])]
    if r.get("restarts") or r.get("Android fell"):
        out += [f"- Android itself, not the app: {len(r.get('restarts', []))} times something else stood in front or nothing answered, {sum(x['Android itself began anew'] for x in r.get('restarts', []))} times its system had begun anew, {sum(x['crash of the app'] for x in r.get('restarts', []))} times the app had crashed. The app was started again each time." + (f" Its first fall: `{r['Android fell'][:240]}` (android-fell.txt)" if r.get("Android fell") else "")]
    if r.get("went back out"):
        out.append(f"- The walk itself went back out of the app {len(r['went back out'])} times: {', '.join(sorted(set(r['went back out'])))[:300]}")
    if r.get("buttons not seen on"):
        out.append(f"- Note: on {r['buttons not seen on']} pictures Android's own buttons are white on a light page. The app asks for dark ones; this emulator does not give them.")
    out += [f"- Of Android: `{x.splitlines()[0][:240]}`" for x in r.get("of Android", [])[:6]]
    if r.get("broke"):
        out += ["The walk itself broke off:", "```", r["broke"], "```"]
    for c in r.get("crash", []) + r.get("freeze", []):
        out += ["```", c, "```"]
    if r["mode"] in ("walk", "first") and "pages" in r:
        all_ = collections.defaultdict(list)
        for p in r["pages"]:
            for x in p["problems"]:
                all_[x].append(p["n"])
        out += [f"{len(r['pages'])} pictures, {sum(bool(p['problems']) for p in r['pages'])} with a finding, {len(r['not reached'])} touches not reached, {r['from the start again']} times from the start.", ""]
        out += [f"- {x} (picture {', '.join(map(str, n[:6]))}{' …' if len(n) > 6 else ''})" for x, n in sorted(all_.items())[:400]]
        out += ["", "Not reached:"] + [f"- {' > '.join(x)[:160]}" for x in r["not reached"][:200]] if r["not reached"] else []
    if r["mode"] == "life" and "rows" in r:
        for x in r["rows"]:
            out += [f"- {'not proven' if x['ok'] and 'NOT PROVEN' in x['note'] else 'ok' if x['ok'] else 'FAILED'}: {x['name']}: {x['note']} ({x['file']})"] + [f"```\n{c}\n```" for c in x["crash"] + x["freeze"]]
    if r["mode"] == "monkey" and "events" in r:
        out += [f"Seed {r['seed']}: {r['events']} random touches."] + [f"- It stopped {x}" for x in r.get("stopped", [])]
    out.append("")
(d / "REPORT.md").write_text("\n".join(out))
