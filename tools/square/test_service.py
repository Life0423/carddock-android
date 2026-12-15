"""通过真实的内测 WSGI 入口验证渠道、会话、请求边界和限频。"""
import io
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from wsgiref.util import setup_testing_defaults

from service import PreviewService


class PreviewTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.db = Path(folder.name) / "preview.sqlite"
        self.app = PreviewService(self.db, "a" * 32)

    def request(self, path, status, body=None, token="", channel="a" * 32, ip="192.0.2.1",
                mime="application/json; charset=utf-8"):
        env = {}
        setup_testing_defaults(env)
        env.update(PATH_INFO=path, HTTP_X_CARDDOCK_PREVIEW=channel, HTTP_X_CARDDOCK_CLIENT=ip,
                   HTTP_AUTHORIZATION="Bearer " + token)
        if body is not None:
            raw = body if isinstance(body, bytes) else json.dumps(body).encode()
            env.update(REQUEST_METHOD="POST", CONTENT_TYPE=mime, CONTENT_LENGTH=str(len(raw)))
            env["wsgi.input"] = io.BytesIO(raw)

        def check(line, headers):
            self.assertEqual(str(status), line.split()[0])
            self.assertEqual("no-store", dict(headers)["Cache-Control"])

        return json.loads(b"".join(self.app(env, check)))

    def test_login_survives_restart_but_logout_revokes(self):
        self.assertEqual({"ok": True}, self.request("/health", 200, channel=""))
        account = {"name": "内测账号", "password": "test-only"}
        self.request("/account/register", 404, account, channel="")
        token = self.request("/account/register", 200, account)["token"]
        self.request("/spaces", 401)
        self.request("/spaces", 404, token=token, channel="different")
        self.app = PreviewService(self.db, "a" * 32)
        self.assertEqual({"name": "内测账号"}, self.request("/account", 200, token=token))
        self.request("/account/logout", 200, {}, token)
        self.request("/account", 401, token=token)

    def test_rejects_invalid_input_and_missing_preview_settings(self):
        with self.assertRaises(ValueError):
            PreviewService(self.db, "")
        self.request("/account/login", 400, b"{")
        self.request("/account/login", 400, b"[" * 1200 + b"]" * 1200)
        self.request("/account/login", 415, {}, mime="text/plain")
        self.request("/account/login", 400, b" " * 4100)

    def test_limit_follows_both_client_and_name_and_resets(self):
        with patch("service.time.monotonic", return_value=1) as now:
            def attempt(name, code=401, ip="192.0.2.1"):
                self.request("/account/login", code, {"name": name, "password": "test-only"}, ip=ip)
            for _ in range(10):
                attempt("A")
            attempt("A", 429, ip="192.0.2.2")
            for i in range(50):
                attempt(f"B{i}")
            attempt("C", 429)
            attempt("C", ip="192.0.2.2")
            now.return_value = 62
            attempt("A")
