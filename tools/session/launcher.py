"""Builds a session, starts the server and the clients, watches them and stops them. The command is `session`."""
import contextlib
import csv
import datetime
import fcntl
import hashlib
import json
import os
import pathlib
import platform
import re
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import threading
import time
import urllib.parse
import urllib.request
import uuid
import zipfile

import delayproxy
import recording

TOOL = pathlib.Path(__file__).resolve().parent
STALL = float(os.environ.get("SESSION_STALL_SECONDS", 120))  # shorter only in the tool's own tests
START = max(STALL, 240 if STALL >= 120 else 0)

CLIENT_OPTIONS = {"version": "3955",  # without it the game loads none of the file
                  "onboardAccessibility": "false", "skipMultiplayerWarning": "true", "tutorialStep": "none",
                  "pauseOnLostFocus": "false", "joinedFirstServer": "true", "enableVsync": "false",
                  "maxFps": "120"}
SERVER_PROPERTIES = {"online-mode": "false", "server-ip": "127.0.0.1", "allow-flight": "true", "gamemode": "creative",
                     "spawn-protection": "0", "max-tick-time": "-1", "level-type": "minecraft\\:flat",
                     "generate-structures": "false", "spawn-monsters": "false", "spawn-animals": "false",
                     "spawn-npcs": "false", "simulation-distance": "10", "network-compression-threshold": "256"}


class Problem(Exception):
    """The session could not start. `lines` say why."""

    def __init__(self, *lines):
        super().__init__("\n".join(lines))


# The project.

class Project:
    def __init__(self, file):
        self.file = pathlib.Path(file).resolve()
        if not self.file.is_file():
            raise Problem(f"There is no {self.file}. Say where it is with --project.")
        self.config = read_json(self.file)
        self.home = self.file.parent
        self.root = (self.home / self.config.get("root", "..")).resolve()
        self.runs, self.work = self.home / "runs", self.home / "work"
        self.gradlew = (self.root / self.config.get("gradlew", "gradlew")).resolve()

    def sessions(self):
        return sorted(p.parent.name for p in self.home.glob("*/session.json"))

    def session(self, name):
        file = self.home / name / "session.json"
        if not file.is_file():
            raise Problem(f"There is no session {name}. There are: {', '.join(self.sessions()) or 'none'}.")
        out = {"title": name, "players": ["PlayerA", "PlayerB"], "simulated": [], "world": "flat", "mods": [],
               "options": {}, "viewDistance": 8, "renderDistance": 12, "panelCorner": "top-right", **read_json(file)}
        if not 1 <= len(out["players"]) <= 4:
            raise Problem(f"{file}: a session has one to four players.")
        if "session" not in out:
            raise Problem(f'{file}: "session" must name the session\'s class.')
        if out["panelCorner"] not in ("top-right", "bottom-right"):
            raise Problem(f'{file}: "panelCorner" is "top-right" or "bottom-right".')
        unknown = set(out["simulated"]) - set(out["players"])
        if unknown:
            raise Problem(f"{file}: simulated, but not among the players: {', '.join(sorted(unknown))}.")
        return out

    def versions(self):
        given = self.config["versions"]
        if "catalog" not in given:
            return given
        text = (self.root / given["catalog"]).read_text()
        out = {}
        for name in ("moddev", "neoforge"):
            found = re.search(rf'^\s*{re.escape(given.get(name, name))}\s*=\s*"([^"]+)"', text, re.M)
            if not found:
                raise Problem(f"{given['catalog']} has no version {given.get(name, name)}.")
            out[name] = found.group(1)
        return out

    def values(self, root):
        """What the mod's own build puts into its neoforge.mods.toml."""
        wanted = self.config.get("values", {})
        if isinstance(wanted, dict):
            return wanted
        file = root / self.config.get("properties", "gradle.properties")
        text = (file if file.is_file() else self.root / file.name).read_text()
        properties = dict(re.findall(r"^\s*([\w.]+)\s*=\s*(.*?)\s*$", text, re.M))
        return {name: properties[name] for name in wanted}

    def paths(self, kind, root):
        """Those of the mod's directories or files that this product has."""
        return [str(root / p) for p in self.config.get(kind, []) if (root / p).exists()]

    def git(self, *arguments):
        done = subprocess.run(["git", *arguments], cwd=self.root, capture_output=True, text=True)
        return done.stdout.strip() if done.returncode == 0 else None


def read_json(file):
    try:
        return json.loads(pathlib.Path(file).read_text())
    except ValueError as e:
        raise Problem(f"{file}: {e}") from None


def product(project, ref, patch):
    """The product to run: (name, directory or None for this worktree, what the description says of it)."""
    dirty = project.git("status", "--porcelain", "--", *project.tops()) or ""
    says = {"commit": project.git("rev-parse", "HEAD"), "ref": ref, "patch_sha256": None}
    if ref is None and patch is None:
        return "worktree", None, says
    if ref is not None:
        commit = project.git("rev-parse", "--verify", f"{ref}^{{commit}}")
        if commit is None:
            raise Problem(f"There is no commit {ref}.")
        says["commit"] = commit
        name = commit[:12]
    else:
        name = "worktree"
    chosen = None
    if patch is not None:
        patch = pathlib.Path(patch)
        if patch.is_dir():
            all_patches = sorted(patch.glob("*.patch"))
            if not all_patches:
                raise Problem(f"There is no .patch file in {patch}.")
            patch = all_patches[int.from_bytes(os.urandom(4), "big") % len(all_patches)]
        chosen = patch.read_bytes()
        says["patch_sha256"] = hashlib.sha256(chosen).hexdigest()
        name += "-" + says["patch_sha256"][:12]
        if ref is None:
            tree = hashlib.sha256()
            for top in project.tops():
                for file in sorted((project.root / top).rglob("*")):
                    if file.is_file() and "build" not in file.relative_to(project.root).parts:
                        tree.update(str(file).encode() + file.read_bytes())
            name += "-" + tree.hexdigest()[:8]
    directory = project.work / "products" / name
    if not directory.exists():
        partial = pathlib.Path(tempfile.mkdtemp(prefix=name, dir=ensure(project.work / "products")))
        try:
            if ref is not None:
                tops = [t for t in project.tops() if project.git("rev-parse", "--verify", f"{says['commit']}:./{t}")]
                archive = subprocess.Popen(["git", "archive", says["commit"], *tops], cwd=project.root,
                                           stdout=subprocess.PIPE)
                subprocess.run(["tar", "-x", "-C", str(partial)], stdin=archive.stdout, check=True)
                if archive.wait() != 0:
                    raise Problem(f"The product at {ref} could not be read from git.")
            else:
                for top in project.tops():
                    source = project.root / top
                    if source.is_dir():
                        shutil.copytree(source, partial / top, ignore=shutil.ignore_patterns("build", "run", ".git"))
                    elif source.exists():
                        ensure((partial / top).parent)
                        shutil.copy2(source, partial / top)
            if chosen is not None:
                done = subprocess.run(["patch", "-p1", "--batch", "--forward"], cwd=partial, input=chosen,
                                      capture_output=True)
                if done.returncode != 0:
                    raise Problem("The patch does not fit this product.")
            partial.rename(directory)
        except OSError as e:
            if not directory.exists():  # else another run was quicker
                raise Problem(f"The product could not be copied: {e}") from None
        finally:
            shutil.rmtree(partial, ignore_errors=True)
    if dirty and ref is None:
        says["changes"] = True
    return name, directory, says


def tops(project):
    """The first parts of all the mod's paths: what is copied of another commit."""
    names = [pathlib.PurePath(p).parts[0] for kind in ("sources", "resources", "accessTransformers")
             for p in project.config.get(kind, [])]
    if isinstance(project.config.get("values"), list):
        names.append(project.config.get("properties", "gradle.properties"))
    return list(dict.fromkeys(names))


Project.tops = tops


def ensure(directory):
    directory.mkdir(parents=True, exist_ok=True)
    return directory


# Building.

def java_home():
    given = os.environ.get("JAVA_HOME")
    if given and (pathlib.Path(given) / "bin/java").exists():
        return given
    if sys.platform == "darwin":
        found = subprocess.run(["/usr/libexec/java_home", "-v", "21"], capture_output=True, text=True)
        if found.returncode == 0:
            return found.stdout.strip()
    for place in ("/Library/Java/JavaVirtualMachines/*21*/Contents/Home", "/usr/lib/jvm/*21*"):
        for home in sorted(pathlib.Path("/").glob(place[1:])):
            if (home / "bin/java").exists():
                return str(home)
    raise Problem("A Java 21 JDK is needed; set JAVA_HOME.")


def environment(project):
    """For Gradle and the game: IPv4, a temporary directory Java may write to, and where a sandbox makes the user's
    Gradle home read-only, a copy of it."""
    env = {**os.environ, "JAVA_HOME": java_home()}
    options = env.get("JAVA_TOOL_OPTIONS", "").split()
    for name, value in (("java.net.preferIPv4Stack", "true"), ("java.io.tmpdir", tempfile.gettempdir())):
        if not any(o.startswith(f"-D{name}=") for o in options):
            options.append(f"-D{name}={value}")
    env["JAVA_TOOL_OPTIONS"] = " ".join(options)
    user = pathlib.Path("~/.gradle").expanduser()
    if "GRADLE_USER_HOME" not in env and user.is_dir() and not os.access(user, os.W_OK):
        home = project.root / ".gradle-home"
        if not home.is_dir():
            home = project.work / "gradle-home"
        if not home.is_dir():
            partial = pathlib.Path(tempfile.mkdtemp(prefix="gradle-home", dir=ensure(project.work)))
            for part in ("caches", "wrapper"):
                if (user / part).is_dir():  # -c: a copy that takes no space (macOS)
                    flags = "-cR" if sys.platform == "darwin" else "-R"
                    subprocess.run(["cp", flags, str(user / part), str(partial / part)], check=True)
            partial.rename(home)
        env["GRADLE_USER_HOME"] = str(home)
    return env


@contextlib.contextmanager
def lock(file):
    ensure(file.parent)
    with open(file, "w") as held:
        fcntl.flock(held, fcntl.LOCK_EX)
        yield


def slug(name):
    return re.sub(r"\W", "_", name)


def build(project, name, product_name, product_directory, into, log):
    """Compiles the tool, the product and the session, and puts what is run into `into`. Returns the launches."""
    versions, current = project.versions(), project.root
    session = project.home / name
    addon = project.config.get("addon", {})
    out = project.work / "build" / product_name
    side = "session_" + slug(name)
    transformers = project.paths("accessTransformers", current)
    plan = {"mod": project.config["mod"], "build": str(out), "launch": str(out / f"launch-{side}"), "side": side,
            "neoforge": versions["neoforge"], "values": project.values(current),
            "sources": project.paths("sources", current), "resources": project.paths("resources", current),
            "sideSources": [str(session / "src")]
            + ([str(project.home / addon["sources"])] if addon.get("sources") else [])}
    if product_directory is not None:
        plan["productSources"] = project.paths("sources", product_directory)
        plan["productResources"] = project.paths("resources", product_directory)
        mine = [pathlib.Path(p).read_bytes() for p in transformers]
        transformers += [p for p in project.paths("accessTransformers", product_directory)
                         if pathlib.Path(p).read_bytes() not in mine]
    plan["accessTransformers"] = transformers
    env = environment(project)
    with lock(project.work / "build.lock"):
        file = ensure(out) / f"plan-{side}.json"
        file.write_text(json.dumps(plan, indent=1))
        command = [str(project.gradlew), "--no-daemon", "--console=plain", "-q", "-p", str(TOOL),
                   "--project-cache-dir", str(project.work / "gradle-cache"),
                   f"-Psession.moddev={versions['moddev']}", f"-Psession.plan={file}", "writeLaunch"]
        for mode in (["--offline"], []):
            with open(log, "wb") as output:
                code = run_child([*command[:1], *mode, *command[1:]], env, output)
            text = log.read_text(errors="replace")
            if code == 0 or "offline mode" not in text:
                break
        if code != 0:
            raise Problem(*build_errors(text, project), f"The whole log: {log}")
        shutil.rmtree(into, ignore_errors=True)
        ensure(into)
        sets = ["main", side, "current" if product_directory is None else "product"]
        # A later build must not change what this run has loaded or will load.
        for kind in ("classes/java", "resources"):
            for one in sets:
                if (out / kind / one).is_dir():
                    shutil.copytree(out / kind / one, into / kind / one)
        shutil.copytree(out / f"launch-{side}", into / "launch")
        for copied in (into / "launch").rglob("*"):
            if copied.is_file():
                text = copied.read_text()
                for kind in ("classes/java", "resources"):
                    text = text.replace(str(out / kind) + "/", str(into / kind) + "/")
                copied.write_text(text.replace(str(out / f"launch-{side}"), str(into / "launch")))
    return {kind: json.loads((into / "launch" / f"{kind}.json").read_text())
            for kind in ("server", "client", "clientData")}


def run_child(command, env, output, timeout=1800, cwd=None):
    """A child in its own process group, which ends with this program."""
    child = subprocess.Popen(command, env=env, stdin=subprocess.DEVNULL, stdout=output, stderr=subprocess.STDOUT,
                             start_new_session=True, cwd=cwd)
    try:
        return child.wait(timeout)
    finally:
        end([child])


def build_errors(text, project):
    """The compiler's messages, with file and line, or else what Gradle says went wrong."""
    out = []
    lines = text.splitlines()
    for i, line in enumerate(lines):
        found = re.match(r"(?:e: )?(?:file://)?(/.*?\.(?:java|kts)):(\d+):\s*(error: )?(.*)", line)
        if found and "warning:" not in line:
            file = pathlib.Path(found.group(1))
            with contextlib.suppress(ValueError):
                file = file.relative_to(project.root)
            source = lines[i + 1].strip() if i + 1 < len(lines) else ""
            out.append(f"{file}:{found.group(2)}: {found.group(4)}" + (f"   ({source[:80]})" if source else ""))
            for extra in lines[i + 3:i + 5]:
                if extra.strip().startswith(("symbol:", "location:")):
                    out.append("    " + " ".join(extra.split()))
    if not out:
        start = next((i for i, l in enumerate(lines) if "What went wrong" in l), max(0, len(lines) - 12))
        out = [l for l in lines[start:start + 12] if l.strip()]
    if len(out) > 20:
        out = [*out[:20], f"... and {len(out) - 20} lines more"]
    return ["The build failed.", *out]


def command(launch, properties, extra=(), memory="2G"):
    if "command" in launch:  # the tool's own tests put another program in the game's place
        return [*launch["command"], *(f"-D{k}={v}" for k, v in properties.items())]
    temporary = tempfile.gettempdir()
    out = [launch["java"], f"-Xmx{memory}", f"-Djava.io.tmpdir={temporary}", f"-Djna.tmpdir={temporary}"]
    out += [a for a in launch["jvm"] if a != "-Duser.variant" and not a.startswith("-Xmx")]
    out += [f"-D{key}={value}" for key, value in properties.items()]
    return [*out, "-cp", launch["classpath"], launch["main"], *launch["args"], *extra]


def list_steps(project, session, launch, work, seed, env):
    """The session's steps, from a plain Java if its class allows that, or else from the game itself."""
    done = subprocess.run([launch["java"], f"-Dsession.seed={seed}", "-cp", launch["classpath"], "session.Plan",
                           session["session"]], capture_output=True, text=True, env=env, stdin=subprocess.DEVNULL,
                          cwd=ensure(work))  # the game's logging makes its files where it is started
    for line in done.stdout.splitlines():
        if line.startswith("STEPS "):
            return json.loads(line[6:]), None
    why = next((l for l in done.stderr.splitlines() if l.startswith(("Exception", "Caused by"))), done.stderr[-300:])
    if "ClassNotFoundException: " + session["session"] in done.stderr:
        raise Problem(f"There is no class {session['session']}, which session.json names.")
    file = ensure(work) / "steps.json"
    directory = prepare_server(work / "list", session, free_port())
    with open(work / "list.log", "wb") as log:
        code = subprocess.Popen(command(launch, {"session.out": work, "session.list": file, "session.seed": seed,
                                                 "session.class": session["session"]}), cwd=directory, env=env,
                                stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT,
                                start_new_session=True)
        try:
            code.wait(START)
        except subprocess.TimeoutExpired:
            pass
        finally:
            end([code])
    listed = json.loads(file.read_text()) if file.is_file() else {"error": why}
    if "error" in listed:
        raise Problem(f"The session's class cannot be used: {listed['error']}")
    return listed["steps"], why


# What a server and a client need.

def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def offline_uuid(name):
    digest = bytearray(hashlib.md5(f"OfflinePlayer:{name}".encode()).digest())
    digest[6], digest[8] = digest[6] & 0x0F | 0x30, digest[8] & 0x3F | 0x80
    return str(uuid.UUID(bytes=bytes(digest)))


def prepare_server(directory, session, port, mods=(), world=None):
    ensure(directory)
    # The Minecraft EULA (https://aka.ms/MinecraftEULA), as for a mod's other development servers.
    (directory / "eula.txt").write_text("eula=true\n")
    properties = {**SERVER_PROPERTIES, "server-port": port, "view-distance": session["viewDistance"],
                  **session.get("server", {})}
    (directory / "server.properties").write_text("".join(f"{k}={v}\n" for k, v in properties.items()))
    (directory / "ops.json").write_text(json.dumps([{"uuid": offline_uuid(n), "name": n, "level": 4,
                                                     "bypassesPlayerLimit": False} for n in session["players"]]))
    if world is not None and not (directory / "world").exists():
        clone(world, directory / "world")
    install(mods, directory)
    return directory


def prepare_client(directory, session, mods=()):
    ensure(directory)
    options = {**CLIENT_OPTIONS, "renderDistance": session["renderDistance"], **session["options"]}
    (directory / "options.txt").write_text("".join(f"{k}:{v}\n" for k, v in options.items()))
    install(mods, directory)
    return directory


def clone(source, target):
    ensure(target.parent)
    flags = "-cR" if sys.platform == "darwin" else "-R"
    subprocess.run(["cp", flags, str(source), str(target)], check=True)
    (target / "session.lock").unlink(missing_ok=True)


def install(mods, directory):
    if mods:
        for jar in mods:
            shutil.copy2(jar, ensure(directory / "mods") / jar.name)


def fetch_mods(project, name, session):
    """The other mods' files: a local jar, an unpacked directory, or an address with a SHA-256, fetched once."""
    out = []
    for mod in session["mods"]:
        if "directory" in mod:
            source = (project.home / name / mod["directory"]).resolve()
            jar = ensure(project.work / "mods") / f"{source.name}-{os.getpid()}.jar"
            with zipfile.ZipFile(jar, "w") as z:
                for file in sorted(source.rglob("*")):
                    if file.is_file():
                        z.write(file, file.relative_to(source))
            kept = jar.with_name(f"{source.name}-{hashlib.sha256(jar.read_bytes()).hexdigest()[:12]}.jar")
            jar.rename(kept)
            out.append(kept)
            continue
        if "file" in mod:
            jar = (project.home / name / mod["file"]).resolve()
            if not jar.is_file():
                raise Problem(f"The mod {jar} is not there.")
        else:
            wanted = mod.get("sha256", "").lower()
            if not re.fullmatch(r"[0-9a-f]{64}", wanted):
                raise Problem(f"The mod {mod['url']} needs its sha256 in session.json.")
            base = pathlib.PurePosixPath(urllib.parse.urlparse(mod["url"]).path).name or "mod.jar"
            jar = ensure(project.work / "mods" / wanted[:16]) / base
            if not jar.is_file():
                try:
                    request = urllib.request.Request(mod["url"], headers={"User-Agent": "minecraft-session-tool"})
                    data = urllib.request.urlopen(request, timeout=60).read()
                except OSError as e:
                    raise Problem(f"{mod['url']} could not be downloaded: {e}") from None
                partial = jar.with_suffix(f".{os.getpid()}.partial")
                partial.write_bytes(data)
                if hashlib.sha256(data).hexdigest() == wanted:
                    partial.rename(jar)
                else:
                    partial.unlink()
                    raise Problem(f"{mod['url']} is not the file with the sha256 {wanted}.")
        if "sha256" in mod and hashlib.sha256(jar.read_bytes()).hexdigest() != mod["sha256"].lower():
            raise Problem(f"{jar} does not have the sha256 that session.json gives.")
        out.append(jar)
    return out


# Running.

def end(children, patience=10):
    """Stops programs and everything they started: SIGTERM to each group, and after a while SIGKILL."""
    for child in children:
        if child.poll() is None:
            _signal(child, signal.SIGTERM)
    until = time.monotonic() + patience
    for child in children:
        try:
            child.wait(max(0.0, until - time.monotonic()))
        except subprocess.TimeoutExpired:
            pass
        _signal(child, signal.SIGKILL)  # the group, whether or not its first program has ended
        child.wait()


def _signal(child, what):
    with contextlib.suppress(ProcessLookupError, PermissionError):
        os.killpg(child.pid, what)


class Run:
    """One server, restarted when a step asks for it, and its clients."""

    def __init__(self, directory, work, session, launches, env, base, *, addon=None, steps=(), headless=False,
                 unattended=False, delay=0, jitter=0, rate=None, press="", stay=False, profile=False, seed=0, mods=(),
                 world=None, making_world=False, say=lambda text: None):
        self.directory, self.work, self.session, self.launches = ensure(directory), ensure(work), session, launches
        self.env, self.base, self.steps, self.headless, self.unattended = env, base, steps, headless, unattended
        self.delay, self.jitter, self.rate, self.press = delay, jitter, rate, press
        self.stay, self.profile, self.seed, self.mods, self.world = stay, profile, seed, mods, world
        self.addon, self.making_world, self.say = addon or {}, making_world, say
        self.logs = ensure(self.directory / "logs")
        self.events_file = self.directory / "events.jsonl"
        self.events_file.touch()
        self.read_to = 0
        self.rest = b""
        self.children = []
        self.failed = False
        self.cannot_start = None
        self.ended = False
        self.staying = False
        self.restart = None
        self.now_step, self.now_attempt = 0, 1
        self.proxy = None
        self.network = None
        self.programs = []

    def t(self):
        return round((time.monotonic_ns() - self.base) / 1e9, 4)

    def event(self, kind, **values):
        line = json.dumps({"t": self.t(), "step": self.now_step, "attempt": self.now_attempt, "kind": kind,
                           "by": "launcher", **values}, ensure_ascii=False) + "\n"
        with open(self.events_file, "ab", buffering=0) as f:
            f.write(line.encode())

    def fail(self, text, **values):
        self.failed = True
        self.event("error", text=text, **values)
        self.say(text)

    def new_events(self):
        with open(self.events_file, "rb") as f:
            f.seek(self.read_to)
            data = f.read()
        self.read_to += len(data)
        *lines, self.rest = (self.rest + data).split(b"\n")
        for line in lines:
            with contextlib.suppress(ValueError):
                yield json.loads(line)

    def take_events(self):
        for e in self.new_events():
            kind = e.get("kind")
            if e.get("by") == "server" and "step" in e:
                self.now_step, self.now_attempt = e["step"], e.get("attempt", 1)
            if kind == "restart":
                self.restart = e
            elif kind == "restart-cancelled":
                self.restart = None
            elif kind == "session-end":
                self.ended = True
            elif kind == "staying":
                self.staying = True
                self.say(f"All steps are done; the server stays. Stop it with: session send {self.directory} stop")
            elif kind == "cannot-start":
                self.cannot_start = e.get("text", "") + (f" at {e['at']}" if e.get("at") else "")
            elif kind == "step-begin":
                # Whoever plays also sees the terminal.
                self.say(f"step {e['step']}: {e.get('blind') or e['title']} ({e['seconds']} s)")
            elif kind in ("error", "check") and (kind == "error" or e.get("result") == "FAILED"):
                self.say(f"  {'FAILED' if kind == 'check' else 'error'} step {e['step']}: "
                         f"{e.get('what') or e.get('text')}"
                         + (f" ({e['detail']})" if e.get("detail") else "") + (f" at {e['at']}" if e.get("at") else ""))

    def properties(self, program):
        out = {"session.out": self.directory, "session.base": self.base, "session.program": program,
               "session.players": ",".join(self.session["players"]), "session.seed": self.seed,
               "session.class": self.session["session"]}
        if self.addon.get("server"):
            out["session.addon"] = self.addon["server"]
        if self.profile:
            out_file = self.directory / f"{program}-{len(self.programs) + 1}.jfr"
            self.profile_option = f"-XX:StartFlightRecording=filename={out_file},settings=profile,dumponexit=true"
        return out

    def begin(self, program, kind, properties, directory, extra=()):
        number = 1 + sum(p["program"] == program for p in self.programs)
        line = command(self.launches[kind], properties, extra, "3G" if kind == "client" else "2G")
        if self.profile and "command" not in self.launches[kind]:
            line.insert(1, self.profile_option)
        log = open(self.logs / f"{program}-{number}.log", "wb")
        try:
            child = subprocess.Popen(line, cwd=directory, env=self.env, stdin=subprocess.DEVNULL, stdout=log,
                                     stderr=subprocess.STDOUT, start_new_session=True)
        except OSError as e:
            raise Problem(f"{program} could not be started: {e}") from None
        finally:
            log.close()
        self.children.append(child)
        self.programs.append({"program": program, "log": f"logs/{program}-{number}.log", "started": self.t()})
        child.entry = self.programs[-1]
        return child

    def start_server(self, port, more=None):
        directory = prepare_server(self.work / "server", self.session, port, self.mods, self.world)
        properties = {**self.properties("server"), "session.steps": ",".join(map(str, self.steps)),
                      "session.simulated": ",".join(self.session["simulated"]),
                      "session.state": self.work / "state.properties", "session.alive": self.work / "alive",
                      "session.control": self.directory / "control.json",
                      "session.delay": self.delay, "session.jitter": self.jitter,
                      "session.viewDistance": self.session["viewDistance"],
                      "session.renderDistance": self.session["renderDistance"]}
        if self.rate:
            properties["session.rate"] = self.rate
        if self.press:
            properties["session.press"] = self.press
        for name in ("headless", "unattended", "stay"):
            if getattr(self, name):
                properties[f"session.{name}"] = "true"
        if self.making_world:
            properties["session.makeWorld"] = "true"
        if self.proxy:
            properties["session.proxy"] = self.proxy.control
        (self.directory / "control.json").unlink(missing_ok=True)
        (self.work / "alive").unlink(missing_ok=True)
        self.alive = ("", time.monotonic())
        self.server_since = time.monotonic()
        return self.begin("server", "server", {**properties, **(more or {})}, directory)

    def start_client(self, number, names):
        player = names[number]
        directory = prepare_client(self.work / player, self.session, self.mods)
        address = f"127.0.0.1:{self.proxy.ports[player]}"
        properties = {**self.properties(player), "session.window": f"{number + 1}/{len(names)}",
                      "session.join": address, "session.panelCorner": self.session["panelCorner"]}
        if self.unattended:
            properties["session.unattended"] = "true"
        if self.addon.get("client"):
            properties["session.addon.client"] = self.addon["client"]
        if self.session.get("client"):
            properties["session.client"] = self.session["client"]
        return self.begin(player, "client", properties, directory,
                          ["--username", player, "--quickPlayMultiplayer", address])

    def record_network(self, player, direction, count, delay_ms, jitter_ms):
        if self.network is None:
            file = self.directory / "network.csv"
            self.network = csv.writer(open(file, "w", newline="", buffering=1), lineterminator="\n")
            columns = {"t": "s", "step": "", "attempt": "", "player": "", "direction": "", "bytes": "bytes",
                       "delay_ms": "ms", "jitter_ms": "ms"}
            (self.directory / "network.columns.json").write_text(json.dumps(columns))
            self.network.writerow(columns)
        self.network.writerow([self.t(), self.now_step, self.now_attempt, player, direction, count, delay_ms, jitter_ms])

    def stalled(self, server):
        """Why the run makes no progress, or None. Only asked when nobody is there to see it."""
        file = self.work / "alive"
        text = file.read_text() if file.exists() else ""
        if text != self.alive[0]:
            self.alive = (text, time.monotonic())
        still = time.monotonic() - self.alive[1]
        if still > (STALL if self.alive[0] else START):
            return f"the server has made no progress for {still:.0f} s" if self.alive[0] else \
                f"the server did not start within {still:.0f} s"
        return None

    def play(self):
        """Runs to the end. Returns True if every program did what it should."""
        real = [] if self.headless or self.making_world \
            else [p for p in self.session["players"] if p not in self.session["simulated"]]
        port = free_port()
        clients = []
        try:
            if real:
                self.proxy = delayproxy.Proxy(port, real, self.delay, self.jitter, self.record_network).start()
            server = self.start_server(port)
            to_start = list(range(len(real)))
            while True:
                time.sleep(0.1)
                self.take_events()
                if self.cannot_start is not None:
                    raise Problem(f"The session cannot start: {self.cannot_start}")
                if to_start and (self.directory / "control.json").exists():
                    clients.append(self.start_client(to_start.pop(0), real))
                for client in clients:
                    if client.poll() is not None and "exit" not in client.entry:
                        client.entry.update(exit=client.returncode, ended=self.t())
                        if not self.ended:
                            self.fail(f"{client.entry['program']}'s game ended before the session did "
                                      f"(exit status {client.returncode}); see {client.entry['log']}")
                            return False
                if server.poll() is not None:
                    self.take_events()
                    server.entry.update(exit=server.returncode, ended=self.t())
                    if self.ended:
                        break
                    if self.restart is None:
                        if self.cannot_start is not None:
                            continue
                        self.fail(f"the server ended unexpectedly (exit status {server.returncode}); "
                                  f"see {server.entry['log']}")
                        return False
                    how, self.restart = self.restart, None
                    if how["how"] == "product":
                        self.event("step-end", title="", outcome="done", note="ended by the product, as expected")
                    self.event("server-ended", how=how["how"], exit=server.returncode)
                    server = self.start_server(port, how.get("properties"))
                    continue
                if (self.headless or self.unattended) and (why := self.stalled(server)):
                    _signal(server, signal.SIGQUIT)  # Java writes what its threads do into the log
                    time.sleep(1)
                    self.fail(f"{why}; its threads are at the end of {server.entry['log']}")
                    return False
            for client in clients:  # they close themselves ten seconds after the end
                with contextlib.suppress(subprocess.TimeoutExpired):
                    client.wait(20)
            return not self.failed
        finally:
            end(self.children)
            for child in self.children:
                child.entry.setdefault("exit", child.returncode)
                child.entry.setdefault("ended", self.t())
            if self.proxy:
                self.proxy.stop()
            self.take_events()
            (self.directory / "control.json").unlink(missing_ok=True)


def kept_world(project, name, session, launches, env, addon, product_name, again, mods, say):
    """The world that the session's own code makes, made once for each state of that code."""
    code = hashlib.sha256(product_name.encode())
    places = [project.home / name / "src", project.home / name / "session.json"]
    if addon.get("sources"):
        places.append(project.home / addon["sources"])
    for place in places:
        for file in sorted(place.rglob("*")) if place.is_dir() else [place]:
            if file.is_file():
                code.update(str(file.relative_to(project.home)).encode() + b"\0" + file.read_bytes())
    world = project.work / "worlds" / f"{slug(name)}-{code.hexdigest()[:16]}"
    with lock(project.work / "worlds" / f"{slug(name)}.lock"):
        if again:
            shutil.rmtree(world, ignore_errors=True)
        if not world.exists():
            say("Making the session's world; it is kept for later runs.")
            work = project.work / "worlds" / f"making-{os.getpid()}"
            run = Run(work / "recording", work, session, launches, env, time.monotonic_ns(), addon=addon,
                      headless=True, making_world=True, mods=mods, say=say, rate=1000)
            if not run.play():
                raise Problem(f"The world could not be made; see {work / 'recording/logs'}")
            (work / "server/world").rename(world)
            shutil.rmtree(work, ignore_errors=True)
    return world


def choose(steps, first, last):
    """The numbers of the steps to play. One that goes on from the step before it is taken with that one."""
    if not steps:
        raise Problem("The session has no steps.")
    last = min(last or len(steps), len(steps))
    if not 1 <= first <= last:
        raise Problem(f"There are steps 1 to {len(steps)}.")
    while first > 1 and steps[first - 1]["continues"]:
        first -= 1
    return list(range(first, last + 1))


def shares(steps, chosen, jobs):
    """The steps shared out so that the longest share is short; those that go on from each other stay together."""
    chains = []
    for number in chosen:
        if steps[number - 1]["continues"] and chains:
            chains[-1].append(number)
        else:
            chains.append([number])
    out = [[] for _ in range(max(1, min(jobs, len(chains))))]
    length = [0] * len(out)
    for chain in sorted(chains, key=lambda c: -sum(steps[n - 1]["seconds"] + 5 for n in c)):
        i = length.index(min(length))
        out[i] += chain
        length[i] += sum(steps[n - 1]["seconds"] + 5 for n in chain)
    return [sorted(share) for share in out]


def machine():
    out = {"system": platform.platform(), "cores": os.cpu_count()}
    for key, name in (("processor", "machdep.cpu.brand_string"), ("memory_bytes", "hw.memsize")):
        found = subprocess.run(["sysctl", "-n", name], capture_output=True, text=True) \
            if sys.platform == "darwin" else None
        if found and found.returncode == 0:
            out[key] = found.stdout.strip()
    return out


def on_battery():
    if sys.platform != "darwin":
        return False
    with contextlib.suppress(OSError):
        return "Battery Power" in subprocess.run(["pmset", "-g", "batt"], capture_output=True, text=True).stdout
    return False


def new_run_directory(project, name):
    stamp = f"{name}-{datetime.datetime.now():%Y%m%d-%H%M%S}"
    ensure(project.runs)
    for i in range(1, 100):
        directory = project.runs / (stamp if i == 1 else f"{stamp}-{i}")
        with contextlib.suppress(FileExistsError):
            directory.mkdir()
            return directory
    raise Problem("No new run directory could be made.")


def _stop(number, frame):
    raise KeyboardInterrupt


def run(project, name, options, say):
    """`session run`. Returns the exit status and the run's directory."""
    session = project.session(name)
    if options.headless and options.unattended:
        raise Problem("--headless opens no window and --unattended needs them; choose one.")
    if options.jobs > 1 and not options.headless:
        raise Problem("--jobs needs --headless.")
    if options.jobs > 1 and options.stay:
        raise Problem("--stay needs one server; leave --jobs out.")
    for signum in (signal.SIGINT, signal.SIGTERM, signal.SIGHUP):
        signal.signal(signum, _stop)
    directory = new_run_directory(project, name)
    work = ensure(project.work / directory.name)
    base = time.monotonic_ns()
    describe = {"run": directory.name, "session": name, "title": session["title"],
                "started": f"{datetime.datetime.now():%Y-%m-%d %H:%M:%S}", "base_wall_ms": time.time_ns() // 1_000_000,
                "commit": project.git("rev-parse", "HEAD"),
                "changes": (project.git("status", "--porcelain") or "").splitlines()[:50],
                "players": session["players"], "simulated": session["players"] if options.headless
                else session["simulated"],
                "mode": "headless" if options.headless else "unattended" if options.unattended else "windowed",
                "options": {k: v for k, v in vars(options).items() if v not in (None, False, "") and k in (
                    "step", "last", "delay", "jitter", "rate", "jobs", "press", "world", "stay", "profile")},
                "machine": machine(), "programs": [], "steps": [], "chosen": [], "shares": []}
    # Keys that the session itself wants pressed when nobody can.
    press = options.press or (session.get("press", "") if options.headless else "")
    if press:
        describe["options"]["press"] = press
    runs, problem, status = [], None, 1
    awake = None
    try:
        product_name, product_directory, describe["product"] = product(project, options.product, options.patch)
        mods = fetch_mods(project, name, session)
        describe["mods"] = [{"file": m.name, "sha256": hashlib.sha256(m.read_bytes()).hexdigest()} for m in mods]
        say(f"{directory.name}: building")
        env = environment(project)
        launches = build(project, name, product_name, product_directory, work / "build",
                         ensure(directory / "logs") / "build.log")
        seed = describe["seed"] = int.from_bytes(os.urandom(4), "big")
        steps, _ = list_steps(project, session, launches["server"], work, seed, env)
        chosen = choose(steps, options.step, options.last)
        describe["steps"], describe["chosen"] = steps, chosen
        addon = project.config.get("addon", {})
        world = None
        if options.world:
            source = pathlib.Path(options.world)
            source = project.work / (source.name if source.name else options.world)
            world = next((p for p in (source / "server/world", source / "share-1/server/world") if p.is_dir()), None)
            if world is None:
                raise Problem(f"The run {options.world} has left no world in {project.work}.")
        elif session["world"] == "kept":
            world = kept_world(project, name, session, launches, env, addon, product_name, options.new_world, mods, say)
        elif session["world"] != "flat":
            raise Problem(f'"world" in session.json is "flat" or "kept", not "{session["world"]}".')
        if not options.headless:
            if on_battery():
                describe["battery"] = True
                say("WARNING: on battery. Frame times mean nothing; plug the computer in.")
            if sys.platform == "darwin":
                awake = subprocess.Popen(["caffeinate", "-di", "-w", str(os.getpid())], start_new_session=True)
        parts = shares(steps, chosen, options.jobs)
        for i, part in enumerate(parts):
            sub = "" if len(parts) == 1 else f"share-{i + 1}"
            runs.append(Run(directory / sub, work / sub, session, launches, env, base, addon=addon, steps=part,
                            headless=options.headless, unattended=options.unattended, delay=options.delay,
                            jitter=options.jitter, rate=options.rate, press=press, stay=options.stay,
                            profile=options.profile, seed=seed, mods=mods, world=world, say=say))
        describe["shares"] = [r.directory.name for r in runs] if len(runs) > 1 else []
        write_json(directory / "run.json", describe)
        say(f"playing {len(chosen)} step(s), {sum(steps[n - 1]['seconds'] for n in chosen)} s"
            + (f", on {len(runs)} servers" if len(runs) > 1 else ""))
        play(runs)
    except Problem as e:
        problem, status = str(e), 2
    except KeyboardInterrupt:
        for r in runs or [None]:
            if r is not None:
                r.fail("the run was interrupted")
        problem = None if runs else "The run was interrupted before it began."
    finally:
        for signum in (signal.SIGINT, signal.SIGTERM, signal.SIGHUP):
            signal.signal(signum, signal.SIG_IGN)  # what is left takes a few seconds
        for r in runs:
            end(r.children)
        if awake:
            end([awake])
        describe["programs"] = [{**({"share": r.directory.name} if len(runs) > 1 else {}), **p}
                                for r in runs for p in r.programs]
        describe["seconds"] = round((time.monotonic_ns() - base) / 1e9, 1)
        if problem:
            describe["problem"] = problem
        describe["channels"] = columns(directory)
        write_json(directory / "run.json", describe)
        shutil.rmtree(work / "build", ignore_errors=True)
    result = recording.Recording(directory)
    summary, fine = recording.summary(result)
    (directory / "summary.md").write_text(summary)
    if status != 2:
        status = 0 if fine else 1
    return status, directory, problem


def play(runs):
    """Several servers at once, each watched by a thread; one that fails does not end the others."""
    if len(runs) == 1:
        runs[0].play()
        return
    problems = []

    def one(r):
        try:
            r.play()
        except Problem as e:
            problems.append(e)
        except Exception as e:
            r.fail(f"the launcher failed: {e!r}")

    threads = [threading.Thread(target=one, args=(r,), daemon=True) for r in runs]
    for thread in threads:
        thread.start()
    for thread in threads:
        while thread.is_alive():
            thread.join(0.2)  # so that a signal is seen
    if problems:
        raise problems[0]


def columns(directory):
    """Gathers what each program wrote down of its channels."""
    out = {}
    for file in sorted(directory.rglob("*.columns.json")):
        with contextlib.suppress(ValueError):
            out[file.name.removesuffix(".columns.json")] = json.loads(file.read_text())
        file.unlink()
    return out


def write_json(file, value):
    partial = file.with_suffix(".partial")
    partial.write_text(json.dumps(value, indent=1, ensure_ascii=False) + "\n")
    partial.replace(file)


def load_client(project, session, launches, work, env):
    """Loads the client classes in a run of the data generator, which opens no window. Returns what is wrong, or None."""
    directory = ensure(work / "client-data")
    addon = project.config.get("addon", {})
    properties = {"session.checkClient": "true", "session.class": session["session"]}
    if addon.get("client"):
        properties["session.addon.client"] = addon["client"]
    if session.get("client"):
        properties["session.client"] = session["client"]
    log = work / "client-data.log"
    with open(log, "wb") as output:
        try:
            run_child(command(launches["clientData"], properties), env, output, 300, directory)
        except subprocess.TimeoutExpired:
            return "the data generator did not end within 5 minutes"
    text = log.read_text(errors="replace")
    if "Session: the client classes load" in text:
        return None
    lines = [l for l in text.splitlines() if "Exception" in l or "Error" in l or "error" in l]
    return "\n".join(l[:300] for l in lines[:8]) or text[-800:]
