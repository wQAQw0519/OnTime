"""OnTime 叫醒中繼伺服器（只用 Python 標準庫）。

手機註冊後取得 token；用一次性配對碼互加好友；對方同意後才能幫他準備驚喜包。
伺服器只存暱稱、好友關係、起床時間、還沒抽的驚喜包、還沒收走的留言和結果；過期會自動刪除（見 cleanup）。

驚喜包：被叫的人公布自己的起床時間（/target），朋友只能放驚喜包（/pack：鈴聲、遊戲、留言），
不能帶時間；抽籤由被叫的人的手機做，結果回報給伺服器（/draw），參加的朋友看得到結果，看不到別人的內容。
資料都是一般的 JSON，沒有手機系統專屬的欄位。

執行：python relay.py --port 8787 --db relay.db
放在 cloudflared 等代理後面時加 --trust-proxy，限流才會依真正的來源 IP 計算。
正式使用請放在 HTTPS 後面（例如 cloudflared tunnel）。
"""
import argparse
import hashlib
import json
import re
import secrets
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MAX_BODY = 3_000_000        # 鈴聲以 base64 傳送，上限 2 MB 音檔
MAX_PENDING = 10            # 同一人最多有幾個未結束的邀請給同一位好友
CODE_TTL = 10 * 60          # 配對碼 10 分鐘
KEEP_DONE = 7 * 86400
KEEP_PACK = 30 * 86400      # 還沒抽的驚喜包（沒設時間、勿擾、收單後才到）最多留 30 天
IDLE_USER = 90 * 86400      # 帳號 90 天沒連線就刪除
MAX_USERS = 5000
MAX_AUDIO_B64 = 2_700_000
SMALL_BODY = 4_000
PAYLOAD = {"triggerAt": int, "name": str, "message": str, "tone": str, "vibrate": bool,
           "kind": str, "difficulty": str, "count": int, "audio": str,
           "customMax": int, "customStyle": str, "customPairs": int, "quiz": list, "fadeIn": bool,
           # wall：對方當地的牆上時間（yyyy-MM-ddTHH:mm）；tz：設定當下對方的時區，只供顯示
           "wall": str, "tz": str}
# 驚喜包只能有這些欄位。沒有任何時間欄位：朋友改不了幾點響。
PACK = {"nick": str, "tone": str, "vibrate": bool, "kind": str, "difficulty": str, "count": int,
        "customMax": int, "customStyle": str, "customPairs": int, "quiz": list, "message": str, "audio": str}
MAX_QUIZ = 10               # 朋友自己出的題目最多幾題
MAX_NOTE_AUDIO_B64 = 400_000  # 短語音，約 300 KB
MAX_NOTES = 10              # 同一位朋友最多幾則還沒被收走的留言
RESULTS = ("done", "stopped", "timeout", "missed")
OPEN_STATES = ("sent", "delivered", "scheduled", "ringing")
FINAL_STATES = ("done", "stopped", "timeout", "missed", "declined", "cancelled")
# 接收者與發送者各自可以回報的狀態
RECEIVER_STATES = ("delivered", "scheduled", "ringing", "done", "stopped", "timeout", "missed", "declined")
SENDER_STATES = ("cancelled",)

SCHEMA = """
CREATE TABLE IF NOT EXISTS users(id TEXT PRIMARY KEY, token TEXT UNIQUE, name TEXT, created REAL, tz TEXT DEFAULT '');
CREATE TABLE IF NOT EXISTS codes(code TEXT PRIMARY KEY, owner TEXT, expires REAL);
-- allowed: owner 是否允許 peer 叫醒自己
CREATE TABLE IF NOT EXISTS links(owner TEXT, peer TEXT, allowed INTEGER DEFAULT 0, blocked INTEGER DEFAULT 0,
  PRIMARY KEY(owner, peer));
CREATE TABLE IF NOT EXISTS wakes(id TEXT PRIMARY KEY, sender TEXT, receiver TEXT, state TEXT, payload TEXT, updated REAL,
  due REAL, reply TEXT DEFAULT '');
CREATE TABLE IF NOT EXISTS seen(id TEXT PRIMARY KEY, at REAL);
-- 被叫的人公布的起床時間（毫秒）。closed：已抽籤收單；members：參加抽籤的好友；ready：手機已排好鬧鐘
CREATE TABLE IF NOT EXISTS targets(owner TEXT PRIMARY KEY, at INTEGER, wall TEXT, tz TEXT, updated REAL,
  closed INTEGER DEFAULT 0, winner TEXT DEFAULT '', winner_nick TEXT DEFAULT '', members TEXT DEFAULT '[]',
  ready INTEGER DEFAULT 0, snoozed INTEGER DEFAULT 0, result TEXT DEFAULT '',
  -- 被叫的人設的底線：最高難度、收不收錄音。朋友的畫面只列出範圍內的選項
  max_level TEXT DEFAULT 'HARD', voice INTEGER DEFAULT 1);
-- 驚喜包：每位朋友對每個人最多一個。state：open（這一次）、waiting（收單後才到，留到下一次）、
-- in（已經抽過：內容只留在對方手機，這裡只剩暱稱。還沒響就取消時要變回 open，響完就刪掉）
CREATE TABLE IF NOT EXISTS packs(owner TEXT, sender TEXT, payload TEXT, ver INTEGER, state TEXT, got INTEGER DEFAULT 0,
  remind INTEGER DEFAULT 0, PRIMARY KEY(owner, sender));
-- 留言。wake：寫的時候對方公布的起床時間（毫秒），手機起床後才連上網路，也分得出是寫給哪一次的
CREATE TABLE IF NOT EXISTS notes(id INTEGER PRIMARY KEY AUTOINCREMENT, owner TEXT, sender TEXT, body TEXT, at REAL, wake INTEGER DEFAULT 0);
-- 上一次的結果：換新的起床時間後，參加的朋友還看得到誰是主人、有沒有起床
CREATE TABLE IF NOT EXISTS finished(owner TEXT PRIMARY KEY, at INTEGER, winner TEXT, winner_nick TEXT, members TEXT,
  snoozed INTEGER, result TEXT, updated REAL);
-- 起床統計摘要：本人同意分享才會上傳；只給本人指定的好友看（links.stats）
CREATE TABLE IF NOT EXISTS stats(owner TEXT PRIMARY KEY, body TEXT, updated REAL);
"""

# 統計摘要只收這些整數欄位（-1＝沒有資料）
STAT_FIELDS = {"rate": 100, "avg": 1439, "snoozes": 9999, "streak": 9999, "total": 99999,
               "selfRate": 100, "selfTotal": 99999, "friendRate": 100, "friendTotal": 99999}


class Error(Exception):
    def __init__(self, status, message):
        super().__init__(message)
        self.status, self.message = status, message


def _askable(item):
    """答得出來的題目：題目和答案都有字，也沒有長到放不下（和 App 的規則一樣）。"""
    return (isinstance(item, dict) and set(item) == {"q", "a"} and all(isinstance(v, str) and v.strip() for v in item.values())
            and len(item["q"]) <= 80 and len(item["a"]) <= 20)


def _hash(token):
    return hashlib.sha256(token.encode()).hexdigest()


def _text(body, key, limit, required=True):
    value = body.get(key, "")
    if not isinstance(value, str) or len(value) > limit or (required and not value.strip()):
        raise Error(400, f"欄位 {key} 不正確")
    return value.strip()


def _zone(body):
    tz = body.get("tz", "")
    return tz if isinstance(tz, str) and re.fullmatch(r"[A-Za-z0-9_+\-/]{1,64}", tz) else ""


class Relay:
    def __init__(self, path, clock=time.time, legacy=False):
        # legacy：舊版「朋友幫你設幾點響」。新版由被叫的人自己決定時間，預設關閉，只留給舊資料的測試用
        self.legacy = legacy
        self.db = sqlite3.connect(path, check_same_thread=False)
        self.db.executescript(SCHEMA)
        have = [r[1] for r in self.db.execute("PRAGMA table_info(targets)")]
        if "max_level" not in have:
            self.db.execute("ALTER TABLE targets ADD COLUMN max_level TEXT DEFAULT 'HARD'")
            self.db.execute("ALTER TABLE targets ADD COLUMN voice INTEGER DEFAULT 1")
        if "quiet" not in [r[1] for r in self.db.execute("PRAGMA table_info(targets)")]:
            self.db.execute("ALTER TABLE targets ADD COLUMN quiet INTEGER DEFAULT 0")
        # 起床後回給朋友的一句話
        for table in ("targets", "finished"):
            if "reply" not in [r[1] for r in self.db.execute(f"PRAGMA table_info({table})")]:
                self.db.execute(f"ALTER TABLE {table} ADD COLUMN reply TEXT DEFAULT ''")
        if "stats" not in [r[1] for r in self.db.execute("PRAGMA table_info(links)")]:
            self.db.execute("ALTER TABLE links ADD COLUMN stats INTEGER DEFAULT 0")
        if "wake" not in [r[1] for r in self.db.execute("PRAGMA table_info(notes)")]:
            self.db.execute("ALTER TABLE notes ADD COLUMN wake INTEGER DEFAULT 0")
        # 舊資料庫升級：補上時區欄位
        if "tz" not in [r[1] for r in self.db.execute("PRAGMA table_info(users)")]:
            self.db.execute("ALTER TABLE users ADD COLUMN tz TEXT DEFAULT ''")
        self.lock = threading.Lock()
        self.clock = clock
        self.hits = {}
        self.cleaned = 0

    def known(self, token):
        with self.lock:
            return bool(self.db.execute("SELECT 1 FROM users WHERE token=?", (_hash(token or ""),)).fetchone())

    def cleanup(self):
        """過期邀請清掉內容、舊紀錄與久未使用的帳號刪除。每分鐘最多跑一次。"""
        now = self.clock()
        if now - self.cleaned < 60:
            return
        self.cleaned = now
        self.db.execute(f"UPDATE wakes SET state='missed',payload='{{}}',updated=? WHERE state IN {OPEN_STATES} AND due<?",
                        (now, now - 86400))
        self.db.execute(f"DELETE FROM wakes WHERE state IN {FINAL_STATES} AND updated<?", (now - KEEP_DONE,))
        self.db.execute("DELETE FROM codes WHERE expires<?", (now,))
        # 起床時間過了 7 天還沒更新：連同沒用到的驚喜包和留言一起清掉
        for (uid,) in self.db.execute("SELECT owner FROM targets WHERE at<?", (int((now - KEEP_DONE) * 1000),)).fetchall():
            self.db.execute("DELETE FROM targets WHERE owner=?", (uid,))
            self.db.execute("DELETE FROM packs WHERE owner=?", (uid,))
        # 對方一直沒設起床時間的驚喜包（可能有錄音）也不能永遠留著。ver 是放進來的時間（毫秒）
        self.db.execute("DELETE FROM packs WHERE ver<?", (int((now - KEEP_PACK) * 1000),))
        self.db.execute("DELETE FROM notes WHERE at<?", (now - KEEP_DONE,))
        self.db.execute("DELETE FROM finished WHERE updated<?", (now - KEEP_DONE,))
        for (uid,) in self.db.execute("SELECT id FROM seen WHERE at<?", (now - IDLE_USER,)).fetchall():
            self.delete(uid, {})
        self.hits = {k: v for k, v in self.hits.items() if now - v[-1] < 3600}

    def limit(self, key, count, window=60):
        now = self.clock()
        recent = [t for t in self.hits.get(key, []) if now - t < window]
        if len(recent) >= count:
            raise Error(429, "操作太頻繁，請稍後再試")
        self.hits[key] = recent + [now]

    def handle(self, method, path, token, body, ip="local"):
        with self.lock, self.db:
            self.cleanup()
            self.db.commit()  # 清理結果不受本次請求失敗影響
            if method == "POST" and path == "/register":
                return self.register(body, ip)
            row = self.db.execute("SELECT id FROM users WHERE token=?", (_hash(token or ""),)).fetchone()
            if not row:
                raise Error(401, "身分無效，請重新連線")
            me = row[0]
            self.limit(me, 120)
            self.db.execute("INSERT OR REPLACE INTO seen VALUES(?,?)", (me, self.clock()))
            routes = {
                ("POST", "/code"): self.code, ("POST", "/pair"): self.pair,
                ("POST", "/permission"): self.permission, ("POST", "/unfriend"): self.unfriend, ("POST", "/wake"): self.wake,
                ("POST", "/status"): self.status, ("GET", "/sync"): self.sync,
                ("POST", "/reply"): self.reply, ("POST", "/tz"): self.zone,
                ("POST", "/delete"): self.delete,
                ("POST", "/target"): self.target, ("POST", "/pack"): self.pack, ("POST", "/unpack"): self.unpack,
                ("POST", "/ack"): self.ack, ("POST", "/draw"): self.draw, ("POST", "/snooze"): self.snooze,
                ("POST", "/note"): self.note, ("POST", "/woke"): self.woke,
                ("POST", "/share"): self.share, ("POST", "/stats"): self.stats,
            }
            route = routes.get((method, path))
            if not route:
                raise Error(404, "找不到")
            return route(me, body)

    def register(self, body, ip):
        self.limit("register:" + ip, 10, 3600)
        name = _text(body, "name", 20)
        if self.db.execute("SELECT count(*) FROM users").fetchone()[0] >= MAX_USERS:
            raise Error(503, "伺服器帳號已滿")
        uid, token = secrets.token_hex(8), secrets.token_urlsafe(32)
        self.db.execute("INSERT INTO users(id,token,name,created,tz) VALUES(?,?,?,?,?)",
                        (uid, _hash(token), name, self.clock(), _zone(body)))
        self.db.execute("INSERT OR REPLACE INTO seen VALUES(?,?)", (uid, self.clock()))
        return {"id": uid, "token": token}

    def code(self, me, body):
        self.db.execute("DELETE FROM codes WHERE owner=? OR expires<?", (me, self.clock()))
        code = "".join(secrets.choice("23456789ABCDEFGHJKMNPQRSTUVWXYZ") for _ in range(8))
        self.db.execute("INSERT INTO codes VALUES(?,?,?)", (code, me, self.clock() + CODE_TTL))
        return {"code": code, "expiresIn": CODE_TTL}

    def pair(self, me, body):
        self.limit("pair:" + me, 8, 600)  # 防止猜配對碼
        code = re.sub(r"[\s-]", "", _text(body, "code", 20)).upper()
        row = self.db.execute("SELECT owner FROM codes WHERE code=? AND expires>=?", (code, self.clock())).fetchone()
        if not row or row[0] == me:
            raise Error(404, "配對碼無效或已過期")
        peer = row[0]
        if self._link(peer, me)[1] or self._link(me, peer)[1]:
            raise Error(403, "無法加為好友")
        for a, b in ((me, peer), (peer, me)):
            self.db.execute("INSERT OR IGNORE INTO links(owner,peer) VALUES(?,?)", (a, b))
        self.db.execute("DELETE FROM codes WHERE code=?", (code,))
        return {"peer": peer}

    def _link(self, owner, peer):
        row = self.db.execute("SELECT allowed,blocked FROM links WHERE owner=? AND peer=?", (owner, peer)).fetchone()
        return row or (None, 0)

    def permission(self, me, body):
        peer = _text(body, "peer", 32)
        if self._link(me, peer)[0] is None:
            raise Error(404, "已經不是好友了")
        blocked = body.get("blocked") is True
        allowed = body.get("allowed") is True and not blocked
        self.db.execute("UPDATE links SET allowed=?,blocked=? WHERE owner=? AND peer=?",
                        (int(allowed), int(blocked), me, peer))
        if blocked:  # 封鎖：也不再讓他看我的統計
            self.db.execute("UPDATE links SET stats=0 WHERE owner=? AND peer=?", (me, peer))
        if not allowed:  # 撤回同意或封鎖：對方放的驚喜包和留言一併刪除
            self.db.execute("DELETE FROM packs WHERE owner=? AND sender=?", (me, peer))
            self.db.execute("DELETE FROM notes WHERE owner=? AND sender=?", (me, peer))
            self._undraw(me, peer)
        if not allowed:  # 撤回同意或封鎖：未結束的邀請一併取消
            self.db.execute(
                f"UPDATE wakes SET state='declined',payload='{{}}',updated=? WHERE receiver=? AND sender=? AND state IN {OPEN_STATES}",
                (self.clock(), me, peer))
        return {"ok": True}

    def _undraw(self, me, peer):
        """這位朋友不能叫我了，但他已經在還沒響的這次抽籤裡：抽中的是他就讓其他人重抽，不是他就只把他拿掉"""
        row = self.db.execute("SELECT winner,members,quiet FROM targets WHERE owner=? AND closed=1 AND result=''", (me,)).fetchone()
        members = json.loads(row[1]) if row else []
        if peer not in members:
            return
        if row[0] == peer:
            self.db.execute("UPDATE targets SET closed=0,winner='',winner_nick='',members='[]' WHERE owner=?", (me,))
            # 抽完才放的本來要等下一次，現在重抽就一起算；勿擾時段一樣留到下一次
            self.db.execute("UPDATE packs SET state=? WHERE owner=? AND state IN ('in','waiting')", ("waiting" if row[2] else "open", me))
        else:
            self.db.execute("UPDATE targets SET members=? WHERE owner=?", (json.dumps([m for m in members if m != peer]), me))

    def _unname(self, owner, gone):
        """owner 的抽籤結果留著，但不再有這個人的暱稱和代號"""
        for table in ("targets", "finished"):
            self.db.execute(f"UPDATE {table} SET winner='',winner_nick='' WHERE owner=? AND winner=?", (owner, gone))
            row = self.db.execute(f"SELECT members FROM {table} WHERE owner=? AND instr(members,?)", (owner, gone)).fetchone()
            if row:
                self.db.execute(f"UPDATE {table} SET members=? WHERE owner=?", (json.dumps([m for m in json.loads(row[0]) if m != gone]), owner))

    def unfriend(self, me, body):
        """移除好友：兩邊一起刪，誰按都一樣。再送一次也沒關係"""
        peer = _text(body, "peer", 32)
        for owner, gone in ((me, peer), (peer, me)):
            self.db.execute("DELETE FROM links WHERE owner=? AND peer=?", (owner, gone))
            self.db.execute("DELETE FROM packs WHERE owner=? AND sender=?", (owner, gone))
            self.db.execute("DELETE FROM notes WHERE owner=? AND sender=?", (owner, gone))
            self.db.execute("DELETE FROM wakes WHERE receiver=? AND sender=?", (owner, gone))
            self._undraw(owner, gone)
            self._unname(owner, gone)
        return {"ok": True}

    def share(self, me, body):
        """要不要讓這位好友看我的起床統計。只有本人能開，隨時可以關。"""
        peer = _text(body, "peer", 32)
        link = self._link(me, peer)
        if link[0] is None:
            raise Error(404, "已經不是好友了")
        on = body.get("stats") is True
        if on and link[1]:
            raise Error(403, "已封鎖的好友不能分享")
        self.db.execute("UPDATE links SET stats=? WHERE owner=? AND peer=?", (int(on), me, peer))
        if not self.db.execute("SELECT 1 FROM links WHERE owner=? AND stats=1", (me,)).fetchone():
            self.db.execute("DELETE FROM stats WHERE owner=?", (me,))  # 沒有人看得到了，伺服器也不留
        return {"ok": True}

    def stats(self, me, body):
        """上傳（或刪除）我的統計摘要。沒有同意分享給任何好友時不收。"""
        data = body.get("data")
        if data is None:
            self.db.execute("DELETE FROM stats WHERE owner=?", (me,))
            return {"ok": True}
        if not (isinstance(data, dict) and data and all(
                k in STAT_FIELDS and type(v) is int and -1 <= v <= STAT_FIELDS[k] for k, v in data.items())):
            raise Error(400, "統計內容不正確")
        if not self.db.execute("SELECT 1 FROM links WHERE owner=? AND stats=1", (me,)).fetchone():
            raise Error(403, "還沒有同意分享給任何好友")
        self.db.execute("INSERT OR REPLACE INTO stats VALUES(?,?,?)", (me, json.dumps(data), self.clock()))
        return {"ok": True}

    def wake(self, me, body):
        if not self.legacy:
            raise Error(410, "現在不能幫朋友決定幾點響了。請更新 App，改成幫他準備驚喜包")
        peer, wid = _text(body, "peer", 32), _text(body, "id", 64)
        if not re.fullmatch(r"[A-Za-z0-9-]{1,64}", wid):
            raise Error(400, "邀請編號不正確")
        payload = body.get("payload")
        if not (isinstance(payload, dict) and all(type(v) is PAYLOAD.get(k) for k, v in payload.items())
                and len(payload.get("name", "")) <= 60 and len(payload.get("message", "")) <= 200
                and all(len(payload.get(k, "")) <= 64 for k in ("tone", "kind", "difficulty", "customStyle", "tz"))
                and re.fullmatch(r"(\d{4}-\d{2}-\d{2}T\d{2}:\d{2})?", payload.get("wall", ""))
                and len(payload.get("audio", "")) <= MAX_AUDIO_B64
                and len(json.dumps(payload.get("quiz", []), ensure_ascii=False)) <= 3000
                and 0 <= payload.get("triggerAt", 0) / 1000 <= self.clock() + 400 * 86400):
            raise Error(400, "邀請內容不正確")
        due = payload.get("triggerAt", self.clock() * 1000) / 1000
        allowed, blocked = self._link(peer, me)
        if allowed is None or blocked or not allowed or self._link(me, peer)[1]:
            raise Error(403, "對方尚未同意讓你叫醒")
        old = self.db.execute("SELECT sender,receiver,state FROM wakes WHERE id=?", (wid,)).fetchone()
        if old:
            if old[:2] != (me, peer):
                raise Error(409, "邀請編號重複")
            return {"state": old[2]}  # 重送同一邀請視為成功
        pending = self.db.execute(
            f"SELECT count(*) FROM wakes WHERE sender=? AND receiver=? AND state IN {OPEN_STATES}", (me, peer)).fetchone()[0]
        if pending >= MAX_PENDING:
            raise Error(429, "尚未完成的邀請太多")
        self.db.execute("INSERT INTO wakes(id,sender,receiver,state,payload,updated,due) VALUES(?,?,?,?,?,?,?)",
                        (wid, me, peer, "sent", json.dumps(payload, ensure_ascii=False), self.clock(), due))
        return {"state": "sent"}

    def status(self, me, body):
        wid, state = _text(body, "id", 64), _text(body, "state", 16)
        row = self.db.execute("SELECT sender,receiver,state FROM wakes WHERE id=?", (wid,)).fetchone()
        if not row or me not in row[:2]:
            raise Error(404, "找不到邀請")
        allowed = RECEIVER_STATES if me == row[1] else SENDER_STATES
        if state not in allowed:
            raise Error(403, "不能回報這個狀態")
        if row[2] in FINAL_STATES:
            return {"state": row[2]}
        # 結束後不再保留邀請內容（含錄音）
        self.db.execute("UPDATE wakes SET state=?,updated=? WHERE id=?", (state, self.clock(), wid))
        # 接收者換了時區，實際響鈴時刻會跟著變，回報給發起人看
        at = body.get("at")
        if me == row[1] and type(at) is int and 0 <= at / 1000 <= self.clock() + 400 * 86400:
            self.db.execute("UPDATE wakes SET due=? WHERE id=?", (at / 1000, wid))
        if state in FINAL_STATES:
            self.db.execute("UPDATE wakes SET payload='{}' WHERE id=?", (wid,))
        else:  # 接收者已收下，鈴聲與題目不必再留在伺服器
            data = json.loads(self.db.execute("SELECT payload FROM wakes WHERE id=?", (wid,)).fetchone()[0])
            if (data.pop("audio", None), data.pop("quiz", None)) != (None, None):
                self.db.execute("UPDATE wakes SET payload=? WHERE id=?", (json.dumps(data, ensure_ascii=False), wid))
        return {"state": state}

    def sync(self, me, body):
        friends = [
            {"id": r[0], "name": r[1], "iAllow": bool(r[2]), "iBlock": bool(r[3]), "allowsMe": bool(r[4]),
             # 時區只給互相同意叫醒的好友看
             "tz": (r[5] or "") if r[4] and not r[3] else "",
             # 統計：對方同意給我看、雙方都沒有封鎖才附上
             "iShare": bool(r[6]),
             "stats": json.loads(r[9]) if r[7] and not r[3] and not r[8] and r[9] else None}
            for r in self.db.execute(
                "SELECT a.peer,u.name,a.allowed,a.blocked,COALESCE(b.allowed,0),u.tz,a.stats,COALESCE(b.stats,0),"
                "COALESCE(b.blocked,0),s.body FROM links a "
                "JOIN users u ON u.id=a.peer LEFT JOIN links b ON b.owner=a.peer AND b.peer=a.owner "
                "LEFT JOIN stats s ON s.owner=a.peer WHERE a.owner=?", (me,))
        ]
        incoming, size = [], 0
        for r in self.db.execute("SELECT id,sender,state,payload,due FROM wakes WHERE receiver=? ORDER BY rowid", (me,)):
            # 一次最多回傳約 3 MB，其餘留到下次同步，避免手機一次讀進太多鈴聲
            if incoming and size + len(r[3]) > MAX_BODY:
                continue
            size += len(r[3])
            incoming.append({"id": r[0], "from": r[1], "state": r[2], "payload": json.loads(r[3]),
                             "triggerAt": int((r[4] or 0) * 1000)})
        outgoing = [
            {"id": r[0], "to": r[1], "state": r[2], "reply": r[3] or "", "triggerAt": int((r[4] or 0) * 1000)}
            for r in self.db.execute("SELECT id,receiver,state,reply,due FROM wakes WHERE sender=?", (me,))
        ]
        return {"friends": friends, "incoming": incoming, "outgoing": outgoing, **self._surprises(me)}

    # ---- 驚喜包 ----

    def _may_wake(self, me, owner):
        """owner 同意讓我叫，而且雙方都沒有封鎖"""
        allowed, blocked = self._link(owner, me)
        return bool(allowed) and not blocked and not self._link(me, owner)[1]

    def _surprises(self, me):
        targets = []
        for r in self.db.execute(
                "SELECT owner,at,wall,tz,closed,winner,winner_nick,members,ready,snoozed,result,max_level,voice,quiet,reply FROM targets").fetchall():
            if r[0] == me or not self._may_wake(me, r[0]):
                continue
            members = json.loads(r[7])
            mine = self.db.execute("SELECT state,got FROM packs WHERE owner=? AND sender=?", (r[0], me)).fetchone()
            joined = me in members
            people = len(members) if r[4] else self.db.execute(
                "SELECT count(*) FROM packs WHERE owner=? AND state='open'", (r[0],)).fetchone()[0]
            # 朋友只看得到：幾點叫、收單了沒、自己有沒有參加、抽籤結果、對方手機好了沒。別人的內容不會出現在這裡
            targets.append({
                "owner": r[0], "at": r[1], "wall": r[2], "tz": r[3], "closed": bool(r[4]), "people": people,
                "mine": "in" if joined else (mine[0] if mine else ""),
                "ready": bool(r[8]) and (joined or bool(mine and mine[1])),
                "winnerNick": r[6] if joined else "", "iWon": joined and r[5] == me,
                "snoozed": r[9] if joined else 0, "result": r[10] if joined else "",
                "reply": r[14] if joined else "",
                "maxLevel": r[11], "voice": bool(r[12]),
                # 這個時間在他的勿擾時段：這次不收驚喜包
                "quiet": bool(r[13]) and not r[4]})
        # 還沒公布時間的好友：我放的驚喜包先留著
        early = [{"owner": r[0]} for r in self.db.execute(
            "SELECT owner FROM packs WHERE sender=? AND owner NOT IN (SELECT owner FROM targets)", (me,))]
        packs, size = [], 0
        for r in self.db.execute("SELECT sender,payload,ver,state,remind,got FROM packs WHERE owner=? ORDER BY ver", (me,)):
            item = {"from": r[0], "ver": r[2], "state": r[3], "remind": bool(r[4])}
            # 手機還沒收下才附內容（含錄音），收下後只列出「還在」；這次放不下的也列出來，下次同步再附內容
            if not r[5] and not (size and size + len(r[1]) > MAX_BODY):
                size += len(r[1])
                item["payload"] = json.loads(r[1])
            packs.append(item)
        notes = [{"id": r[0], "from": r[1], **json.loads(r[2]), "at": int(r[3] * 1000), "wake": r[4]}
                 for r in self.db.execute("SELECT id,sender,body,at,wake FROM notes WHERE owner=? ORDER BY id LIMIT 30", (me,))]
        mine = self.db.execute("SELECT at,closed,winner FROM targets WHERE owner=?", (me,)).fetchone()
        # 上一次的結果：只給有參加抽籤的朋友
        finished = [{"owner": r[0], "at": r[1], "winnerNick": r[3], "iWon": r[2] == me, "snoozed": r[5], "result": r[6], "reply": r[7]}
                    for r in self.db.execute("SELECT owner,at,winner,winner_nick,members,snoozed,result,reply FROM finished").fetchall()
                    if r[0] != me and me in json.loads(r[4]) and self._may_wake(me, r[0])]
        return {"targets": targets, "early": early, "packs": packs, "notes": notes, "finished": finished,
                "target": {"at": mine[0], "closed": bool(mine[1]), "winner": mine[2]} if mine else None}

    def target(self, me, body):
        """公布（或取消）我的起床時間。只有本人能改；朋友的請求裡沒有任何地方能帶時間。"""
        at, wall, keep = body.get("at"), body.get("wall", ""), body.get("keep", [])
        if type(at) is not int or not (at == 0 or self.clock() - 86400 <= at / 1000 <= self.clock() + 400 * 86400) \
                or not isinstance(wall, str) or not re.fullmatch(r"(\d{4}-\d{2}-\d{2}T\d{2}:\d{2})?", wall) or not isinstance(keep, list):
            raise Error(400, "時間不正確")
        # keep：抽完又取消、還沒響過，我的手機還留著誰的驚喜包。這些要回到還沒抽的樣子
        keep = [k for k in keep[:50] if isinstance(k, str)]
        old = self.db.execute("SELECT at,closed,quiet FROM targets WHERE owner=?", (me,)).fetchone()
        # same：同一個鬧鐘改了時間（睡前重算、換時區），已經抽好的結果留著，不重開
        same = body.get("same") is True
        if old and (at == 0 or (old[1] and keep) or (old[0] != at and old[1] and not same)):
            # 上一次結束了（取消，或已經抽過又換了新時間）：結果留一份給參加的朋友看，沒趕上的驚喜包輪到這一次。
            # 還沒響就取消的不算一次，沒有結果可以留
            if not keep:
                self.db.execute("INSERT OR REPLACE INTO finished(owner,at,winner,winner_nick,members,snoozed,result,updated,reply) "
                                "SELECT owner,at,winner,winner_nick,members,snoozed,result,?,reply FROM targets WHERE owner=? AND closed=1", (self.clock(), me))
            self.db.execute("DELETE FROM targets WHERE owner=?", (me,))
            for friend in keep:
                self.db.execute("UPDATE packs SET state='open' WHERE owner=? AND sender=? AND state='in'", (me, friend))
            self.db.execute("DELETE FROM packs WHERE owner=? AND state='in'", (me,))
            self.db.execute("UPDATE packs SET state='open',got=0 WHERE owner=? AND state='waiting'", (me,))
            old = None
        if at == 0:
            return {"ok": True}
        ready = int(body.get("ready") is True)
        level = body.get("maxLevel") if body.get("maxLevel") in ("EASY", "NORMAL", "HARD") else "HARD"
        voice = int(body.get("voice") is not False)
        quiet = int(body.get("quiet") is True)
        if old:
            self.db.execute("UPDATE notes SET wake=? WHERE owner=? AND wake=?", (at, me, old[0]))  # 寫給這一次的留言跟著走
            # 換到下一次了：昨天的貪睡次數不能算到今天頭上（SET 右邊的 at 是還沒改之前的）
            self.db.execute("UPDATE targets SET snoozed=CASE WHEN at=? THEN snoozed ELSE 0 END,at=?,wall=?,tz=?,updated=?,ready=?,max_level=?,voice=?,quiet=? WHERE owner=?",
                            (at, at, wall, _zone(body), self.clock(), ready, level, voice, quiet, me))
        else:
            self.db.execute("INSERT INTO targets(owner,at,wall,tz,updated,ready,max_level,voice,quiet) VALUES(?,?,?,?,?,?,?,?,?)",
                            (me, at, wall, _zone(body), self.clock(), ready, level, voice, quiet))
        if not (old and old[1]):  # 還沒收單：勿擾時段裡的鬧鐘不收驚喜包（留到下一次），離開勿擾就放回來
            self.db.execute("UPDATE packs SET state=? WHERE owner=? AND state=?",
                            (("waiting", me, "open") if quiet else ("open", me, "waiting")))
        self.db.execute("UPDATE packs SET remind=0 WHERE owner=?", (me,))
        return {"ok": True}

    def pack(self, me, body):
        """放一個驚喜包給好友。同一位好友只留最新的一個；對方已收單就留到下一次。"""
        peer, payload = _text(body, "peer", 32), body.get("payload")
        # 欄位不在名單內就拒絕，所以時間（triggerAt、wall、tz…）塞不進來
        if not (isinstance(payload, dict) and payload and all(type(v) is PACK.get(k) for k, v in payload.items())
                and 0 < len(payload.get("nick", "")) <= 24 and len(payload.get("message", "")) <= 200
                and 0 < len(payload.get("tone", "")) <= 64
                and all(len(payload.get(k, "")) <= 64 for k in ("kind", "difficulty", "customStyle"))
                and len(payload.get("audio", "")) <= MAX_AUDIO_B64
                and len(payload.get("quiz", [])) <= MAX_QUIZ and all(map(_askable, payload.get("quiz", [])))):
            raise Error(400, "驚喜包內容不正確")
        if not self._may_wake(me, peer):
            raise Error(403, "對方尚未同意讓你叫醒")
        self.limit("pack:" + me, 30, 3600)
        row = self.db.execute("SELECT closed,quiet FROM targets WHERE owner=?", (peer,)).fetchone()
        state = "waiting" if row and (row[0] or row[1]) else "open"
        self.db.execute("INSERT OR REPLACE INTO packs(owner,sender,payload,ver,state,got,remind) VALUES(?,?,?,?,?,0,?)",
                        (peer, me, json.dumps(payload, ensure_ascii=False), int(self.clock() * 1000), state,
                         int(body.get("remind") is True and not row)))
        return {"state": ("late" if row[0] else "quiet") if state == "waiting" else "open" if row else "no_time"}

    def unpack(self, me, body):
        """收回我放的驚喜包（已經抽過的那一次不受影響）。"""
        self.db.execute("DELETE FROM packs WHERE owner=? AND sender=?", (_text(body, "peer", 32), me))
        return {"ok": True}

    def ack(self, me, body):
        """我的手機已經收下這些驚喜包和留言。驚喜包留著等抽籤；留言收下就從伺服器刪掉。"""
        for item in body.get("packs", [])[:50] if isinstance(body.get("packs", []), list) else []:
            if isinstance(item, dict) and isinstance(item.get("from"), str) and type(item.get("ver")) is int:
                self.db.execute("UPDATE packs SET got=1 WHERE owner=? AND sender=? AND ver=?", (me, item["from"], item["ver"]))
        for note in body.get("notes", [])[:50] if isinstance(body.get("notes", []), list) else []:
            if type(note) is int:
                self.db.execute("DELETE FROM notes WHERE id=? AND owner=?", (note, me))
        return {"ok": True}

    def draw(self, me, body):
        """我的手機抽完了：回報抽的是哪幾包（朋友和版本）、誰是今日鬧鐘主人，並收單。同一個起床時間只收第一次回報。

        抽籤在手機裡做，沒有網路也會抽，所以以手機說的為準。連上之前朋友收回的，那一次照算；換了新的一包，新的留到下一次。
        """
        at, nick, packs, winner = body.get("at"), _text(body, "nick", 24), body.get("packs"), body.get("winner")
        used = {p["from"]: p["ver"] for p in (packs[:50] if isinstance(packs, list) else []) if isinstance(p, dict)
                and isinstance(p.get("from"), str) and type(p.get("ver")) is int and self._link(me, p["from"])[0] is not None}
        if type(at) is not int or not isinstance(winner, str) or winner not in used:
            raise Error(400, "抽籤結果不正確")
        done = self.db.execute("SELECT winner,winner_nick FROM targets WHERE owner=? AND at=? AND closed=1 "
                               "UNION ALL SELECT winner,winner_nick FROM finished WHERE owner=? AND at=?", (me, at, me, at)).fetchone()
        if done:
            return {"winner": done[0], "winnerNick": done[1], "first": False}
        if not self.db.execute("SELECT 1 FROM targets WHERE owner=? AND at=?", (me, at)).fetchone():
            if at / 1000 > self.clock():
                raise Error(409, "起床時間已經變了")
            # 已經響過了：手機整晚沒有網路，改時間、抽籤、響鈴都在手機裡做完，現在才連上
            self.db.execute("INSERT OR REPLACE INTO targets(owner,at,wall,tz) VALUES(?,?,'','')", (me, at))
        self.db.execute("UPDATE targets SET closed=1,winner=?,winner_nick=?,members=?,updated=? WHERE owner=?",
                        (winner, nick, json.dumps(list(used)), self.clock(), me))
        # 手機已經有內容了，伺服器只留暱稱（取消鬧鐘時要能重抽）
        for friend, payload, ver in self.db.execute("SELECT sender,payload,ver FROM packs WHERE owner=?", (me,)).fetchall():
            if used.get(friend) == ver:
                self.db.execute("UPDATE packs SET state='in',got=1,remind=0,payload=? WHERE owner=? AND sender=?",
                                (json.dumps({"nick": str(json.loads(payload).get("nick", ""))[:24]}, ensure_ascii=False), me, friend))
        # 沒抽到這幾包裡的（晚一步，或抽完才換的）留到下一次
        self.db.execute("UPDATE packs SET state='waiting',got=0 WHERE owner=? AND state='open'", (me,))
        return {"winner": winner, "winnerNick": nick, "first": True}

    def snooze(self, me, body):
        """我貪睡了第幾次（我有開分享才會送）。參加的朋友下次同步會看到。有寫是哪一次的就只改那一次。"""
        n, at = body.get("n"), body.get("at")
        if type(n) is not int or not 0 <= n <= 3:
            raise Error(400, "次數不正確")
        if type(at) is int:
            self.db.execute("UPDATE targets SET snoozed=? WHERE owner=? AND at=?", (n, me, at))
        else:
            self.db.execute("UPDATE targets SET snoozed=? WHERE owner=?", (n, me))
        return {"ok": True}

    def woke(self, me, body):
        """我起床了（或沒起來）。參加的朋友看得到結果；真的起床了才能附上一句話，寫了就不能改。"""
        state, reply = _text(body, "state", 16), _text(body, "reply", 60, required=False)
        if state not in RESULTS:
            raise Error(400, "結果不正確")
        if reply and state != "done":
            raise Error(403, "完成挑戰後才能回覆")
        if reply:
            at = body.get("at") if type(body.get("at")) is int else -1
            self.db.execute("UPDATE targets SET reply=? WHERE owner=? AND closed=1 AND reply='' AND at=?", (reply, me, at))
            self.db.execute("UPDATE finished SET reply=? WHERE owner=? AND reply='' AND at=?", (reply, me, at))
        # 有寫是哪一次的就只改那一次：晚到的回報不能算到下一晚頭上
        if type(body.get("at")) is int:
            hit = self.db.execute("UPDATE targets SET result=? WHERE owner=? AND closed=1 AND at=?", (state, me, body["at"]))
        else:
            hit = self.db.execute("UPDATE targets SET result=? WHERE owner=? AND closed=1", (state, me))
        if hit.rowcount:  # 響過了：這次的驚喜包用掉了，不會再回來
            self.db.execute("DELETE FROM packs WHERE owner=? AND state='in'", (me,))
        # 已經換成下一個起床時間了：補記在上一次的結果上
        if type(body.get("at")) is int:
            self.db.execute("UPDATE finished SET result=?,updated=? WHERE owner=? AND at=?", (state, self.clock(), me, body["at"]))
        return {"ok": True}

    def note(self, me, body):
        """留言給好友：文字、貼圖代號或短語音。收單後或對方貪睡時用。"""
        peer = _text(body, "peer", 32)
        text, sticker = _text(body, "text", 200, required=False), _text(body, "sticker", 32, required=False)
        nick, audio = _text(body, "nick", 24), body.get("audio", "")
        if not isinstance(audio, str) or len(audio) > MAX_NOTE_AUDIO_B64 or not (text or sticker or audio):
            raise Error(400, "留言內容不正確")
        if not self._may_wake(me, peer):
            raise Error(403, "對方尚未同意讓你叫醒")
        if self.db.execute("SELECT count(*) FROM notes WHERE owner=? AND sender=?", (peer, me)).fetchone()[0] >= MAX_NOTES:
            raise Error(429, "留言太多了，等對方看過再傳")
        target = self.db.execute("SELECT at FROM targets WHERE owner=?", (peer,)).fetchone()
        self.db.execute("INSERT INTO notes(owner,sender,body,at,wake) VALUES(?,?,?,?,?)", (peer, me, json.dumps(
            {"nick": nick, "text": text, "sticker": sticker, "audio": audio}, ensure_ascii=False), self.clock(), target[0] if target else 0))
        return {"ok": True}

    def zone(self, me, body):
        """手機回報目前的時區（IANA 名稱，例如 Asia/Taipei），讓好友能用對方當地時間設鬧鐘。"""
        self.db.execute("UPDATE users SET tz=? WHERE id=?", (_zone(body), me))
        return {"ok": True}

    def reply(self, me, body):
        """起床回報：接收者完成挑戰後回給發起人的一句話，只能寫一次。"""
        wid, text = _text(body, "id", 64), _text(body, "text", 60)
        row = self.db.execute("SELECT receiver,state,reply FROM wakes WHERE id=?", (wid,)).fetchone()
        if not row or row[0] != me:
            raise Error(404, "找不到邀請")
        if row[1] != "done":
            raise Error(403, "完成挑戰後才能回覆")
        if not row[2]:
            self.db.execute("UPDATE wakes SET reply=? WHERE id=?", (text, wid))
        return {"ok": True}

    def delete(self, me, body):
        """刪除我的帳號與所有相關資料。"""
        for sql in ("DELETE FROM users WHERE id=?", "DELETE FROM codes WHERE owner=?", "DELETE FROM seen WHERE id=?"):
            self.db.execute(sql, (me,))
        self.db.execute("DELETE FROM links WHERE owner=? OR peer=?", (me, me))
        self.db.execute("DELETE FROM wakes WHERE sender=? OR receiver=?", (me, me))
        self.db.execute("DELETE FROM targets WHERE owner=?", (me,))
        self.db.execute("DELETE FROM packs WHERE owner=? OR sender=?", (me, me))
        self.db.execute("DELETE FROM notes WHERE owner=? OR sender=?", (me, me))
        self.db.execute("DELETE FROM stats WHERE owner=?", (me,))
        self.db.execute("DELETE FROM finished WHERE owner=?", (me,))
        # 我參加過的抽籤：還沒響的比照撤回同意（抽中的是我就重新開放）；已經響過的留著結果，但不再有我的暱稱和代號
        for (owner,) in self.db.execute("SELECT owner FROM targets WHERE instr(members,?) UNION SELECT owner FROM finished WHERE instr(members,?)", (me, me)).fetchall():
            self._undraw(owner, me)
            self._unname(owner, me)
        return {"ok": True}


def make_server(relay, host, port, trust_proxy=False):
    class Handler(BaseHTTPRequestHandler):
        timeout = 20

        def _serve(self):
            try:
                length = int(self.headers.get("Content-Length") or 0)
                token = (self.headers.get("Authorization") or "").removeprefix("Bearer ")
                # 只有已登入的邀請（含錄音）需要大內容
                big = self.path in ("/wake", "/pack", "/note") and relay.known(token)
                if length < 0 or length > (MAX_BODY if big else SMALL_BODY):
                    raise Error(413, "內容太大")
                body = json.loads(self.rfile.read(length) or b"{}")
                if not isinstance(body, dict):
                    raise Error(400, "格式不正確")
                ip = (trust_proxy and self.headers.get("CF-Connecting-IP")) or self.client_address[0]
                result, status = relay.handle(self.command, self.path, token, body, ip), 200
            except Error as e:
                result, status = {"error": e.message}, e.status
            except (ValueError, RecursionError):
                result, status = {"error": "格式不正確"}, 400
            except sqlite3.Error:
                result, status = {"error": "伺服器暫時無法處理"}, 500
            data = json.dumps(result, ensure_ascii=False).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        do_GET = do_POST = _serve

        def log_message(self, *args):
            pass  # 不記錄 IP 或內容

    return ThreadingHTTPServer((host, port), Handler)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8787)
    parser.add_argument("--db", default="relay.db")
    parser.add_argument("--trust-proxy", action="store_true", help="在 cloudflared 等代理後面時使用")
    args = parser.parse_args()
    print(f"OnTime relay: http://{args.host}:{args.port}")
    make_server(Relay(args.db), args.host, args.port, args.trust_proxy).serve_forever()
