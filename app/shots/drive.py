"""Drives the real app on an emulator, in its made-up "look around" mode: python3 drive.py MODE NAME OUT [options]. Nothing but adb and Python; the emulator has no network.

trial   the start, three pages, one picture: does it work at all on this machine?
walk    opens everything that can be touched, takes a picture of each page, and measures the real places of texts and touches
first   the first setup and the guided start from one end to the other: every step, every thing in it, down to its last line
life    folds, turns, goes back, away and comes again, is killed, stands still, and measures the start and the scrolling
monkey  random touches; every crash and every freeze with its trace

It writes OUT/NAME/report.json and pictures. A page is known by its header, its sign and its words; it is found again by the touches that led to it.
"""
import argparse
import json
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

APP = "axiom.lite.app"
SIZE = {"closed": (904, 2316), "open": (1812, 2176)}
DPI = 420
K = DPI / 160
LOOKS = ("Dark", "Light", "Like the phone")      # not touched on the walk: it would change the look half-way
SIGNS = ["Home", "Trades", "Agent", "Money", "Settings"]
MADE = "Made-up numbers"      # stands above the title of every page while no Axiom is connected
AROUND = "Look around with made-up numbers"
HEAD = ("Menu", "Back", "Search", "Close", "Turn sideways", "What is shown")      # what can be touched in a header
MENU = ("Menu", "Close the menu", "Settings", "Lock now", "")      # what is in the open menu besides its rows
LOOK = ("Settings", "This phone")      # where dark, light and the rest of this phone stand
DEEP = 6      # so many touches from the start; further in, the same pages come again
START = time.time()
TOLD = [0]


def adb(*a, wait=60, raw=False):
    try:
        r = subprocess.run(["adb", *a], capture_output=True, timeout=wait)
    except subprocess.TimeoutExpired:
        print("no answer:", " ".join(a)[:120], flush=True)
        return b"" if raw else ""
    if r.returncode and b"device" in r.stderr and TOLD[0] < 20:      # the emulator is gone or does not answer: that belongs into the log
        TOLD[0] += 1
        print("adb:", " ".join(a)[:60], r.stderr.decode("utf-8", "replace").strip()[:200], flush=True)
    return r.stdout if raw else r.stdout.decode("utf-8", "replace")


def sh(cmd, wait=60):
    return adb("shell", cmd, wait=wait)


class Node:
    def __init__(self, e, up=None):
        self.up, self.text, self.desc = up, e.get("text") or "", e.get("content-desc") or ""
        self.pack, self.cls = e.get("package") or "", (e.get("class") or "").split(".")[-1]
        self.scroll, self.selected, self.checkable = e.get("scrollable") == "true", "true" in (e.get("selected"), e.get("checked")), e.get("checkable") == "true"
        self.tap = e.get("clickable") == "true" or self.selected      # (what is chosen already, the sign he is at for one, Android does not name as something to touch; it is one all the same)
        self.l, self.t, self.r, self.b = (int(x) for x in re.findall(r"-?\d+", e.get("bounds") or "[0,0][0,0]")[:4])
        self.kids = [Node(k, self) for k in e if k.tag == "node"]

    def all(self):
        yield self
        for k in self.kids:
            yield from k.all()

    @property
    def label(self):
        return " | ".join(x for n in self.all() for x in (n.desc, n.text) if x)[:200]

    @property
    def cut(self):
        """It reaches the edge of what scrolls around it: a part of it is out of sight, so its size says nothing."""
        a = self.up
        while a:
            if a.scroll and (self.t <= a.t + 2 or self.b >= a.b - 2):
                return True
            a = a.up
        return False

    def half_out(self, look):
        """It reaches under the header or the signs (the last bit is glass and air), or the edge of what scrolls: what of it is out of sight Android does not name either."""
        air = 8 * K
        return self.cut or self.t <= look.head + air and self.b > look.head + 2 or self.b >= look.bar - air and self.t < look.bar - 2

    @property
    def mid(self):
        return (self.l + self.r) // 2, (self.t + self.b) // 2


def signs(nodes):
    """The row of the five signs, wherever it stands: the lowest row with at least four of them side by side. Under it there may be Android's own bar, on a large screen a high one."""
    l, best = [n for n in nodes if n.tap and n.label in SIGNS and n.b > n.t], []
    for a in l:
        row = sorted((n for n in l if abs(n.mid[1] - a.mid[1]) < 4 * K), key=lambda n: n.l)
        names = [n.label for n in row]
        if len(row) >= 4 and names == [s for s in SIGNS if s in names] and all(x.r <= y.l + 2 for x, y in zip(row, row[1:])) and (not best or row[0].t > best[0].t):
            best = row
    return best


class Look:
    """What stands on the screen now."""

    def __init__(self, xml, w, h):
        self.w, self.h, self.ok = w, h, False
        self.nodes, self.other, self.foreign, self.signs, self.words = [], "", [], [], set()
        self.head, self.bar, self.title, self.tab, self.back, self.tabs = round(60 * K), h - round(24 * K), "", "", False, False      # also a screen that cannot be read has all of these
        try:
            root = ET.fromstring(xml[xml.index("<?xml"):xml.rindex("</hierarchy>") + 12])
        except (ValueError, ET.ParseError):
            return
        all_ = [n for e in root if e.tag == "node" for n in Node(e).all()]
        self.nodes = [n for n in all_ if n.pack == APP]
        self.other = next((n.pack for n in all_ if n.pack and n.pack != APP), "") if not self.nodes else ""
        self.ok = bool(self.nodes)
        self.foreign = [n for n in all_ if n.pack != APP and (n.text or n.desc)] if self.other else []
        left = min((n for n in self.nodes if n.tap and n.label in ("Menu", "Back") and n.t < h * 0.12), key=lambda n: (n.t, n.l), default=None)      # (the open phone has a second Back, lower, over its right half)
        self.head = left.b + round(4 * K) if left else round(60 * K)      # the lower edge of the header
        self.back = left is not None and left.label == "Back"
        tabs = self.signs = signs(self.nodes)
        self.bar = min((n.t for n in tabs), default=h - round(24 * K)) - (round(5 * K) if tabs else 0)
        self.tabs = len(tabs) == len(SIGNS)
        title = [n for n in self.nodes if n.text and n.text != MADE and not n.tap and n.b <= self.head and n.t < self.head and n.l > 60 * K and n.r < w - 40 * K]
        step = next((n.desc for n in self.nodes if n.desc.startswith("Step ")), "")
        self.title = title[0].text if title and self.back else step or ("The full chart" if any(n.label == "Close" and n.tap and n.t < self.head for n in self.nodes) else "")
        self.tab = next((n.label for n in tabs if n.selected), "")
        self.words = {t for n in self.nodes for t in (n.text, n.desc) if t and n.b > self.head and n.t < self.bar and not re.fullmatch(r"[\d:]{4,8}", t)}

    def sign(self, name):
        """One of the five signs, not something else with the same name; None: they are not there now."""
        return next((n for n in self.signs if n.label == name), None)

    @property
    def key(self):
        return self.title, self.tab

    def said(self, side=False):
        """The words that stand here; [side]: only in the right half of the open phone."""
        return self.half(False) if side else self.words

    def half(self, left):
        return {t for n in self.nodes for t in (n.text, n.desc) if t and n.b > self.head and n.t < self.bar and (n.mid[0] < self.w / 2) == left and n.r - n.l < self.w * 0.6}

    def taps(self, side=False):
        """What can be touched between the header and the signs, from top to bottom, the left column first."""
        if side:
            return [n for n in self.taps() if n.mid[0] > self.w / 2 and n.label != "Back"]
        l = [n for n in self.nodes if n.tap and self.head + 4 < n.mid[1] < self.bar - 4 and n.r - n.l > 20 and not (n.r - n.l > self.w * 0.95 and n.b - n.t > self.h * 0.6)]
        return sorted(l, key=lambda n: (self.w > 1500 and n.mid[0] > self.w / 2, n.t, n.l))

    def find(self, label, again=0):
        l = [n for n in self.nodes if n.tap and n.label == label]
        return l[min(again, len(l) - 1)] if l else None

    def again(self, label, again=0):
        """The same touch, seen once more. A row that lay half under the signs gave only a part of its words the first time, and a button that says what is chosen now says another thing later."""
        n = self.find(label, again)
        if n:
            return n
        first, parts = label.split(" | ")[0].split(", now ")[0], set(label.split(" | "))
        for n in self.nodes:
            other = n.label.split(" | ")
            if n.tap and other[0].split(", now ")[0] == first and (", now " in label or parts <= set(other) or set(other) <= parts):
                return n
        return None


def places(l):
    """Everything that can be touched and where, for a failure."""
    return "touches " + ", ".join(f"{n.label[:24]!r} [{n.l},{n.t}][{n.r},{n.b}]" for n in l.nodes if n.tap)


def like(a, b):
    return len(a & b) / len(a | b) if a | b else 1.0


class Phone:
    def __init__(self, out, size):
        self.out, self.n, self.system, self.restarts, self.watch, self.dying, self.tour = out, 0, [], [], True, "", True
        self.mine, self.backs, self.strips = False, [], []      # the last thing done was the key for back; how often that led out of the app, and from where; Android's own buttons
        self.last = Look("", *SIZE[size])
        self.server = pid("system_server")
        self.turn(size)

    def turn(self, size):
        self.w, self.h = SIZE[size]
        sh(f"wm size {self.w}x{self.h}")
        time.sleep(1.5)

    def look(self, tries=4):
        for i in range(tries):
            xml = sh("uiautomator dump /sdcard/w.xml > /dev/null 2>&1 && cat /sdcard/w.xml; rm -f /sdcard/w.xml")
            self.last = Look(xml, self.w, self.h)
            if self.watch and self.last.other == "android":      # a window of Android itself, "... keeps stopping": into the report with it, and on
                self.watch = False
                self.clear()
                self.watch = True
            if self.last.ok or self.last.other and not (self.watch and "launcher" in self.last.other):
                return self.last
            time.sleep(0.7)
        return self.revive() if self.watch else self.last

    def revive(self):
        """Nothing of the app is to be seen: Android's own start screen stands there, or Android does not answer at all. Said and counted by itself, then the app is started again.
        When this program itself went back out of the app, nothing fell: that is counted apart."""
        self.watch = False
        try:
            now = pid("system_server")
            crash, anr, _ = bad(self)
            if self.mine and "launcher" in self.last.other and now == self.server and not crash:
                self.backs.append(self.where)
                print(f"WENT BACK OUT OF THE APP, from {self.where}", flush=True)
                if len(self.backs) > 25:
                    raise RuntimeError("the key for back led out of the app more than 25 times: the walk does not know where it is")
                self.start(self.tour)
                return self.look()
            self.restarts.append({"in front": self.last.other or "nothing that can be read", "words": [n.text or n.desc for n in self.last.foreign][:6], "Android itself began anew": bool(self.server and now != self.server), "crash of the app": bool(crash)})
            print("ANDROID STANDS ELSEWHERE:", json.dumps(self.restarts[-1], ensure_ascii=False), flush=True)
            if len(self.restarts) > 25:
                raise RuntimeError("Android fell over more than 25 times")
            for _ in range(40):      # after a fall it needs a minute or two
                if sh("getprop sys.boot_completed", 20).strip() == "1" and "package:" in sh(f"pm path {APP}", 20):
                    break
                time.sleep(4)
            self.server = pid("system_server")
            sh("input keyevent 82; wm dismiss-keyguard")
            self.start(self.tour)
            return self.look()
        finally:
            self.watch = True

    def tap(self, n, wait=0.55):
        if n is None:
            raise LookupError(f"nothing to touch there; in front: {self.last.other or self.last.key}")
        x, y = n.mid
        self.mine = False
        sh(f"input tap {x} {y}")
        time.sleep(wait)

    def back(self):
        self.mine, self.where = True, f"“{self.last.title}” {self.last.tab}"
        sh("input keyevent 4")
        time.sleep(0.5)

    def lanes(self, look, side=False):
        """Where a finger moves the page: [(x, upper, lower)]. It has to be put down on what scrolls: under a list there can be a button that stands still (the setup, the guide), and a finger on that moves nothing.
        The two columns of the open phone move for themselves."""
        out = []
        for x in ([self.w * 3 // 4] if side else [self.w // 4, self.w * 3 // 4] if self.w > 1500 else [self.w // 2]):
            high, low = look.head + round(40 * K), look.bar - round(30 * K)
            on = max((n for n in look.nodes if n.scroll and n.l < x < n.r and n.b - n.t > 100 * K), key=lambda n: (n.r - n.l) * (n.b - n.t), default=None)      # (a row of pictures that moves sideways is lower)
            if on:
                high, low = max(high, on.t + round(16 * K)), min(low, on.b - round(16 * K))
            out.append((x, high, low))
        return out

    def down(self, look, side=False):
        """One screen further down, slowly, so that it does not run on."""
        for x, a, b in self.lanes(look, side):
            sh(f"input swipe {x} {b} {x} {a} 900")
        time.sleep(0.5)

    def up(self, look, side=False):
        for x, a, b in self.lanes(look, side):
            sh(f"input swipe {x} {a} {x} {b} 900")
        time.sleep(0.5)

    def shot(self, name):
        self.n += 1
        f = f"{self.n:03d}-" + re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")[:48] + ".png"
        (self.out / f).write_bytes(adb("exec-out", "screencap", "-p", raw=True))
        return f

    def buttons(self):
        """Can Android's own three buttons be seen? The darkest and the lightest point of the strip they stand in: nearly the same is white on white. None: not to be read here."""
        if self.w > 1500:      # (on the open emulator Android draws a bar of its own)
            return None
        raw_ = adb("exec-out", "screencap", raw=True)
        if len(raw_) < 1000:
            return None
        w, h = int.from_bytes(raw_[:4], "little"), int.from_bytes(raw_[4:8], "little")
        head = len(raw_) - w * h * 4
        if not 0 <= head <= 64:
            return None
        light = [sum(raw_[i:i + 3]) // 3 for y in range(h - round(34 * K), h - round(10 * K), 2) for i in range(head + (y * w + w // 8) * 4, head + (y * w + w * 7 // 8) * 4, 8)]
        return min(light), max(light)

    def clear(self):
        """A window of Android itself over the app when it starts: its words and what was touched go into the report, always; then its own button."""
        for _ in range(4):
            l = self.look()
            if l.ok or not l.foreign:
                return
            if "launcher" in l.other:      # its start screen is no window over the app: the app was not there yet, or is gone
                sh(f"am start -W -n {APP}/.MainActivity")
                time.sleep(2)
                continue
            words, all_ = [n.text or n.desc for n in l.foreign], [n for n in l.foreign if n.tap]
            n = next((n for w in ("Wait", "Got it", "OK", "Continue", "Don't show again", "Close", "Close app") for n in all_ if (n.text or n.desc).lower() == w.lower()), None)
            did = f"touched “{n.text or n.desc}”" if n else "went back"
            pic = self.shot("system window") if not self.system else ""
            self.system.append({"package": l.other, "words": words[:20], "buttons": [n.text or n.desc for n in all_], "did": did, "file": pic})
            print("SYSTEM WINDOW:", json.dumps(self.system[-1], ensure_ascii=False), flush=True)
            self.tap(n, 1.5) if n else self.back()

    def start(self, tour=True, stop=True):
        self.tour, self.mine = tour, False
        if stop:
            sh(f"am force-stop {APP}")
        sh(f"am start -W -n {APP}/.MainActivity")
        time.sleep(1.6)
        self.clear()
        if tour:
            for i in range(6):
                l = self.look()
                if l.tabs:      # it is there already
                    return
                n = l.find(AROUND)
                if n and n.b < self.h - 20 * K:
                    self.tap(n, 1.6)
                    return
                if i and l.ok:      # large letters: it stands further down
                    sh(f"input swipe {self.w // 2} {self.h * 7 // 10} {self.w // 2} {self.h * 3 // 10} 500")
                time.sleep(1)


# ---------------------------------------------------------------------------------------------- the measure, on what Android itself says about the screen
def chain(n):
    while n:
        yield n
        n = n.up


def measure(l):
    """Everything in dp. Touches under 48, touches on each other, touches without a name, words outside, edges a little off, columns that are not equal."""
    out = []
    d = lambda px: round(px / K, 1)
    inside = lambda n: n.t > l.head + 2 and n.b < l.bar - 2      # what is cut by the header or the signs is not measured
    taps = [n for n in l.nodes if n.tap and not (n.r - n.l > l.w * 0.95 and n.b - n.t > l.h * 0.5)]
    for n in taps:
        if not n.label and inside(n) and not n.half_out(l):
            out.append(f"no name for TalkBack: {d(n.l)},{d(n.t)} {d(n.r - n.l)}x{d(n.b - n.t)}")
        if (inside(n) and not n.half_out(l) or n.b <= l.head and n.label in HEAD) and (d(n.r - n.l) < 47.4 or d(n.b - n.t) < 47.4):
            out.append(f"touch under 48: {d(n.r - n.l)}x{d(n.b - n.t)} {n.label[:50]}")
    for i, a in enumerate(taps):
        for b in taps[i + 1:]:
            if not (inside(a) and inside(b)) or a.half_out(l) or b.half_out(l) or any(x is b for x in a.all()) or any(x is a for x in b.all()):
                continue
            x, y = min(a.r, b.r) - max(a.l, b.l), min(a.b, b.b) - max(a.t, b.t)
            if x > 4 * K and y > 5 * K:
                out.append(f"touches on each other by {d(x)}x{d(y)}: {a.label[:30]} / {b.label[:30]}")
    if l.nodes and not l.find(AROUND) and not any(n.text == MADE for n in l.nodes):
        out.append("nothing says here that the numbers are made up")
    texts = [n for n in l.nodes if n.text and inside(n) and not n.cut]
    for n in texts:
        if n.l < -1 or n.r > l.w + 1:
            out.append(f"outside the screen: {n.text[:50]}")
        if n.r - n.l < 2 or n.b - n.t < 2:
            out.append(f"no room at all: {n.text[:50]}")
    half = [(0, l.w)] if l.w < 1500 else [(0, l.w // 2), (l.w // 2, l.w)]
    edges = []
    for a, b in half:
        col = [n for n in texts if a <= n.mid[0] < b]
        lefts = [d(n.l - a) for n in col]
        lines = [x for x in set(lefts) if lefts.count(x) >= 3]
        first = lambda n: not any(m is not n and m.r <= n.l + 2 and min(m.b, n.b) - max(m.t, n.t) > 4 for m in col)      # noqa: E731 - nothing stands left of it: numbers and signs at the right have no left edge to keep
        centred = lambda n: any(abs(n.mid[0] - x) < 6 * K for x in ((a + b) / 2, next((q.mid[0] for q in chain(n) if q.tap), n.mid[0] + 99 * K)))      # noqa: E731
        for n in col:      # a text beside a line that others stand on, but not on it
            x = d(n.l - a)
            if any(0.8 < abs(x - z) < 7 for z in lines) and not any(abs(x - z) <= 0.8 for z in lines) and first(n) and not centred(n) and not re.fullmatch(r"[\d.,:%+\-\u2212 ]+(?:[A-Z][a-z]{2})?|[A-Z0-9]{2,6}", n.text):      # (a coin's letters stand in the middle of their circle)
                out.append(f"left edge {x} beside {min(lines, key=lambda z: abs(z - x))}: {n.text[:40]}")
        rows = [n for n in taps if inside(n) and a <= n.mid[0] < b and n.r - n.l > (b - a) * 0.6]
        if rows:
            edges.append((min(d(n.l - a) for n in rows), min(d(b - n.r) for n in rows), max(d(n.r - n.l) for n in rows)))
    if len(edges) == 2 and l.tabs and abs(edges[0][2] - edges[1][2]) > 1 and abs(edges[0][2] - edges[1][2]) < 30:
        out.append(f"columns not equal: {edges[0][2]} and {edges[1][2]}")
    return out


def raw(l):
    """Every text with its box, for the check that needs the letters: is a word cut?"""
    return [[n.text, round((n.r - n.l) / K, 1), round((n.b - n.t) / K, 1)] for n in l.nodes if n.text and n.t > l.head and n.b < l.bar]


# ---------------------------------------------------------------------------------------------- walk
class Walk:
    def __init__(self, ph, minutes, part):
        self.ph, self.end, self.part = ph, START + minutes * 60, part
        self.pages, self.seen, self.known, self.left, self.read = [], set(), [], [], set()
        self.lost, self.broke, self.missed, self.over = 0, [], [], False

    def late(self):
        self.over = self.over or time.time() > self.end
        return self.over

    def reach(self, path):
        """From the very beginning along the touches that led there."""
        self.lost += 1
        self.ph.start()
        for label, again, _ in path:
            l = self.ph.look()
            for _ in range(14):
                n = l.again(label, again)
                if n and (n.t > l.head - 4 or n.b <= l.head and n.label in HEAD) and (n.mid[1] < l.bar or n in l.signs):      # (a row can lie behind Android's own buttons: a touch there leads out of the app)
                    break
                was = l.words
                self.ph.down(l)
                l = self.ph.look()
                if like(was, l.words) > 0.98:
                    return None
            else:
                return None
            self.ph.tap(n, 0.8)
        return self.ph.look()

    def note(self, l, name, path, part):
        self.read |= l.words
        self.pages.append({"n": len(self.pages) + 1, "title": l.title or l.tab or name, "part": part, "path": [p[0] for p in path], "file": self.ph.shot(name + (f"-{part}" if part else "")), "problems": measure(l), "texts": raw(l)})
        self.strip(name)
        print(f"{len(self.pages):4d} {'  ' * len(path)}{name} {part or ''}" + (f"  ! {len(self.pages[-1]['problems'])}" if self.pages[-1]["problems"] else ""), flush=True)

    def strip(self, name):
        """Android's own buttons on a light page. The app asks for dark ones; whether they come is Android's part, and this emulator does not do it. So it is a note, no finding."""
        b = self.ph.buttons()
        if b and b[1] - b[0] < 70:
            self.ph.strips.append(name)

    def show(self, l, label, again, side):
        """A touch of this page that is not in sight now: up to the top and down again, until it is."""
        ok = lambda n: n is not None and l.head - 4 < n.mid[1] < l.bar      # noqa: E731
        for way in (self.ph.up, self.ph.down):
            for _ in range(16):
                n = l.again(label, again) if l.ok else None
                if ok(n):
                    return n
                was, key = l.said(side), l.key
                way(l, side)
                l = self.ph.look()
                if not l.ok or l.key != key or like(was, l.said(side)) > 0.98:
                    break
        n = l.again(label, again) if l.ok else None
        return n if ok(n) else None

    def explore(self, path, name, tapped=True, side=False):
        """[side]: on the open phone only the right half has changed: then only what stands there is touched and moved."""
        tapped = tapped and len(path) < DEEP
        l = self.ph.look()
        if not l.ok:
            self.left.append([p[0] for p in path] + ["(nothing to be read there)"])
            return
        here = l.said(side)
        if any(k == (*l.key, side) and like(w, here) > 0.92 for k, w in self.known):
            return
        self.known.append(((*l.key, side), here))
        key, part = l.key, 0
        while not self.late():
            self.note(l, name, path, part)
            todo = [(n.label, n.t) for n in l.taps(side)] if tapped else []
            stand, moved = l, False
            count = {}
            for label, _ in todo:
                again = count.get(label, 0)
                count[label] = again + 1
                mark = (label, again if label in ("What this shows",) else 0, (name if side else l.title) if len(label) < 24 else "")
                if not label or label in LOOKS or mark in self.seen or self.late():
                    continue
                self.seen.add(mark)
                now = self.ph.last
                n = now.again(label, again) if now.ok and now.key == key else None
                if n is None or not (now.head - 4 < n.mid[1] < now.bar):
                    now = self.home_to(path, stand, part, side)
                    n = self.show(now, label, again, side) if now else None
                    now = self.ph.last
                    if n is None:
                        self.left.append([p[0] for p in path] + [label])
                        continue
                before = now.words
                self.ph.tap(n)
                new = self.ph.look()
                moved = True
                if new.other or not new.ok:
                    self.note(new, f"outside {label}", path, 0)
                    self.ph.back()
                    self.ph.look()
                    continue
                if "These numbers are made up, so nothing can be done with them. Connect your own Axiom, and its card appears here." in new.words:
                    if "sheet" not in self.seen:
                        self.seen.add("sheet")
                        self.note(new, "the sheet", path + [(label, again, 0)], 0)
                    c = new.find("Close")
                    self.ph.tap(c) if c else self.ph.back()
                    self.ph.look()
                    continue
                if like(before, new.words) > 0.97 and new.key == key:
                    continue
                if self.ph.w > 1500 and new.key == key and like(now.half(True), new.half(True)) > 0.9 and like(now.half(False), new.half(False)) < 0.7:
                    self.explore(path + [(label, again, part)], label.split(" | ")[0], side=True)
                    continue
                if new.key == key and like(before, new.words) > 0.55:      # it opened in its place
                    self.note(new, f"{name} {label.split(' | ')[0]}", path + [(label, again, 0)], 0)
                    continue
                self.explore(path + [(label, again, part)], label.split(" | ")[0])
            if moved:
                now = self.ph.last
                if not (now.ok and now.key == key and like(now.said(side), stand.said(side)) > 0.8):
                    now = self.home_to(path, stand, part, side)
                    if not now:
                        self.left.append([p[0] for p in path] + ["(the rest of this page)"])
                        return
                l = now
            was = l.said(side)
            self.ph.down(l, side)
            l = self.ph.look()
            if not l.ok or l.key != key or like(was, l.said(side)) > 0.98 or part > 24:
                return
            part += 1

    def whole(self, path, name):
        try:
            self.explore(path, name)
        except Exception:      # one page that breaks the walk does not take the rest with it
            self.broke.append(traceback.format_exc()[-1500:])
            print(self.broke[-1], flush=True)

    def home_to(self, path, stand, part, side=False):
        """Back to where the page [stand] was seen: with Android's back, and if that leads elsewhere, along the way from the start."""
        near = lambda l: like(l.said(side), stand.said(side))      # noqa: E731
        for _ in range(3):
            l = self.ph.last
            if l.ok and l.key == stand.key and near(l) > 0.8:
                return l
            if l.ok and l.key == stand.key and near(l) > (0.3 if self.ph.w < 1500 else 0.75):
                break
            if l.ok and not l.back and l.tabs and l.tab == "Home" and not any(n.label == "Close" for n in l.taps()):      # the beginning: back leads out of the app from here
                break
            self.ph.back()
            self.ph.look()
        l = self.ph.last
        if not (l.ok and l.key == stand.key):
            l = self.reach(path)
        for _ in range(part + 2):
            if l is None or not l.ok:
                return None
            if near(l) > 0.6:
                return l
            self.ph.down(l, side)
            l = self.ph.look()
        return l if l and l.key == stand.key else None

    THINGS = ("Autopilot", "Tested strategies", "Carry", "Pot", "Smart DCA", "Spot Shield", "Savings", "Grid bot", "DCA bot", "Signal bot", "SmartTrade")

    def first(self):
        """The one way through both. What does not stand there is said and makes the run red; the pictures until then are kept."""
        short = []
        try:
            self.through(short)
        except Exception:
            self.broke.append(traceback.format_exc()[-1500:])
            print(self.broke[-1], flush=True)
        return {"broke": "\n".join(self.broke), "short": short + (["the time was over before everything was seen"] if self.over else []), "pages": self.pages, "not reached": self.left, "from the start again": self.lost}

    def through(self, short):
        ph, way = self.ph, []

        made = {n: json.loads((Path(__file__).parents[1] / f"android/app/src/main/assets/{n}.json").read_text()) for n in ("setup", "pages")}

        def rows(j, but=0):
            """The name of every card, its last sentence and every row of a step or a page, as the server made it: all of them have to come into sight, the last one too. [but]: so many cards are told by the picture."""
            for b in (j.get("picture") or j.get("blocks") or [])[but:]:
                yield b["title"]
                yield b["say"] if b["type"] in ("rows", "facts") else ""      # (the sentence at the foot of a card)
                yield from (x["title"] if isinstance(x, dict) else x[0] for x in b.get("rows") or [])

        def at(name, *words, step="", page="", but=0):
            """The page down to its end. [words]: what has to stand somewhere on it, and all rows of the made-up [step] or [page]."""
            words = [*words, *(w for w in rows(made["setup"][step] if step else made["pages"][page] if page else {}, but) if w)]
            self.known, self.read = [], set()      # (the same words at another place are another page here)
            self.explore(list(way), name, tapped=False)
            short.extend(f"{name}: “{w}” does not stand there" for w in words if not any(w in t for t in self.read))

        def touch(label, wait=1.0):
            l = ph.look()
            ph.tap(self.show(l, label, 0, False), wait)
            way.append((label, 0, 0))

        def opened(label, name, words=""):
            """Something that opens in its place: opened, seen, closed again. [words]: the answers to it, last of all the one that stood there before."""
            touch(label, 0.8)
            self.note(ph.look(), name, list(way), 0)
            touch(words or label, 0.8)

        ph.start()
        touch("See the first setup", 1.5)
        opened("Can I lose money?", "setup 1, an answer")
        at("setup 1", "Welcome to Axiom", step="welcome")
        touch("Begin")
        at("setup 2, without the key", "Connect your exchange", step="key!")
        touch("Enter the key")
        at("setup 2, the account", "cannot take money out", "stays yours", "After your loans", step="key", but=made["setup"]["key"]["whole"]["said"])
        touch("That\u2019s me")
        opened("Another place", "setup 3, other places", "Berlin")
        at("setup 3, the time", "It costs extra", "AI key", step="time", but=1)
        touch("Yes")
        opened("Autopilot", "setup 4, a line opened")
        at("setup 4, the map", "What Axiom can do", step="map")
        touch("Next")
        for x in ("Bold", "Careful"):
            touch(x, 0.8)
            self.note(ph.look(), f"setup 5, {x}", list(way), 0)
        opened("Fine adjustment", "setup 5, fine adjustment", "Less")
        at("setup 5, the brakes", "The brakes", step="limits")
        touch("Accept")
        at("setup 6, what reaches you", "What reaches you", "Recovery code", step="phone")
        touch("Next")
        at("setup 7, watching", "Axiom is watching", "Nothing trades", step="summary")
        touch("Finish", 1.5)
        at("setup, the end", "Axiom is watching", "See my account")
        touch("Guided start", 1.5)
        at("guide 1", "What do you want?", *self.THINGS, page="guide")
        for x in self.THINGS:
            try:
                touch(x)
            except LookupError:
                short.append(f"the guide does not open “{x}”")
                continue
            at(f"guide, {x}", x, "What it can use", page=next(r["go"] for b in made["pages"]["guide"]["blocks"] for r in b.get("rows") or [] if r["title"] == x))
            ph.back()
            way.pop()
        for i, (k, x) in enumerate((("agent", "And one that thinks"), ("reach", "What reaches you"), ("done", "How things stand")), 2):
            touch("Next")
            at(f"guide {i}", x, page=f"guide-{k}")
        touch("Done")
        if ph.look().tab != "Home":
            short.append("“Done” does not lead home")

    def run(self):
        ph = self.ph
        ph.start(tour=False)
        self.note(ph.look(), "welcome", [], 0)
        ph.start()
        l = ph.look()
        menu = l.find("Menu")
        ph.tap(menu, 0.8)
        l = ph.look()
        self.note(l, "menu", [("Menu", 0, 0)], 0)
        rows = [n.label for n in l.nodes if n.tap and n.l < 20 * K and n.label not in MENU and " | " not in n.label]
        ph.down(l)      # (the menu itself can be longer than the screen)
        rows += [n.label for n in ph.look().nodes if n.tap and n.l < 20 * K and n.label not in MENU and " | " not in n.label and n.label not in rows]
        ph.back()
        i, n = self.part      # the walk is long: several emulators share the beginnings, and the longest ways have one of their own
        long_ = {6: ["Home", "Trades", "Settings"], 4: ["Home", "Trades"], 3: ["Trades"]}.get(n, [])
        rest = [r for r in SIGNS + [r for r in rows if r not in SIGNS] if r not in long_]
        mine = [long_[i - 1]] if i <= len(long_) else rest[i - 1 - len(long_)::n - len(long_)]
        for t in [x for x in mine if x in SIGNS]:      # first the five signs, then what only the menu has
            if self.late():
                self.left.append([t])
                self.missed.append(t)
                continue
            ph.start()
            l = ph.look()
            n = l.sign(t)
            if n is None:
                self.left.append([t])
                self.missed.append(t)
                print(f"NO SIGN {t}: {places(l)}", flush=True)
                continue
            again = sum(1 for x in l.nodes if x.tap and x.label == t and x.t < n.t)
            ph.tap(n, 0.9)
            self.whole([(t, again, 0)], t)
        for r in [x for x in mine if x not in SIGNS]:
            if self.late():
                self.left.append(["Menu", r])
                self.missed.append(r)
                continue
            ph.start()
            ph.tap(ph.look().find("Menu"), 0.8)
            l = ph.look()
            if not l.find(r) or l.find(r).cut:
                ph.down(l)
                l = ph.look()
            n = l.find(r)
            if n is None:
                self.left.append(["Menu", r])
                self.missed.append(r)
            else:
                ph.tap(n, 1.0)
                self.whole([("Menu", 0, 0), (r, 0, 0)], r)
        ph.start()
        ph.tap(ph.look().find("Search"), 1.0)
        for word in ("", "stop", "zebra") if i == 1 else ():
            if word:
                sh(f"input text {word}")
                time.sleep(0.8)
            self.note(ph.look(), f"search {word}", [("Search", 0, 0)], 0)
            if word == "stop":
                sh("input keyevent 123" + " 67" * 8)      # to the end of the field, and every letter away
        short = (["the time was over before everything was opened"] if self.over else []) + ([f"never begun: {', '.join(self.missed)}"] if self.missed else [])
        return {"broke": "\n".join(self.broke), "short": short, "pages": self.pages, "not reached": self.left, "from the start again": self.lost}


# ---------------------------------------------------------------------------------------------- life
def pid(name):
    return sh(f"pidof {name}", 20).strip()


FALL = re.compile(r"FATAL EXCEPTION IN SYSTEM PROCESS|FATAL EXCEPTION|Fatal signal|WATCHDOG KILLING|DeadSystem|Assertion failed", re.I)


def bad(ph=None):
    """Crashes and freezes of the app since the log was emptied, and what broke in Android itself: that is a third thing. The whole log around the first fall of Android is kept as a file, once."""
    log = adb("logcat", "-d", "-v", "brief", "-t", "20000", wait=90)
    all_ = [m.group(0)[:3500] for m in re.finditer(r"(?:.*FATAL EXCEPTION.*\n)(?:.*AndroidRuntime.*\n){1,60}", log)]
    own = [x for x in all_ if APP in x and "DeadSystemException" not in x]      # (that one says: Android died, and took everything with it)
    system = [x[:1500] for x in all_ if x not in own] + [x[:300] for x in log.splitlines() if " ANR in " in x and APP not in x]
    if ph and not ph.dying and (system or "system_server" in log and "Fatal signal" in log):
        full = adb("logcat", "-d", "-b", "all", "-v", "threadtime", wait=120).splitlines()
        at = next((i for i, x in enumerate(full) if FALL.search(x) and APP not in x), None)
        if at is not None:
            ph.dying = full[at][:300]
            (ph.out / "android-fell.txt").write_text("\n".join(full[max(0, at - 6000):at + 3000]))
            print("ANDROID ITSELF FELL:", ph.dying, flush=True)
    return own, [x[:300] for x in log.splitlines() if f"ANR in {APP}" in x], system


def frames():
    t = sh(f"dumpsys gfxinfo {APP}")
    get = lambda p: (re.search(p, t) or [None, "?"])[1]
    return {"pictures": get(r"Total frames rendered: (\d+)"), "late": get(r"Janky frames: (\d+ \([\d.]+%\))"), "half under ms": get(r"50th percentile: (\d+)ms"), "nine of ten under ms": get(r"90th percentile: (\d+)ms"), "99 of 100 under ms": get(r"99th percentile: (\d+)ms")}


class Life:
    def __init__(self, ph):
        self.ph, self.rows = ph, []

    def one(self, name, f):
        for again in (True, False):      # where Android itself fell over in the middle of it, the step is done once more
            fell = len(self.ph.restarts)
            adb("logcat", "-c")
            try:
                ok, note = f()
            except Exception as e:      # a step that cannot be done is a result too
                ok, note = False, f"{type(e).__name__}: {e}"
            self.ph.watch = True
            crash, anr, system = bad(self.ph)
            if ok and not crash and not anr or not again:
                break
            self.ph.look()      # (it sees that Android stands elsewhere)
            if crash or anr or len(self.ph.restarts) == fell and not system:
                break
        if len(self.ph.restarts) > fell:
            note = f"Android itself stood elsewhere in the middle of it, this says nothing about the app: {note}"
        pic = self.ph.shot(name)
        self.rows.append({"name": name, "ok": bool(ok) and not crash and not anr, "note": note, "file": pic, "crash": crash, "freeze": anr, "system": system})
        print(("ok   " if self.rows[-1]["ok"] else "FAIL ") + name, "-", note, flush=True)

    def go(self, *labels):
        for x in labels:
            l = self.ph.look()
            for _ in range(12):
                n = l.find(x) or next((q for q in l.taps() if q.label.startswith(x)), None)
                if n and (n.mid[1] < l.bar or n.t >= l.bar or not l.tabs):
                    break
                self.ph.down(l)
                l = self.ph.look()
            if not n:
                raise LookupError(x)
            self.ph.tap(n, 0.9)
        return self.ph.look()

    def tab(self, t):
        l = self.ph.look()
        if not l.sign(t):      # on its side they go away while one scrolls down: a little up, and they are there again
            sh(f"input swipe {l.w // 4} {l.h * 45 // 100} {l.w // 4} {l.h * 65 // 100} 300")
            time.sleep(0.6)
            l = self.ph.look()
        if not l.sign(t):
            raise RuntimeError(f"no sign {t}; {places(l)}")
        self.ph.tap(l.sign(t), 0.9)
        return self.ph.look()

    def run(self):
        ph = self.ph
        cold = lambda: [int(m.group(1)) for m in (re.search(r"TotalTime: (\d+)", (sh(f"am force-stop {APP}"), time.sleep(1), sh(f"am start -W -n {APP}/.MainActivity"))[2]) for _ in range(6)) if m]

        def start():
            t = sorted(cold())
            return bool(t) and t[len(t) // 2] < 2500, f"cold start on the emulator, ms: {t}"

        def fold():
            ph.turn("closed")
            ph.start()
            self.tab("Trades")
            first = next(n for n in ph.look().taps() if " | " in n.label)
            name = first.label.split(" | ")[0]
            ph.tap(first, 0.9)
            said = []
            for s in ("open", "closed", "open", "closed"):
                ph.turn(s)
                l = ph.look()
                there = name in l.words or name == l.title
                said.append(f"{s}: {'the same page' if there else 'LOST, ' + str(l.key)}")
                ph.shot(f"fold {s}")
            return not any("LOST" in x for x in said), f"{name}; " + "; ".join(said)

        def fold_home():
            ph.start()
            l = ph.look()
            ph.down(l)
            was = ph.look().words
            ph.turn("open")
            ph.look()
            ph.shot("fold home open")
            ph.turn("closed")
            now = ph.look().words
            return like(was, now) > 0.5, f"Home after opening and closing: {like(was, now):.0%} of its words where they were"

        def stop_sheet():
            """What he needs when it falls fast: the sign under the number, and the search, both lead to Pause and Close everything."""
            there = lambda l: any("Pause trading" in n.label for n in l.nodes if n.tap) and any("Close everything" in n.label for n in l.nodes if n.tap)      # noqa: E731
            ph.start()
            self.go("Working on")
            a = there(ph.look())
            ph.turn("open")
            b = there(ph.look())
            ph.shot("the sheet, open")
            ph.turn("closed")
            ph.back()
            c = not there(ph.look()) and ph.look().tab == "Home"
            ph.tap(ph.look().find("Search"), 1.0)
            sh("input text pause")
            time.sleep(0.8)
            n = next((n for n in ph.look().taps() if n.label.lower().startswith("pause trading")), None)
            ph.tap(n, 1.0)
            d = there(ph.look())
            ph.back()
            return a and b and c and d, f"by the sign {a}, on the open phone {b}, back closes it {c}, from the search {d}"

        def tools():
            """Every tile leads to its page and back leads home again."""
            ph.start()
            said = []
            for name in ("Strategy lab", "Research", "TradingView", "Autopilot", "Papers", "Alarms", "Backups"):
                l = self.go(name)
                said.append(f"{name}: {l.title or 'NOTHING'}")
                ph.back()
                ph.look()
            l = self.go("Everything in the menu")
            menu = l.find("Close the menu") is not None
            ph.back()
            return menu and not any("NOTHING" in x for x in said), "; ".join(said) + f"; the menu {menu}"

        def guide():
            """The guided start from the card of tools: every step, one thing in it, "Later" and in again at the same step; and nothing starts by walking through it."""
            ph.start()
            said = lambda: ph.look().words | {n.text for n in ph.look().nodes}      # noqa: E731
            self.go("Guided start")
            a = "What do you want?" in said()
            ph.shot("guide 1")
            self.go("Next")
            b = "And one that thinks" in said()
            ph.shot("guide 2")
            ph.back()
            ph.look()
            self.go("Grid bot")
            c = ph.look().find("New grid bot") is not None or ph.look().find("Go on") is not None
            ph.shot("guide, one thing")
            ph.turn("open")
            ph.shot("guide, one thing, open")
            ph.turn("closed")
            c = c and "Grid bot" in said()
            ph.back()
            self.go("Next")
            ph.tap(ph.look().find("Later"), 1.0)
            d = ph.look().tab == "Home"
            self.go("Guided start")
            e = "And one that thinks" in said()
            for i in range(3, 5):
                self.go("Next")
                ph.shot(f"guide {i}")
            f = "How things stand" in said()
            self.go("Done")
            g = ph.look().tab == "Home"
            return all((a, b, c, d, e, f, g)), f"first step {a}, second {b}, one thing and folding {c}, Later {d}, in again where he was {e}, last {f}, Done leads home {g}"

        def skipped():
            """The first setup with made-up numbers: from the map of everything straight to the end; nothing is on there."""
            ph.start()
            self.go("See the first setup")
            for _ in range(8):
                if ph.look().find("Skip to the end"):
                    break
                n = next((n for n in ph.look().taps() if n.label in ("Begin", "That\u2019s me", "Yes", "Next", "Enter the key")), None)
                if n is None:
                    raise LookupError(f"no way on; {places(ph.look())}")
                ph.tap(n, 1.2)
            self.go("Skip to the end")
            time.sleep(0.6)
            words = " ".join(ph.look().words)
            ph.shot("the setup, skipped")
            ok = "Nothing trades" in words
            ph.tap(ph.look().find("Close"), 1.0)
            return ok and ph.look().tab == "Home", f"the last step says that nothing is on {ok}"

        def chat():
            """The section Agent opens at the chat, the line over it leads to the agent, and words in the field ask for the card (made-up numbers: they say so)."""
            ph.start()
            self.tab("Agent")
            l = ph.look()
            field = l.find("Ask it, or tell it something") is not None
            ph.shot("the chat")
            self.go("Its money and plan")
            agent = "What it does by itself" in ph.look().words or ph.look().find("Write to it") is not None
            self.go("Write to it")
            again = ph.look().find("Ask it, or tell it something") is not None
            sh("input text hello")
            time.sleep(0.8)
            ph.shot("the chat with the keyboard")
            ph.tap(ph.look().find("Send"), 1.0)
            card = any("made up" in w for w in ph.look().words)
            return field and agent and again and card, f"opens at the chat {field}, the line leads to the agent {agent}, Write to it leads back {again}, sending asks {card}"

        def fold_menu():
            ph.tap(ph.look().find("Menu"), 0.8)
            ph.turn("open")
            a = ph.look().find("Close the menu") is not None
            ph.turn("closed")
            b = ph.look().find("Close the menu") is not None
            ph.back()
            return a and b, f"the menu stays: open {a}, closed again {b}"

        def rotate():
            ph.start()
            self.tab("Money")
            sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
            time.sleep(2)
            ph.w, ph.h = ph.h, ph.w
            l = ph.look()
            ok = l.ok and l.tab == "Money"
            ph.shot("on its side")
            ph.w, ph.h = ph.h, ph.w
            sh("settings put system user_rotation 0")
            time.sleep(2)
            return ok and ph.look().tab == "Money", "Money on its side and upright again"

        def gesture():
            sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
            time.sleep(4)
            try:
                ph.start()
                self.tab("Trades")
                before = ph.look().key
                ph.tap(next(n for n in ph.look().taps() if " | " in n.label), 0.9)
                inner = ph.look()
                y, taken = ph.h // 2, 0
                for i, (x, ms) in enumerate(((2, 180), (1, 300), (ph.w - 2, 250), (4, 120))):      # from both edges, as with a thumb
                    sh(f"input swipe {x} {y} {ph.w // 2} {y + 6} {ms}")
                    time.sleep(1.5)
                    l = ph.look()
                    if l.key != inner.key:
                        taken = i + 1
                        break
                if taken:
                    return l.key == before, f"from “{inner.title}” back to {l.key}, at the {taken}. swipe"
                ph.back()      # is it the emulator, or the app?
                l = ph.look()
                return l.key == before, f"NOT PROVEN: Android's gesture took none of 4 swipes on this emulator. The key for back leads from “{inner.title}” to {l.key}"
            finally:
                sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton")
                time.sleep(3)

        def out_and_in(times, first):
            """Back so many times, quickly; and then in again, as from the start screen."""
            ph.start()
            self.tab("Trades")
            if first:
                ph.tap(next(n for n in ph.look().taps() if " | " in n.label), 0.9)
            ph.watch = False
            sh("; ".join(["input keyevent 4"] * times))
            time.sleep(2)
            l = ph.look()
            gone = not l.ok
            if gone:
                sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {APP}/.MainActivity")
                time.sleep(2)
                l = ph.look()
            ph.watch = True
            return gone, l

        def back_twice():
            gone, l = out_and_in(2, True)
            return l.tabs, f"twice back, quickly, from a page of Trades: {'out of the app and in again: ' if gone else ''}{l.key if l.tabs else 'THE WELCOME PAGE ' + str(sorted(l.words)[:2])}"

        def back_home():
            gone, l = out_and_in(2, False)
            return gone and l.tabs, f"back from Trades and from Home: {'it leaves the app' if gone else 'IT DOES NOT LEAVE'}; in again: {l.key if l.tabs else 'THE WELCOME PAGE'}"

        def away():
            ph.start()
            self.tab("Agent")
            was = ph.look()
            ph.watch = False
            sh("input keyevent 3")
            time.sleep(4)
            sh(f"am start -W -n {APP}/.MainActivity")
            time.sleep(1.5)
            l = ph.look()
            return l.key == was.key and like(l.words, was.words) > 0.8, f"after Home and back: {l.key}, {like(l.words, was.words):.0%} the same"

        def killed():
            ph.start()
            self.tab("Money")
            ph.watch = False
            sh("input keyevent 3")
            time.sleep(2)
            sh(f"am kill {APP}")
            time.sleep(1.5)
            gone = not sh(f"pidof {APP}").strip()
            sh(f"am start -W -n {APP}/.MainActivity")
            time.sleep(2.5)
            l = ph.look()
            return gone and l.tab == "Money", f"the process was gone: {gone}; from Money, then: {l.key if l.key != ('', '') else sorted(l.words)[:3]}"

        def none_kept():
            sh("settings put global always_finish_activities 1")
            try:
                ph.start()
                self.tab("Money")
                ph.watch = False
                sh("input keyevent 3")
                time.sleep(3)
                sh(f"am start -W -n {APP}/.MainActivity")
                time.sleep(2.5)
                l = ph.look()
                return l.tab == "Money", f"with “don't keep activities”, from Money: {l.key if l.key != ('', '') else sorted(l.words)[:3]}"
            finally:
                sh("settings put global always_finish_activities 0")

        def still():
            for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
                sh(f"settings put global {s} 0")
            try:
                ph.start()
                x, y = ph.look().find("Menu").mid
                sh(f"input tap {x} {y}")
                l = ph.look()
                a = l.find("Close the menu") is not None
                ph.shot("menu without movement")
                ph.back()
                self.tab("Trades")
                ph.tap(next(n for n in ph.look().taps() if " | " in n.label), 0.3)
                return a and bool(ph.look().title), "the menu and a page come at once, without a movement"
            finally:
                for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
                    sh(f"settings put global {s} 1")

        def letters():
            sh("settings put system font_scale 2.0")
            time.sleep(1.5)
            said = []
            try:
                ph.start()
                for t in SIGNS:
                    l = self.tab(t)
                    said += measure(l)
                    ph.shot(f"letters twice as large {t}")
            finally:
                sh("settings put system font_scale 1.0")
                time.sleep(1.5)
            return True, f"letters twice as large, the five signs: {len(said)} findings: " + "; ".join(said[:12])

        def scrolling():
            said = {}
            for s in ("closed", "open"):
                ph.turn(s)
                ph.start()
                for t in ("Home", "Trades", "Money"):
                    l = self.tab(t)
                    sh(f"dumpsys gfxinfo {APP} reset")
                    for i in range(8):
                        a, b = (0.72, 0.3) if i % 4 < 2 else (0.3, 0.72)
                        sh(f"input swipe {ph.w // 4} {int(ph.h * a)} {ph.w // 4} {int(ph.h * b)} 180")
                        time.sleep(0.6)
                    said[f"{s} {t}"] = frames()
            ph.turn("closed")
            self.frames = said
            return True, json.dumps(said)

        def dark():
            ph.start()
            seen = []

            def strip(name):
                b = ph.buttons()
                seen.append(f"{name} {'cannot be read' if b is None else f'{b[0]} to {b[1]}'}")
            self.go(*LOOK, "Light")
            ph.shot("light")
            strip("light, changed while open:")
            said = sh("dumpsys window windows | grep -iE 'appearance|LIGHT_NAV' | sort | uniq -c | head -12; dumpsys window displays | grep -iE 'mLastAppearance|mNavBarColorWindowCandidate|mNavBarBackgroundWindow|mStatusBarAppearanceRegion' | head; dumpsys activity service com.android.systemui | grep -iE 'mNavigationLight|mHasLightNavigationBar|mNavigationBarMode|mAppearance|mTransientShown' | head -20")
            (ph.out / "bars-light.txt").write_text(said)
            asked = "LIGHT_NAVIGATION_BARS" in said      # the app's part. Which colour Android then gives its buttons is not in the app's hands
            for t in SIGNS[:4]:
                self.tab(t)
                strip(t)
            ph.tap(ph.look().find("Menu"), 0.8)
            strip("menu")
            ph.back()
            self.tab("Home")
            self.go("Fill the screen")
            strip("full screen")
            ph.back()
            ph.look()
            self.go(*LOOK)
            self.go("Like the phone")
            sh("cmd uimode night no")
            time.sleep(1.5)
            ph.shot("like the phone, by day")
            strip("like the phone, by day")
            sh("cmd uimode night yes")
            time.sleep(1.5)
            ph.shot("like the phone, by night")
            strip("by night")
            self.go("Dark")
            return ph.look().ok and asked, f"dark, light and like the phone, without a new start. The app asks for dark buttons on a light page: {'yes' if asked else 'NO'}. Android's buttons, darkest to lightest point: " + "; ".join(seen)

        for name, f in (("start time", start), ("fold on an open page", fold), ("fold on Home, scrolled", fold_home), ("fold with the menu open", fold_menu), ("pause and close from the sign and the search", stop_sheet), ("the tools", tools), ("the guided start", guide), ("the first setup, skipped", skipped), ("the chat", chat), ("on its side", rotate), ("back gesture", gesture), ("back twice by accident", back_twice), ("back from Home", back_home), ("away and back", away), ("process killed", killed),
                        ("nothing kept in the background", none_kept), ("movement switched off", still), ("letters twice as large", letters), ("dark and light", dark), ("late pictures while scrolling", scrolling)):
            self.one(name, f)
        return {"rows": self.rows}


# ---------------------------------------------------------------------------------------------- monkey
def own(said):
    """The app's own crashes and freezes in the words of Android's monkey; the others are Android's."""
    return [x.strip() for x in said.splitlines() if re.match(rf"\s*// (?:CRASH|NOT RESPONDING): {re.escape(APP)}\b", x)]


def monkey(ph, seed, count):
    ph.watch = False      # it may go anywhere
    ph.start()
    adb("logcat", "-c")
    adb("logcat", "-G", "16M")
    t, all_, stops, again = "", 0, [], 0
    while all_ < count and again < 12:      # Android's monkey sometimes gives up by itself: then it goes on with another seed, and why it stopped is said
        said = sh(f"monkey -p {APP} -s {seed + 1000 * again} --throttle 40 --pct-touch 55 --pct-motion 25 --pct-nav 5 --pct-majornav 5 --pct-appswitch 5 --pct-syskeys 0 --pct-anyevent 5 --kill-process-after-error -v {count - all_} 2>&1", wait=(count - all_) // 8 + 600)
        done = re.search(r"Events injected: (\d+)", said)
        n = int(done[1]) if done else 0
        all_, t, again = all_ + n, t + said, again + 1
        if all_ < count:
            stops.append(f"after {all_}: " + " / ".join([x.strip() for x in said.splitlines() if x.strip().startswith("**") or "rror" in x or "xception" in x][-6:])[:600])
            print("the monkey stopped", stops[-1], flush=True)
            if not n or own(said):
                break
            sh("input keyevent 82")
            time.sleep(20)      # (Android puts itself together again)
    crash, anr, system = bad(ph)
    ph.shot("at the end")
    return {"seed": seed, "events": all_, "stopped": stops, "crash": crash + [x for x in own(t) if "CRASH" in x and not crash], "freeze": anr + [x for x in own(t) if "NOT RESPONDING" in x][:3],
            "of Android": system + sorted({x.strip()[:200] for x in t.splitlines() if re.match(r"\s*// (?:CRASH|NOT RESPONDING): ", x)} - set(own(t))), "end": t[-600:]}


def trial(ph):
    said = []
    ph.start(tour=False)
    l = ph.look()
    said.append(f"first screen: {sorted(l.words)[:4]} {l.other}")
    pic = ph.shot("welcome")
    size = (ph.out / pic).stat().st_size
    print(said[-1], f"picture of {size} bytes", flush=True)
    said += [f"Android's own window: {x['words']}" for x in ph.system]
    if not l.ok or size < 5000:
        raise RuntimeError(f"no screen of the app: other={l.other!r}, picture {size} bytes; " + sh(f"dumpsys activity activities | grep -m3 -i resumed; pm path {APP}; uiautomator dump /sdcard/w.xml; ls -l /sdcard/w.xml")[:1200])
    ph.start()
    for t in ("Trades", "Money", "Settings"):
        l = ph.look()
        n = l.sign(t)
        if n is None:
            raise RuntimeError(f"no sign {t}; the screen says {sorted(l.words)[:8]}, {places(l)}")
        ph.tap(n, 1)
        l = ph.look()
        ph.shot(t)
        said.append(f"{t}: {len(l.words)} words, {len(l.taps())} touches, {len(measure(l))} findings")
        print(said[-1], flush=True)
    return {"said": said}


def red(o, r, ph):
    """Everything for which this run is no success: it ended early, it broke off, the app crashed, or a step of its life failed. Findings in the pictures are no reason: they stand in the report."""
    out = []
    if r.get("broke"):
        out.append("broke off: " + r["broke"].strip().splitlines()[-1][:200])
    out += r.get("short", [])
    if r.get("crash") or r.get("freeze"):
        out.append(f"{len(r.get('crash', []))} crashes, {len(r.get('freeze', []))} freezes")
    out += [f"failed: {x['name']}" for x in r.get("rows", []) if not x["ok"]]
    if o.mode == "monkey" and not r.get("broke") and r.get("events", 0) < o.count:
        out.append(f"only {r.get('events', 0)} of {o.count} touches")
    if not adb("get-state").strip():
        out.append("the emulator was gone at the end")
    return out


def main():
    a = argparse.ArgumentParser()
    a.add_argument("mode", choices=["trial", "walk", "first", "life", "monkey"])
    a.add_argument("name")
    a.add_argument("out")
    a.add_argument("--size", default="closed", choices=SIZE)
    a.add_argument("--look", default="dark", choices=["dark", "light"])
    a.add_argument("--font", type=float, default=1.0)
    a.add_argument("--minutes", type=int, default=36)
    a.add_argument("--part", default="1/1")
    a.add_argument("--seed", type=int, default=1)
    a.add_argument("--count", type=int, default=10000)
    o = a.parse_args()
    out = Path(o.out) / o.name
    out.mkdir(parents=True, exist_ok=True)
    for c in (f"wm density {DPI}", "settings put global window_animation_scale 1", "settings put system screen_off_timeout 1800000", "settings put secure show_ime_with_hard_keyboard 0", f"settings put system font_scale {o.font}", "svc power stayon true"):
        sh(c)
    ph = Phone(out, o.size)
    if o.mode != "trial":
        ph.start()
    adb("logcat", "-c")
    adb("logcat", "-G", "16M")
    try:
        if o.look == "light":
            Life(ph).go(*LOOK, "Light")
        r = trial(ph) if o.mode == "trial" else Walk(ph, o.minutes, tuple(int(x) for x in o.part.split("/"))).run() if o.mode == "walk" else Walk(ph, o.minutes, (1, 1)).first() if o.mode == "first" else Life(ph).run() if o.mode == "life" else monkey(ph, o.seed, o.count)
    except Exception:
        r = {"broke": traceback.format_exc()}
        print(r["broke"], file=sys.stderr)
    if o.mode in ("walk", "first"):
        r["crash"], r["freeze"], r["of Android"] = bad(ph)
    r |= {"system": ph.system, "restarts": ph.restarts, "went back out": ph.backs, "buttons not seen on": len(ph.strips), "Android fell": ph.dying, "mode": o.mode, "name": o.name, "android": sh("getprop ro.build.version.release").strip(), "screen": f"{ph.w}x{ph.h} at {DPI}", "minutes": round((time.time() - START) / 60)}
    r["red"] = red(o, r, ph)
    (out / "report.json").write_text(json.dumps(r, ensure_ascii=False, indent=1))
    whole = {"trial": "said", "walk": "pages", "first": "pages", "life": "rows", "monkey": "events"}[o.mode]
    print(f"done: {o.name}, {len(r[whole]) if isinstance(r.get(whole), list) else r.get(whole)} {whole}, {len(r.get('crash', []))} crashes, {len(r.get('freeze', []))} freezes, {r['minutes']} minutes", flush=True)
    if r["red"]:
        sys.exit("RED: " + "; ".join(r["red"]))


if __name__ == "__main__":
    main()
