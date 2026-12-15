"""内测入口。仅供同机 HTTPS 反代，独立进程的并发和请求体均有上限。"""
import hmac
import json
import os
import re
import sqlite3
import threading
import time
from collections import Counter
from contextlib import closing
from http import HTTPStatus
from urllib.parse import SplitResult

from server import RequestError, SquareRequest, initialize_database


class Limits:
    """单进程分钟计数，在计算密码摘要前限频。只在内存中保存当分钟的计数。"""
    def __init__(self):
        self.lock = threading.Lock()
        self.minute = -1
        self.counts = Counter()

    def check(self, key, limit):
        with self.lock:
            minute = int(time.monotonic() // 60)
            if minute != self.minute:
                self.counts.clear()
                self.minute = minute
            if self.counts[key] >= limit:
                raise RequestError(429, "操作过于频繁，请稍后再试。")
            self.counts[key] += 1


class PreviewService:
    def __init__(self, database, channel):
        if not re.fullmatch("[a-f0-9]{32}", channel):
            raise ValueError("内测渠道未设置")
        self.channel = channel.encode("ascii")
        self.database = database
        self.limits = Limits()
        with closing(sqlite3.connect(database)) as db, db:
            initialize_database(db)

    def dispatch(self, env):
        method, path = env["REQUEST_METHOD"], env["PATH_INFO"]
        if method == "GET" and path == "/health":
            with closing(sqlite3.connect(self.database)) as db:
                db.execute("SELECT 1 FROM accounts LIMIT 1")
            return {"ok": True}
        # 渠道标识可从安装包读出，只用于区分内测流量。私有数据始终另验账号会话。
        if not hmac.compare_digest(env.get("HTTP_X_CARDDOCK_PREVIEW", "").encode(), self.channel):
            raise RequestError(404, "未开放此入口。")
        if method not in ("GET", "POST"):
            raise RequestError(405, "不支持此操作。")
        # Caddy 覆盖此头，忽略请求者自带的转发头。
        client = env.get("HTTP_X_CARDDOCK_CLIENT") or env["REMOTE_ADDR"]
        self.limits.check("total", 1800)
        self.limits.check(("requests", client), 240)
        if method == "POST":
            if env.get("CONTENT_TYPE", "").split(";")[0].strip().lower() != "application/json":
                raise RequestError(415, "需要 JSON 请求。")
            if path in ("/account/register", "/account/login", "/account/password", "/account/delete"):
                self.limits.check("passwords", 120)
                # 同一校园或家庭网络下的多台设备可能共用出口地址。
                self.limits.check(("passwords", client), 60)
        headers = {"Content-Length": env.get("CONTENT_LENGTH") or "0"}
        for key in ("Authorization", "X-CardDock-Display", "X-CardDock-Recipe", "X-CardDock-Theme"):
            headers[key] = env.get("HTTP_" + key.upper().replace("-", "_"), "")
        endpoint = SplitResult("", "", path, env.get("QUERY_STRING", ""), "")
        request = SquareRequest(method, endpoint, headers, env["wsgi.input"], {},
                                before_login=lambda name: self.limits.check(("login", name), 10))
        return request.execute(self.database)

    def __call__(self, env, start_response):
        try:
            result = self.dispatch(env)
            status = 200
        except RequestError as error:
            status, result = error.status, {"message": error.message}
        except (ValueError, RecursionError):
            status, result = 400, {"message": "请求内容格式无效。"}
        except sqlite3.Error as error:
            # 数据库异常只记录类型，避免记录请求、密码、令牌或用户数据。
            print("SQLite", type(error).__name__, flush=True)
            status, result = 503, {"message": "服务暂时不可用。"}
        data = json.dumps(result, separators=(",", ":")).encode("ascii")
        start_response(f"{status} {HTTPStatus(status).phrase}", [
            ("Content-Type", "application/json; charset=utf-8"), ("Content-Length", str(len(data))),
            ("Cache-Control", "no-store"), ("X-Content-Type-Options", "nosniff"),
        ])
        return [data]


if __name__ == "__main__":
    from waitress import serve

    app = PreviewService(os.environ["CARDDOCK_DB"], os.environ["CARDDOCK_PREVIEW"])
    serve(app, host="127.0.0.1", port=18831, threads=4, connection_limit=48, channel_timeout=30,
          max_request_body_size=800 * 1024, max_request_header_size=16384, ident="", expose_tracebacks=False)
