"""資料庫的權限規則（database.rules.json）：該讓的讓，不該讓的一格都進不去。

平常對旁邊的 fake_rtdb.py 測：  python -m unittest test_rules
有官方的本機測試程式時，對它再測一次（規則會自動放上去）：
  RTDB=http://127.0.0.1:9000 python -m unittest test_rules
"""
import base64
import json
import os
import threading
import time
import unittest
import urllib.error
import urllib.request

import fake_rtdb

REAL = os.environ.get("RTDB", "")
ME, PAL, OTHER = "Kui0000000000000000000000001", "Cheng00000000000000000000002", "Luo0000000000000000000000003"
CODE, CODE2 = "ABCD2345", "WXYZ6789"
NOW = {".sv": "timestamp"}
PACK = {"ver": 5, "nick": "小橙", "tone": "duck", "vibrate": True, "kind": "MATH", "difficulty": "EASY", "count": 3, "customMax": 20,
        "customStyle": "EASY", "customPairs": 4, "quiz": [{"q": "我最愛喝什麼", "a": "珍奶"}], "message": "起床囉"}
VIEW = {"allow": True, "tz": "Asia/Taipei", "target": {"at": 1798700000000, "wall": "2026-12-31T07:00", "tz": "Asia/Taipei", "closed": False,
        "ready": True, "people": 1, "maxLevel": "HARD", "voice": True, "quiet": False, "joined": False}, "pack": {"ver": 5, "state": "open", "got": True}}


def token(uid):
    part = lambda d: base64.urlsafe_b64encode(json.dumps(d).encode()).decode().rstrip("=")
    now = int(time.time())
    return f'{part({"alg": "none", "typ": "JWT"})}.{part({"sub": uid, "user_id": uid, "iat": now, "exp": now + 3600, "aud": "ontime", "iss": "https://securetoken.google.com/ontime", "firebase": {"sign_in_provider": "anonymous"}})}.'


class RulesTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.base, cls.query = REAL, "&ns=ontime" if REAL else ""
        if not REAL:
            cls.server = fake_rtdb.make_server(fake_rtdb.Fake(), "127.0.0.1", 0)
            threading.Thread(target=cls.server.serve_forever, daemon=True).start()
            cls.base = f"http://127.0.0.1:{cls.server.server_port}"
        else:
            request = urllib.request.Request(REAL + "/.settings/rules.json?ns=ontime", fake_rtdb.RULES.read_bytes(), {"Authorization": "Bearer owner"}, method="PUT")
            urllib.request.urlopen(request).read()

    @classmethod
    def tearDownClass(cls):
        if not REAL:
            cls.server.shutdown()
            cls.server.server_close()

    def setUp(self):
        self.admin("")  # 每一項都從空的開始

    def send(self, method, path, body=None, who=None, headers=None):
        url = f"{self.base}/{path}.json?{'auth=' + token(who) if who else ''}{self.query}"
        request = urllib.request.Request(url, None if body is None else json.dumps(body).encode(), headers or {}, method=method)
        try:
            with urllib.request.urlopen(request) as r:
                return r.status, json.loads(r.read() or b"null"), r.headers.get("ETag")
        except urllib.error.HTTPError as e:
            return e.code, None, e.headers.get("ETag")

    def admin(self, path, value=None):
        self.assertEqual(200, self.send("DELETE" if value is None else "PUT", path, value, headers={"Authorization": "Bearer owner"})[0])

    def look(self, path):
        return self.send("GET", path, headers={"Authorization": "Bearer owner"})[1]

    def can(self, who, method, path, body=None):
        self.assertEqual(200, self.send(method, path, body, who)[0], f"{method} {path} 應該可以")

    def cannot(self, who, method, path, body=None):
        before = self.look("")
        self.assertEqual(401, self.send(method, path, body, who)[0], f"{method} {path} 應該不行")
        self.assertEqual(before, self.look(""))

    def link(self, name="小橙", allow=False, block=False, **more):
        return {"name": name, "allow": allow, "block": block, **more}

    def pals(self, allow=True):
        """小葵（我）和小橙是好友，我同意小橙叫我"""
        self.admin(f"box/{ME}/links/{PAL}", self.link(allow=allow))
        self.admin(f"box/{PAL}/links/{ME}", self.link("小葵"))

    def join(self, code=CODE, **more):
        """小橙用配對碼加我（和 App 一樣）：兩邊一起寫，配對碼同時用掉"""
        return {f"box/{PAL}/links/{ME}": self.link("小葵"), f"box/{ME}/links/{PAL}": self.link(**{"code": code, **more}), f"codes/{code}": None}

    def give(self, pack=None, note=None):
        """小橙放一包給我（和 App 一樣，兩格一起寫）"""
        return {f"box/{ME}/packs/{PAL}": {"ver": 5, "nick": "小橙", "remind": False}, f"big/{ME}/{PAL}/pack": pack or PACK}

    # ---- 外人 ----

    def test_strangers_and_people_who_did_not_sign_in_get_nothing(self):
        self.pals()
        self.admin(f"box/{ME}/view/{PAL}", VIEW)
        self.admin(f"big/{ME}/{PAL}/pack", PACK)
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000)})
        for who in (None, OTHER):
            for path in ("", "box", f"box/{ME}", f"box/{ME}/links", f"box/{ME}/view/{PAL}", "big", f"big/{ME}/{PAL}/pack", "codes"):
                self.cannot(who, "GET", path)
            for path in ("", "box", f"box/{ME}", f"box/{ME}/links/{PAL}", f"box/{ME}/view/{PAL}", f"big/{ME}/{PAL}", "codes", "hello"):
                self.cannot(who, "DELETE", path)
        self.cannot(None, "GET", f"codes/{CODE}")
        self.cannot(OTHER, "PUT", "hello", "hi")
        self.cannot(ME, "PUT", f"box/{ME}/hello", "hi")

    def test_i_can_read_what_is_mine_and_nothing_else(self):
        self.pals()
        self.can(ME, "GET", f"box/{ME}")
        self.can(ME, "GET", f"big/{ME}")
        self.cannot(PAL, "GET", f"box/{ME}")
        self.cannot(PAL, "GET", f"big/{ME}/{PAL}/pack")

    # ---- 配對 ----

    def test_a_code_works_only_for_someone_who_knows_it(self):
        self.can(ME, "PUT", f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": NOW})
        self.can(PAL, "GET", f"codes/{CODE}")
        self.cannot(PAL, "GET", "codes")

    def test_a_code_cannot_be_faked_or_taken(self):
        self.cannot(PAL, "PUT", f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": NOW})
        self.cannot(ME, "PUT", "codes/123", {"owner": ME, "name": "小葵", "made": NOW})
        self.cannot(ME, "PUT", f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000) + 3_600_000})
        self.cannot(ME, "PUT", f"codes/{CODE}", {"owner": ME, "name": "名" * 21, "made": NOW})
        self.cannot(ME, "PUT", f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": NOW, "phone": "0912"})
        self.can(ME, "PUT", f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": NOW})
        self.cannot(OTHER, "PUT", f"codes/{CODE}", {"owner": OTHER, "name": "小羅", "made": NOW})
        self.can(ME, "DELETE", f"codes/{CODE}")
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000) - 601_000})
        self.can(OTHER, "PUT", f"codes/{CODE}", {"owner": OTHER, "name": "小羅", "made": NOW})

    def test_pairing_puts_both_names_down_and_uses_the_code_up(self):
        self.can(ME, "PUT", f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": NOW})
        self.can(PAL, "PATCH", "", {f"box/{PAL}/links/{ME}": self.link("小葵"), f"box/{ME}/links/{PAL}": self.link(code=CODE), f"codes/{CODE}": None})
        self.assertEqual({"allow": False, "block": False, "name": "小橙", "code": CODE}, self.look(f"box/{ME}/links/{PAL}"))
        self.assertIsNone(self.look("codes"))

    def test_only_the_owner_or_someone_who_becomes_a_friend_can_use_a_code_up(self):
        """知道配對碼、但沒有和我配對的人，不能把它刪掉"""
        made = int(time.time() * 1000)
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": made})
        self.cannot(OTHER, "DELETE", f"codes/{CODE}")
        self.cannot(OTHER, "PATCH", "", {f"box/{OTHER}/links/{ME}": self.link("小葵"), f"codes/{CODE}": None})   # 只加自己那一邊不算
        self.pals()
        self.can(PAL, "DELETE", f"codes/{CODE}")     # 已經是好友的，再輸入一次也算用掉
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": made})
        self.can(ME, "DELETE", f"codes/{CODE}")
        self.can(ME, "DELETE", f"codes/{CODE}")      # 已經不在了，再刪一次也不能算錯，不然換不了新的

    def test_nobody_gets_onto_my_list_without_my_code(self):
        self.admin(f"codes/{CODE2}", {"owner": OTHER, "name": "小羅", "made": int(time.time() * 1000)})
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000) - 601_000})
        for link in (self.link(), self.link(code="QQQQ2222"), self.link(code=CODE2), self.link(code=CODE)):  # 沒有、亂猜、別人的、過期的
            self.cannot(PAL, "PUT", f"box/{ME}/links/{PAL}", link)
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000)})
        self.cannot(PAL, "PUT", f"box/{ME}/links/{PAL}", self.link(allow=True, code=CODE))   # 不能自己同意自己
        self.cannot(PAL, "PUT", f"box/{ME}/links/{OTHER}", self.link(code=CODE))             # 不能幫別人加
        self.cannot(PAL, "PATCH", "", self.join(allow=True))
        self.can(PAL, "PATCH", "", self.join())

    def test_one_code_makes_one_friend(self):
        """加好友的同時一定要把配對碼用掉。不然被移除的人，10 分鐘內還能拿同一組再加回來"""
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000)})
        self.cannot(PAL, "PATCH", "", {k: v for k, v in self.join().items() if not k.startswith("codes")})
        self.can(PAL, "PATCH", "", self.join())
        self.can(ME, "PATCH", "", self.part())
        self.cannot(PAL, "PATCH", "", self.join())

    def test_friends_are_always_on_both_lists(self):
        """只加一邊的都不算：我不能自己把別人寫進我的名單，他也不能只把自己寫進來"""
        self.cannot(ME, "PUT", f"box/{ME}/links/{PAL}", self.link(allow=True))
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000)})
        self.cannot(PAL, "PATCH", "", {k: v for k, v in self.join().items() if not k.startswith(f"box/{PAL}")})

    def test_a_friend_cannot_change_what_i_decided(self):
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000)})
        self.pals()
        self.admin(f"box/{ME}/links/{PAL}", self.link(block=True))
        self.cannot(PAL, "PATCH", "", self.join())
        self.cannot(PAL, "PUT", f"box/{ME}/links/{PAL}/allow", True)
        self.can(ME, "PUT", f"box/{ME}/links/{PAL}", self.link(allow=True))
        self.cannot(ME, "PUT", f"box/{ME}/links/{PAL}", self.link(allow="yes"))
        self.cannot(ME, "PUT", f"box/{ME}/links/{PAL}", {**self.link(), "phone": "0912"})

    def test_someone_i_blocked_who_leaves_starts_from_zero(self):
        """封鎖過的人可以自己離開（刪除帳號要用到）。想再加進來，一樣要我剛給的配對碼，而且從「還沒同意」開始，放不了驚喜包"""
        self.pals()
        self.admin(f"box/{ME}/links/{PAL}", self.link(allow=True, block=True))
        self.can(PAL, "DELETE", f"box/{ME}/links/{PAL}")
        self.cannot(PAL, "PUT", f"box/{ME}/links/{PAL}", self.link())                        # 沒有我的配對碼，回不來
        self.admin(f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": int(time.time() * 1000)})
        self.cannot(PAL, "PATCH", "", self.join(allow=True))                                 # 不能自己同意自己
        self.can(PAL, "PATCH", "", self.join())
        self.cannot(PAL, "PATCH", "", self.give())

    # ---- 移除好友 ----

    def part(self):
        """移除好友（和 App 一樣）：兩個人放在自己這裡、放在對方那裡的，一次全部刪掉"""
        return {f"{place}/{b}": None for a, b in ((ME, PAL), (PAL, ME)) for place in (f"box/{a}/links", f"box/{a}/view", f"box/{a}/packs", f"box/{a}/notes", f"big/{a}")}

    def close_friends(self, *pairs):
        """每一對都互相同意，兩邊都有對方的起床時間、驚喜包、留言和錄音"""
        for a, b in [x for one, two in (pairs or ((ME, PAL),)) for x in ((one, two), (two, one))]:
            self.admin(f"box/{a}/links/{b}", self.link("好友", allow=True))
            self.admin(f"box/{a}/view/{b}", VIEW)
            self.admin(f"box/{a}/packs/{b}", {"ver": 5, "nick": "好友", "remind": False})
            self.admin(f"box/{a}/notes/{b}/n0", {"nick": "好友", "text": "快起床", "voice": True, "at": 1798700000000})
            self.admin(f"big/{a}/{b}", {"pack": PACK, "n0": "AAAA"})

    def test_either_of_us_can_end_it_and_nothing_is_left(self):
        """兩個人都還有別的好友：只剩一位好友時信箱會整個變空，本來就可以，測不出問題"""
        self.close_friends((ME, OTHER), (PAL, OTHER))
        others = self.look("")
        for who in (ME, PAL):
            self.close_friends()
            self.cannot(OTHER, "PATCH", "", self.part())
            self.can(who, "PATCH", "", self.part())
            self.assertEqual(others, self.look(""))

    def test_afterwards_neither_of_us_can_reach_the_other(self):
        self.close_friends((ME, PAL), (ME, OTHER), (PAL, OTHER))
        self.can(ME, "PATCH", "", self.part())
        for a, b in ((ME, PAL), (PAL, ME)):      # a 想碰 b 的
            for path in (f"box/{b}", f"box/{b}/links/{a}", f"box/{b}/view", f"box/{b}/view/{a}", f"box/{b}/packs/{a}", f"box/{b}/notes/{a}", f"big/{b}/{a}", f"big/{b}/{a}/pack"):
                self.cannot(a, "GET", path)
            self.cannot(a, "PUT", f"box/{b}/view/{a}", VIEW)
            self.cannot(a, "PATCH", "", {f"box/{b}/packs/{a}": {"ver": 6, "nick": "我", "remind": False}, f"big/{b}/{a}/pack": PACK})
            self.cannot(a, "PUT", f"box/{b}/notes/{a}/n0", {"nick": "我", "text": "嗨", "at": NOW})
            self.cannot(a, "PUT", f"big/{b}/{a}/n0", "AAAA")
            self.cannot(a, "PUT", f"box/{b}/links/{a}", self.link())

    def test_a_phone_that_was_offline_cannot_bring_the_friendship_back(self):
        """我移除他的時候他沒有網路，連上後才補送他之前按的「讓他叫醒我」：不能又變回只剩一邊的好友"""
        self.close_friends((ME, PAL), (ME, OTHER), (PAL, OTHER))
        self.can(ME, "PATCH", "", self.part())
        for link in (self.link("小葵", allow=True), self.link("小葵", block=True)):
            self.cannot(PAL, "PUT", f"box/{PAL}/links/{ME}", link)

    def test_a_friend_can_only_throw_away_all_i_showed_him_or_what_is_old(self):
        """要嘛整份丟掉（移除好友），要嘛只丟太舊的時間和結果；不能改，也不能只挑「同不同意」拿掉"""
        self.close_friends()
        mine = f"box/{PAL}/view/{ME}"
        for part in ("allow", "pack", "tz"):
            self.cannot(PAL, "DELETE", f"{mine}/{part}")
        self.cannot(PAL, "PUT", mine, {"allow": True})
        self.cannot(OTHER, "DELETE", mine)
        self.can(PAL, "DELETE", mine)

    # ---- 驚喜包 ----

    def test_a_friend_i_allow_can_leave_a_surprise(self):
        self.pals()
        self.can(PAL, "PATCH", "", self.give())
        self.can(PAL, "PATCH", "", self.give({**PACK, "tone": "rec:me", "audio": "A" * 2_700_000}))
        self.can(ME, "GET", f"big/{ME}/{PAL}/pack")
        self.cannot(OTHER, "GET", f"big/{ME}/{PAL}/pack")
        self.can(PAL, "PATCH", "", {f"box/{ME}/packs/{PAL}": None, f"big/{ME}/{PAL}/pack": None})

    def test_only_a_friend_i_allow_can_leave_one(self):
        self.cannot(PAL, "PATCH", "", self.give())
        self.pals(allow=False)
        self.cannot(PAL, "PATCH", "", self.give())
        self.pals()
        self.cannot(OTHER, "PATCH", "", self.give())
        self.admin(f"box/{ME}/links/{PAL}", self.link(allow=True, block=True))
        self.cannot(PAL, "PATCH", "", self.give())
        self.pals()
        self.admin(f"box/{PAL}/links/{ME}", self.link("小葵", block=True))   # 他封鎖了我，也不能再叫我
        self.cannot(PAL, "PATCH", "", self.give())
        self.cannot(ME, "PATCH", "", self.give())                            # 我也不能假裝是他放的

    def test_no_time_fits_into_a_surprise(self):
        """朋友只能決定怎麼叫，任何時間都塞不進來"""
        self.pals()
        for name in ("triggerAt", "at", "wall", "time", "hour", "minute", "tz", "firstAt", "wakeAt"):
            for value in (1798700000000, "2026-12-31T07:00"):
                self.cannot(PAL, "PATCH", "", self.give({**PACK, name: value}))
                self.cannot(PAL, "PUT", f"box/{ME}/packs/{PAL}", {"ver": 5, "nick": "小橙", "remind": False, name: value})

    def test_a_surprise_has_to_look_like_one(self):
        self.pals()
        wrong = [{"nick": ""}, {"nick": "名" * 25}, {"nick": 5}, {"tone": ""}, {"tone": "a" * 65}, {"vibrate": "yes"}, {"kind": 1}, {"count": "3"},
                 {"message": "字" * 201}, {"audio": "A" * 2_700_001}, {"quiz": [{"q": "題" * 81, "a": "答"}]}, {"quiz": [{"q": "題", "a": "答" * 21}]},
                 {"quiz": [{"q": "題", "a": "答", "at": 1}]}, {"quiz": [{"q": "題", "a": "答"}] * 11}, {"quiz": "題"}]
        for part in wrong:
            self.cannot(PAL, "PATCH", "", self.give({**PACK, **part}))
        self.cannot(PAL, "PATCH", "", self.give({"message": "只有話"}))
        self.cannot(PAL, "PATCH", "", self.give({k: v for k, v in PACK.items() if k != "ver"}))   # 沒寫是哪一版，手機收下時分不出來
        self.can(PAL, "PATCH", "", self.give({**PACK, "quiz": []}))

    def test_i_can_clear_a_surprise_i_took_but_not_one_that_just_changed(self):
        self.pals()
        self.can(PAL, "PATCH", "", self.give())
        url = f"big/{ME}/{PAL}/pack"
        mark = self.send("GET", url, who=ME, headers={"X-Firebase-ETag": "true"})[2]
        self.can(PAL, "PATCH", "", self.give({**PACK, "tone": "frog"}))
        self.assertEqual(412, self.send("DELETE", url, who=ME, headers={"if-match": mark})[0])
        self.assertEqual("frog", self.look(url)["tone"])
        mark = self.send("GET", url, who=ME, headers={"X-Firebase-ETag": "true"})[2]
        with self.assertRaises(urllib.error.HTTPError) as refused:   # 照記號刪的時候不能再加 print=silent，整個請求都不算（R-166）
            urllib.request.urlopen(urllib.request.Request(f"{self.base}/{url}.json?auth={token(ME)}&print=silent{self.query}", headers={"if-match": mark}, method="DELETE"))
        self.assertEqual((400, "frog"), (refused.exception.code, self.look(url)["tone"]))
        self.assertEqual(200, self.send("DELETE", url, who=ME, headers={"if-match": mark})[0])
        self.assertIsNone(self.look(url))

    # ---- 我給朋友看的 ----

    def test_my_time_is_written_by_me_only(self):
        self.pals()
        mine = f"box/{PAL}/view/{ME}"     # 放在朋友的格子裡，但只有我寫得進去
        self.can(ME, "PUT", mine, VIEW)
        self.cannot(PAL, "PUT", mine, VIEW)
        self.cannot(PAL, "PUT", f"{mine}/target/at", 1798600000000)
        self.cannot(OTHER, "PUT", mine, VIEW)
        self.can(ME, "DELETE", mine)

    def test_my_friend_can_throw_my_old_times_away_but_not_change_them(self):
        """我不再用 App 了，太舊的起床時間由朋友的手機清掉"""
        self.pals()
        mine = f"box/{PAL}/view/{ME}"
        self.can(ME, "PUT", mine, {**VIEW, "last": {"at": 1798600000000, "result": "done"}})
        for part in ("target", "last"):
            self.cannot(OTHER, "DELETE", f"{mine}/{part}")
            self.cannot(PAL, "PUT", f"{mine}/{part}", {"at": 1, "closed": False})
            self.can(PAL, "DELETE", f"{mine}/{part}")
        self.assertEqual({"allow": True}, {k: v for k, v in self.look(mine).items() if k in ("allow", "target", "last")})
        for part in ("allow", "pack"):
            self.cannot(PAL, "DELETE", f"{mine}/{part}")

    def test_i_can_only_show_things_to_people_who_know_me(self):
        self.cannot(ME, "PUT", f"box/{PAL}/view/{ME}", VIEW)

    def test_what_i_show_has_to_look_right(self):
        self.pals()
        mine = f"box/{PAL}/view/{ME}"
        for view in ({"tz": "Asia/Taipei"}, {**VIEW, "allow": "yes"}, {**VIEW, "message": "內容"}, {**VIEW, "target": {"at": "七點", "closed": False}},
                     {**VIEW, "target": {**VIEW["target"], "tone": "duck"}}, {**VIEW, "stats": {"rate": "高"}}, {**VIEW, "stats": {"days": 3}}):
            self.cannot(ME, "PUT", mine, view)
        self.can(ME, "PUT", mine, {**VIEW, "stats": {"rate": 80, "avg": -1}, "used": 5,
                                   "target": {**VIEW["target"], "closed": True, "joined": True, "iWon": True, "winnerNick": "小橙", "snoozed": 1, "result": "done", "reply": "謝謝"},
                                   "last": {"at": 1798600000000, "winnerNick": "小橙", "iWon": True, "snoozed": 0, "result": "done", "reply": ""}})

    # ---- 留言 ----

    def note(self, slot="n0", **more):
        return {f"box/{ME}/notes/{PAL}/{slot}": {"nick": "小橙", "text": "快起床", "sticker": "", "voice": "sound" in more, "at": NOW, "wake": 0, **{k: v for k, v in more.items() if k != "sound"}},
                **({f"big/{ME}/{PAL}/{slot}": more["sound"]} if "sound" in more else {})}

    def test_a_friend_can_leave_up_to_ten_notes(self):
        self.pals()
        for i in range(10):
            self.can(PAL, "PATCH", "", self.note(f"n{i}", sound="A" * 400_000) if i == 0 else self.note(f"n{i}"))
        self.cannot(PAL, "PATCH", "", self.note("n10"))
        self.cannot(PAL, "PATCH", "", self.note("n0"))      # 還沒收走的不能蓋掉
        self.can(PAL, "GET", f"box/{ME}/notes/{PAL}")       # 要知道哪一格是空的
        self.cannot(OTHER, "GET", f"box/{ME}/notes/{PAL}")
        self.can(ME, "PATCH", "", {f"box/{ME}/notes/{PAL}/n0": None, f"big/{ME}/{PAL}/n0": None})
        self.can(PAL, "PATCH", "", self.note("n0"))

    def test_notes_need_my_permission_and_the_right_shape(self):
        self.pals(allow=False)
        self.cannot(PAL, "PATCH", "", self.note())
        self.pals()
        self.cannot(OTHER, "PATCH", "", self.note())
        for more in ({"text": "字" * 201}, {"nick": ""}, {"sound": "A" * 400_001}, {"sound": 5}, {"sticker": "a" * 33}, {"triggerAt": 5}, {"at": int(time.time() * 1000) + 3_600_000}):
            self.cannot(PAL, "PATCH", "", self.note(**more))

    def test_without_my_permission_even_the_place_for_notes_is_closed(self):
        for link in (self.link(), self.link(allow=True, block=True), None):   # 還沒同意、封鎖了、取消配對
            self.admin(f"box/{ME}/links/{PAL}", link)
            self.cannot(PAL, "GET", f"box/{ME}/notes/{PAL}")

    # ---- 反悔 ----

    def test_taking_back_permission_clears_what_the_friend_left(self):
        self.pals()
        self.can(PAL, "PATCH", "", {**self.give(), **self.note(sound="AAAA")})
        self.can(ME, "PATCH", "", {f"box/{ME}/links/{PAL}": self.link(), f"box/{ME}/packs/{PAL}": None, f"box/{ME}/notes/{PAL}": None,
                                   f"big/{ME}/{PAL}": None, f"box/{PAL}/view/{ME}": {"allow": False}})
        self.assertIsNone(self.look("big"))
        self.assertEqual({"links"}, set(self.look(f"box/{ME}")))
        self.cannot(PAL, "PATCH", "", self.give())
        self.cannot(PAL, "PATCH", "", self.note())

    def test_deleting_my_account_leaves_nothing_of_mine(self):
        self.pals()
        self.admin(f"box/{PAL}/links/{ME}", self.link("小葵", allow=True))
        self.can(PAL, "PATCH", "", {**self.give(), **self.note(sound="AAAA")})
        self.can(ME, "PATCH", "", {f"box/{PAL}/view/{ME}": VIEW, f"box/{PAL}/packs/{ME}": {"ver": 7, "nick": "小葵", "remind": False},
                                   f"big/{PAL}/{ME}/pack": PACK, f"box/{PAL}/notes/{ME}/n0": {"nick": "小葵", "text": "嗨", "at": NOW}})
        self.can(ME, "PUT", f"codes/{CODE}", {"owner": ME, "name": "小葵", "made": NOW})
        self.can(ME, "PATCH", "", {f"box/{ME}": None, f"big/{ME}": None, f"codes/{CODE}": None, f"box/{PAL}/links/{ME}": None, f"box/{PAL}/view/{ME}": None,
                                   f"box/{PAL}/packs/{ME}": None, f"box/{PAL}/notes/{ME}": None, f"big/{PAL}/{ME}": None})
        self.assertIsNone(self.look(""))


class LanguageTest(unittest.TestCase):
    """fake_rtdb.py 自己的規則語言，照官方文件的說明檢查"""

    def allowed(self, rules, path, value, old=None, who="u"):
        fake = fake_rtdb.Fake(json.dumps({"rules": rules}))
        fake.tree = old
        try:
            fake.write([(path, value)], who)
            return True
        except fake_rtdb.Problem:
            return False

    def test_permission_goes_down_and_checking_does_not(self):
        rules = {"a": {".write": "auth !== null", "b": {".write": "false", ".validate": "newData.isString()"}}}
        self.assertTrue(self.allowed(rules, ["a", "b"], "x"))          # 上面准了，下面不能再收回
        self.assertFalse(self.allowed(rules, ["a", "b"], 5))           # 內容每一格都要過
        self.assertFalse(self.allowed(rules, ["a"], {"b": 5}))
        self.assertTrue(self.allowed(rules, ["a", "b"], None, {"a": {"b": "x"}}))  # 刪除不看內容
        self.assertFalse(self.allowed(rules, ["a", "b"], "x", who=None))

    def test_a_rule_that_cannot_be_worked_out_means_no(self):
        self.assertFalse(self.allowed({".write": "newData.child('none').val().length > 0 || true"}, ["a"], "x"))
        self.assertTrue(self.allowed({".write": "true || newData.child('none').val().length > 0"}, ["a"], "x"))

    def test_one_request_cannot_write_a_place_and_something_inside_it(self):
        fake = fake_rtdb.Fake(json.dumps({"rules": {".write": True}}))
        with self.assertRaises(fake_rtdb.Problem) as no:
            fake.write([(["a"], None), (["a", "b"], 1)], None)
        self.assertEqual(400, no.exception.status)
        fake.write([(["a", "b"], 1), (["a", "c"], 2)], None)
        self.assertEqual({"a": {"b": 1, "c": 2}}, fake.tree)

    def test_types_are_strict(self):
        self.assertFalse(self.allowed({".write": "newData.child('a').val() === true"}, ["a"], 1))
        self.assertTrue(self.allowed({".write": "newData.child('a').val() !== true"}, ["a"], 1))
        self.assertTrue(self.allowed({"$k": {".write": "$k.matches(/^n[0-9]$/) && newData.val() <= now"}}, ["n1"], {".sv": "timestamp"}))
        self.assertFalse(self.allowed({"$k": {".write": "$k.matches(/^n[0-9]$/)"}}, ["n12"], 1))


if __name__ == "__main__":
    unittest.main()
