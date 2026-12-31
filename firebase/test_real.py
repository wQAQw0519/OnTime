"""對真的 Firebase 專案試一輪：該成功的要成功，不該成功的一格都進不去。

  python test_real.py          大約一分鐘
  python test_real.py --slow   另外等 10 分鐘，看配對碼會不會過期

只用三個匿名測試帳號和假資料，結束時（中途出錯也一樣）資料和帳號都會刪掉。
網址和網頁金鑰從 app/google-services.json 讀，不會印出來。沒有管理權限，看得到的就是一般使用者看得到的。
"""
import json
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

CONFIG = json.loads((Path(__file__).parent.parent / "app" / "google-services.json").read_text(encoding="utf-8"))
BASE = CONFIG["project_info"]["firebase_url"]
KEY = CONFIG["client"][0]["api_key"][0]["current_key"]
NOW = {".sv": "timestamp"}
PACK = {"ver": 5, "nick": "小橙", "tone": "duck", "vibrate": True, "kind": "MATH", "difficulty": "EASY", "count": 3, "customMax": 20,
        "customStyle": "EASY", "customPairs": 4, "quiz": [{"q": "我最愛喝什麼", "a": "珍奶"}], "message": "測試用的留言"}
LETTERS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
wrong = []


def http(method, url, body=None, headers=None):
    request = urllib.request.Request(url, None if body is None else json.dumps(body).encode(), {"Content-Type": "application/json", **(headers or {})}, method=method)
    try:
        with urllib.request.urlopen(request, timeout=60) as r:
            return r.status, json.loads(r.read() or b"null"), r.headers.get("ETag")
    except urllib.error.HTTPError as e:
        text = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(text), e.headers.get("ETag")
        except ValueError:
            return e.code, text, e.headers.get("ETag")


class Person:
    def __init__(self, name):
        self.name = name
        status, a, _ = http("POST", f"https://identitytoolkit.googleapis.com/v1/accounts:signUp?key={KEY}", {"returnSecureToken": True})
        if status != 200:
            sys.exit(f"匿名登入失敗：{status} {a.get('error', {}).get('message') if isinstance(a, dict) else a}")
        self.id, self.pass_ = a["localId"], a["idToken"]

    def leave(self):
        return http("POST", f"https://identitytoolkit.googleapis.com/v1/accounts:delete?key={KEY}", {"idToken": self.pass_})[0]


def send(who, method, path, body=None, headers=None, more=""):
    auth = f"auth={who.pass_ if isinstance(who, Person) else who}" if who else ""
    return http(method, f"{BASE}/{path}.json?{auth}{more}", body, headers)


def check(what, ok, got=""):
    print(("✓ " if ok else "✗ ") + what + ("" if ok else f"　← 沒通過，伺服器回 {got}"))
    if not ok:
        wrong.append(what)


def can(what, who, method, path, body=None):
    status, answer, _ = send(who, method, path, body)
    check(what, 200 <= status < 300, f"{status} {answer}")
    return answer


def cannot(what, who, method, path, body=None):
    status, answer, _ = send(who, method, path, body)
    check(what, status == 401, f"{status} {str(answer)[:80]}")


def link(name, allow=False, block=False, **more):
    return {"name": name, "allow": allow, "block": block, **more}


def code():
    import secrets
    return "".join(secrets.choice(LETTERS) for _ in range(8))


def give(me, pal, **more):
    return {f"box/{me.id}/packs/{pal.id}": {"ver": more.get("ver", 5), "nick": "小橙", "remind": False}, f"big/{me.id}/{pal.id}/pack": {**PACK, **more}}


def note(me, pal, slot="n0"):
    return {f"box/{me.id}/notes/{pal.id}/{slot}": {"nick": "小橙", "text": "快起床", "sticker": "", "voice": False, "at": NOW, "wake": 0}}


def view(at):
    return {"allow": True, "tz": "Asia/Taipei", "target": {"at": at, "wall": "2027-01-04T07:00", "tz": "Asia/Taipei", "closed": False, "ready": True,
            "people": 1, "maxLevel": "HARD", "voice": True, "quiet": False, "joined": False}}


def closed_to(who, label, me, pal, ticket):
    """這個人什麼都讀不到、什麼都寫不進去"""
    for name, path in (("整個資料庫", ""), ("所有人的信箱", "box"), ("我的信箱", f"box/{me.id}"), ("我的好友名單", f"box/{me.id}/links"), ("我給小橙看的起床時間", f"box/{pal.id}/view/{me.id}"),
                       ("所有驚喜包", "big"), ("小橙給我的驚喜包內容", f"big/{me.id}/{pal.id}/pack"), ("小橙給我的留言", f"box/{me.id}/notes/{pal.id}"), ("所有配對碼", "codes")):
        cannot(f"{label}，讀{name}：不行", who, "GET", path)
    for name, path, body in (("在最外層放東西", "hello", "hi"), ("改我的好友名單", f"box/{me.id}/links/{pal.id}", link("壞人", True)), ("改我的起床時間", f"box/{pal.id}/view/{me.id}/target/at", 1),
                             ("放驚喜包給我", f"big/{me.id}/{pal.id}/pack", PACK), ("換掉我的配對碼", f"codes/{ticket}", {"owner": pal.id, "name": "壞人", "made": NOW})):
        cannot(f"{label}，{name}：不行", who, "PUT", path, body)
    for name, path in (("整個資料庫", ""), ("我的信箱", f"box/{me.id}"), ("我給小橙看的起床時間", f"box/{pal.id}/view/{me.id}"), ("小橙給我的驚喜包", f"big/{me.id}/{pal.id}"), ("我的配對碼", f"codes/{ticket}")):
        cannot(f"{label}，刪{name}：不行", who, "DELETE", path)


def run(me, pal, other, slow):
    at = int(time.time() * 1000) + 8 * 3_600_000
    print("\n【配對】")
    ticket = code()
    can("我放一組配對碼", me, "PUT", f"codes/{ticket}", {"owner": me.id, "name": "小葵", "made": NOW})
    cannot("沒有我的配對碼，把自己加進我的好友：不行", pal, "PUT", f"box/{me.id}/links/{pal.id}", link("小橙"))
    cannot("亂猜配對碼：不行", pal, "PUT", f"box/{me.id}/links/{pal.id}", link("小橙", code=code()))
    cannot("有配對碼，但是幫我決定「同意」：不行", pal, "PUT", f"box/{me.id}/links/{pal.id}", link("小橙", True, code=ticket))
    got = can("小橙用我給的配對碼找到我", pal, "GET", f"codes/{ticket}")
    check("配對碼裡只有代號、暱稱和時間", isinstance(got, dict) and set(got) == {"owner", "name", "made"}, got)
    can("小橙和我互加好友，配對碼同時用掉", pal, "PATCH", "", {f"box/{pal.id}/links/{me.id}": link("小葵"), f"box/{me.id}/links/{pal.id}": link("小橙", code=ticket), f"codes/{ticket}": None})
    cannot("同一組配對碼再用一次：不行", other, "PUT", f"box/{me.id}/links/{other.id}", link("小羅", code=ticket))

    print("\n【配對了，但我還沒同意】")
    cannot("小橙放驚喜包：不行", pal, "PATCH", "", give(me, pal))
    cannot("小橙留言：不行", pal, "PATCH", "", note(me, pal))
    cannot("小橙自己改成「我同意」：不行", pal, "PUT", f"box/{me.id}/links/{pal.id}/allow", True)

    print("\n【我同意之後】")
    ticket = code()
    can("我同意小橙叫我，並給他看起床時間", me, "PATCH", "", {f"box/{me.id}/links/{pal.id}": link("小橙", True), f"box/{pal.id}/view/{me.id}": view(at), f"codes/{ticket}": {"owner": me.id, "name": "小葵", "made": NOW}})
    seen = can("小橙看得到我幾點起床", pal, "GET", f"box/{pal.id}/view/{me.id}")
    check("時間就是我設的那個", (seen or {}).get("target", {}).get("at") == at, seen)
    can("小橙放一包驚喜", pal, "PATCH", "", give(me, pal))
    can("小橙留言", pal, "PATCH", "", note(me, pal))

    print("\n【朋友不能改我的起床時間】")
    for name, path, body in (("整份換掉", "", view(1)), ("只改幾點", "/target/at", at - 3_600_000), ("改成已收單", "/target/closed", True)):
        cannot(f"小橙{name}：不行", pal, "PUT", f"box/{pal.id}/view/{me.id}{path}", body)
    for name in ("at", "triggerAt", "wall", "time", "hour", "minute"):
        cannot(f"小橙把時間塞進驚喜包（{name}）：不行", pal, "PATCH", "", give(me, pal, **{name: at - 3_600_000}))
    check("我設的時間沒有變", send(pal, "GET", f"box/{pal.id}/view/{me.id}/target/at")[1] == at)

    print("\n【驚喜包的內容】")
    for name, path in (("驚喜包內容", f"big/{me.id}/{pal.id}/pack"), ("我的信箱", f"box/{me.id}"), ("我收到哪些驚喜包", f"box/{me.id}/packs")):
        cannot(f"小橙放了以後，回頭讀{name}：不行", pal, "GET", path)
    status, body, mark = send(me, "GET", f"big/{me.id}/{pal.id}/pack", headers={"X-Firebase-ETag": "true"})
    check("我的手機收得到內容", status == 200 and body == PACK, status)
    can("小橙換了一包", pal, "PATCH", "", give(me, pal, ver=6, tone="frog"))
    check("我刪舊的那包時，不會刪到剛換的", send(me, "DELETE", f"big/{me.id}/{pal.id}/pack", headers={"if-match": mark})[0] == 412)
    mark = send(me, "GET", f"big/{me.id}/{pal.id}/pack", headers={"X-Firebase-ETag": "true"})[2]
    check("收下的那一包刪得掉", send(me, "DELETE", f"big/{me.id}/{pal.id}/pack", headers={"if-match": mark})[0] == 200 and send(me, "GET", f"big/{me.id}/{pal.id}/pack")[1] is None)
    start = time.time()
    status, body, _ = send(pal, "PATCH", "", give(me, pal, ver=7, tone="rec:me", audio="A" * 2_700_000), more="&print=silent")
    check(f"最長的錄音（270 萬字）放得上去（{time.time() - start:.1f} 秒）", status in (200, 204), f"{status} {str(body)[:80]}")
    cannot("再長一個字：不行", pal, "PATCH", "", give(me, pal, ver=8, audio="A" * 2_700_001))

    print("\n【沒登入】")
    closed_to(None, "沒登入", me, pal, ticket)
    cannot("沒登入，讀配對碼：不行", None, "GET", f"codes/{ticket}")
    print("\n【亂寫的通行證】")
    closed_to("abc.def.ghi", "假的通行證", me, pal, ticket)
    print("\n【登入了，但沒和我配對】")
    closed_to(other, "沒配對的人", me, pal, ticket)

    print("\n【我取消同意】")
    can("我取消同意，他放的東西一起刪掉", me, "PATCH", "", {f"box/{me.id}/links/{pal.id}": link("小橙"), f"box/{me.id}/packs/{pal.id}": None, f"box/{me.id}/notes/{pal.id}": None,
                                              f"big/{me.id}/{pal.id}": None, f"box/{pal.id}/view/{me.id}": {"allow": False}})
    check("他看不到我幾點起床了", send(pal, "GET", f"box/{pal.id}/view/{me.id}")[1] == {"allow": False})
    check("驚喜包內容真的不在了", send(me, "GET", f"big/{me.id}")[1] is None)
    cannot("小橙再放驚喜包：不行", pal, "PATCH", "", give(me, pal))
    cannot("小橙再留言：不行", pal, "PATCH", "", note(me, pal))

    print("\n【我封鎖他】")
    can("我封鎖小橙", me, "PUT", f"box/{me.id}/links/{pal.id}", link("小橙", block=True))
    closed_to_friend("被封鎖的小橙", me, pal)
    cannot("被封鎖的小橙自己解除封鎖：不行", pal, "PUT", f"box/{me.id}/links/{pal.id}", link("小橙", True))
    fresh = code()
    can("我另外放一組新的配對碼", me, "PATCH", "", {f"codes/{ticket}": None, f"codes/{fresh}": {"owner": me.id, "name": "小葵", "made": NOW}})
    cannot("被封鎖的小橙拿新的配對碼重新加我：不行", pal, "PUT", f"box/{me.id}/links/{pal.id}", link("小橙", code=fresh))
    can("換成他封鎖我、我同意他", me, "PUT", f"box/{me.id}/links/{pal.id}", link("小橙", True))
    can("（他封鎖我）", pal, "PUT", f"box/{pal.id}/links/{me.id}", link("小葵", block=True))
    cannot("他封鎖我以後，也不能再放驚喜包給我：不行", pal, "PATCH", "", give(me, pal))

    print("\n【取消配對】")
    can("我把好友關係整個刪掉", me, "PATCH", "", {f"box/{me.id}/links/{pal.id}": None, f"box/{pal.id}/links/{me.id}": None, f"box/{pal.id}/view/{me.id}": None})
    closed_to_friend("取消配對後的小橙", me, pal)
    cannot("取消配對後，我也不能再放東西到他那裡：不行", me, "PUT", f"box/{pal.id}/view/{me.id}", view(at))
    check("他那裡已經沒有我的起床時間", send(pal, "GET", f"box/{pal.id}/view")[1] is None)

    if slow:
        print("\n【配對碼 10 分鐘過期】（要等）")
        time.sleep(605)
        cannot("10 分鐘前的配對碼：不行", pal, "PATCH", "", {f"box/{pal.id}/links/{me.id}": link("小葵"), f"box/{me.id}/links/{pal.id}": link("小橙", code=fresh)})
    can("刪掉配對碼", me, "DELETE", f"codes/{fresh}")


def closed_to_friend(label, me, pal):
    cannot(f"{label}，讀我的信箱：不行", pal, "GET", f"box/{me.id}")
    cannot(f"{label}，讀我收到的內容：不行", pal, "GET", f"big/{me.id}")
    cannot(f"{label}，放驚喜包：不行", pal, "PATCH", "", give(me, pal))
    cannot(f"{label}，只寫內容那一格：不行", pal, "PUT", f"big/{me.id}/{pal.id}/pack", PACK)
    cannot(f"{label}，看我這裡放他留言的那一格：不行", pal, "GET", f"box/{me.id}/notes/{pal.id}")
    cannot(f"{label}，留言：不行", pal, "PATCH", "", note(me, pal))
    cannot(f"{label}，寫我的起床時間：不行", pal, "PUT", f"box/{pal.id}/view/{me.id}", view(1))


def main():
    print(time.strftime("%Y-%m-%d %H:%M:%S"), "開始，三個匿名測試帳號")
    people = [Person(n) for n in ("小葵", "小橙", "小羅")]
    me, pal, other = people
    try:
        run(me, pal, other, "--slow" in sys.argv)
    finally:
        print("\n【收拾】")
        for a in people:
            gone = {f"box/{a.id}": None, f"big/{a.id}": None}
            for b in people:
                if a is not b:
                    gone.update({f"box/{b.id}/links/{a.id}": None, f"box/{b.id}/view/{a.id}": None, f"box/{b.id}/packs/{a.id}": None, f"box/{b.id}/notes/{a.id}": None, f"big/{b.id}/{a.id}": None})
            can(f"{a.name}：資料刪掉", a, "PATCH", "", gone)
        for a in people:
            check(f"{a.name}：信箱是空的", send(a, "GET", f"box/{a.id}")[1] is None and send(a, "GET", f"big/{a.id}")[1] is None)
        for a in people:
            check(f"{a.name}：帳號刪掉", a.leave() == 200)
    print(f"\n{time.strftime('%H:%M:%S')} 做完，沒通過 {len(wrong)} 項")
    for w in wrong:
        print("✗", w)


if __name__ == "__main__":
    main()
