"""通过公开 HTTP 接口检验两台设备同步，以及所有者、编辑者、只读成员的不同权限。"""
import json
import tempfile
import threading
import unittest
import sqlite3
from contextlib import closing
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from server import SquareHandler, ThreadingHTTPServer, initialize_database


class WorkspaceTests(unittest.TestCase):
    def test_sync_across_sessions_and_members(self):
        with tempfile.TemporaryDirectory() as root:
            database = Path(root) / "square.db"
            with closing(sqlite3.connect(database)) as db:
                initialize_database(db)
            with ThreadingHTTPServer(("127.0.0.1", 0), SquareHandler) as service:
                service.database = database
                service.accounts = {}
                thread = threading.Thread(target=service.serve_forever)
                thread.start()
                try:
                    def call(path, token=None, data=None, status=200):
                        req = Request(f"http://127.0.0.1:{service.server_port}"+path,
                                      data=json.dumps(data).encode() if data is not None else None,
                                      headers={"Authorization":"Bearer "+token} if token else {})
                        try:
                            response = urlopen(req)
                        except HTTPError as e:
                            response = e
                        with response:
                            self.assertEqual(status, response.code)
                            return json.load(response)

                    def account(name):
                        return {"name": name, "password": "workspace-demo-pass"}

                    owner = call("/account/register", data=account("owner"))["token"]
                    other_device = call("/account/login", data=account("owner"))["token"]
                    member = call("/account/register", data=account("member"))["token"]
                    outsider = call("/account/register", data=account("outsider"))["token"]
                    path = "/spaces/" + call("/spaces", owner, {"name":"共享书单"})["id"]
                    self.assertEqual([], call("/spaces", outsider))
                    call(path, outsider, status=404)
                    call(path, status=401)
                    card = {"id":"book","title":"本周阅读","url":"https://example.org/books"}
                    document = {"cards":[card], "groups":[]}
                    for bad in ({"cards":[{"id":"1","title":"非法","url":"content://private/file"}], "groups":[]},
                                {"cards":[card],"groups":[{"id":"g","name":"缺失","memberCardIds":["book","none"]}]}):
                        call(path+"/sync", owner, {"revision":0,"document":bad}, status=400)
                    self.assertEqual(1, call(path+"/sync", owner, {"revision":0,"document":document})["revision"])
                    self.assertEqual(document, call(path, other_device)["document"])
                    call(path+"/members", owner, {"name":"member","role":"reader"})
                    self.assertEqual("reader", call(path, member)["role"])
                    call(path+"/sync", member, {"revision":1,"document":document}, status=403)
                    call(path+"/members", member, {"name":"outsider","role":"editor"}, status=403)
                    call(path+"/members", owner, {"name":"member","role":"editor"})
                    card["title"] = "成员改名"
                    self.assertEqual(2, call(path+"/sync", member, {"revision":1,"document":document})["revision"])
                    call(path+"/sync", other_device, {"revision":1,"document":{"cards":[],"groups":[]}}, status=409)
                    self.assertEqual(document, call(path, owner)["document"])
                    call(path+"/members", owner, {"name":"member","role":"remove"})
                    call(path, member, status=404)
                    call(path+"/members", owner, {"name":"member","role":"editor"})
                    call("/account/delete", member, {"current":account("member")["password"]})
                    replacement = call("/account/register", data=account("member"))["token"]
                    self.assertEqual([], call("/spaces", replacement))
                    call(path, replacement, status=404)
                finally:
                    service.shutdown()
                    thread.join()
