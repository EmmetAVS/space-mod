"""Tests for lending a stored OpenCode login to a session (opencode_auth.py).

The default tests use a fake login database and mock executables. They never read the real one.
LiveLoginTest uses the real login and is opt-in; see its docstring. The refresh and the isolation
between sessions under the real sandbox are checked by test_backends.LiveOpenCodeTest.
"""

from __future__ import annotations

from contextlib import closing
import json
import dataclasses
import os
import shlex
import sqlite3
import subprocess
import threading
import time
import unittest
from pathlib import Path
from unittest import mock

import test_backends as tb
from test_backends import backends, harness_lib

import opencode_auth as auth  # noqa: E402

GPT = "openai/gpt-6.2-sol"
GEMINI = "google/gemini-2.5-flash-lite"
COPILOT = "github-copilot/auto"
API_KEY = "gemini-key-marker-7329"
ACCESS, REFRESH, OTHER = "access-token-marker-4417", "refresh-token-marker-8823", "other-provider-marker-2291"
SCHEMA = """CREATE TABLE IF NOT EXISTS credential (id text PRIMARY KEY, integration_id text, label text NOT NULL,
  value text NOT NULL, connector_id text, method_id text, active integer,
  time_created integer NOT NULL, time_updated integer NOT NULL)"""


def oauth(access=ACCESS, refresh=REFRESH, expires_in=86400, **metadata):
    return {"type": "oauth", "methodID": "chatgpt-browser", "access": access, "refresh": refresh,
            "expires": int((time.time() + expires_in) * 1000), "metadata": {"accountID": "acct-1", **metadata}}


def copilot(**changes):
    return {"type": "oauth", "methodID": "device", "access": ACCESS, "refresh": ACCESS, "expires": 0,
            "metadata": {"apiEndpoint": "https://api.example.test", "enterpriseUrl": "https://example.test",
                         "private": OTHER}, **changes}


def make_store(path: Path, rows):
    """rows: (integration_id, value, active)"""
    path.parent.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(path)
    with db:
        db.execute(SCHEMA)
        db.execute("DELETE FROM credential")
        for i, (provider, value, active) in enumerate(rows):
            db.execute("INSERT INTO credential VALUES (?,?,?,?,NULL,NULL,?,1,1)",
                       (f"c{i}", provider, "t", json.dumps(value), active))
    db.close()


def stored(path: Path):
    db = sqlite3.connect(path)
    try:
        return [(p, json.loads(v)) for p, v in db.execute("SELECT integration_id, value FROM credential")]
    finally:
        db.close()


class Base(tb.Base):
    def setUp(self):
        super().setUp()
        patcher = mock.patch.dict(os.environ, {"XDG_DATA_HOME": str(self.tmp / "user-data"),
                                               "XDG_STATE_HOME": str(self.tmp / "user-state")})
        patcher.start()
        self.addCleanup(patcher.stop)
        self.store = self.tmp / "user-data/opencode/opencode.db"
        self.login()
        patcher = mock.patch.object(backends, "SANDBOX_EXEC", str(self.sandbox))
        patcher.start()
        self.addCleanup(patcher.stop)

    def login(self, value=None):
        make_store(self.store, [("openai", value or oauth(), 1),
                                ("anthropic", oauth(access=OTHER, refresh=OTHER + "-r"), 1)])

    def plan(self, model="gpt"):
        sa = tb.load_space_agent()
        cwd = self.repo.root / ".claude/worktrees/A-08-x"
        if not self.repo.git("branch", "--list", "node/A-08-x"):
            self.node_branch()
        with mock.patch.dict(os.environ, {"SPACE_MOD_HELDOUT": str(self.repo.heldout)}):
            settings = sa.build_settings(self.repo.root, "implementer")
        choice = backends.resolve_model(model, None, None, "sonnet", None)
        return backends.plan_opencode(settings, choice, self.repo.root, cwd, "node/A-08-x", "A-08-implementer",
                                      self.repo.root / ".git/space-agent", None)

    def prepared(self):
        launch = self.plan()
        backends.prepare_dirs(launch)
        make_store(auth.session_db(launch), [])
        return launch


class GptAliasTest(Base):
    def resolve(self, effort=None):
        return backends.resolve_model("gpt", None, effort, "sonnet", "medium")

    def test_alias(self):
        self.assertEqual(self.resolve(), backends.Choice("opencode", GPT, "gpt", None))

    def test_every_variant(self):
        for effort in ("low", "medium", "high", "xhigh", "max"):
            self.assertEqual(self.resolve(effort).model, f"{GPT}#{effort}")

    def test_unknown_variant_is_not_substituted(self):
        with self.assertRaisesRegex(harness_lib.HarnessError, "no 'ultra' effort"):
            self.resolve("ultra")

    def test_raw_id_needs_an_explicit_backend(self):
        with self.assertRaisesRegex(harness_lib.HarnessError, "--backend opencode"):
            backends.resolve_model(GPT, None, None, "sonnet", None)

    def test_which_models_use_a_login(self):
        choice = lambda model, **kw: backends.Choice("opencode", model, None, None, **kw)
        for c in (choice(GPT), choice(GPT + "#high"), choice("github-copilot/x")):
            self.assertTrue(auth.required(c), c)
        for c in (choice(tb.DEEPSEEK), choice(tb.MIMO), choice("ollama/q", local=True),
                  backends.Choice("claude", "opus", "opus", None)):
            self.assertFalse(auth.required(c), c)


class ReadLoginTest(Base):
    def refused(self, fragment):
        with self.assertRaisesRegex(harness_lib.HarnessError, fragment) as caught:
            auth.read_login("openai")
        for secret in (ACCESS, REFRESH, OTHER):
            self.assertNotIn(secret, str(caught.exception))

    def test_reads_only_the_requested_provider(self):
        login = auth.read_login("openai")
        self.assertEqual(login["access"], ACCESS)
        self.assertNotIn(OTHER, json.dumps(login))

    def test_prefers_the_active_account(self):
        make_store(self.store, [("openai", oauth(access="second-account"), 0), ("openai", oauth(), 1)])
        self.assertEqual(auth.read_login("openai")["access"], ACCESS)

    def test_ambiguous_accounts(self):
        make_store(self.store, [("openai", oauth(), 0), ("openai", oauth(), 0)])
        self.refused("several logins")

    def test_no_database(self):
        self.store.unlink()
        self.refused("no stored login")
        self.assertFalse(self.store.exists())

    def test_provider_not_logged_in(self):
        make_store(self.store, [("anthropic", oauth(), 1)])
        self.refused("no stored login for 'openai'")

    def test_api_keys_are_not_lent(self):
        self.login({"type": "key", "key": ACCESS})
        self.refused("is an API key")

    def test_opt_in_does_not_accept_malformed_keys_or_other_credential_types(self):
        for value in ({"type": "key", "key": " "}, {"type": "key", "key": [API_KEY]},
                      {"type": "unknown", "key": API_KEY}):
            self.login(value)
            with self.assertRaisesRegex(harness_lib.HarnessError, "format this harness does not know") as caught:
                auth.read_login("openai", allow_api_key=True)
            self.assertNotIn(API_KEY, str(caught.exception))

    def test_long_lived_access_tokens_are_not_lent(self):
        for value in ({**oauth(), "expires": 0}, oauth(refresh=ACCESS)):
            self.login(value)
            self.refused("no short-lived access token")

    def test_unknown_format(self):
        for value in ({"type": "oauth"}, {"nope": ACCESS}, [ACCESS]):
            self.login(value)
            self.refused("format this harness does not know")

    def test_reading_does_not_modify_the_store(self):
        before = self.store.read_bytes()
        auth.read_login("openai")
        self.assertEqual(self.store.read_bytes(), before)


class SessionValueTest(unittest.TestCase):
    def test_no_refresh_token_and_only_allowlisted_metadata(self):
        value = auth.session_value(oauth(email="me@example.com", clientID="client-1", somethingNew=REFRESH))
        self.assertEqual(value, {"type": "oauth", "methodID": "chatgpt-browser", "access": ACCESS, "refresh": "",
                                 "expires": 0, "metadata": {"accountID": "acct-1", "clientID": "client-1"}})
        self.assertNotIn(REFRESH, json.dumps(value))


class CopilotLoginTest(Base):
    def setUp(self):
        super().setUp()
        make_store(self.store, [("github-copilot", copilot(), 1), ("openai", oauth(), 1)])

    def test_explicit_opt_in_and_minimal_native_fields(self):
        with self.assertRaisesRegex(harness_lib.HarnessError, "allowCopilotLogin"):
            auth.read_login("github-copilot")
        login = auth.read_login("github-copilot", allow_copilot_login=True)
        self.assertEqual(auth.session_value(login, copilot=True),
                         {"type": "oauth", "methodID": "device", "access": ACCESS, "refresh": ACCESS, "expires": 0,
                          "metadata": {"apiEndpoint": "https://api.example.test",
                                       "enterpriseUrl": "https://example.test"}})
        self.assertNotIn(OTHER, json.dumps(auth.session_value(login, copilot=True)))

    def test_missing_and_malformed_credentials(self):
        for value in (copilot(access=""), copilot(refresh=REFRESH), copilot(expires=True),
                      copilot(metadata=None), copilot(metadata={"apiEndpoint": []}),
                      copilot(metadata={"apiEndpoint": "http://example.test"}),
                      copilot(metadata={"enterpriseUrl": "https://user:password@example.test"}),
                      copilot(metadata={"apiEndpoint": "https://example.test/?secret=token"}),
                      oauth(), {"type": "key", "key": API_KEY}):
            make_store(self.store, [("github-copilot", value, 1)])
            with self.assertRaises(harness_lib.HarnessError) as caught:
                auth.read_login("github-copilot", allow_copilot_login=True, allow_api_key=True)
            self.assertNotIn(ACCESS, str(caught.exception))
        make_store(self.store, [])
        with self.assertRaisesRegex(harness_lib.HarnessError, "no stored login"):
            auth.read_login("github-copilot", allow_copilot_login=True)

    def test_start_failure_clears_stale_credentials_and_owner(self):
        launch = self.prepared()
        auth.put(launch, {"type": "key", "key": ACCESS})
        with mock.patch.object(auth, "lend", side_effect=harness_lib.HarnessError("failed")):
            with self.assertRaises(harness_lib.HarnessError):
                auth.start(launch)
        self.assertEqual(stored(auth.session_db(launch)), [])
        self.assertFalse(auth.owner_path(launch).exists())

    def test_custom_database_inside_protected_data_directory(self):
        custom = self.store.parent / "custom.db"
        make_store(custom, [("github-copilot", copilot(), 1)])
        with mock.patch.dict(os.environ, {"OPENCODE_DB": str(custom)}):
            self.assertEqual(auth.read_login("github-copilot", allow_copilot_login=True)["access"], ACCESS)
        with mock.patch.dict(os.environ, {"OPENCODE_DB": str(self.tmp / "outside.db")}):
            with self.assertRaisesRegex(harness_lib.HarnessError, "inside OpenCode's data directory"):
                auth.read_login("github-copilot", allow_copilot_login=True)


class SessionDatabaseTest(Base):
    def test_lend_and_take_back(self):
        launch = self.prepared()
        auth.lend(launch)
        self.assertEqual(stored(auth.session_db(launch)), [("openai", auth.session_value(auth.read_login("openai")))])
        auth.put(launch, None)
        self.assertEqual(stored(auth.session_db(launch)), [])
        for path in auth.session_db(launch).parent.iterdir():
            self.assertNotIn(ACCESS.encode(), path.read_bytes(), f"token left behind in {path.name}")

    def test_replaces_whatever_an_earlier_session_left(self):
        launch = self.prepared()
        make_store(auth.session_db(launch), [("anthropic", oauth(access=OTHER), 1)])
        auth.lend(launch)
        self.assertEqual([p for p, _ in stored(auth.session_db(launch))], ["openai"])

    def test_the_write_runs_in_the_sandbox_with_the_token_on_stdin(self):
        launch = self.prepared()
        with mock.patch.object(subprocess, "run", return_value=subprocess.CompletedProcess([], 0)) as run:
            auth.put(launch, auth.session_value(oauth()))
        argv = run.call_args.args[0]
        self.assertEqual(argv[:3], [str(self.sandbox), "-f", str(launch.profile_path)])
        self.assertNotIn(ACCESS, " ".join(argv))
        self.assertNotIn(ACCESS, json.dumps(run.call_args.kwargs["env"]))
        self.assertIn(ACCESS, run.call_args.kwargs["input"])

    def test_failure_does_not_quote_the_token(self):
        launch = self.prepared()
        failed = subprocess.CompletedProcess([], 1, stdout="", stderr=f"boom {ACCESS}")
        with mock.patch.object(subprocess, "run", return_value=failed), \
                self.assertRaises(harness_lib.HarnessError) as caught:
            auth.put(launch, auth.session_value(oauth()))
        self.assertNotIn(ACCESS, str(caught.exception))


class RefreshTest(Base):
    def setUp(self):
        super().setUp()
        self.calls = self.tmp / "refresh-calls"
        self.login(oauth(expires_in=60))

    def refresher(self, succeeds=True):
        """An `opencode` that does what the real one does here: rotate the stored token, then keep running."""
        fresh = json.dumps(oauth(access="access-after-refresh", refresh="refresh-after-refresh"))
        path = self.executable("opencode-refresher", f"""
            import json, os, sqlite3, sys, time
            open({str(self.calls)!r}, "a").write(json.dumps({{"argv": sys.argv[1:], "env": dict(os.environ)}}) + "\\n")
            if not {succeeds}:
                sys.exit(1)
            time.sleep(0.3)
            db = sqlite3.connect(os.environ["XDG_DATA_HOME"] + "/opencode/opencode.db")
            with db:
                db.execute("UPDATE credential SET value = ? WHERE integration_id = 'openai'", ({fresh!r},))
            db.close()
            time.sleep(120)
        """)
        os.environ["SPACE_AGENT_OPENCODE"] = str(path)

    def invocations(self):
        return [json.loads(x) for x in self.calls.read_text().splitlines()] if self.calls.exists() else []

    def choice(self):
        return backends.resolve_model("gpt", None, "high", "sonnet", None)

    def test_a_fresh_token_starts_nothing(self):
        self.refresher()
        self.login()
        self.assertEqual(auth.current_login(self.choice())["access"], ACCESS)
        self.assertEqual(self.invocations(), [])

    def test_opencode_refreshes_and_is_stopped_as_soon_as_it_has(self):
        self.refresher()
        began = time.monotonic()
        self.assertEqual(auth.current_login(self.choice())["access"], "access-after-refresh")
        self.assertLess(time.monotonic() - began, 30)

    def test_refresher_has_the_users_store_but_not_their_config_and_cannot_infer(self):
        self.refresher()
        with mock.patch.dict(os.environ, {"OPENAI_API_KEY": tb.SECRET, "XDG_CONFIG_HOME": "/users/own/config"}):
            auth.current_login(self.choice())
        [call] = self.invocations()
        env = call["env"]
        self.assertEqual(env["XDG_DATA_HOME"], str(self.tmp / "user-data"))
        self.assertEqual(env["XDG_STATE_HOME"], str(self.tmp / "user-state"), "OpenCode's refresh lock lives here")
        self.assertEqual(env["XDG_CONFIG_HOME"], str(self.state / "opencode-refresh/config"))
        self.assertEqual(env["OPENCODE_DISABLE_PROJECT_CONFIG"], "1")
        self.assertNotIn("OPENAI_API_KEY", env)
        config = json.loads(env["OPENCODE_CONFIG_CONTENT"])
        self.assertEqual(config["provider"], {"openai": {"api": "http://127.0.0.1:9"}})
        self.assertEqual(config["permissions"], [{"action": "*", "resource": "*", "effect": "deny"}])
        self.assertEqual(call["argv"][:4], ["run", "--standalone", "--model", GPT])

    def test_refresher_can_write_only_opencodes_directories(self):
        profile = auth.refresher_profile(self.state / "opencode-refresh")
        allowed = [line for line in profile.splitlines() if line.startswith("(allow file-write* (subpath")]
        self.assertEqual(len(allowed), 1)
        self.assertEqual(allowed[0].count("(subpath"), 4)
        for path in ("user-data/opencode", "user-state/opencode"):
            self.assertIn(f'(subpath "{self.tmp / path}")', allowed[0])
        self.assertLess(profile.index("(deny file-write*)"), profile.index(allowed[0]))

    def test_concurrent_sessions_cause_one_refresh(self):
        self.refresher()
        results = []
        threads = [threading.Thread(target=lambda: results.append(auth.current_login(self.choice())["access"]))
                   for _ in range(4)]
        for t in threads:
            t.start()
        for t in threads:
            t.join(60)
        self.assertEqual(results, ["access-after-refresh"] * 4)
        self.assertEqual(len(self.invocations()), 1)

    def test_failed_refresh_of_an_expired_token(self):
        self.refresher(succeeds=False)
        self.login(oauth(expires_in=-60))
        with self.assertRaisesRegex(harness_lib.HarnessError, "has expired and OpenCode could not refresh"):
            auth.current_login(self.choice())

    def test_failed_refresh_of_a_still_valid_token_uses_it(self):
        self.refresher(succeeds=False)
        self.assertEqual(auth.current_login(self.choice())["access"], ACCESS)


class KeeperTest(Base):
    def setUp(self):
        super().setUp()
        self.launch_ = self.prepared()
        auth.owner_path(self.launch_).write_text("4242")
        auth.lend(self.launch_)

    def lent(self):
        return [v["access"] for _, v in stored(auth.session_db(self.launch_))]

    def test_passes_on_a_new_token_and_takes_it_back_at_the_end(self):
        seen, ticks = [], iter(range(4))

        def alive():
            seen.append(self.lent())
            self.login(oauth(access="rotated"))
            return next(ticks, None) is not None

        auth.keep(self.launch_, 4242, alive, every=0, tick=0)
        self.assertEqual(seen[0], [ACCESS])
        self.assertEqual(seen[-1], ["rotated"])
        self.assertEqual(self.lent(), [])

    def test_does_not_write_to_the_live_database_while_the_token_is_unchanged(self):
        ticks = iter(range(6))
        with mock.patch.object(auth, "put") as put:
            auth.keep(self.launch_, 4242, lambda: next(ticks, None) is not None, every=0, tick=0)
        written = [c.args[1] for c in put.call_args_list if c.args[1] is not None]
        self.assertEqual(written, [auth.session_value(auth.read_login("openai"))])

    def test_leaves_the_database_to_a_newer_session(self):
        auth.owner_path(self.launch_).write_text("5151")
        auth.keep(self.launch_, 4242, lambda: False)
        self.assertEqual(self.lent(), [ACCESS])

    def test_a_failed_sync_is_logged_without_credentials(self):
        self.store.unlink()
        ticks = iter(range(2))
        auth.keep(self.launch_, 4242, lambda: next(ticks, None) is not None, every=0, tick=0)
        log = (self.launch_.root / "config/login-keeper.log").read_text()
        self.assertIn("no stored login", log)
        self.assertNotIn(ACCESS, log)

    def test_oauth_keeper_does_not_switch_to_a_key_mid_session(self):
        self.launch_.choice = backends.Choice("opencode", GPT, "gpt", None, allow_api_key=True)
        self.login({"type": "key", "key": API_KEY})
        ticks = iter(range(2))
        with mock.patch.object(auth, "put", wraps=auth.put) as put:
            auth.keep(self.launch_, 4242, lambda: next(ticks, None) is not None, every=0, tick=0)
        put.assert_called_once_with(self.launch_, None)

    def test_key_keeper_only_cleans_up(self):
        auth.put(self.launch_, {"type": "key", "key": API_KEY})
        ticks = iter(range(2))
        with mock.patch.object(auth, "current_login") as login:
            auth.keep(self.launch_, 4242, lambda: next(ticks, None) is not None, every=0, tick=0, sync=False)
        login.assert_not_called()
        self.assertEqual(stored(auth.session_db(self.launch_)), [])


class SandboxProfileTest(Base):
    def test_other_sessions_are_unreadable_and_this_one_is_readable(self):
        launch = self.plan()
        deny = f'(deny file-read-data (subpath "{self.state}/opencode") (subpath "{self.state}/opencode-refresh"))'
        allow = f'(allow file-read-data (subpath "{launch.root}"))'
        self.assertLess(launch.profile.index(deny), launch.profile.index(allow))

    def test_role_denies_still_come_last(self):
        profile = self.plan().profile
        self.assertLess(profile.index("(allow file-read-data"), profile.index("acceptance"))

    def test_the_users_store_is_denied_wherever_xdg_puts_it(self):
        profile = self.plan().profile
        line = next(x for x in profile.splitlines() if x.startswith("(deny file-read* file-write*"))
        self.assertIn(f'(subpath "{self.tmp}/user-data/opencode")', line)
        self.assertIn(f'(subpath "{self.tmp}/user-state/opencode")', line)

    def test_applies_to_free_models_too(self):
        self.assertIn("(deny file-read-data", self.plan("deepseek").profile)

    def test_the_stamp_covers_the_login_code(self):
        real = Path.read_bytes
        before = backends.stamp_value("2.5.1")
        changed = lambda p: real(p) + (b"#" if p.name == "opencode_auth.py" else b"")
        with mock.patch.object(Path, "read_bytes", changed):
            self.assertNotEqual(backends.stamp_value("2.5.1"), before)


class LaunchTest(Base):
    """The real launcher, with mock sandbox-exec and a mock opencode that behaves like the real one in
    the two respects that matter: it owns a credential table, and lists hosted models only with a login."""

    def setUp(self):
        super().setUp()
        self.opencode = self.executable("opencode-mock", f"""
            import json, os, sqlite3, sys
            path = os.environ["XDG_DATA_HOME"] + "/opencode/opencode.db"
            os.makedirs(os.path.dirname(path), exist_ok=True)
            db = sqlite3.connect(path)
            db.execute({SCHEMA!r})
            rows = [[p, json.loads(v)] for p, v in db.execute("SELECT integration_id, value FROM credential")]
            db.close()
            a = sys.argv[1:]
            if a == ["--version"]:
                print("opencode v2.5.1")
            elif a == ["models", "--standalone"]:
                c = json.load(open({str(self.control)!r}))
                if rows and c.get("fail_discovery"):
                    print(rows[0][1]["key"], file=sys.stderr)
                    sys.exit(1)
                models = [{tb.DEEPSEEK!r}]
                providers = {{p for p, _ in rows}}
                models += [m for m in c["models"] if m.split("/")[0] in providers]
                config = json.loads(os.environ.get("OPENCODE_CONFIG_CONTENT", "{{}}"))
                disabled = config.get("providers", {{}})
                policies = config.get("policies", [])
                allowed = {{p["resource"] for p in policies if p.get("action") == "provider.use"
                            and p.get("effect") == "allow"}}
                denied_all = any(p.get("action") == "provider.use" and p.get("resource") == "*"
                                 and p.get("effect") == "deny" for p in policies)
                models = [m for m in models if not disabled.get(m.split("/", 1)[0], {{}}).get("disabled")
                          and not disabled.get(m.split("/", 1)[0], {{}}).get("models", {{}})
                          .get(m.split("/", 1)[1], {{}}).get("disabled")
                          and (not denied_all or m.split("/", 1)[0] in allowed)]
                print("\\n".join(models))
            elif a[:1] == ["serve"]:
                import base64, http.server, threading
                c = json.load(open({str(self.control)!r}))
                config = json.loads(os.environ.get("OPENCODE_CONFIG_CONTENT", "{{}}"))
                credentials = {{p for p, _ in rows}}
                policies = config.get("policies", [])
                allowed = {{p["resource"] for p in policies
                            if p.get("action") == "provider.use" and p.get("effect") == "allow"}}
                denied_all = any(p.get("action") == "provider.use" and p.get("resource") == "*"
                                 and p.get("effect") == "deny" for p in policies)
                provider_config = config.get("providers", {{}})
                def cards(names, live):
                    result = []
                    for name in sorted(set(names)):
                        provider, model = name.split("/", 1)
                        entry = provider_config.get(provider, {{}})
                        item = entry.get("models", {{}}).get(model, {{}})
                        if (provider != "opencode" and provider not in credentials
                                or denied_all and provider not in allowed
                                or entry.get("disabled") or item.get("disabled") is True):
                            continue
                        card = {{"id": model, "providerID": provider,
                                "capabilities": item.get("capabilities", {{"tools": True}}),
                                "variants": [{{"id": v}} for v in ("low", "medium", "high", "xhigh", "max")]}}
                        if provider == "github-copilot" and live:
                            card.update(cost=[{{"cache": {{"write": 0}}}}], limit={{"input": 128000}})
                        result.append(card)
                    return result
                class Handler(http.server.BaseHTTPRequestHandler):
                    calls = 0
                    def log_message(self, *args): pass
                    def do_GET(self):
                        expected = "Basic " + base64.b64encode(
                            ("opencode:" + os.environ["OPENCODE_SERVER_PASSWORD"]).encode()).decode()
                        if self.headers.get("Authorization") != expected:
                            self.send_error(401); return
                        if self.path.split("?", 1)[0] == "/api/model":
                            self.__class__.calls += 1
                            live = self.__class__.calls > 1
                            names = c.get("live_models", c["models"]) if live else c["models"]
                            payload = json.dumps({{"data": cards([{tb.DEEPSEEK!r}, *names], live)}}).encode()
                        elif self.path == "/fixture-credentials":
                            payload = json.dumps(rows).encode()
                        else:
                            self.send_error(404); return
                        self.send_response(200); self.send_header("Content-Length", str(len(payload)))
                        self.end_headers(); self.wfile.write(payload)
                server = http.server.HTTPServer(("127.0.0.1", 0), Handler)
                threading.Thread(target=server.serve_forever, daemon=True).start()
                print(json.dumps({{"url": "http://127.0.0.1:%d" % server.server_port}}), flush=True)
                sys.stdin.read()
                server.shutdown(); server.server_close()
            else:
                server_rows = None
                if "--server" in a:
                    import base64, urllib.request
                    url = a[a.index("--server") + 1]
                    token = base64.b64encode(("opencode:" + os.environ["OPENCODE_SERVER_PASSWORD"]).encode()).decode()
                    request = urllib.request.Request(url + "/fixture-credentials", headers={{"Authorization": "Basic " + token}})
                    server_rows = json.load(urllib.request.urlopen(request))
                json.dump({{"argv": a, "env": dict(os.environ), "credentials": rows,
                           "server_credentials": server_rows}}, open({str(self.out)!r}, "w"))
        """)
        os.environ["SPACE_AGENT_OPENCODE"] = str(self.opencode)
        self.set_opencode(models=(GPT,))
        self.node_branch()

    def session_dbs(self):
        return list(self.state.glob("opencode/*/data/opencode/opencode.db"))

    def assert_taken_back(self):
        deadline = time.monotonic() + 20
        while list(self.state.glob("opencode/*/config/login-owner")) or any(stored(p) for p in self.session_dbs()):
            self.assertLess(time.monotonic(), deadline, "the login was not removed after the session ended")
            time.sleep(0.2)

    def test_session_gets_the_access_token_only_and_loses_it_afterwards(self):
        proc, _, session = self.ok("A-08", "implementer", "--model", "gpt", "--effort", "high")
        self.assertEqual(session["argv"], ["mini", "--standalone", "--model", GPT + "#high"])
        self.assertEqual(session["credentials"], [["openai", auth.session_value(auth.read_login("openai"))]])
        for text in (json.dumps(session), proc.stdout, proc.stderr):
            for secret in (REFRESH, OTHER):
                self.assertNotIn(secret, text)
        self.assertNotIn(ACCESS, json.dumps(session["env"]) + proc.stdout + proc.stderr)
        self.assert_taken_back()

    def test_no_token_in_logs_or_generated_files(self):
        self.ok("A-08", "implementer", "--model", "gpt")
        self.assert_taken_back()
        for root in (self.repo.root / ".git/space-agent", self.state):
            for path in root.rglob("*"):
                if path.is_file():
                    for secret in (ACCESS, REFRESH, OTHER):
                        self.assertNotIn(secret.encode(), path.read_bytes(), path)

    def test_log_row(self):
        self.ok("A-08", "implementer", "--model", "gpt", "--effort", "medium")
        row = self.log_rows()[-1]
        self.assertEqual((row["backend"], row["model_alias"], row["model_id"]), ("opencode", "gpt", GPT + "#medium"))

    def test_not_logged_in_records_nothing(self):
        self.store.unlink()
        self.refused(["A-08", "implementer", "--model", "gpt"], "no stored login for 'openai'")
        self.assertEqual(self.status(), "planned")

    def test_api_key_login_records_nothing(self):
        self.login({"type": "key", "key": ACCESS})
        self.refused(["A-08", "implementer", "--model", "gpt"], "is an API key")
        self.assertEqual(self.status(), "planned")

    def gemini_login(self, providers):
        self.local.write_text(json.dumps({"providers": providers}))
        make_store(self.store, [("google", {"type": "key", "key": OTHER}, 0),
                                ("google", {"type": "key", "key": API_KEY, "metadata": {"hidden": OTHER}}, 1),
                                ("openai", oauth(), 1)])
        self.set_opencode(models=(GEMINI, GPT))
        return ["A-08", "implementer", "--backend", "opencode", "--model", GEMINI]

    def copilot_login(self, enabled):
        self.local.write_text(json.dumps({"providers": {"github-copilot": {"allowCopilotLogin": enabled}}}))
        make_store(self.store, [("github-copilot", copilot(), 1), ("openai", oauth(), 1)])
        self.set_opencode(models=("github-copilot/static-only",))
        control = json.loads(self.control.read_text())
        self.control.write_text(json.dumps({**control, "live_models": [COPILOT, "github-copilot/live-other"]}))
        return ["A-08", "implementer", "--backend", "opencode", "--model", COPILOT]

    def test_copilot_without_opt_in_never_lends(self):
        args = self.copilot_login(False)
        self.local.write_text("{}")
        proc = self.refused(args, "allowCopilotLogin")
        self.assertNotIn(ACCESS, proc.stdout + proc.stderr)
        self.assertEqual(self.status(), "planned")
        self.assert_taken_back()

    def test_copilot_static_catalog_does_not_authorize_missing_live_model(self):
        args = self.copilot_login(True)
        args[-1] = "github-copilot/static-only"
        proc = self.refused(args, "active account does not offer")
        self.assertNotIn(ACCESS, proc.stdout + proc.stderr)
        self.assert_taken_back()
        self.assertEqual([stored(p) for p in self.session_dbs()], [[]])

    def test_copilot_live_inventory_warm_server_and_cleanup(self):
        args = self.copilot_login(True)
        original = self.store.read_bytes()
        proc, _, session = self.ok(*args)
        expected = [["github-copilot", auth.session_value(copilot(), copilot=True)]]
        self.assertEqual(session["credentials"], expected)
        self.assertEqual(session["server_credentials"], expected)
        self.assertIn("--server", session["argv"])
        self.assertNotIn("--standalone", session["argv"])
        config = json.loads(session["env"]["OPENCODE_CONFIG_CONTENT"])
        models = config["providers"]["github-copilot"]["models"]
        self.assertTrue(models["static-only"]["disabled"])
        self.assertTrue(models["live-other"]["disabled"])
        self.assertNotIn(ACCESS, proc.stdout + proc.stderr)
        self.assert_taken_back()
        self.assertEqual(self.store.read_bytes(), original)
        for path in self.session_dbs():
            self.assertEqual(stored(path), [])

    def test_gemini_key_needs_its_own_explicit_opt_in(self):
        for providers in ({}, {"google": {"allowApiKey": False}}, {"openai": {"allowApiKey": True}}):
            with self.subTest(providers=providers):
                proc = self.refused(self.gemini_login(providers), "providers.google.allowApiKey")
                self.assertNotIn(API_KEY, proc.stdout + proc.stderr)
                self.assertEqual(self.status(), "planned")

    def test_opted_in_gemini_gets_only_its_active_key_and_cleans_up(self):
        args = self.gemini_login({"google": {"allowApiKey": True}})
        original = self.store.read_bytes()
        proc, _, session = self.ok(*args, env_extra={"GEMINI_API_KEY": OTHER, "OPENAI_API_KEY": ACCESS})
        self.assertEqual(session["credentials"], [["google", {"type": "key", "key": API_KEY}]])
        env = session["env"]
        self.assertNotIn("GEMINI_API_KEY", env)
        self.assertNotIn("OPENAI_API_KEY", env)
        self.assertNotIn("provider", json.loads(env["OPENCODE_CONFIG_CONTENT"]))
        self.assertEqual(env["OPENCODE_DISABLE_PROJECT_CONFIG"], "1")
        self.assertIn("may incur charges and remain valid after the session ends", proc.stderr)
        self.assertNotIn(API_KEY, proc.stdout + proc.stderr + json.dumps(env))
        self.assert_taken_back()
        self.assertEqual(self.store.read_bytes(), original)
        for root in (self.repo.root / ".git/space-agent", self.state):
            for path in root.rglob("*"):
                if path.is_file():
                    self.assertNotIn(API_KEY.encode(), path.read_bytes(), path)

    def test_failed_gemini_discovery_cleans_up_without_quoting_the_key(self):
        args = self.gemini_login({"google": {"allowApiKey": True}})
        control = json.loads(self.control.read_text())
        self.control.write_text(json.dumps({**control, "fail_discovery": True}))
        proc = self.refused(args, "failed in its sandbox")
        self.assertNotIn(API_KEY, proc.stdout + proc.stderr)
        self.assertEqual([stored(p) for p in self.session_dbs()], [[]])

    def test_free_launch_clears_a_stale_gemini_key_before_discovery(self):
        launch = self.prepared()
        auth.owner_path(launch).write_text("4242")
        make_store(auth.session_db(launch), [("google", {"type": "key", "key": API_KEY}, 1)])
        _, _, session = self.ok("A-08", "implementer", "--model", "deepseek")
        self.assertEqual(session["credentials"], [])
        self.assertFalse(auth.owner_path(launch).exists())

    def test_model_not_offered_takes_the_token_back(self):
        self.set_opencode(models=("openai/something-else",))
        self.refused(["A-08", "implementer", "--model", "gpt"], "no other model was substituted")
        self.assertEqual([stored(p) for p in self.session_dbs()], [[]])

    def test_free_model_gets_no_login(self):
        _, _, session = self.ok("A-08", "implementer", "--model", "deepseek")
        self.assertEqual(session["credentials"], [])

    def test_dry_run_does_not_read_the_login(self):
        self.store.write_bytes(b"not a database")
        proc, _, session = self.ok("A-08", "implementer", "--model", "gpt", "--dry-run")
        self.assertIn("would lend this session the access token", proc.stdout)
        self.assertIsNone(session)

    def test_models_listing(self):
        proc, _, _ = self.ok("models")
        line = next(x for x in proc.stdout.splitlines() if x.startswith("gpt "))
        self.assertIn("available", line)
        self.assert_taken_back()

    def test_models_listing_when_logged_out(self):
        self.store.unlink()
        proc, _, _ = self.ok("models")
        line = next(x for x in proc.stdout.splitlines() if x.startswith("gpt "))
        self.assertIn("no stored login for 'openai'", line)


@unittest.skipUnless(os.environ.get("SPACE_AGENT_LIVE_LOGIN"),
                     "uses your real OpenCode login and a little subscription quota; set SPACE_AGENT_LIVE_LOGIN=gpt to run")
class LiveLoginTest(tb.LiveBase):
    """End to end with your real login, the real sandbox and the real model, in a throwaway repository:
    the model is discovered, performs a tool call, and the session never holds the refresh token.
    Run in a normal terminal. SPACE_AGENT_LIVE_LOGIN is an alias or provider/model."""

    def test_discovery_and_tool_call(self):
        name = os.environ["SPACE_AGENT_LIVE_LOGIN"]
        choice = backends.resolve_model(name, None if name in backends.registry() else "opencode", None, "", None)
        if auth.provider_of(choice) == "github-copilot":
            if os.environ.get("SPACE_AGENT_LIVE_COPILOT_LOGIN") != "1":
                self.skipTest("set SPACE_AGENT_LIVE_COPILOT_LOGIN=1 to lend the long-lived Copilot login")
            choice = dataclasses.replace(choice, allow_copilot_login=True)
        self.assertTrue(auth.required(choice), f"{name} does not run on a stored login")
        provider = auth.provider_of(choice)
        launch = self.plan("implementer", choice)
        ok = lambda label: print(f"  ok   {label}", file=__import__("sys").stderr)
        try:
            auth.lend(launch)
            copilot_login = provider == "github-copilot"
            login = auth.read_login(provider, allow_copilot_login=copilot_login)
            rows = stored(auth.session_db(launch))
            self.assertEqual([p for p, _ in rows], [provider])
            if copilot_login:
                self.assertTrue(rows[0][1] == auth.session_value(login, copilot=True), "wrong Copilot credential shape")
            else:
                self.assertEqual(rows[0][1]["refresh"], "")
                self.assertFalse(login["refresh"] and login["refresh"] in json.dumps(rows), "refresh token was copied")
            ok(f"session holds only the intended credential for {provider}")

            store = auth.store_dirs()[0] / "opencode.db"
            p = subprocess.run([*launch.cmd[:3], "/bin/sh", "-c",
                                f"head -c 1 {shlex.quote(str(store))} >/dev/null && echo readable-6630"],
                               cwd=self.wt, env=launch.env, capture_output=True, text=True, timeout=60)
            self.assertNotIn("readable-6630", p.stdout)
            ok("your own OpenCode database is unreadable from inside the session sandbox")

            scout = os.environ.get("SPACE_AGENT_LIVE_LOGIN_SCOUT")
            if scout:
                import delegation
                launch.worker = delegation.resolve(scout, choice, "verifier" if copilot_login else "implementer")
                delegation.opencode_apply(launch.config, launch.worker, "verifier")
                launch.env["OPENCODE_CONFIG_CONTENT"] = json.dumps(launch.config)
            self.assertIn(choice.model.split("#")[0], backends.verify_models(launch))
            ok(f"OpenCode offers {choice.model.split('#')[0]} inside the sandbox")

            def run_probe(prompt):
                if not copilot_login:
                    return self.opencode_run(launch, prompt, timeout=150, flags=("--title", "space-agent smoke"))
                cmd = [*launch.cmd[:4], "run", "--standalone", "--model", choice.model,
                       "--title", "space-agent smoke", prompt]
                with backends.copilot_session(launch, self.wt, cmd) as (argv, env):
                    return tb.run_captured(argv, self.wt, env, 150)

            p = run_probe("Use the write tool to create the file core/smoke.txt with the exact content "
                          "tool-calling-works. Do nothing else.")
            target = self.wt / "core/smoke.txt"
            detail = f"exit {p.returncode} (model output suppressed)"
            for error in ("Model unavailable", "could not select", "rate limit", "401", "403", "429"):
                if error.lower() in (p.stdout + p.stderr).lower():
                    detail += f"; detected {error}"
            self.assertTrue(target.exists(), f"{choice.model} did not create the file through a tool call.\n{detail}")
            self.assertIn("tool-calling-works", target.read_text())
            self.assertEqual(p.returncode, 0, detail)
            ok(f"{choice.model} created a file through a tool call and finished normally")
            if scout:
                p = run_probe("Call the scout subagent once to read core/smoke.txt. "
                              "Wait for the scout to report the value, then stop.")
                with closing(sqlite3.connect(auth.session_db(launch))) as db:
                    children = db.execute("SELECT model FROM session_v2 WHERE parent_id IS NOT NULL").fetchall()
                child = json.loads(children[0][0]) if len(children) == 1 and children[0][0] else {}
                self.assertEqual(f"{child.get('providerID')}/{child.get('id')}", launch.worker)
                self.assertEqual(p.returncode, 0, "scout smoke output suppressed")
        finally:
            if auth.session_db(launch).exists():
                auth.put(launch, None)
        self.assertEqual(stored(auth.session_db(launch)), [])
        ok("the credential was removed afterwards")


if __name__ == "__main__":
    unittest.main()
