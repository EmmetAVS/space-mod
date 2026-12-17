"""Lending the user's stored OpenCode login for one provider to a sandboxed OpenCode session.

OpenCode 2.x keeps logins as rows in a SQLite database in its data directory. A harness session has
its own data directory, so it starts with none. What this module does, for the selected model's
provider only:

- reads that provider's active login from the user's database, read-only;
- writes the access token, without the refresh token, into the session's database. OpenCode treats
  `expires: 0` as never stale, so the session never tries to refresh it. The write itself runs
  inside the session's sandbox: the agent can write to that directory, and so could have planted a
  symlink that would redirect an unsandboxed write. API keys use the same sandboxed write, but
  require per-provider opt-in and cannot be refreshed;
- keeps the token current from a child process for as long as the session runs (OpenCode reads the
  credential again for each request), and deletes it when the session ends;
- leaves refreshing to OpenCode itself, run against the user's own database and state directory, so
  that its refresh lock and compare-and-set apply. No OAuth is implemented here.

OAuth refresh tokens stay private except for an explicitly opted-in GitHub Copilot device login:
OpenCode's native plugin requires that long-lived credential in its refresh field. The agent's shell
shares the session's sandbox and can read any lent credential while the session runs.
"""

from __future__ import annotations

import fcntl
import json
import os
import signal
import sqlite3
import subprocess
import sys
import time
import urllib.parse
from contextlib import contextmanager
from pathlib import Path

import backends
from harness_lib import HarnessError

# OpenCode refreshes a token once it is within 5 minutes of expiry. Stay just inside that, so that
# when we decide a refresh is due, OpenCode agrees.
REFRESH_WITHIN = 285
REFRESH_TIMEOUT = 60
SYNC_EVERY = 30
# Credential metadata a session needs to build requests. Anything else (e-mail, ...) is not copied.
METADATA = ("accountID", "clientID", "scopes", "models", "enterpriseUrl")


def provider_of(choice) -> str:
    return choice.model.split("#")[0].split("/", 1)[0]


def required(choice) -> bool:
    """Hosted OpenCode models other than OpenCode's own free ones run on the user's login."""
    return choice.backend == "opencode" and not choice.local and provider_of(choice) != "opencode"


def store_dirs() -> tuple[Path, Path]:
    """The user's own OpenCode data and state directories."""
    def xdg(name: str, default: str) -> Path:
        return (Path(os.environ.get(f"XDG_{name}_HOME") or Path.home() / default) / "opencode").resolve()
    return xdg("DATA", ".local/share"), xdg("STATE", ".local/state")


def store_db() -> Path:
    data = store_dirs()[0]
    path = Path(os.environ.get("OPENCODE_DB") or data / "opencode.db").expanduser().resolve()
    if not path.is_relative_to(data):
        raise HarnessError("OPENCODE_DB must be inside OpenCode's data directory so the sandbox can protect it.")
    return path


def safe_endpoint(value) -> bool:
    if not isinstance(value, str) or not value or any(c.isspace() or ord(c) < 32 for c in value):
        return False
    try:
        url = urllib.parse.urlsplit(value)
        return (url.scheme == "https" and bool(url.hostname) and url.username is None and url.password is None
                and url.port != 0 and not url.query and not url.fragment and "\\" not in value)
    except ValueError:
        return False


def read_login(provider: str, *, allow_api_key: bool = False, allow_copilot_login: bool = False) -> dict:
    """The provider's active credential from the user's store. Errors never quote stored values."""
    path = store_db()
    missing = f"OpenCode has no stored login for '{provider}'. Log in with: opencode auth login"
    if not path.exists():
        raise HarnessError(missing)
    try:
        db = sqlite3.connect(f"file:{urllib.parse.quote(str(path))}?mode=ro", uri=True, timeout=10)
        try:
            rows = db.execute("SELECT value, coalesce(active, 0) FROM credential WHERE integration_id = ?",
                              (provider,)).fetchall()
        finally:
            db.close()
    except sqlite3.Error as e:
        raise HarnessError(f"Could not read OpenCode's login database at {path} ({type(e).__name__}).") from None
    if not rows:
        raise HarnessError(missing)
    chosen = [value for value, active in rows if active] or [value for value, _ in rows]
    if len(chosen) != 1:
        raise HarnessError(f"OpenCode has several logins for '{provider}' and not exactly one is active. "
                           "Pick one in OpenCode, then retry.")
    malformed = f"OpenCode's stored login for '{provider}' is in a format this harness does not know."
    try:
        value = json.loads(chosen[0])
        kind = value["type"]
    except (ValueError, TypeError, KeyError):
        raise HarnessError(malformed) from None
    if provider == "github-copilot" and (kind != "oauth" or value.get("methodID") != "device"):
        raise HarnessError(malformed)
    if kind == "key":
        if not allow_api_key:
            raise HarnessError(f"OpenCode's active login for '{provider}' is an API key. To allow it, set "
                               f'providers.{provider}.allowApiKey to true in {backends.local_config_path()}. '
                               "API keys may incur charges and remain valid after the session ends.")
        if not isinstance(value.get("key"), str) or not value["key"].strip():
            raise HarnessError(malformed)
        return value
    if kind != "oauth":
        raise HarnessError(malformed)
    access, expires = value.get("access"), value.get("expires")
    if provider == "github-copilot" and value.get("methodID") == "device":
        if not allow_copilot_login:
            raise HarnessError("OpenCode's GitHub Copilot login is a long-lived credential. To allow it, set "
                               "providers.github-copilot.allowCopilotLogin to true in "
                               f"{backends.local_config_path()}.")
        metadata = value.get("metadata", {})
        if not (isinstance(access, str) and access.strip() and value.get("refresh") == access
                and type(expires) in (int, float) and expires == 0 and isinstance(metadata, dict)
                and all(safe_endpoint(metadata[k])
                        for k in ("apiEndpoint", "enterpriseUrl") if k in metadata)):
            raise HarnessError(malformed)
        return value
    if not (isinstance(access, str) and access and isinstance(value.get("methodID"), str)
            and isinstance(expires, (int, float))):
        raise HarnessError(malformed)
    if expires <= 0 or access == value.get("refresh"):
        raise HarnessError(f"OpenCode's login for '{provider}' has no short-lived access token, so lending it to a "
                           "session would hand over the login itself. This provider is not supported.")
    return value


def session_value(login: dict, *, copilot: bool = False) -> dict:
    if login["type"] == "key":
        return {"type": "key", "key": login["key"]}
    if copilot:
        metadata = login.get("metadata", {})
        return {"type": "oauth", "methodID": "device", "access": login["access"],
                "refresh": login["refresh"], "expires": 0,
                "metadata": {k: metadata[k] for k in ("apiEndpoint", "enterpriseUrl") if k in metadata}}
    metadata = login.get("metadata") or {}
    return {"type": "oauth", "methodID": login["methodID"], "access": login["access"], "refresh": "", "expires": 0,
            "metadata": {k: metadata[k] for k in METADATA if k in metadata}}


def seconds_left(login: dict) -> float:
    return login["expires"] / 1000 - time.time()


def current_login(choice, *, oauth_only: bool = False) -> dict:
    """The provider's login, refreshed by OpenCode first if its OAuth token is about to expire."""
    provider = provider_of(choice)
    login = read_login(provider, allow_api_key=choice.allow_api_key and not oauth_only,
                       allow_copilot_login=getattr(choice, "allow_copilot_login", False))
    if provider == "github-copilot" and login["type"] == "oauth" and login["methodID"] == "device":
        return login
    if login["type"] == "key" or seconds_left(login) > REFRESH_WITHIN:
        return login
    lock_path = backends.state_root() / "opencode-refresh.lock"
    lock_path.parent.mkdir(parents=True, exist_ok=True)
    with open(lock_path, "a") as lock:  # one refresh at a time across harness sessions
        fcntl.flock(lock, fcntl.LOCK_EX)
        login = read_login(provider)  # another session may have done it while we waited
        if seconds_left(login) > REFRESH_WITHIN:
            return login
        refresh_with_opencode(choice, login["access"])
        login = read_login(provider)
    if seconds_left(login) <= 0:
        raise HarnessError(f"OpenCode's login for '{provider}' has expired and OpenCode could not refresh it. "
                           "Check your connection, or log in again with: opencode auth login")
    return login


def refresher_profile(root: Path) -> str:
    writable = [*store_dirs(), root / "cache", root / "tmp"]
    for p in writable:
        if '"' in str(p) or "\n" in str(p):
            raise HarnessError(f"Cannot write a sandbox profile for the path {p!s}.")
    return "\n".join([
        "(version 1)", "(allow default)", "(deny lsopen)", "(deny appleevent-send)", "(deny file-write*)",
        '(allow file-write* (regex #"^/dev/(null|zero|tty.*|ptmx|fd/.*|dtracehelper)$"))',
        "(allow file-write* " + " ".join(f'(subpath "{p}")' for p in writable) + ")"]) + "\n"


def refresh_with_opencode(choice, stale_access: str, extra_env: dict | None = None) -> None:
    """Have OpenCode refresh the login in the user's own store.

    `opencode run` refreshes a stale token before it sends anything, so it is given a model endpoint
    nothing listens on and stopped as soon as the stored token changes: no inference happens. It gets
    an empty config directory (no global plugins or agents), no tool permissions, and a sandbox that
    can write only to OpenCode's data and state directories."""
    provider = provider_of(choice)
    root = backends.state_root() / "opencode-refresh"
    for d in ("config/opencode", "cache", "tmp"):
        (root / d).mkdir(parents=True, exist_ok=True)
    profile = root / "refresh.sb"
    profile.write_text(refresher_profile(root))
    data, state = store_dirs()
    config = {"provider": {provider: {"api": "http://127.0.0.1:9"}},
              "permissions": [{"action": "*", "resource": "*", "effect": "deny"}]}
    env = {k: v for k, v in os.environ.items() if k in backends.KEEP_ENV or k.startswith("LC_")}
    env.update({"XDG_DATA_HOME": str(data.parent), "XDG_STATE_HOME": str(state.parent),
                "XDG_CONFIG_HOME": str(root / "config"), "XDG_CACHE_HOME": str(root / "cache"), "TMPDIR": str(root / "tmp"),
                "OPENCODE_DISABLE_PROJECT_CONFIG": "1", "OPENCODE_DISABLE_CLAUDE_CODE": "1", "OPENCODE_DISABLE_AUTOUPDATE": "1",
                 "OPENCODE_CONFIG_CONTENT": json.dumps(config), **(extra_env or {})})
    if os.environ.get("OPENCODE_DB"):
        env["OPENCODE_DB"] = str(store_db())
    binary = backends.opencode_binary()
    cmd = [backends.SANDBOX_EXEC, "-f", str(profile), backends.shutil.which(binary) or binary,
           "run", "--standalone", "--model", choice.model.split("#")[0], "token refresh"]
    try:
        proc = subprocess.Popen(cmd, cwd=root / "tmp", env=env, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, start_new_session=True)
    except OSError as e:
        raise HarnessError(f"Could not start OpenCode to refresh the '{provider}' login: {e.strerror}") from None
    deadline = time.monotonic() + REFRESH_TIMEOUT
    try:
        while time.monotonic() < deadline and proc.poll() is None:
            if read_login(provider)["access"] != stale_access:
                return
            time.sleep(0.2)
    finally:
        if proc.poll() is None:
            os.killpg(proc.pid, signal.SIGKILL)
        proc.wait()


# Run with `python -I -c` inside the session's sandbox. Arguments: database, provider. The credential,
# or null to delete, arrives on stdin so that it is never in an argument list or the environment.
WRITER = """
import json, sqlite3, sys, time
value = json.load(sys.stdin)
db = sqlite3.connect(sys.argv[1], timeout=15)
db.execute("PRAGMA secure_delete = ON")
with db:
    db.execute("DELETE FROM credential")
    if value is not None:
        now = int(time.time() * 1000)
        db.execute("INSERT INTO credential (id, integration_id, label, value, active, time_created, time_updated) "
                   "VALUES ('cred_space_agent', ?, 'space-agent', ?, 1, ?, ?)", (sys.argv[2], json.dumps(value), now, now))
if value is None and db.execute("PRAGMA wal_checkpoint(TRUNCATE)").fetchone()[0]:
    sys.exit(1)
db.close()
"""


def session_db(launch) -> Path:
    return launch.root / "data/opencode/opencode.db"


def put(launch, value: dict | None) -> None:
    """Replace the credentials in the session's database with `value`, or with nothing."""
    cmd = [*launch.cmd[:3], sys.executable, "-I", "-c", WRITER, str(session_db(launch)), provider_of(launch.choice)]
    try:
        proc = subprocess.run(cmd, cwd=launch.root / "tmp", env=launch.env, input=json.dumps(value),
                              capture_output=True, text=True, timeout=60)
    except (OSError, subprocess.TimeoutExpired) as e:
        raise HarnessError(f"Could not update the session's OpenCode login ({type(e).__name__}).") from None
    if proc.returncode != 0:  # stderr is not quoted: it could contain the input
        raise HarnessError(f"Could not update the session's OpenCode login inside its sandbox (exit {proc.returncode}).")


def lend(launch, *, warn: bool = False) -> str:
    login = current_login(launch.choice)
    copilot = provider_of(launch.choice) == "github-copilot" and login["type"] == "oauth" and login["methodID"] == "device"
    if warn and login["type"] == "key":
        print(f"space-agent: warning: lending the OpenCode API key for '{provider_of(launch.choice)}'. "
              "API keys may incur charges and remain valid after the session ends. "
              "The agent can read the key during the session.", file=sys.stderr, flush=True)
    if warn and copilot:
        print("space-agent: warning: lending the long-lived GitHub Copilot login. "
              "The agent can read it and it remains valid after the session ends.", file=sys.stderr, flush=True)
    if not session_db(launch).exists():
        backends._sandboxed(launch, "models", "--standalone")  # OpenCode creates its schema
    put(launch, session_value(login, copilot=copilot))
    return "copilot" if copilot else login["type"]


def owner_path(launch) -> Path:
    return launch.root / "config/login-owner"  # config/ is read-only to the agent


@contextmanager
def login_lock(launch):
    """Serialize discovery and cleanup on the database reused by this role."""
    with (launch.root / "config/login.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        yield


def take_back(launch) -> None:
    if session_db(launch).exists():
        put(launch, None)
    owner_path(launch).unlink(missing_ok=True)


def start(launch) -> None:
    """Lend the login to the session this process is about to exec into, and fork the process that
    keeps it current and takes it back afterwards."""
    owner = os.getpid()  # survives the exec, so it is also the session's pid
    with login_lock(launch):
        owner_path(launch).write_text(str(owner))
        try:
            kind = lend(launch, warn=True)
            if os.fork():
                return
        except BaseException:
            take_back(launch)
            raise
    try:
        os.setsid()  # Ctrl-C in the session's terminal is not for us
        null = os.open(os.devnull, os.O_RDWR)
        for fd in (0, 1, 2):
            os.dup2(null, fd)
        os.closerange(3, 1024)
        keep(launch, owner, lambda: os.getppid() == owner, sync=kind == "oauth")
    finally:
        os._exit(0)


def owns_login(launch, owner: int) -> bool:
    try:
        return owner_path(launch).read_text() == str(owner)
    except FileNotFoundError:
        return False


def keep(launch, owner: int, alive, every: float = SYNC_EVERY, tick: float = 1, *, sync: bool = True) -> None:
    due, lent = time.monotonic() + every, None
    log = launch.root / "config/login-keeper.log"
    while alive():
        if sync and time.monotonic() >= due:
            try:
                value = session_value(current_login(launch.choice, oauth_only=True))
                if value != lent:  # OpenCode has this database open: write only when there is news
                    with login_lock(launch):
                        if not owns_login(launch, owner):
                            return
                        put(launch, value)
                        lent = value
            except Exception as e:  # keep trying; say why, without credential material
                message = str(e) if isinstance(e, HarnessError) else type(e).__name__
                log.write_text(f"{time.ctime()}: {message}\n")
            due = time.monotonic() + every
        time.sleep(tick)
    for _ in range(5):
        try:
            with login_lock(launch):
                if owns_login(launch, owner):
                    take_back(launch)
            return
        except (OSError, HarnessError):
            time.sleep(2)
    log.write_text(f"{time.ctime()}: Could not remove the session's OpenCode login.\n")
