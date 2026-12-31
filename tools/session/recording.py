"""Reads a run's recording: the summary, queries, the lag between server and picture, and comparisons.

It knows the format (README.md) and nothing of the game or of the mod that was tested.
"""
import collections
import csv
import json
import math
import pathlib
import re
import statistics

JUMP = 0.5       # m: how far a thing may be drawn from where its last movement leads
FAST = 0.15      # the same as a part of its movement in one frame, for fast things, whose frames' times are not exact
LATE = 0.02  # s; a picture shows its things a little earlier or later than its time says, along their way
APART = 0.1      # m: how far one thing may be from the others that were moved together with it on the server
NEAR_MARK = 3.0  # s around a mark
BEFORE_NOTE = 10.0  # s before a note's chat was opened
LINES = 200
ROWS = 200
PREFIX = ("t", "step", "attempt")
# Said by the session itself or too common to help near a mark.
QUIET = {"program", "key", "mark", "note", "rating", "name", "picture", "check", "join", "staying", "session-end", "window"}


# What the game says in every development run, and nobody can do anything about.
USUAL = re.compile(r"Ambiguity between arguments|^Assets URL|Failed sysctl call|yggdrasil public key|No key layers in|"
                   r"LanServerPinger: Operation not permitted|OFFLINE/INSECURE MODE|no attempt to authenticate|While this makes the game possible|To change this, "
                   r"set \"online-mode\"|Couldn't load server icon|Can't keep up|Failed to load properties|"
                   r"Configuration file .* is not correct|Reference map .* could not be read|@Mixin target .* was loaded|"
                   r"Unable to parse .* mod version|^\*+$|server.properties")


class Recording:
    def __init__(self, directory):
        self.directory = pathlib.Path(directory)
        if not self.directory.is_dir():
            raise FileNotFoundError(f"There is no run {directory}")
        file = self.directory / "run.json"
        self.about = json.loads(file.read_text()) if file.is_file() else {}
        shares = sorted(p.parent for p in self.directory.glob("share-*/events.jsonl"))
        self.parts = shares or [self.directory]
        self.events, self.share = [], {}  # {step: the share it was played in}
        for i, part in enumerate(self.parts):
            for e in _events(part / "events.jsonl"):
                self.events.append(e)
                if e.get("step"):
                    self.share[e["step"]] = i
        self.events.sort(key=lambda e: e["t"])
        self.labels = {e["thing"]: e["label"] for e in self.events if e.get("kind") == "name"}
        self._derived = {}

    def files(self):
        """{channel: its files}"""
        out = collections.defaultdict(list)
        for part in self.parts:
            for file in sorted(part.glob("*.csv")):
                out[file.stem].append(file)
        return dict(sorted(out.items()))

    def units(self, channel):
        known = self.about.get("channels", {}).get(channel)
        if known:
            return known
        with open(self.files()[channel][0], newline="") as f:
            return {name: "" for name in next(csv.reader(f), [])}

    def rows(self, channel, since=-math.inf, until=math.inf, step=None, attempt=None):
        """Rows as lists of text, without any that a kill cut off."""
        for file in self.files().get(channel, []):
            with open(file, newline="") as f:
                reader = csv.reader(f)
                header = next(reader, None)
                if header is None:
                    continue
                for row in reader:
                    if len(row) != len(header):
                        continue
                    try:
                        t = float(row[0])
                    except ValueError:
                        continue
                    if since <= t <= until and (step is None or row[1] == str(step)) \
                            and (attempt is None or row[2] == str(attempt)):
                        yield row

    def label(self, thing):
        said = self.labels.get(thing)
        return f"{thing} ({said})" if said else thing

    def attempts(self):
        """The steps in the order in which they were played, one entry for every attempt."""
        out = {}
        for e in self.events:
            key = (e.get("step", 0), e.get("attempt", 1))
            kind = e.get("kind")
            if kind == "step-begin":
                one = out.setdefault(key, _attempt(key))
                one.update(title=e["title"], begin=e["t"])
            elif kind == "step-end":
                one = out.setdefault(key, _attempt(key))
                one.update(outcome=e["outcome"], end=e["t"], ratings=e.get("ratings") or {})
                one["title"] = e.get("title") or one["title"]
            elif kind in ("check", "error"):
                if key[0]:
                    one = out.setdefault(key, _attempt(key))
                    (one["checks"] if kind == "check" else one["errors"]).append(e)
            elif kind == "mark" and key in out:
                out[key]["marks"] += 1
        titles = {s["number"]: s["title"] for s in self.about.get("steps", [])}
        for (number, _), one in out.items():
            one["title"] = one["title"] or titles.get(number, "")
        last = {}
        for key in out:
            last[key[0]] = max(last.get(key[0], 0), key[1])
        for key, one in out.items():
            one["last"] = key[1] == last[key[0]]
        return sorted(out.values(), key=lambda a: (a["begin"] if a["begin"] is not None else a["end"] or 0, a["step"]))

    # What is worked out from the channels.

    def places(self):
        """The channels that say where things are: those with a thing's name and x, y, z."""
        for channel in self.files():
            columns = list(self.units(channel))
            name = "thing" if "thing" in columns else "name" if "name" in columns else None
            if name and {"x", "y", "z"} <= set(columns):
                yield channel, columns, columns.index(name)

    def moments(self, channel, columns, name):
        """One entry for each frame or tick: (t, step, attempt, what places are measured from, {thing: place},
        {thing: what it sits in and its dimension}, the frame's number or the tick's time)."""
        group = columns.index("frame") if "frame" in columns else 0
        origin = columns.index("from") if "from" in columns else None
        riding = columns.index("riding") if "riding" in columns else None
        where = columns.index("dimension") if "dimension" in columns else None
        x, y, z = (columns.index(c) for c in "xyz")
        now, last = None, None
        for row in self.rows(channel):
            key = (row[group], row[1], row[2])
            if key != last:
                if now:
                    yield now
                now = (float(row[0]), int(row[1]), int(row[2]), row[origin] if origin is not None else "", {}, {},
                       row[group])
                last = key
            try:
                now[4][row[name]] = (float(row[x]), float(row[y]), float(row[z]))
            except ValueError:
                continue
            # A change of this makes a new course, not a jump.
            now[5][row[name]] = (row[riding] if riding is not None else "", row[where] if where is not None else "")
        if now:
            yield now

    def jumps(self):
        """Things that left the course that their last movement foretold, in the pictures and on the server."""
        if "jumps" not in self._derived:
            out = []
            for channel, columns, name in self.places():
                out += _jumps(channel, self.moments(channel, columns, name), channel.startswith("server."))
            # Whoever sits in something goes with it, and that is said of the thing.
            carried = {(j["t"], t) for j in out for t in j.get("things") or [j["thing"]]}
            out = [j for j in out if not j.pop("riding") or not all(
                (j["t"], r) in carried for r in j["ridden"])]
            self._derived["jumps"] = sorted(out, key=lambda j: j["t"])
        return self._derived["jumps"]

    def presence(self):
        """Things that vanished from the pictures or appeared in them, and how long they were gone."""
        if "presence" not in self._derived:
            out = []
            for channel, columns, name in self.places():
                if not channel.startswith("server.") and "frame" in columns:
                    out += _presence(channel, self.moments(channel, columns, name))
            self._derived["presence"] = sorted(out, key=lambda p: p["t"])
        return self._derived["presence"]

    def rates(self, one):
        """Of one attempt: {player: frames a second, those of the slowest 1 %, the longest frame, memory}, with the
        first two seconds left out."""
        out = {}
        for channel in self.files():
            if not channel.endswith(".frames"):
                continue
            columns = list(self.units(channel))
            ms, memory = columns.index("ms"), columns.index("used_mb")
            times, used = [], []
            for row in self.rows(channel, (one["begin"] or 0) + 2, one["end"] or math.inf, one["step"], one["attempt"]):
                times.append(float(row[ms] or 0))
                used.append(float(row[memory] or 0))
            times = sorted(t for t in times if t > 0)
            if len(times) >= 100:
                worst = times[-(len(times) // 100):]
                # Memory in use just after a collection.
                low = [b for a, b, c in zip(used, used[1:], used[2:]) if b < a and b <= c]
                out[channel.split(".")[0]] = {"fps": 1000 * len(times) / sum(times),
                                              "slowest_fps": 1000 * len(worst) / sum(worst), "longest_ms": times[-1],
                                              "memory_mb": min(low or used)}
        return out

    def tick_times(self, one):
        if "server.ticks" not in self.files():
            return None
        i = list(self.units("server.ticks")).index("ms")
        times = sorted(float(r[i]) for r in self.rows("server.ticks", step=one["step"], attempt=one["attempt"]) if r[i])
        return {"mean_ms": statistics.fmean(times), "slowest_ms": times[-1],
                "99_ms": times[max(0, math.ceil(len(times) * 0.99) - 1)]} if times else None

    def moment(self, text):
        """The time of "mark 2", "note 1", the nth event of any kind, or a number of seconds: (from, to, event)."""
        with_number = re.fullmatch(r"\s*([\w-]+?)\s*(\d+)\s*", text)
        if re.fullmatch(r"\s*\d+(\.\d+)?\s*", text):
            return float(text), float(text), None
        if with_number:
            kind, number = with_number.group(1), int(with_number.group(2))
        else:
            kind, number = text.strip(), 1
        found = [e for e in self.events if e.get("kind") == kind]
        if kind in ("jump", "jumps"):
            found = self.jumps()
        if not 1 <= number <= len(found):
            raise KeyError(f"this run has {len(found)} of \"{kind}\"" + (
                "" if found else "; its events are " + ", ".join(sorted({str(e.get('kind')) for e in self.events}))))
        e = found[number - 1]
        return e.get("opened", e["t"]), e["t"], e

    def together(self, step):
        """Whether another step was played by the same server as this one; each share has one of its own."""
        mine = self.share.get(step)
        return lambda other: mine is None or self.share.get(other, mine) == mine

    def timeline(self, since, until, step=None):
        """What happened between two times: the events that say something, and the jumps and vanishings."""
        mine = self.together(step)
        out = [(e["t"], say(self, e), e.get("kind")) for e in self.events
               if since <= e["t"] <= until and mine(e.get("step")) and e.get("kind") not in QUIET
               and not (e.get("kind") == "screen" and e.get("text") == "ChatScreen")]
        out += [(j["t"], say_jump(self, j), "jump") for j in self.jumps()
                if since <= j["t"] <= until and mine(j["step"])]
        out += [(p["t"], say_presence(self, p), "presence") for p in self.presence()
                if since <= p["t"] <= until and mine(p["step"]) and not p["thing"].startswith("item")]
        # The same thing said by the server and by several clients at once is said once.
        seen, short = {}, []
        for t, text, kind in sorted(out, key=lambda x: x[0]):
            same = re.sub(r"-?\d[\d.]*", "#", text) if kind == "refused-movement" else text
            if same in seen and t - seen[same] < 1:
                continue
            seen[same] = t
            short.append((t, text, kind))
        return short

    def errors_in_logs(self):
        """[(level, times said, first said, what, file)], errors first."""
        found = {}
        for part in self.parts:
            for file in sorted((part / "logs").glob("*.log")):
                if file.name == "build.log":
                    continue
                with open(file, errors="replace") as f:
                    for line in f:
                        m = re.match(r"\[([\d:.]+)\] \[[^\]]*/(WARN|ERROR|FATAL)\] (?:\[[^\]]*\]:? ?)*(.*)", line)
                        # Refused movement is an event already.
                        if m and not re.search(r"moved (too quickly|wrongly)!", m.group(3)) and not USUAL.search(m.group(3)):
                            key = (m.group(2), re.sub(r"[0-9a-f]{8}-[0-9a-f-]{27}|\d+", "#", m.group(3))[:120])
                            one = found.setdefault(key, [0, m.group(1), m.group(3).strip()[:160],
                                                         str(file.relative_to(self.directory))])
                            one[0] += 1
        rank = {"FATAL": 0, "ERROR": 1, "WARN": 2}
        return sorted(((level, *one) for (level, _), one in found.items()), key=lambda x: (rank[x[0]], -x[1]))


def _attempt(key):
    return {"step": key[0], "attempt": key[1], "title": "", "begin": None, "end": None, "outcome": None, "checks": [],
            "errors": [], "ratings": {}, "marks": 0}


def _events(file):
    if not file.is_file():
        return
    with open(file, encoding="utf-8", errors="replace") as f:
        for line in f:
            try:
                e = json.loads(line)
            except ValueError:
                continue  # cut off by a kill
            if isinstance(e, dict) and isinstance(e.get("t"), (int, float)):
                yield e


def _distance(a, b):
    return math.sqrt(sum((p - q) ** 2 for p, q in zip(a, b)))


def _minus(a, b):
    return tuple(p - q for p, q in zip(a, b))


def _sideways(off, usual, late):
    """What is left of a distance without up to `late` seconds of the usual movement, ahead or behind."""
    speed = math.hypot(*usual)
    if not speed:
        return math.hypot(*off)
    along = sum(a * b for a, b in zip(off, usual)) / speed
    excused = max(-late * speed, min(late * speed, along))
    return math.hypot(*(a - excused * b / speed for a, b in zip(off, usual)))


def _jumps(channel, moments, server):
    out = []
    history = collections.defaultdict(lambda: collections.deque(maxlen=8))
    going = {}  # what left its course and goes on that way, which is one event: {thing: (how far off a second, entry)}
    before = None
    for now in moments:
        if before is None or before[1:4] != now[1:4]:
            going.clear()
            history.clear()  # another step, or measured from another place
            before = now
            continue
        # On the server every row is one tick, however long it took; a picture's movement goes by the clock.
        step = 1.0 if server else now[0] - before[0]
        if not 0 < step < (2 if server else 0.25):
            history.clear()
            before = now
            continue
        off, moved, usually = {}, {}, {}
        for thing, place in now[4].items():
            old = before[4].get(thing)
            if old is None or before[5][thing] != now[5][thing]:
                history.pop(thing, None)
                continue
            velocity = tuple(d / step for d in _minus(place, old))
            past = history[thing]
            if len(past) == past.maxlen:
                usual = tuple(statistics.median(v[i] for v in past) for i in range(3))
                off[thing] = tuple(d * step for d in _minus(velocity, usual))
                usually[thing] = usual
                moved[thing] = math.sqrt(sum(v * v for v in usual)) * step
            past.append(velocity)
        broke = {t: v for t, v in off.items() if _sideways(v, usually[t], 0 if server else LATE)
                 > max(JUMP, FAST * moved[t])}
        still = {}
        for thing, (rate, entry) in going.items():
            v = tuple(d / step for d in broke.get(thing, (0, 0, 0)))
            size, was = math.hypot(*v), math.hypot(*rate)
            if size and size < 1.3 * was and sum(a * b for a, b in zip(v, rate)) > 0.9 * size * was:
                still[thing] = (v, entry)
                entry["goes_on"] = True
                del broke[thing], off[thing]
        first = len(out)
        base = {"t": now[0], "step": now[1], "attempt": now[2], "channel": channel}
        groups = []  # things that were moved by the same way at once
        for thing, v in broke.items():
            for group in groups:
                if _distance(v, group[0]) < APART:
                    group[1].append(thing)
                    break
            else:
                groups.append((v, [thing]))
        groups.sort(key=lambda g: -len(g[1]))
        if not server and len(off) > 1 and groups and len(groups[0][1]) == len(off):
            out.append({**base, "thing": "everything", "off": math.hypot(*groups[0][0]), "way": groups[0][0],
                        "with": len(off)})
        elif groups:
            main = groups[0]
            for v, things in groups:
                together = len(things) > 1
                # Things put elsewhere together with the others, but not quite to the same place.
                beside = v is not main[0] and len(main[1]) > 1 and _distance(v, main[0]) < 0.2 * math.hypot(*main[0])
                if together and server:
                    out.append({**base, "thing": f"{len(things)} things together", "off": math.hypot(*v), "way": v,
                                "with": len(things), "things": things})
                    continue
                for thing in things:
                    out.append({**base, "thing": thing, "off": math.hypot(*v), "way": v, "with": 1,
                                **({"beside": _distance(v, main[0])} if beside else {})})
        for entry in out[first:]:
            ridden = [now[5][t][0] for t in entry.get("things") or [entry["thing"]] if t in now[5]]
            entry.update(ridden=ridden, riding=bool(ridden) and all(ridden))
            for thing in entry.get("things") or (broke if entry["thing"] == "everything" else [entry["thing"]]):
                still[thing] = (tuple(d / step for d in broke[thing]), entry)
        going = still
        before = now
    return out


def _with_empty(moments):
    """A frame in which nothing at all was drawn has no row: the numbers of the frames tell that it was there."""
    before, every = None, math.inf
    for now in moments:
        if before is not None and before[1:3] == now[1:3]:
            gap = int(now[6]) - int(before[6])
            if 0 < gap:
                every = min(every, gap)
            if gap >= 2 * every:
                yield (before[0] + (now[0] - before[0]) * every / gap, *before[1:4], {}, {}, before[6])
        yield now
        before = now


def _presence(channel, moments):
    out, gone, before = [], {}, None
    for now in _with_empty(moments):
        if before is None or before[1:3] != now[1:3]:
            gone, before = {}, now
            continue
        for thing in before[4].keys() - now[4].keys():
            if thing != now[3]:  # what the viewer now sits in is what places are measured from
                one = {"t": now[0], "step": now[1], "attempt": now[2], "channel": channel, "thing": thing,
                       "what": "vanished", "distance": math.hypot(*before[4][thing]), "gone_s": None}
                gone[thing] = one
                out.append(one)
        for thing in now[4].keys() - before[4].keys():
            if thing in gone:
                was = gone.pop(thing)
                was["gone_s"] = round(now[0] - was["t"], 4)
                if was["gone_s"] < 1:
                    was["what"] = "was missing"
                    continue
            if thing != before[3]:
                out.append({"t": now[0], "step": now[1], "attempt": now[2], "channel": channel, "thing": thing,
                            "what": "appeared", "distance": math.hypot(*now[4][thing]), "gone_s": None})
        before = now
    return out


# In words.

def number(value, digits=2):
    return f"{value:.{digits}f}"


def say(rec, e):
    kind = e.get("kind", "")
    who = e.get("who") or (e.get("by") if e.get("by") not in ("server", "launcher") else "")
    if kind in ("step-begin", "step-end"):
        return f"step {e['step']} \"{e.get('title', '')}\" " + ("begins" if kind == "step-begin"
                                                               else f"ends: {e.get('outcome')}")
    known = {"t", "step", "attempt", "kind", "by", "who", "text", "thing"}
    text = str(e.get("text", ""))
    for thing, label in rec.labels.items():
        if thing in text:
            text = text.replace(thing, f"{thing} ({label})", 1)
    parts = [kind, f"{who}:" if who else "", rec.label(e["thing"]) if "thing" in e else "", text]
    rest = [f"{k} {_short(v)}" for k, v in e.items() if k not in known and v not in ("", None, {}, [])]
    return " ".join(p for p in parts if p) + (f" ({', '.join(rest)})" if rest else "")


def _short(value):
    return json.dumps(value, ensure_ascii=False) if isinstance(value, (dict, list)) else str(value)


def _where(channel):
    return "on the server" if channel.startswith("server.") else f"in {channel.split('.')[0]}'s window"


def say_jump(rec, j):
    where, off = _where(j["channel"]), number(j["off"])
    if j["thing"] == "everything":
        return f"everything jumped by {off} m {where} ({j['channel']}), so the viewer did, or what they sit in"
    if "things" in j:
        names = ", ".join(rec.label(t) for t in j["things"][:4]) + (" ..." if len(j["things"]) > 4 else "")
        return f"moved together by {off} m {where}: {names}"
    if "beside" in j:
        return (f"{rec.label(j['thing'])} was put {number(j['beside'])} m beside its place when the things around it "
                f"were moved together, {where}")
    if j.get("goes_on"):
        return (f"{rec.label(j['thing'])} left its course and went on otherwise, {off} m off in the first "
                f"{'tick' if j['channel'].startswith('server.') else 'frame'}, {where} ({j['channel']})")
    return f"{rec.label(j['thing'])} jumped {off} m off its course {where} ({j['channel']})"


def say_presence(rec, p):
    where = f"{_where(p['channel'])} ({p['channel']}), {number(p['distance'], 0)} m away"
    if p["what"] == "was missing":
        return f"{rec.label(p['thing'])} was missing for {number(1000 * p['gone_s'], 0)} ms {where}"
    return f"{rec.label(p['thing'])} {p['what']} {where}"


def _shorten(lines, most, how):
    return lines if len(lines) <= most else [*lines[:most], f"- ... and {len(lines) - most} more: `{how}`"]


# The summary.

def problems(rec):
    """What makes the run fail, in words."""
    out = []
    attempts = rec.attempts()
    last = {a["step"]: a for a in attempts if a["last"]}
    if rec.about.get("problem"):
        out += rec.about["problem"].splitlines()
    for a in attempts:
        if a["outcome"] == "repeated" and not a["last"]:
            continue  # the attempt after it counts
        name = f"step {a['step']} {a['title']}"
        out += [f"{name}, t {number(a_check['t'])}: {a_check['what']}"
                + (f" ({a_check['detail']})" if a_check.get("detail") else "")
                for a_check in a["checks"] if a_check["result"] == "FAILED"]
        out += [f"{name}, t {number(e['t'])}: error: {e.get('text')}" + (f" at {e['at']}" if e.get("at") else "")
                for e in a["errors"]]
    out += [f"t {number(e['t'])}: error: {e.get('text')}" for e in rec.events
            if e.get("kind") in ("error", "cannot-start") and not e.get("step")]
    if not rec.about.get("problem"):
        for step in rec.about.get("chosen", []):
            outcome = last[step]["outcome"] if step in last else None
            if outcome not in ("done", "skipped"):
                title = next((s["title"] for s in rec.about.get("steps", []) if s["number"] == step), "")
                out.append(f"step {step} {title} did not run to its end ({outcome or 'not begun'})")
        for part in rec.parts:
            if not any(e.get("kind") == "session-end" for e in _events(part / "events.jsonl")):
                out.append(f"the session{'' if part == rec.directory else ' of ' + part.name} did not reach its end")
    return out


def summary(rec):
    """(Markdown of at most 200 lines, whether everything went well). It comes from the recording alone."""
    about, run = rec.about, rec.directory.name
    wrong = problems(rec)
    product = about.get("product", {})
    undone = sum(e.get("kind") == "check" and e.get("result") == "not done" for e in rec.events)
    out = [f"# {about.get('title', run)}: {'complete, all checks passed' if not wrong else 'NOT ALL WELL'}"
           + (f", {undone} not done" if undone else ""), "",
           f"Run {run}, {about.get('started', '?')}, {about.get('seconds', 0):.0f} s, {about.get('mode', '?')}. "
           f"Commit {str(about.get('commit'))[:10]}"
           + (f" with {len(about['changes'])} uncommitted changes" if about.get("changes") else "")
           + (f"; product {product['ref']} ({str(product.get('commit'))[:10]})" if product.get("ref") else "")
           + (f"; product changed by a patch (sha256 {product['patch_sha256'][:16]}...)"
              if product.get("patch_sha256") else "") + "."]
    options = about.get("options", {})
    if options:
        out.append("Options: " + ", ".join(f"{k} {v}" for k, v in options.items()) + ".")
    if about.get("battery"):
        out.append("**The computer ran on battery: frame times mean nothing.**")
    for e in rec.events:
        if e.get("kind") == "program" and about.get("base_wall_ms"):
            differ = e["wall_ms"] - about["base_wall_ms"] - 1000 * e["t"]
            if abs(differ) > 20:
                out.append(f"**The clock of {e['by']} is {differ:.0f} ms away from the launcher's.**")
    for text in dict.fromkeys(e.get("text", "") for e in rec.events if e.get("kind") == "missing"):
        out.append(f"Not recorded: {text}.")
    if wrong:
        out += ["", "## What went wrong", ""]
        out += _shorten([f"- {w}" for w in wrong], 25, f"session query {run} problems --limit 0")
    attempts = rec.attempts()
    jumps, presence = rec.jumps(), rec.presence()
    if attempts:
        out += ["", "## Steps", "", "| Step | t | Outcome | Checks | Ratings | Marks | Jumps drawn |",
                "| --- | --- | --- | --- | --- | --- | --- |"]
        rows = []
        for a in attempts:
            results = collections.Counter(c["result"] for c in a["checks"])
            checks = ", ".join(f"{results[k]} {k}" for k in ("ok", "FAILED", "not done") if results[k]) or "-"
            drawn = sum(j["step"] == a["step"] and j["attempt"] == a["attempt"]
                        and not j["channel"].startswith("server.") for j in jumps)
            t = f"{number(a['begin'], 1)} to {number(a['end'], 1)}" if a["begin"] is not None and a["end"] else "-"
            rows.append(f"| {a['step']} {a['title']}{'' if a['attempt'] == 1 else ' #' + str(a['attempt'])} | {t} "
                        f"| {a['outcome'] or 'broken off'} | {checks} "
                        f"| {', '.join(f'{p} {v}' for p, v in a['ratings'].items()) or '-'} | {a['marks']} | {drawn} |")
        out += _shorten(rows, 30, f"session query {run} steps --limit 0")
        details = [f"- step {a['step']}: {c['result']}: {c['what']}" + (f" ({c['detail']})" if c.get("detail") else "")
                   for a in attempts for c in a["checks"]]
        if details:
            out += ["", *_shorten([d[:240] for d in details], 40, f"session query {run} checks --limit 0")]
    for e in rec.events:
        if e.get("kind") == "reveal":
            out += ["", f"Blind variants: {e['text']}."]
    out += _marks(rec, run)
    drawn = [j for j in jumps if not j["channel"].startswith("server.")]
    moved = [j for j in jumps if j["channel"].startswith("server.")]
    # What was put beside its place says more than what a step itself put elsewhere.
    moved.sort(key=lambda j: ("beside" not in j, "things" in j, j["t"]))
    if drawn:
        out += ["", "## Drawn off their course", ""]
        out += _shorten([_line(rec, j, say_jump) for j in drawn], 15, f"session query {run} jumps --limit 0")
    if moved:
        out += ["", "## Moved on the server otherwise than before", "",
                "Teleports by the session's own steps are among these.", ""]
        out += _shorten([_line(rec, j, say_jump) for j in moved], 15, f"session query {run} jumps --limit 0")
    seen = [p for p in presence if not p["thing"].startswith("item")]
    seen.sort(key=lambda p: (p["what"] != "was missing", p["t"]))
    if seen:
        out += ["", "## Appeared or vanished in a window", ""]
        out += _shorten([_line(rec, p, say_presence) for p in seen], 12, f"session query {run} presence --limit 0")
    out += _own_events(rec, run)
    rates = [(a, player, r) for a in attempts if a["begin"] is not None for player, r in rec.rates(a).items()]
    if rates:
        out += ["", "## Frame times", "", "| Step | Window | Frames/s | Slowest 1 % | Longest frame | Memory |",
                "| --- | --- | --- | --- | --- | --- |"]
        out += _shorten([f"| {a['step']}{'' if a['attempt'] == 1 else ' #' + str(a['attempt'])} | {player} "
                         f"| {r['fps']:.0f} | {r['slowest_fps']:.0f} | {r['longest_ms']:.0f} ms "
                         f"| {r['memory_mb']:.0f} MB |" for a, player, r in rates], 24,
                        f"session query {run} rates --limit 0")
    ticks = [(a, rec.tick_times(a)) for a in attempts if a["begin"] is not None]
    slow = [(a, t) for a, t in ticks if t]
    if slow:
        worst = max(slow, key=lambda x: x[1]["99_ms"])
        out += ["", f"Server ticks: 99 % within {worst[1]['99_ms']:.1f} ms in the slowest step ({worst[0]['step']}); "
                    "50 ms is the limit."]
    logs = rec.errors_in_logs()
    if logs:
        out += ["", "## Warnings and errors in the logs", ""]
        out += _shorten([f"- {level} x{times} from {first} in {file}: {text}" for level, times, first, text, file
                         in logs], 10, f"session query {run} logs --limit 0")
    out += ["", f"More: `session query {run}` lists the channels; `session query {run} --around \"mark 1\"` shows "
                "everything near a moment."]
    if len(out) > LINES:
        out = [*out[:LINES - 2], "", f"Shortened by {len(out) - LINES + 2} lines; `session query {run} <part>` has "
               "each part: problems, steps, checks, jumps, presence, rates, logs, events."]
    return "\n".join(line[:400] for line in out) + "\n", not wrong


def _line(rec, one, words):
    return f"- step {one['step']}, t {number(one['t'])}: {words(rec, one)}"


def _marks(rec, run):
    said = [e for e in rec.events if e.get("kind") in ("mark", "note")]
    if not said:
        return []
    out = ["", "## Marks and notes", ""]
    counts = collections.Counter()
    each = max(3, min(10, 60 // len(said)))
    lines = []
    for e in said:
        counts[e["kind"]] += 1
        name = f"{e['kind']} {counts[e['kind']]}"
        opened = e.get("opened", e["t"])
        head = f"- **{name}**, step {e['step']}, t {number(e['t'])}"
        if e["kind"] == "note":
            head += f" (chat opened {number(opened)}), {e.get('who')}: \"{e.get('text')}\""
            since, until = opened - BEFORE_NOTE, e["t"]
        else:
            head += f", {e.get('who')}" + (f": {e['text']}" if e.get("text") else "")
            since, until = e["t"] - NEAR_MARK, e["t"] + NEAR_MARK
        near = rec.timeline(since, until, e["step"])
        if len(near) > each:  # what says most first, but told in its order
            begins = next((t for t, _, k in reversed(near) if k == "step-begin" and t <= e["t"]), -math.inf)
            weight = {"jump": 0, "error": 0, "presence": 1, "refused-movement": 1, "entity": 3, "sound": 4, "log": 3}
            kept = sorted(range(len(near)), key=lambda i: (near[i][0] < begins, weight.get(near[i][2], 2),
                                                           abs(near[i][0] - (opened if e["kind"] == "note" else e["t"]))))
            shown = [near[i] for i in sorted(kept[:each])]
        else:
            shown = near
        lines.append([head, *(f"  - t {number(t)} {text}" for t, text, _ in shown)]
                     + ([f"  - ... and {len(near) - len(shown)} more: `session query {run} --around \"{name}\"`"]
                        if len(near) > len(shown) else []) + ([] if near else ["  - nothing recorded near it"]))
    for i, block in enumerate(lines):
        if i >= 15:
            out.append(f"- ... and {len(lines) - i} more: `session query {run} events --where kind=note` (or mark)")
            break
        out += block
    return out


def _own_events(rec, run):
    """What the add-on, the session and the server said happened, by kind."""
    known = QUIET | {"step-begin", "step-end", "error", "log", "missing", "reveal", "entity", "sound", "screen",
                     "disconnect", "restart", "restart-cancelled", "server-ended", "seat", "delay", "back", "dimension"}
    kinds = collections.defaultdict(list)
    begins = {(a["step"], a["attempt"]): a["begin"] for a in rec.attempts()}
    seen, setups = {}, 0
    for e in rec.events:
        if e.get("kind") in known:
            continue
        if e["kind"] == "refused-movement":  # said every tick, and in setups by everybody who is put elsewhere
            begin = begins.get((e.get("step"), e.get("attempt", 1)))
            who = (e.get("text") or "").split(" moved ")[0]
            if begin is None or e["t"] < begin:
                setups += 1
                continue
            if e["t"] - seen.get(who, -math.inf) < 1:
                seen[who] = e["t"]
                continue
            seen[who] = e["t"]
        kinds[e["kind"]].append(e)
    if not kinds:
        return []
    out = ["", "## Events", ""]
    room = 36
    for kind, events in sorted(kinds.items(), key=lambda k: len(k[1])):
        most = max(4, min(12, room // len(kinds)))
        out += _shorten([f"- step {e['step']}, t {number(e['t'])}: {say(rec, e)}" for e in events], most,
                        f"session query {run} events --where kind={kind} --limit 0")
    if setups:
        out.append(f"- Movement was also refused {setups} times while steps were set up.")
    return out


# Queries.

def table(rec, name):
    """A part of the summary as a table: (columns, rows)."""
    if name == "events":
        return ["t", "step", "attempt", "kind", "by", "what"], [
            [e["t"], e.get("step"), e.get("attempt"), e.get("kind"), e.get("by"), say(rec, e)] for e in rec.events]
    if name == "jumps":
        return ["t", "step", "attempt", "channel", "thing", "off_m", "what"], [
            [j["t"], j["step"], j["attempt"], j["channel"], j["thing"], round(j["off"], 3), say_jump(rec, j)]
            for j in rec.jumps()]
    if name == "presence":
        return ["t", "step", "attempt", "channel", "thing", "what", "distance_m", "gone_s"], [
            [p[k] for k in ("t", "step", "attempt", "channel", "thing", "what")]
            + [round(p["distance"], 1), p["gone_s"]] for p in rec.presence()]
    if name == "steps":
        return ["t", "step", "attempt", "title", "end", "outcome", "ratings", "marks"], [
            [a["begin"], a["step"], a["attempt"], a["title"], a["end"], a["outcome"], json.dumps(a["ratings"]),
             a["marks"]] for a in rec.attempts()]
    if name == "checks":
        return ["t", "step", "attempt", "result", "what", "detail"], [
            [c["t"], a["step"], a["attempt"], c["result"], c["what"], c.get("detail", "")]
            for a in rec.attempts() for c in a["checks"]]
    if name == "marks":
        return ["t", "step", "attempt", "who", "what"], [
            [e["t"], e.get("step"), e.get("attempt"), e.get("who") or e.get("by"), e.get("text", "")]
            for e in rec.events if e.get("kind") == "mark"]
    if name == "notes":
        return ["t", "step", "attempt", "who", "opened", "what"], [
            [e["t"], e.get("step"), e.get("attempt"), e.get("who") or e.get("by"), e.get("opened"), e.get("text", "")]
            for e in rec.events if e.get("kind") == "note"]
    if name == "rates":
        return ["t", "step", "attempt", "player", "fps", "slowest_fps", "longest_ms", "memory_mb"], [
            [a["begin"], a["step"], a["attempt"], p, *(round(v, 1) for v in r.values())]
            for a in rec.attempts() if a["begin"] is not None for p, r in rec.rates(a).items()]
    if name == "logs":
        return ["level", "count", "first", "text", "file"], [list(x) for x in rec.errors_in_logs()]
    if name == "problems":
        return ["what"], [[p] for p in problems(rec)]
    return None


def _test(text):
    m = re.fullmatch(r"\s*([\w.-]+)\s*(!=|>=|<=|=|>|<|~)\s*(.*?)\s*", text)
    if not m:
        raise ValueError(f"--where wants column=value, or != > < >= <= ~ (contains), not {text}")
    column, how, value = m.groups()

    def fits(cell):
        cell = "" if cell is None else str(cell)
        if how == "~":
            return value in cell
        try:
            a, b = float(cell), float(value)
        except ValueError:
            a, b = cell, value
            if how in (">", "<", ">=", "<=") and not cell:
                return False
        return {"=": a == b, "!=": a != b, ">": a > b, "<": a < b, ">=": a >= b, "<=": a <= b}[how]

    return column, fits


def query(rec, channel, *, columns=None, step=None, attempt=None, since=None, until=None, around=None, within=None,
          where=(), every=1, stats=False, limit=ROWS):
    """(columns, rows, how many there were)"""
    since, until = -math.inf if since is None else since, math.inf if until is None else until
    if around is not None:
        begin, stop, _ = rec.moment(around)
        within = NEAR_MARK if within is None else within
        since, until = max(since, begin - within), min(until, stop + within)
    made = table(rec, channel)
    if made:
        names, rows = made
        t, s, a = (names.index(n) if n in names else None for n in PREFIX)
        rows = (r for r in rows if (t is None or r[t] is None or since <= r[t] <= until)
                and (step is None or s is None or r[s] == step) and (attempt is None or a is None or r[a] == attempt))
    elif channel in rec.files():
        names = list(rec.units(channel))
        rows = rec.rows(channel, since, until, step, attempt)
    else:
        raise KeyError(f"there is no channel {channel}; there are {', '.join(rec.files())}, and events, jumps, presence,"
                       " steps, checks, marks, notes, rates, logs, problems")
    tests = [(_index(names, c, channel), f) for c, f in map(_test, where)]
    if tests:
        rows = (r for r in rows if all(f(r[i]) for i, f in tests))
    chosen = [_index(names, c, channel) for c in columns] if columns else range(len(names))
    if stats:
        return _stats([names[i] for i in chosen], ([r[i] for i in chosen] for r in rows))
    out, count = [], 0
    for r in rows:
        if count % every == 0 and (not limit or len(out) < limit):
            out.append([r[i] for i in chosen])
        count += 1
    return [names[i] for i in chosen], out, math.ceil(count / every)


def _index(names, column, channel):
    if column not in names:
        raise KeyError(f"{channel} has no column {column}; it has {', '.join(names)}")
    return names.index(column)


def _stats(names, rows):
    values, count = [[] for _ in names], 0
    texts = [collections.Counter() for _ in names]
    for r in rows:
        count += 1
        for i, cell in enumerate(r):
            try:
                values[i].append(float(cell))
            except (TypeError, ValueError):
                if cell not in ("", None):
                    texts[i][str(cell)] += 1
    out = []
    for name, numbers, words in zip(names, values, texts):
        if words:
            out.append([name, sum(words.values()), "", "", "", "", "",
                        ", ".join(f"{w} x{n}" for w, n in words.most_common(5))])
        elif numbers:
            numbers.sort()
            out.append([name, len(numbers), *(round(v, 6) for v in (
                numbers[0], statistics.fmean(numbers), statistics.median(numbers),
                numbers[max(0, math.ceil(len(numbers) * 0.99) - 1)], numbers[-1])), ""])
    return ["column", "values", "least", "mean", "median", "99 %", "most", "most common"], out, len(out)


def channels(rec):
    """(columns, rows): each channel with its columns, their units and how many rows it has."""
    out = []
    for channel in rec.files():
        units = rec.units(channel)
        out.append([channel, sum(1 for _ in rec.rows(channel)),
                    ", ".join(f"{c} [{u}]" if u else c for c, u in units.items())])
    for name, why in (("events", "what happened, one line each"), ("jumps", "things that left their course"),
                      ("presence", "things that vanished or appeared in a window"), ("steps", ""), ("checks", ""),
                      ("rates", "frames a second for each step and window"), ("logs", "warnings and errors"),
                      ("problems", "why the run failed")):
        rows = table(rec, name)
        out.append([name, len(rows[1]), ", ".join(rows[0]) + (f" ({why})" if why else "")])
    return ["channel", "rows", "columns [units]"], out


def state_near(rec, text, within):
    """Everything near a moment: (timeline, {channel: (columns, the nearest rows)})."""
    begin, stop, e = rec.moment(text)
    if within is None:
        since, until = (begin - BEFORE_NOTE, stop) if e and e.get("kind") == "note" else \
            (begin - NEAR_MARK, stop + NEAR_MARK)
    else:
        since, until = begin - within, stop + within
    state, step = {}, e.get("step") if e else None
    mine = rec.together(step)
    for channel in rec.files():
        nearest, best = [], 2.0
        for row in rec.rows(channel, begin - best, begin + best):
            if not (row[1].isdigit() and mine(int(row[1]))):
                continue
            off = abs(float(row[0]) - begin)
            if off < best - 0.003:
                nearest, best = [row], off
            elif off < best + 0.003:
                nearest.append(row)
        if nearest:
            state[channel] = (list(rec.units(channel)), nearest)
    return rec.timeline(since, until, step), state


# Lag.

def lag(rec, a, b, player, step=None):
    """How long after the server a window drew b as seen from a: the delay that explains the pictures best."""
    drawn = f"{player}.drawn"
    if drawn not in rec.files():
        raise KeyError(f"{player} drew nothing in this run; there are {', '.join(rec.files())}")
    columns = list(rec.units(drawn))
    pictures = []
    for t, s, _, origin, places, *_ in rec.moments(drawn, columns, columns.index("thing")):
        if step is not None and s != step:
            continue
        places = {**places, origin: (0.0, 0.0, 0.0)}
        if a in places and b in places:
            pictures.append((t, _minus(places[b], places[a])))
    series = {}
    for channel, names, index in rec.places():
        if not channel.startswith("server."):
            continue
        for t, s, _, _, places, *_ in rec.moments(channel, names, index):
            if step is None or s == step:
                for thing in (a, b):
                    if thing in places:
                        series.setdefault(thing, []).append((t, places[thing]))
    if a not in series or b not in series:
        raise KeyError(f"the server's channels have no {a if a not in series else b}")
    other = dict(series[a])  # everything of one tick has the same time
    truth = [(t, _minus(p, other[t])) for t, p in series[b] if t in other]
    if len(pictures) < 10 or len(truth) < 10:
        raise KeyError(f"{a} and {b} are not both drawn and on the server for long enough")
    return fit_delay(pictures, truth)


def fit_delay(pictures, truth):
    times = [t for t, _ in truth]
    best = None
    for ms in range(0, 1001, 5):
        errors, k = [], 0
        for t, place in pictures:
            at = t - ms / 1000
            while k + 1 < len(times) and times[k + 1] < at:
                k += 1
            if k + 1 >= len(times) or times[k] > at or times[k + 1] - times[k] > 0.3:
                continue
            f = (at - times[k]) / (times[k + 1] - times[k])
            p, q = truth[k][1], truth[k + 1][1]
            errors.append((_distance(place, tuple(x + (y - x) * f for x, y in zip(p, q))), t))
        if len(errors) >= 10:
            rms = math.sqrt(sum(x * x for x, _ in errors) / len(errors))
            if best is None or rms < best["rms_m"]:
                worst = max(errors)
                best = {"delay_ms": ms, "rms_m": rms, "largest_m": worst[0], "largest_at_t": worst[1],
                        "pictures": len(errors)}
    if best is None:
        raise KeyError("no delay up to 1 s brings the pictures and the server's places together")
    return best


# Comparison.

def compare(first, second):
    """(columns, rows): for each step the checks, ratings, frame times, memory and tick times of both runs."""
    def facts(rec):
        out = {}
        for a in rec.attempts():
            if a["last"]:
                results = collections.Counter(c["result"] for c in a["checks"])
                facts = {"outcome": a["outcome"], "checks": ", ".join(f"{n} {k}" for k, n in results.items()),
                         "ratings": ", ".join(f"{p} {v}" for p, v in a["ratings"].items())}
                for player, r in rec.rates(a).items():
                    facts.update({f"{player} frames/s": round(r["fps"]), f"{player} slowest 1 % frames/s":
                                  round(r["slowest_fps"]), f"{player} memory MB": round(r["memory_mb"])})
                ticks = rec.tick_times(a)
                if ticks:
                    facts.update({"tick mean ms": round(ticks["mean_ms"], 2), "tick 99 % ms": round(ticks["99_ms"], 2)})
                out[(a["step"], a["title"])] = facts
        return out

    one, two = facts(first), facts(second)
    rows = []
    for step in sorted(one.keys() | two.keys()):
        a, b = one.get(step, {}), two.get(step, {})
        for what in dict.fromkeys([*a, *b]):
            if a.get(what) or b.get(what):
                rows.append([f"{step[0]} {step[1]}", what, a.get(what, ""), b.get(what, "")])
    return ["step", "what", first.directory.name, second.directory.name], rows
