"""云空间以成员账号 ID 授权，每次提交一份带版本的空间。切换设备后仍按原始卡片 ID 对齐。"""
import json
import re
import uuid
from urllib.parse import urlsplit

SCHEMA = """
CREATE TABLE IF NOT EXISTS workspaces (
    id TEXT PRIMARY KEY, name TEXT NOT NULL, owner TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    revision INTEGER NOT NULL DEFAULT 0, document TEXT NOT NULL DEFAULT '{"cards":[],"groups":[]}'
);
CREATE TABLE IF NOT EXISTS workspace_members (
    space TEXT NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    account TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    role TEXT NOT NULL CHECK(role IN ('reader','editor')), PRIMARY KEY(space,account)
);
"""


def validate_document(document, error):
    """拒绝不能由客户端打开的文档，以免一个损坏的条目锁住整个协作空间。"""
    def label(value, limit=128):
        return isinstance(value, str) and 0 < len(value.strip()) <= limit

    def invalid():
        raise error(400, "云卡或对比组格式无效。")

    if not isinstance(document, dict) or set(document) != {"cards", "groups"} or not all(isinstance(v, list) for v in document.values()):
        invalid()
    card_ids = set()
    for card in document["cards"]:
        if not isinstance(card, dict) or set(card) - {"id", "title", "category", "url", "rule"}:
            invalid()
        if not label(card.get("id")) or card["id"] in card_ids or not label(card.get("title"), 40):
            invalid()
        if card.get("category") is not None and not label(card["category"], 80):
            invalid()
        card_ids.add(card["id"])
        url, rule = card.get("url"), card.get("rule")
        if (url is None) == (rule is None):
            invalid()
        if url is not None:
            if not label(url, 8192):
                invalid()
            try:
                parsed = urlsplit(url)
                if parsed.scheme != "https" or not parsed.hostname or parsed.username is not None or any(c.isspace() for c in url):
                    invalid()
            except ValueError:
                invalid()
        else:
            if not isinstance(rule, dict) or set(rule) - {"schemaVersion", "id", "sourceId", "targetKey", "steps"}:
                invalid()
            if type(rule.get("schemaVersion", 1)) is not int or rule.get("schemaVersion", 1) != 1 or not all(label(rule.get(k), 512) for k in ("id", "sourceId", "targetKey")):
                invalid()
            if not isinstance(rule.get("steps"), list) or not rule["steps"]:
                invalid()
            fields = {"assertTarget": {"expectedKey"}, "readField": {"sourceField", "outputKey", "label"}, "requireField": {"outputKey"}}
            for step in rule["steps"]:
                if not isinstance(step, dict) or not isinstance(step.get("type"), str) or step["type"] not in fields:
                    invalid()
                keys = fields[step["type"]]
                if set(step) != keys | {"type"} or not all(label(step[k], 512) for k in keys):
                    invalid()
    group_ids = set()
    for group in document["groups"]:
        if not isinstance(group, dict) or set(group) != {"id", "name", "memberCardIds"}:
            invalid()
        if not label(group["id"]) or group["id"] in group_ids or not label(group["name"], 30):
            invalid()
        group_ids.add(group["id"])
        members = group["memberCardIds"]
        if not isinstance(members, list) or len(members) < 2 or not all(label(m) and m in card_ids for m in members) or len(members) != len(set(members)):
            invalid()


def dispatch(db, method, path, user, body, error):
    from_owner = """SELECT w.id,w.name,w.revision,w.document,w.owner,
        CASE WHEN w.owner=? THEN 'owner' ELSE m.role END AS role
        FROM workspaces w LEFT JOIN workspace_members m ON w.id=m.space AND m.account=?
        WHERE (w.owner=? OR m.role IS NOT NULL)"""
    uid = user["id"]
    params = (uid, uid, uid)
    if path == "/spaces":
        if method == "GET":
            return [{k: row[k] for k in ("id", "name", "revision", "role")}
                    for row in db.execute(from_owner + " ORDER BY w.name,w.id", params)]
        name = body.get("name")
        if not isinstance(name, str) or not 1 <= len(name.strip()) <= 60:
            raise error(400, "空间名称需要 1～60 个字符。")
        space = str(uuid.uuid4())
        db.execute("INSERT INTO workspaces(id,name,owner) VALUES (?,?,?)", (space, name.strip(), uid))
        return {"id": space, "name": name.strip(), "revision": 0, "role": "owner"}

    match = re.fullmatch(r"/spaces/([0-9a-f-]{36})(?:/(sync|members))?", path)
    if not match:
        raise error(404, "没有此空间操作。")
    space, action = match.groups()
    row = db.execute(from_owner + " AND w.id=?", params + (space,)).fetchone()
    if row is None:
        raise error(404, "找不到可访问的空间。")
    if method == "GET" and action is None:
        result = {k: row[k] for k in ("id", "name", "revision", "role")}
        result["document"] = json.loads(row["document"])
        if row["role"] == "owner":
            result["members"] = [dict(m) for m in db.execute(
                "SELECT a.name,m.role FROM workspace_members m JOIN accounts a ON a.id=m.account WHERE m.space=? ORDER BY a.name", (space,))]
        return result
    if method == "POST" and action == "sync":
        if row["role"] not in ("owner", "editor"):
            raise error(403, "这个账号只有查看权限。")
        revision, document = body.get("revision"), body.get("document")
        if type(revision) is not int or revision < 0:
            raise error(400, "空间版本或数据格式无效。")
        validate_document(document, error)
        if revision != row["revision"]:
            raise error(409, "空间已在别处更新，请获取最新版本后再提交。")
        payload = json.dumps(document, ensure_ascii=True, separators=(",", ":"))
        db.execute("UPDATE workspaces SET revision=revision+1,document=? WHERE id=?", (payload, space))
        return {"revision": revision + 1}
    if method == "POST" and action == "members":
        if row["role"] != "owner":
            raise error(403, "只有空间所有者可以管理成员。")
        name, role = body.get("name"), body.get("role")
        if not isinstance(name, str) or role not in ("reader", "editor", "remove"):
            raise error(400, "成员名称或权限无效。")
        member = db.execute("SELECT id FROM accounts WHERE name=?", (name,)).fetchone()
        if not member or member["id"] == uid:
            raise error(400, "请选择另一个已注册的账号。")
        if role == "remove":
            db.execute("DELETE FROM workspace_members WHERE space=? AND account=?", (space, member["id"]))
        else:
            db.execute("""INSERT INTO workspace_members VALUES (?,?,?)
                ON CONFLICT(space,account) DO UPDATE SET role=excluded.role""", (space, member["id"], role))
        return {}
    raise error(404, "没有此空间操作。")
