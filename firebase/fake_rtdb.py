"""假的 Firebase，只給測試用。

照官方文件重做 Realtime Database 的 REST 介面、權限規則和匿名登入，讓連線程式和規則在還沒有正式專案、
也沒有網路時就能先測。真的行為以 Google 的為準：專案建好後，同一份 test_rules.py 要再對真的測一次。

執行：python fake_rtdb.py --port 8789
"""
import argparse
import base64
import hashlib
import json
import re
import secrets
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, unquote, urlsplit

RULES = Path(__file__).with_name("database.rules.json")


# ---- 資料：巢狀的 dict。null 和空的東西不存在，陣列用 0、1、2 當名字 ----

def clean(value, now):
    if isinstance(value, dict):
        if set(value) == {".sv"}:
            if value[".sv"] != "timestamp":
                raise Problem(400, "Invalid server value")
            return now
        kids = {}
        for key, item in value.items():
            if not key or re.search(r"[.$#\[\]/\x00-\x1f\x7f]", key):
                raise Problem(400, "Invalid key")
            item = clean(item, now)
            if item is not None:
                kids[key] = item
        return kids or None
    if isinstance(value, list):
        return clean({str(i): item for i, item in enumerate(value)}, now)
    return value


def shown(value):
    """讀出來的樣子：名字是連續數字的變回陣列"""
    if not isinstance(value, dict):
        return value
    if all(k.isdigit() for k in value):
        last = max(map(int, value))
        if last < 2 * len(value):
            return [shown(value.get(str(i))) for i in range(last + 1)]
    return {k: shown(v) for k, v in value.items()}


def at(tree, path):
    for key in path:
        tree = tree.get(key) if isinstance(tree, dict) else None
    return tree


def put(tree, path, value):
    """換掉一格，回傳新的樹（原本的不動）"""
    if not path:
        return value
    tree = dict(tree) if isinstance(tree, dict) else {}
    child = put(tree.get(path[0]), path[1:], value)
    if child is None:
        tree.pop(path[0], None)
    else:
        tree[path[0]] = child
    return tree or None


# ---- 規則：官方那一套運算式（JavaScript 的一小部分）----

class Broken(Exception):
    """算不下去（例如對空的東西取長度）：整條規則當作不准"""


class Snap:
    def __init__(self, tree, path=()):
        self.tree, self.path = tree, tuple(path)

    @property
    def value(self):
        return at(self.tree, self.path)

    def call(self, name, args):
        v = self.value
        if name == "val":
            return v
        if name == "exists":
            return v is not None
        if name == "child":
            return Snap(self.tree, self.path + tuple(k for k in text(args[0]).split("/") if k))
        if name == "parent":
            if not self.path:
                raise Broken("沒有上一層")
            return Snap(self.tree, self.path[:-1])
        if name == "hasChild":
            return at(v, [k for k in text(args[0]).split("/") if k]) is not None
        if name == "hasChildren":
            return all(k in v for k in args[0]) if args and isinstance(v, dict) else isinstance(v, dict)
        if name == "isString":
            return isinstance(v, str)
        if name == "isBoolean":
            return isinstance(v, bool)
        if name == "isNumber":
            return isinstance(v, (int, float)) and not isinstance(v, bool)
        raise Broken(name)


def text(value):
    if not isinstance(value, str):
        raise Broken("要文字")
    return value


def truth(value):
    if not isinstance(value, bool):
        raise Broken("要是或否")
    return value


def same(a, b):
    return type(a) is type(b) and a == b if isinstance(a, (bool, str)) or isinstance(b, (bool, str)) or a is None or b is None else a == b


TOKEN = re.compile(r"\s*(?:(\d+(?:\.\d+)?)|'([^']*)'|\"([^\"]*)\"|([$A-Za-z_]\w*)|(===|!==|==|!=|<=|>=|&&|\|\||[!<>().,\[\]+\-*]))")


class Rule:
    """把一條運算式變成可以算的函式：names（auth、now、root、data、newData、$名字）→ 是或否"""

    def __init__(self, source):
        self.s, self.i = source, 0
        self.run = self.either()
        if self.s[self.i:].strip():
            raise ValueError(f"看不懂的規則：{source[self.i:]}")

    def peek(self):
        m = TOKEN.match(self.s, self.i)
        return (m.group(5) or "") if m else ""

    def eat(self, *ops):
        m = TOKEN.match(self.s, self.i)
        if m and m.group(5) in ops:
            self.i = m.end()
            return m.group(5)
        return ""

    def need(self, op):
        if not self.eat(op):
            raise ValueError(f"少了 {op}：{self.s[self.i:]}")

    def either(self):
        a = self.both()
        while self.eat("||"):
            a = (lambda x, y: lambda n: truth(x(n)) or truth(y(n)))(a, self.both())
        return a

    def both(self):
        a = self.equal()
        while self.eat("&&"):
            a = (lambda x, y: lambda n: truth(x(n)) and truth(y(n)))(a, self.equal())
        return a

    def equal(self):
        a = self.compare()
        while op := self.eat("===", "!==", "==", "!="):
            a = (lambda x, y, yes: lambda n: same(x(n), y(n)) == yes)(a, self.compare(), op[0] == "=")
        return a

    def compare(self):
        a = self.plus()
        while op := self.eat("<=", ">=", "<", ">"):
            a = (lambda x, y, o: lambda n: self.order(x(n), y(n), o))(a, self.plus(), op)
        return a

    @staticmethod
    def order(a, b, op):
        if isinstance(a, bool) or isinstance(b, bool) or not (isinstance(a, (int, float)) and isinstance(b, (int, float))):
            raise Broken("要數字")
        return {"<": a < b, ">": a > b, "<=": a <= b, ">=": a >= b}[op]

    def plus(self):
        a = self.unary()
        while op := self.eat("+", "-"):
            a = (lambda x, y, sign: lambda n: x(n) + sign * y(n) if sign < 0 or not isinstance(x(n), str) else x(n) + y(n))(a, self.unary(), 1 if op == "+" else -1)
        return a

    def unary(self):
        if self.eat("!"):
            return (lambda x: lambda n: not truth(x(n)))(self.unary())
        if self.eat("-"):
            return (lambda x: lambda n: -x(n))(self.unary())
        return self.after(self.first())

    def first(self):
        if self.eat("("):
            a = self.either()
            self.need(")")
            return a
        if self.eat("["):
            items = [self.either()]
            while self.eat(","):
                items.append(self.either())
            self.need("]")
            return lambda n: [x(n) for x in items]
        m = TOKEN.match(self.s, self.i)
        if not m or m.group(5):
            raise ValueError(f"看不懂的規則：{self.s[self.i:]}")
        self.i = m.end()
        number, one, two, name = m.group(1), m.group(2), m.group(3), m.group(4)
        if number:
            return lambda n: float(number) if "." in number else int(number)
        if name is None:
            return lambda n: one if one is not None else two
        if name in ("true", "false", "null"):
            return lambda n: {"true": True, "false": False, "null": None}[name]
        return lambda n: n[name]

    def after(self, a):
        while self.eat("."):
            m = TOKEN.match(self.s, self.i)
            name = m.group(4)
            self.i = m.end()
            if not self.eat("("):
                a = (lambda x, k: lambda n: self.field(x(n), k))(a, name)
                continue
            if name == "matches":
                m = re.compile(r"\s*/((?:\\.|[^/\\])+)/(i?)").match(self.s, self.i)
                self.i = m.end()
                pattern = re.compile(m.group(1), re.I if m.group(2) else 0)
                self.need(")")
                a = (lambda x, p: lambda n: p.search(text(x(n))) is not None)(a, pattern)
                continue
            args = []
            if not self.eat(")"):
                args.append(self.either())
                while self.eat(","):
                    args.append(self.either())
                self.need(")")
            a = (lambda x, k, v: lambda n: self.method(x(n), k, [y(n) for y in v]))(a, name, args)
        return a

    @staticmethod
    def field(value, name):
        if name == "length" and isinstance(value, str):
            return len(value.encode("utf-16-le")) // 2
        if isinstance(value, dict) and name in value:
            return value[name]
        raise Broken(name)

    @staticmethod
    def method(value, name, args):
        if isinstance(value, Snap):
            return value.call(name, args)
        if isinstance(value, str) and name in ("contains", "beginsWith", "endsWith"):
            return {"contains": args[0] in value, "beginsWith": value.startswith(args[0]), "endsWith": value.endswith(args[0])}[name]
        raise Broken(name)


class Rules:
    def __init__(self, source):
        # 官方的規則檔可以寫註解
        plain = re.sub(r'("(?:\\.|[^"\\])*")|//[^\n]*|/\*.*?\*/', lambda m: m.group(1) or "", source, flags=re.S)
        self.tree = json.loads(plain)["rules"]
        self.made = {}

    def test(self, source, names):
        if isinstance(source, bool):
            return source
        rule = self.made.get(source) or self.made.setdefault(source, Rule(source))
        try:
            return truth(rule.run(names))
        except (Broken, TypeError, AttributeError, KeyError, IndexError):
            return False

    @staticmethod
    def step(rules, key, names):
        """往下一層：先找同名的，再找 $ 開頭的"""
        if not isinstance(rules, dict):
            return None, names
        if key in rules:
            return rules[key], names
        for name in rules:
            if name.startswith("$"):
                return rules[name], {**names, name: key}
        return None, names

    def walk(self, path, kind, names, old, new=None):
        """讀和寫：從最上面往下，任何一層說可以就可以"""
        rules, here = self.tree, dict(names)
        for depth in range(len(path) + 1):
            if isinstance(rules, dict) and kind in rules:
                here["data"] = Snap(old, path[:depth])
                if new is not None:
                    here["newData"] = Snap(new[0], path[:depth])
                if self.test(rules[kind], here):
                    return True
            if depth < len(path):
                rules, here = self.step(rules, path[depth], here)
        return False

    def valid(self, path, names, old, new):
        """寫進去的東西合不合格：每一格都要過；刪掉的不看"""
        rules, here = self.tree, dict(names)
        for key in path:
            rules, here = self.step(rules, key, here)

        def look(rules, here, path):
            value = at(new, path)
            if value is None or not isinstance(rules, dict):
                return True
            if ".validate" in rules and not self.test(rules[".validate"], {**here, "data": Snap(old, path), "newData": Snap(new, path)}):
                return False
            return not isinstance(value, dict) or all(look(*self.step(rules, k, here), path + (k,)) for k in value)
        return look(rules, here, tuple(path))


# ---- 伺服器 ----

class Problem(Exception):
    def __init__(self, status, message, etag=None):
        super().__init__(message)
        self.status, self.message, self.etag = status, message, etag


DENIED = "Permission denied"


class Fake:
    def __init__(self, rules=None):
        self.rules = Rules(rules if rules is not None else RULES.read_text(encoding="utf-8"))
        self.tree, self.users, self.lock = None, {}, threading.Lock()
        self.ahead, self.down, self.spent, self.seen = 0, False, 0, []

    def now(self):
        return int(time.time() * 1000) + self.ahead

    def names(self, who):
        return {"auth": {"uid": who, "token": {}} if who else None, "now": self.now(), "root": Snap(self.tree)}

    @staticmethod
    def etag(value):
        return "null_etag" if value is None else hashlib.sha1(json.dumps(value, sort_keys=True).encode()).hexdigest()

    def get(self, path, who, admin=False, shallow=False):
        if not admin and not self.rules.walk(path, ".read", self.names(who), self.tree):
            raise Problem(401, DENIED)
        value = at(self.tree, path)
        return {k: True if isinstance(v, dict) else v for k, v in value.items()} if shallow and isinstance(value, dict) else value

    def write(self, changes, who, admin=False, match=None):
        """changes：[(位置, 新的內容)]。全部可以才全部寫進去"""
        now, new = self.now(), self.tree
        places = sorted(tuple(path) for path, _ in changes)
        if any(b[:len(a)] == a for a, b in zip(places, places[1:])):
            raise Problem(400, "Invalid data; a path is an ancestor of another path")
        for path, value in changes:
            new = put(new, path, clean(value, now))
        if not admin:
            names = {**self.names(who), "now": now}
            for path, _ in changes:
                if not self.rules.walk(path, ".write", names, self.tree, (new,)) or not self.rules.valid(path, names, self.tree, new):
                    raise Problem(401, DENIED)
        if match is not None and match != self.etag(at(self.tree, changes[0][0])):
            raise Problem(412, "ETag mismatch", self.etag(at(self.tree, changes[0][0])))
        self.tree = new

    # 匿名登入：代號、一小時後過期的通行證、換新用的通行證
    def token(self, uid):
        return f"tok.{uid}.{self.now() + 3_600_000}.{self.spent}"

    def signup(self):
        uid = secrets.token_urlsafe(24).replace("-", "a").replace("_", "b")[:28]
        self.users[uid] = secrets.token_urlsafe(40)
        return {"idToken": self.token(uid), "refreshToken": f"ref.{uid}.{self.users[uid]}", "expiresIn": "3600", "localId": uid}

    def renew(self, refresh):
        _, uid, secret = (refresh.split(".") + ["", ""])[:3]
        if self.users.get(uid) != secret:
            raise Problem(400, {"code": 400, "message": "INVALID_REFRESH_TOKEN"})
        return {"id_token": self.token(uid), "refresh_token": refresh, "expires_in": "3600", "user_id": uid}

    def who(self, token):
        if not token:
            return None
        if token.startswith("tok."):
            _, uid, until, spent = token.split(".")
            if int(until) <= self.now() or int(spent) < self.spent:
                raise Problem(401, "Auth token is expired")
            return uid
        try:  # 官方的本機測試程式收沒有簽名的通行證，測規則時兩邊都用這種
            part = token.split(".")[1]
            return json.loads(base64.urlsafe_b64decode(part + "=" * (-len(part) % 4)))["sub"]
        except Exception:
            raise Problem(401, "Could not parse auth token.")


def make_server(fake, host, port):
    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def reply(self, status, body, etag=None):
            data = b"" if status == 204 else json.dumps(body, ensure_ascii=False).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            if etag:
                self.send_header("ETag", etag)
            self.end_headers()
            self.wfile.write(data)

        def serve(self):
            raw = self.rfile.read(int(self.headers.get("Content-Length") or 0))
            url = urlsplit(self.path)
            query = {k: v[0] for k, v in parse_qs(url.query).items()}
            try:
                with fake.lock:
                    self.reply(*self.answer(url.path, query, raw))
            except Problem as e:
                self.reply(e.status, {"error": e.message}, e.etag)

        def answer(self, path, query, raw):
            if path == "/_test":  # 測試用的開關
                for key, value in json.loads(raw).items():
                    setattr(fake, key, value)
                return 200, {"tree": shown(fake.tree), "seen": fake.seen, "people": len(fake.users)}
            fake.seen.append(f"{self.command} {path}")
            if fake.down:  # True 是停擺；也可以指定要回答哪一種，例如 402（這個月的用量用完了）
                raise Problem(503 if fake.down is True else fake.down, "Service Unavailable")
            if path == "/v1/accounts:signUp":
                return 200, fake.signup()
            if path == "/v1/token":
                return 200, fake.renew(parse_qs(raw.decode())["refresh_token"][0])
            if path == "/v1/accounts:delete":
                fake.users.pop(fake.who(json.loads(raw)["idToken"]), None)
                return 200, {}
            if not path.endswith(".json"):
                raise Problem(404, "找不到")
            keys = [unquote(k) for k in path[:-5].split("/") if k]
            admin = self.headers.get("Authorization") == "Bearer owner"
            who = None if admin else fake.who(query.get("auth"))
            if self.headers.get("if-match") and query.keys() - {"auth", "ns"}:  # 官方也不准混用（R-166）
                raise Problem(400, "Mixing 'shallow', querying parameters or 'print=silent' and if-match or if-none-match requests is not supported")
            if self.command == "GET":
                value = fake.get(keys, who, admin, query.get("shallow") == "true")
                return 200, shown(value), fake.etag(at(fake.tree, keys)) if self.headers.get("X-Firebase-ETag") == "true" else None
            if self.command == "DELETE":
                fake.write([(keys, None)], who, admin, self.headers.get("if-match"))
                return 200, None
            try:
                body = json.loads(raw)
            except ValueError:
                raise Problem(400, "Invalid data; couldn't parse JSON object, array, or value.")
            if self.command == "PATCH":
                fake.write([(keys + [k for k in name.split("/") if k], value) for name, value in body.items()], who, admin)
            else:
                fake.write([(keys, body)], who, admin, self.headers.get("if-match"))
            return (204, None) if query.get("print") == "silent" else (200, body)

        do_GET = do_PUT = do_PATCH = do_DELETE = do_POST = serve

        def log_message(self, *args):
            pass

    return ThreadingHTTPServer((host, port), Handler)


if __name__ == "__main__":
    options = argparse.ArgumentParser()
    options.add_argument("--host", default="127.0.0.1")
    options.add_argument("--port", type=int, default=8789)
    options = options.parse_args()
    print(f"假的 Firebase 在 http://{options.host}:{options.port}", flush=True)
    make_server(Fake(), options.host, options.port).serve_forever()
