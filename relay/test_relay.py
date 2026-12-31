import json
import threading
import unittest
import urllib.error
import urllib.request

import relay as r


class RelayTest(unittest.TestCase):
    def setUp(self):
        self.now = 1000.0
        # legacy=True：前半段測的是舊版流程（朋友設時間），正式執行時預設關閉
        self.relay = r.Relay(":memory:", clock=lambda: self.now, legacy=True)
        self.a = self.call("/register", None, {"name": "小橙"})
        self.b = self.call("/register", None, {"name": "小葵"})

    def call(self, path, who, body=None, method="POST"):
        return self.relay.handle(method, path, who and who["token"], body or {})

    def pair(self):
        code = self.call("/code", self.b)["code"]
        self.call("/pair", self.a, {"code": code.lower()})

    def allow(self, allowed=True, blocked=False):
        self.call("/permission", self.b, {"peer": self.a["id"], "allowed": allowed, "blocked": blocked})

    def send(self, wid="w1"):
        return self.call("/wake", self.a, {"peer": self.b["id"], "id": wid, "payload": {"name": "起床"}})

    def assertStatus(self, status, fn):
        with self.assertRaises(r.Error) as ctx:
            fn()
        self.assertEqual(status, ctx.exception.status)

    def test_a_gifts_question_needs_an_answer(self):
        """答案空白的題目永遠答不對，對方只能按緊急停止：一開始就不收"""
        self.pair()
        self.allow()
        send = lambda quiz: self.call("/pack", self.a, {"peer": self.b["id"], "payload": {"nick": "小橙", "tone": "duck", "kind": "QUIZ", "quiz": quiz}})
        good = {"q": "我最愛喝什麼", "a": "珍奶"}
        for bad in ({"q": "猜猜看", "a": " 　"}, {"q": " ", "a": "2"}, {"q": "猜猜看"}, "猜猜看", {"q": "題" * 81, "a": "2"}, {"q": "很長", "a": "答" * 21}, {"q": "一", "a": 1}):
            self.assertStatus(400, lambda: send([good, bad]))
        self.assertStatus(400, lambda: send([good] * 11))
        self.assertEqual("no_time", send([good] * 10)["state"])

    def test_bad_token(self):
        self.assertStatus(401, lambda: self.call("/sync", {"token": "x"}, method="GET"))

    def test_needs_pair_and_consent(self):
        self.assertStatus(403, self.send)
        self.pair()
        self.assertStatus(403, self.send)
        self.allow()
        self.assertEqual("sent", self.send()["state"])
        self.assertEqual("sent", self.send()["state"])  # 重送不重複
        self.assertEqual(1, len(self.call("/sync", self.b, method="GET")["incoming"]))

    def test_consent_is_one_way(self):
        self.pair()
        self.allow()
        self.assertStatus(403, lambda: self.call("/wake", self.b, {"peer": self.a["id"], "id": "x", "payload": {}}))

    def test_code_single_use_and_expiry(self):
        code = self.call("/code", self.b)["code"]
        self.now += r.CODE_TTL + 1
        self.assertStatus(404, lambda: self.call("/pair", self.a, {"code": code}))
        code = self.call("/code", self.b)["code"]
        self.call("/pair", self.a, {"code": code})
        self.assertStatus(404, lambda: self.call("/pair", self.a, {"code": code}))

    def test_pair_guessing_is_limited(self):
        for _ in range(8):
            self.assertStatus(404, lambda: self.call("/pair", self.a, {"code": "AAAAAAAA"}))
        self.assertStatus(429, lambda: self.call("/pair", self.a, {"code": "AAAAAAAA"}))

    def test_block_cancels_and_prevents_repair(self):
        self.pair()
        self.allow()
        self.send()
        self.allow(blocked=True)
        self.assertStatus(403, lambda: self.send("w2"))
        self.assertEqual("declined", self.call("/sync", self.a, method="GET")["outgoing"][0]["state"])
        code = self.call("/code", self.b)["code"]
        self.assertStatus(403, lambda: self.call("/pair", self.a, {"code": code}))

    def test_status_roles_and_final(self):
        self.pair()
        self.allow()
        self.send()
        self.assertStatus(403, lambda: self.call("/status", self.a, {"id": "w1", "state": "done"}))
        self.call("/status", self.b, {"id": "w1", "state": "done"})
        self.assertEqual("done", self.call("/status", self.a, {"id": "w1", "state": "cancelled"})["state"])
        self.assertEqual({}, self.call("/sync", self.b, method="GET")["incoming"][0]["payload"])

    def test_delete_removes_everything(self):
        self.pair()
        self.allow()
        self.send()
        self.call("/delete", self.a)
        seen = self.call("/sync", self.b, method="GET")
        self.assertEqual(([], []), (seen["friends"], seen["incoming"]))
        self.assertStatus(401, self.send)

    def test_audio_sent_once_and_block_clears_content(self):
        self.pair()
        self.allow()
        payload = {"name": "起床", "audio": "QUJD", "triggerAt": int(self.now * 1000)}
        self.call("/wake", self.a, {"peer": self.b["id"], "id": "w1", "payload": payload})
        self.call("/status", self.b, {"id": "w1", "state": "scheduled"})
        self.assertNotIn("audio", self.call("/sync", self.b, method="GET")["incoming"][0]["payload"])
        self.allow(blocked=True)
        self.assertEqual({}, self.call("/sync", self.b, method="GET")["incoming"][0]["payload"])

    def test_quiz_removed_after_delivery_and_sync_is_capped(self):
        self.pair(); self.allow()
        quiz = [{"q": "我最愛喝什麼", "a": "珍奶"}] * 10
        send = lambda wid, extra: self.call("/wake", self.a, {"peer": self.b["id"], "id": wid, "payload": {"name": "起床", "triggerAt": int(self.now * 1000), **extra}})
        send("q1", {"quiz": quiz, "fadeIn": True})
        self.assertStatus(400, lambda: send("q2", {"quiz": [{"q": "題" * 80, "a": "答" * 20}] * 40}))
        self.assertStatus(400, lambda: send("q3", {"quiz": "不是清單"}))
        self.assertEqual(quiz, self.call("/sync", self.b, method="GET")["incoming"][0]["payload"]["quiz"])
        self.call("/status", self.b, {"id": "q1", "state": "scheduled"})
        self.assertNotIn("quiz", self.call("/sync", self.b, method="GET")["incoming"][0]["payload"])
        big = "A" * 2_000_000
        send("b1", {"audio": big}); send("b2", {"audio": big})
        self.assertEqual(["q1", "b1"], [w["id"] for w in self.call("/sync", self.b, method="GET")["incoming"]])
        self.call("/status", self.b, {"id": "b1", "state": "scheduled"})
        self.assertEqual(3, len(self.call("/sync", self.b, method="GET")["incoming"]))

    def test_time_zone_shared_only_with_allowed_friend(self):
        self.pair()
        self.call("/tz", self.b, {"tz": "Asia/Tokyo"})
        self.call("/tz", self.a, {"tz": "Asia/Taipei"})
        # b 還沒同意讓 a 叫醒，a 看不到 b 的時區
        self.assertEqual("", self.call("/sync", self.a, method="GET")["friends"][0]["tz"])
        self.allow()
        self.assertEqual("Asia/Tokyo", self.call("/sync", self.a, method="GET")["friends"][0]["tz"])
        self.assertEqual("", self.call("/sync", self.b, method="GET")["friends"][0]["tz"])
        # 格式不對的時區存成空字串
        self.call("/tz", self.b, {"tz": "<script>"})
        self.assertEqual("", self.call("/sync", self.a, method="GET")["friends"][0]["tz"])

    def test_wall_time_payload_and_receiver_can_move_trigger(self):
        self.pair(); self.allow()
        body = {"peer": self.b["id"], "id": "w9", "payload": {"triggerAt": 5_000_000, "wall": "2026-12-28T07:00", "tz": "Asia/Tokyo"}}
        self.call("/wake", self.a, body)
        self.assertEqual("2026-12-28T07:00", self.call("/sync", self.b, method="GET")["incoming"][0]["payload"]["wall"])
        self.assertEqual(5_000_000, self.call("/sync", self.a, method="GET")["outgoing"][0]["triggerAt"])
        self.call("/status", self.b, {"id": "w9", "state": "scheduled", "at": 8_600_000})
        self.assertEqual(8_600_000, self.call("/sync", self.a, method="GET")["outgoing"][0]["triggerAt"])
        # 發起人不能改響鈴時刻；牆上時間格式不對會被拒絕
        self.call("/status", self.a, {"id": "w9", "state": "cancelled", "at": 1})
        self.assertEqual(8_600_000, self.call("/sync", self.a, method="GET")["outgoing"][0]["triggerAt"])
        body["id"] = "w10"; body["payload"]["wall"] = "明天七點"
        self.assertStatus(400, lambda: self.call("/wake", self.a, body))

    def test_reply_after_done_only_by_receiver(self):
        self.pair(); self.allow(); self.send()
        self.assertStatus(403, lambda: self.call("/reply", self.b, {"id": "w1", "text": "醒了"}))
        self.call("/status", self.b, {"id": "w1", "state": "done"})
        self.assertStatus(404, lambda: self.call("/reply", self.a, {"id": "w1", "text": "假的"}))
        self.call("/reply", self.b, {"id": "w1", "text": "醒了，謝謝"})
        self.call("/reply", self.b, {"id": "w1", "text": "第二次不算"})
        self.assertEqual("醒了，謝謝", self.call("/sync", self.a, method="GET")["outgoing"][0]["reply"])
        self.assertStatus(400, lambda: self.call("/wake", self.a, {"peer": self.b["id"], "id": "bad_id", "payload": {"name": "x"}}))

    def test_unfinished_wake_expires_and_idle_account_removed(self):
        self.pair()
        self.allow()
        self.send()
        self.now += 3 * 86400
        self.assertEqual("missed", self.call("/sync", self.a, method="GET")["outgoing"][0]["state"])
        self.now += r.IDLE_USER + 1
        self.assertStatus(401, lambda: self.call("/sync", self.b, method="GET"))

    def test_bad_payload_and_string_permission(self):
        self.pair()
        self.call("/permission", self.b, {"peer": self.a["id"], "allowed": "false"})
        self.assertStatus(403, self.send)
        self.allow()
        self.assertStatus(400, lambda: self.call("/wake", self.a, {"peer": self.b["id"], "id": "w", "payload": {"junk": "x"}}))

    def test_http_round_trip(self):
        server = r.make_server(r.Relay(":memory:"), "127.0.0.1", 0)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        base = f"http://127.0.0.1:{server.server_port}"
        try:
            req = urllib.request.Request(base + "/register", data=json.dumps({"name": "網路"}).encode(), method="POST")
            with urllib.request.urlopen(req, timeout=5) as res:
                self.assertIn("token", json.load(res))
            for data in (b"not json", b"[1]"):
                with self.assertRaises(urllib.error.HTTPError) as ctx:
                    urllib.request.urlopen(urllib.request.Request(base + "/register", data=data, method="POST"), timeout=5)
                self.assertEqual(400, ctx.exception.code)
        finally:
            server.shutdown()
            server.server_close()

    # ---- 驚喜包 ----
    PACK = {"nick": "小橙🍊", "tone": "rooster", "kind": "MATH", "difficulty": "EASY", "count": 3, "message": "祕密留言"}

    def test_friend_cannot_set_the_time_by_default(self):
        """正式的伺服器：朋友不能幫別人決定幾點響，只能放驚喜包"""
        live = r.Relay(":memory:", clock=lambda: self.now)
        a = live.handle("POST", "/register", None, {"name": "小橙"})
        b = live.handle("POST", "/register", None, {"name": "小葵"})
        code = live.handle("POST", "/code", b["token"], {})["code"]
        live.handle("POST", "/pair", a["token"], {"code": code})
        live.handle("POST", "/permission", b["token"], {"peer": a["id"], "allowed": True})
        with self.assertRaises(r.Error) as ctx:
            live.handle("POST", "/wake", a["token"], {"peer": b["id"], "id": "w1", "payload": {"name": "起床", "triggerAt": 5_000_000}})
        self.assertEqual(410, ctx.exception.status)
        self.assertEqual([], live.handle("GET", "/sync", b["token"], {})["incoming"])
        # 驚喜包照樣可以放，而且裡面塞時間會被拒絕
        live.handle("POST", "/target", b["token"], {"at": 5_000_000, "ready": True})
        self.assertEqual("open", live.handle("POST", "/pack", a["token"], {"peer": b["id"], "payload": dict(self.PACK)})["state"])
        with self.assertRaises(r.Error) as ctx:
            live.handle("POST", "/pack", a["token"], {"peer": b["id"], "payload": dict(self.PACK, triggerAt=1)})
        self.assertEqual(400, ctx.exception.status)
        self.assertEqual(5_000_000, live.handle("GET", "/sync", b["token"], {})["target"]["at"])

    def third(self):
        """第三個人 c，也和 b 配對並取得同意"""
        c = self.call("/register", None, {"name": "阿奇"})
        self.call("/pair", c, {"code": self.call("/code", self.b)["code"]})
        self.call("/permission", self.b, {"peer": c["id"], "allowed": True})
        return c

    def sync(self, who):
        return self.call("/sync", who, method="GET")

    def test_pack_needs_consent_and_has_no_time(self):
        body = {"peer": self.b["id"], "payload": dict(self.PACK)}
        self.assertStatus(403, lambda: self.call("/pack", self.a, body))
        self.pair()
        self.assertStatus(403, lambda: self.call("/pack", self.a, body))
        self.allow()
        self.assertEqual("no_time", self.call("/pack", self.a, body)["state"])       # 對方還沒設定時間也能先放
        # 朋友塞時間：整包被拒絕
        for key, value in (("triggerAt", 123), ("wall", "2027-01-05T03:00"), ("tz", "Asia/Tokyo"), ("at", 5)):
            bad = {"peer": self.b["id"], "payload": {**self.PACK, key: value}}
            self.assertStatus(400, lambda: self.call("/pack", self.a, bad))
        # 朋友也不能替別人公布時間：/target 只改自己的
        self.call("/target", self.a, {"at": 2_000_000, "wall": "2027-01-05T07:00", "tz": "Asia/Taipei"})
        self.assertIsNone(self.sync(self.b)["target"])

    def test_friend_sees_only_time_and_own_state(self):
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000, "wall": "2027-01-05T07:00", "tz": "Asia/Taipei", "ready": True})
        self.assertEqual("open", self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})["state"])
        self.call("/pack", c, {"peer": self.b["id"], "payload": {**self.PACK, "nick": "阿奇", "message": "阿奇的祕密"}})
        seen = self.sync(self.a)
        target = seen["targets"][0]
        self.assertEqual((2_000_000, "2027-01-05T07:00", False, 2, "open"),
                         (target["at"], target["wall"], target["closed"], target["people"], target["mine"]))
        self.assertFalse(target["ready"])                       # 對方手機還沒收下我的驚喜包
        self.assertNotIn("阿奇的祕密", json.dumps(seen, ensure_ascii=False))    # 看不到別人的內容
        self.assertEqual([], seen["packs"])
        # b 的手機收下：兩個驚喜包的內容都拿得到，回報後朋友看到「已準備好」
        mine = self.sync(self.b)
        self.assertEqual({"小橙🍊", "阿奇"}, {p["payload"]["nick"] for p in mine["packs"]})
        self.call("/ack", self.b, {"packs": [{"from": p["from"], "ver": p["ver"]} for p in mine["packs"]]})
        self.assertTrue(self.sync(self.a)["targets"][0]["ready"])
        # 收下之後伺服器不再重傳內容，只說「還在」
        self.assertEqual([False, False], ["payload" in p for p in self.sync(self.b)["packs"]])
        # 底線：朋友看得到範圍（最高難度、收不收錄音），預設不限制
        self.assertEqual(("HARD", True), (target["maxLevel"], target["voice"]))
        self.call("/target", self.b, {"at": 2_000_000, "maxLevel": "NORMAL", "voice": False, "ready": True})
        limited = self.sync(self.a)["targets"][0]
        self.assertEqual(("NORMAL", False), (limited["maxLevel"], limited["voice"]))
        # 沒有被同意的人看不到 b 的時間
        d = self.call("/register", None, {"name": "路人"})
        self.assertEqual([], self.sync(d)["targets"])

    def test_draw_once_closes_and_late_pack_waits(self):
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.call("/pack", c, {"peer": self.b["id"], "payload": {**self.PACK, "nick": "阿奇"}})
        first = self.draw(c, self.a, nick="阿奇")
        self.assertEqual((c["id"], "阿奇", True), (first["winner"], first["winnerNick"], first["first"]))
        # 再回報一次（換人）：結果不變
        again = self.draw(self.a, c)
        self.assertEqual((c["id"], False), (again["winner"], again["first"]))
        # 兩位參加的朋友看到同一個結果
        ta, tc = self.sync(self.a)["targets"][0], self.sync(c)["targets"][0]
        self.assertEqual(("阿奇", False, True), (ta["winnerNick"], ta["iWon"], ta["closed"]))
        self.assertEqual(("阿奇", True, "in"), (tc["winnerNick"], tc["iWon"], tc["mine"]))
        # 抽完後伺服器不再留內容，只記得誰放過
        self.assertEqual({("in", False)}, {(p["state"], "payload" in p) for p in self.sync(self.b)["packs"]})
        # 收單後才放：留到下一次
        self.assertEqual("late", self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})["state"])
        self.assertEqual("waiting", self.state(self.a))
        # b 設了新的起床時間：那一包變成這一次的，響過的不再出現
        self.call("/target", self.b, {"at": 90_000_000})
        self.assertEqual([self.a["id"]], [p["from"] for p in self.sync(self.b)["packs"]])
        self.assertEqual("open", self.state(self.a))
        self.assertFalse(self.sync(self.a)["targets"][0]["closed"])

    def state(self, friend):
        """b 看到的：這位朋友的驚喜包在哪個狀態"""
        return {p["from"]: p["state"] for p in self.sync(self.b)["packs"]}.get(friend["id"], "")

    def packs(self):
        """b 的手機現在收到的驚喜包：朋友 → 哪一版"""
        return {p["from"]: p["ver"] for p in self.sync(self.b)["packs"]}

    def draw(self, winner, *others, at=2_000_000, had=None, nick="小橙🍊"):
        """b 的手機抽中 winner（一起抽的還有 others），然後回報。had：抽的時候手機裡是哪幾包，預設和伺服器上一樣"""
        had = had or self.packs()
        return self.call("/draw", self.b, {"at": at, "winner": winner["id"], "nick": nick,
                                           "packs": [{"from": f["id"], "ver": had[f["id"]]} for f in (winner, *others)]})

    def drawn(self, winner=None):
        """a 和 c 都放了驚喜包，b 的手機收下並抽完（預設抽中 c）。回傳 c"""
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK, message="a 的祕密")})
        self.call("/pack", c, {"peer": self.b["id"], "payload": dict(self.PACK, nick="阿奇", tone="rec:mine", audio="QUJD", message="c 的祕密")})
        self.call("/ack", self.b, {"packs": [{"from": p["from"], "ver": p["ver"]} for p in self.sync(self.b)["packs"]]})
        self.draw(self.a, c) if winner else self.draw(c, self.a, nick="阿奇")
        return c

    def test_cancel_before_ringing_brings_the_packs_back(self):
        """抽完籤又取消鬧鐘（還沒響過）：驚喜不能不見，朋友看到的是「先留著」，不是一次沒有結果的紀錄"""
        c = self.drawn()
        both = [self.a["id"], c["id"]]
        # 內容已經在手機裡了：伺服器只記得誰放過，不留鈴聲和留言
        left = "".join(r[0] for r in self.relay.db.execute("SELECT payload FROM packs"))
        self.assertNotIn("祕密", left)
        self.assertNotIn("QUJD", left)
        self.call("/target", self.b, {"at": 0, "keep": both})            # 手機說：取消了，這兩包我還留著
        self.assertEqual(([], [], [{"owner": self.b["id"]}]), tuple(self.sync(self.a)[k] for k in ("targets", "finished", "early")))
        self.assertEqual([("open", False)] * 2, [(p["state"], "payload" in p) for p in self.sync(self.b)["packs"]])
        # 重新設時間：可以再抽一次，這次換 a
        self.call("/target", self.b, {"at": 3_000_000, "ready": True})
        self.assertEqual((False, 2, "open", True), tuple(self.sync(c)["targets"][0][k] for k in ("closed", "people", "mine", "ready")))
        self.assertTrue(self.draw(self.a, c, at=3_000_000)["first"])
        self.assertEqual("小橙🍊", self.sync(c)["targets"][0]["winnerNick"])

    def test_cancelled_and_set_again_at_the_same_time_is_a_new_draw(self):
        """取消後又設了同一個時間，手機說驚喜包都還在：不能卡在上一次抽中的人"""
        c = self.drawn()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True, "keep": [self.a["id"], c["id"]]})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((2_000_000, False, "", "open"), (t["at"], t["closed"], t["winnerNick"], t["mine"]))
        self.assertTrue(self.draw(self.a, c)["first"])

    def test_packs_that_already_rang_do_not_come_back(self):
        self.drawn()
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000})
        self.assertEqual([], self.sync(self.b)["packs"])
        self.assertEqual(("in", "done"), tuple(self.sync(self.a)["targets"][0][k] for k in ("mine", "result")))
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})
        self.assertEqual((False, 0, ""), tuple(self.sync(self.a)["targets"][0][k] for k in ("closed", "people", "mine")))

    def test_only_packs_the_phone_still_has_come_back(self):
        """手機沒說還留著的，取消後就不再列出來，也不會變成沒有內容的空包"""
        c = self.drawn()
        self.call("/target", self.b, {"at": 0, "keep": [self.a["id"], 5, "nobody"]})
        self.assertEqual(("open", ""), (self.state(self.a), self.state(c)))
        self.assertStatus(400, lambda: self.call("/target", self.b, {"at": 0, "keep": "all"}))

    def test_blocking_todays_owner_opens_the_draw_again(self):
        """抽中的人被封鎖（還沒響）：他的不能響，其他人可以重抽"""
        c = self.drawn()
        self.call("/permission", self.b, {"peer": c["id"], "allowed": False, "blocked": True})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((False, 1, "open", ""), (t["closed"], t["people"], t["mine"], t["winnerNick"]))
        self.assertTrue(self.draw(self.a)["first"])
        self.assertTrue(self.sync(self.a)["targets"][0]["iWon"])

    def test_blocking_todays_owner_also_lets_latecomers_in(self):
        """抽完才放的驚喜本來要等下一次；抽中的人被封鎖、要重抽了，就算進這一次"""
        c = self.drawn()
        self.assertEqual("late", self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK, message="後來的")})["state"])
        self.call("/permission", self.b, {"peer": c["id"], "allowed": False, "blocked": True})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((False, 1, "open"), (t["closed"], t["people"], t["mine"]))
        self.assertEqual(["後來的"], [p["payload"]["message"] for p in self.sync(self.b)["packs"]])

    def test_deleting_an_account_leaves_no_name_behind(self):
        """被抽中的朋友刪除帳號：還沒響就重新開放抽籤；他的暱稱和代號一個字都不留"""
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000})
        for who, nick in ((self.a, "要離開的人"), (c, "留下的人")):
            self.call("/pack", who, {"peer": self.b["id"], "payload": dict(self.PACK, nick=nick)})
        self.draw(self.a, c, nick="要離開的人")
        left = lambda: [w for w in (self.a["id"], "要離開的人") if w in "\n".join(self.relay.db.iterdump())]
        self.call("/delete", self.a, {})
        self.assertEqual([], left())
        t = self.sync(c)["targets"][0]
        self.assertEqual((False, "open", ""), (t["closed"], t["mine"], t["winnerNick"]))

    def test_deleting_an_account_also_clears_last_time(self):
        """上一次的結果還在，但不再寫是他叫的"""
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000})
        for who, nick in ((self.a, "要離開的人"), (c, "留下的人")):
            self.call("/pack", who, {"peer": self.b["id"], "payload": dict(self.PACK, nick=nick)})
        self.draw(self.a, c, nick="要離開的人")
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000})
        rung = self.sync(c)["targets"][0]
        self.call("/target", self.b, {"at": 90_000_000})
        self.call("/delete", self.a, {})
        self.assertNotIn("要離開的人", "\n".join(self.relay.db.iterdump()))
        self.assertNotIn(self.a["id"], "\n".join(self.relay.db.iterdump()))
        self.assertEqual(("done", ""), (self.sync(c)["finished"][0]["result"], self.sync(c)["finished"][0]["winnerNick"]))
        self.assertEqual("要離開的人", rung["winnerNick"])

    def test_removing_a_friend_ends_it_for_both(self):
        """移除好友：誰按都一樣，雙方的名單、起床時間、驚喜包和留言都沒有對方了；其他好友不受影響"""
        for who, other in (("a", "b"), ("b", "a")):
            self.setUp()
            me, peer = getattr(self, who), getattr(self, other)
            self.pair(); self.allow()
            self.call("/permission", self.a, {"peer": self.b["id"], "allowed": True})
            c = self.third()
            for x, y in ((self.a, self.b), (self.b, self.a)):
                self.call("/target", x, {"at": 2_000_000})
                self.call("/pack", y, {"peer": x["id"], "payload": dict(self.PACK, message=y["id"])})
                self.call("/note", y, {"peer": x["id"], "nick": "好友", "text": "留言給 " + x["id"]})
            self.assertEqual({"ok": True}, self.call("/unfriend", me, {"peer": peer["id"]}))
            self.assertEqual({"ok": True}, self.call("/unfriend", me, {"peer": peer["id"]}))      # 沒收到回答，再送一次也沒關係
            for x, y in ((self.a, self.b), (self.b, self.a)):
                s = self.sync(x)
                self.assertNotIn(y["id"], json.dumps(s))
                self.assertEqual(([], []), (s["packs"], s["notes"]))
                self.assertStatus(403, lambda: self.call("/pack", x, {"peer": y["id"], "payload": self.PACK}))
                self.assertStatus(403, lambda: self.call("/note", x, {"peer": y["id"], "nick": "好友", "text": "嗨"}))
                self.assertStatus(404, lambda: self.call("/permission", x, {"peer": y["id"], "allowed": True}))   # 之前按的、現在才送到
            self.assertEqual([c["id"]], [f["id"] for f in self.sync(self.b)["friends"]])

    def test_removing_todays_owner_opens_the_draw_again(self):
        """抽中的人被移除（還沒響）：他的不能響，其他人可以重抽。他自己走掉也一樣"""
        for leaves in (False, True):
            self.setUp()
            c = self.drawn()
            self.call("/unfriend", c if leaves else self.b, {"peer": (self.b if leaves else c)["id"]})
            t = self.sync(self.a)["targets"][0]
            self.assertEqual((False, 1, "open", ""), (t["closed"], t["people"], t["mine"], t["winnerNick"]))

    def test_removing_a_friend_after_waking_keeps_the_result_but_not_the_name(self):
        c = self.drawn()
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000})
        self.call("/unfriend", self.b, {"peer": c["id"]})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((True, "", "done"), (t["closed"], t["winnerNick"], t["result"]))
        self.assertNotIn(c["id"], "".join(str(r) for r in self.relay.db.execute("SELECT * FROM targets")))

    def test_someone_who_was_removed_needs_a_new_code_and_a_new_yes(self):
        self.pair(); self.allow()
        self.call("/unfriend", self.b, {"peer": self.a["id"]})
        self.assertEqual([], self.sync(self.a)["friends"])
        self.pair()
        self.assertEqual((False, False), tuple(self.sync(self.b)["friends"][0][k] for k in ("iAllow", "allowsMe")))
        self.assertStatus(403, lambda: self.call("/pack", self.a, {"peer": self.b["id"], "payload": self.PACK}))

    def test_blocking_during_quiet_hours_keeps_packs_for_next_time(self):
        """抽完後改成勿擾：抽中的人被封鎖時，其他人的驚喜一樣留到下一次，不能放回這一次"""
        c = self.drawn()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True, "quiet": True})
        self.call("/permission", self.b, {"peer": c["id"], "allowed": False, "blocked": True})
        self.assertEqual("waiting", self.state(self.a))

    def test_blocking_someone_else_keeps_the_result(self):
        c = self.drawn(winner=self.a)
        self.call("/permission", self.b, {"peer": c["id"], "allowed": False, "blocked": True})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((True, True, 1), (t["closed"], t["iWon"], t["people"]))

    def test_blocking_after_waking_keeps_the_record(self):
        c = self.drawn()
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000})
        self.call("/permission", self.b, {"peer": c["id"], "allowed": False, "blocked": True})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((True, "阿奇", "done"), (t["closed"], t["winnerNick"], t["result"]))

    def test_moving_the_same_alarm_keeps_the_draw(self):
        """抽完後本人把同一個鬧鐘改時間（睡前重算、換時區）：結果留著，朋友看到新時間"""
        self.pair(); self.allow()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a)
        self.call("/target", self.b, {"at": 2_300_000, "ready": True, "same": True})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((2_300_000, True, True, "小橙🍊"), (t["at"], t["closed"], t["iWon"], t["winnerNick"]))
        # 沒有 same：當成新的一晚，重新開放
        self.call("/target", self.b, {"at": 2_600_000, "ready": True})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((2_600_000, False, ""), (t["at"], t["closed"], t["mine"]))

    def test_result_stays_visible_after_the_next_time_is_set(self):
        """起床後馬上換成下一個起床時間：參加的朋友還是看得到上一次的主人和結果，沒參加的看不到"""
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a)
        self.call("/snooze", self.b, {"n": 1})
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000})
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})
        res = self.sync(self.a)
        self.assertEqual([{"owner": self.b["id"], "at": 2_000_000, "winnerNick": "小橙🍊", "iWon": True, "snoozed": 1, "result": "done", "reply": ""}],
                         res["finished"])
        self.assertEqual((90_000_000, False, ""), (res["targets"][0]["at"], res["targets"][0]["closed"], res["targets"][0]["result"]))
        self.assertEqual([], self.sync(c)["finished"])
        # 結果比新時間晚到也補得上
        self.call("/woke", self.b, {"state": "stopped", "at": 2_000_000})
        self.assertEqual("stopped", self.sync(self.a)["finished"][0]["result"])
        # 撤回同意後看不到
        self.allow(False)
        self.assertEqual([], self.sync(self.a)["finished"])

    def test_unused_packs_do_not_stay_on_the_server_forever(self):
        """朋友的錄音不能一直留著：起床時間過 7 天沒抽就刪；對方一直沒設時間的，最多留 30 天"""
        self.pair(); self.allow()
        left = lambda: self.relay.db.execute("SELECT count(*) FROM packs").fetchone()[0]
        pack = {"peer": self.b["id"], "payload": dict(self.PACK, tone="rec:mine", audio="QUJD")}
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, pack)
        self.now += 6 * 86400
        self.sync(self.b)
        self.assertEqual(1, left())
        self.now += 2 * 86400
        self.sync(self.b)
        self.assertEqual(0, left())
        # 對方還沒設起床時間：先放著等他，但不會永遠留著
        self.call("/pack", self.a, pack)
        self.now += 29 * 86400
        self.sync(self.b)
        self.assertEqual(1, left())
        self.now += 2 * 86400
        self.sync(self.b)
        self.assertEqual(0, left())

    def test_reply_after_waking_reaches_only_those_who_joined(self):
        """起床後回一句話：有參加抽籤的朋友看得到，沒參加的看不到；沒起床不能寫，寫了不能改，晚寫也不會算到下一晚"""
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a)
        with self.assertRaises(r.Error) as e:
            self.call("/woke", self.b, {"state": "stopped", "at": 2_000_000, "reply": "還沒醒"})
        self.assertEqual(403, e.exception.status)
        with self.assertRaises(r.Error):
            self.call("/woke", self.b, {"state": "done", "at": 2_000_000, "reply": "長" * 61})
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000, "reply": "謝謝你！"})
        self.assertEqual("謝謝你！", self.sync(self.a)["targets"][0]["reply"])
        self.assertTrue(all(t["reply"] == "" for t in self.sync(c)["targets"]))
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000, "reply": "改一下"})
        self.assertEqual("謝謝你！", self.sync(self.a)["targets"][0]["reply"])
        # 換成下一晚：那句話跟著上一次的結果走，新的一晚是空的
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})
        res = self.sync(self.a)
        self.assertEqual(("謝謝你！", ""), (res["finished"][0]["reply"], res["targets"][0]["reply"]))
        # 下一晚也收單了，這時才補送上一次的結果：不能讓朋友以為這一晚已經起床
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a, at=90_000_000)
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000, "reply": "晚到的"})
        self.assertEqual(("", ""), (self.sync(self.a)["targets"][0]["result"], self.sync(self.a)["targets"][0]["reply"]))

    def test_quiet_hours_keep_packs_for_next_time(self):
        """起床時間落在本人的勿擾時段：驚喜包不算這一次，朋友看得到原因；離開勿擾就放回來"""
        self.pair(); self.allow()
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.call("/target", self.b, {"at": 2_000_000, "ready": True, "quiet": True})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((True, 0, "waiting"), (t["quiet"], t["people"], t["mine"]))
        self.assertEqual("quiet", self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})["state"])
        self.call("/target", self.b, {"at": 2_000_000, "ready": True, "quiet": False})
        t = self.sync(self.a)["targets"][0]
        self.assertEqual((False, 1, "open"), (t["quiet"], t["people"], t["mine"]))

    def test_stats_need_the_owner_to_share(self):
        """統計摘要：本人同意才上傳、才給那位好友看；關掉或封鎖就看不到，伺服器也不留"""
        self.pair(); self.allow()
        data = {"rate": 80, "avg": 425, "snoozes": 3, "streak": 4, "total": 10}
        self.assertStatus(403, lambda: self.call("/stats", self.b, {"data": data}))          # 還沒同意分享
        self.call("/share", self.b, {"peer": self.a["id"], "stats": True})
        self.assertStatus(400, lambda: self.call("/stats", self.b, {"data": {"rate": 80, "name": "x"}}))   # 不收別的欄位
        self.assertStatus(400, lambda: self.call("/stats", self.b, {"data": {"rate": 101}}))
        self.call("/stats", self.b, {"data": data})
        friend = self.sync(self.a)["friends"][0]
        self.assertEqual(data, friend["stats"])
        self.assertFalse(friend["iShare"])                                               # 我沒有分享給他
        self.assertIsNone(self.sync(self.b)["friends"][0]["stats"])
        self.assertTrue(self.sync(self.b)["friends"][0]["iShare"])
        # 第三個人（沒被指定）看不到
        c = self.call("/register", None, {"name": "丙"})
        self.call("/pair", c, {"code": self.call("/code", self.b)["code"]})
        self.assertIsNone(self.sync(c)["friends"][0]["stats"])
        # 關掉：看不到，伺服器也刪掉
        self.call("/share", self.b, {"peer": self.a["id"], "stats": False})
        self.assertIsNone(self.sync(self.a)["friends"][0]["stats"])
        self.assertEqual(0, self.relay.db.execute("SELECT count(*) FROM stats").fetchone()[0])
        # 封鎖：分享一起關掉
        self.call("/share", self.b, {"peer": self.a["id"], "stats": True})
        self.call("/stats", self.b, {"data": data})
        self.call("/permission", self.b, {"peer": self.a["id"], "allowed": False, "blocked": True})
        self.assertIsNone(self.sync(self.a)["friends"][0]["stats"])

    def test_draw_rejects_stranger_and_changed_time(self):
        self.pair(); self.allow()
        self.call("/target", self.b, {"at": 2_000_000})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.assertStatus(409, lambda: self.draw(self.a, at=2_100_000))
        self.assertStatus(400, lambda: self.draw({"id": "nobody"}, had={"nobody": 1_000_000}))
        # 伺服器上有、但手機還沒算進去的那一包（晚一步）：不算參加，留到下一次
        c = self.third()
        self.call("/pack", c, {"peer": self.b["id"], "payload": {**self.PACK, "nick": "阿奇"}})
        self.draw(self.a)
        self.assertEqual(("", "waiting"), (self.sync(c)["targets"][0]["winnerNick"], self.sync(c)["targets"][0]["mine"]))

    # ---- 手機沒有網路時自己抽好，之後才連上 ----

    def offline_draw(self):
        """a 和 c 的驚喜包 b 的手機都收下了，接著 b 沒有網路。回傳 c 和手機裡有的那兩包"""
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.call("/pack", c, {"peer": self.b["id"], "payload": {**self.PACK, "nick": "阿奇"}})
        had = self.packs()
        self.call("/ack", self.b, {"packs": [{"from": k, "ver": v} for k, v in had.items()]})
        self.now += 60
        return c, had

    def test_taking_it_back_after_the_phone_drew_does_not_block_the_result(self):
        """手機抽完才收回：那一次照算，參加的人都看得到結果，明天重新開始"""
        c, had = self.offline_draw()
        self.call("/unpack", self.a, {"peer": self.b["id"]})
        self.assertTrue(self.draw(self.a, c, had=had)["first"])
        self.assertEqual([(True, "小橙🍊", True), (True, "小橙🍊", False)],
                         [(t["closed"], t["winnerNick"], t["iWon"]) for t in (self.sync(w)["targets"][0] for w in (self.a, c))])
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000})
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})
        for who in (self.a, c):
            res = self.sync(who)
            self.assertEqual(("done", "", False), (res["finished"][0]["result"], res["targets"][0]["mine"], res["targets"][0]["ready"]))

    def test_a_newer_pack_sent_after_the_phone_drew_waits_for_next_time(self):
        """手機抽的是舊的那一包；抽完才送來的新的那一包沒有用到，要留到下一次"""
        c, had = self.offline_draw()
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK, nick="小橙二號", message="明天也要早起")})
        self.call("/ack", self.b, {"packs": [{"from": k, "ver": v} for k, v in self.packs().items()]})   # 連上網先收下新的，才回報抽籤
        self.draw(self.a, c, had=had)
        self.assertEqual(("waiting", "in"), (self.state(self.a), self.state(c)))
        self.assertEqual("小橙🍊", self.sync(c)["targets"][0]["winnerNick"])      # 抽中的是舊的那一包，寫當時的暱稱
        self.call("/woke", self.b, {"state": "done", "at": 2_000_000})
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})
        self.assertEqual(["明天也要早起"], [p["payload"]["message"] for p in self.sync(self.b)["packs"]])
        self.assertEqual(("open", ""), (self.state(self.a), self.state(c)))

    def test_a_night_that_moved_and_rang_offline_is_told_the_next_morning(self):
        """整晚沒有網路：改了時間、抽籤、響鈴、起床都在手機裡做完。早上連上，朋友一樣看得到結果，用過的驚喜包不會又算到明天"""
        c, had = self.offline_draw()
        moved = 1_700_000
        self.assertStatus(409, lambda: self.draw(self.a, c, at=moved, had=had))      # 還沒到的時間要先公布，不能這樣改
        self.now = 1_900
        self.assertTrue(self.draw(self.a, c, at=moved, had=had)["first"])
        self.call("/woke", self.b, {"state": "done", "at": moved, "reply": "謝謝"})
        self.call("/target", self.b, {"at": 0})
        for who, won in ((self.a, True), (c, False)):
            res = self.sync(who)
            self.assertEqual(([], []), (res["targets"], res["early"]))
            self.assertEqual([(moved, "小橙🍊", won, "done", "謝謝")], [(f["at"], f["winnerNick"], f["iWon"], f["result"], f["reply"]) for f in res["finished"]])
        # 已經排了明天的，同一份回報又送來一次（上次沒收到回應）：不能把明天的蓋掉
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})
        self.assertFalse(self.draw(self.a, c, at=moved, had=had)["first"])
        self.assertEqual((90_000_000, False), tuple(self.sync(c)["targets"][0][k] for k in ("at", "closed")))

    def test_time_change_before_draw_keeps_packs(self):
        self.pair(); self.allow()
        self.call("/target", self.b, {"at": 2_000_000})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.call("/target", self.b, {"at": 2_600_000})           # 睡前重算，時間變了
        self.assertEqual(2_600_000, self.sync(self.a)["targets"][0]["at"])
        self.assertEqual(1, len(self.sync(self.b)["packs"]))
        self.call("/target", self.b, {"at": 0})                   # 取消
        self.assertEqual([], self.sync(self.a)["targets"])
        self.assertEqual([{"owner": self.b["id"]}], self.sync(self.a)["early"])

    def test_last_nights_snoozes_do_not_count_for_tonight(self):
        """昨天沒有朋友參加、又貪睡過：次數不能算到今天頭上，不然朋友前一晚就收到假的「貪睡了第 1 次」"""
        self.pair(); self.allow()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/snooze", self.b, {"n": 1, "at": 2_000_000})
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})   # 起床後換成下一次的時間
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a, at=90_000_000)
        snoozed = lambda: self.sync(self.a)["targets"][0]["snoozed"]
        self.assertEqual(0, snoozed())
        self.call("/snooze", self.b, {"n": 1, "at": 90_000_000})
        self.assertEqual(1, snoozed())

    def test_a_late_snooze_report_only_changes_its_own_night(self):
        self.pair(); self.allow()
        self.call("/target", self.b, {"at": 90_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a, at=90_000_000)
        self.call("/snooze", self.b, {"n": 2, "at": 2_000_000})           # 上一次的，現在才送到
        self.assertEqual(0, self.sync(self.a)["targets"][0]["snoozed"])

    def test_the_snooze_count_stays_when_only_a_setting_changes(self):
        """同一次的時間沒變，只是重送設定：貪睡次數留著"""
        self.pair(); self.allow()
        self.call("/target", self.b, {"at": 2_000_000, "ready": True})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a)
        self.call("/snooze", self.b, {"n": 1, "at": 2_000_000})
        self.call("/target", self.b, {"at": 2_000_000, "ready": True, "maxLevel": "EASY", "same": True})
        self.assertEqual(1, self.sync(self.a)["targets"][0]["snoozed"])

    def test_snooze_result_and_notes_reach_participants_only(self):
        self.pair(); self.allow()
        c = self.third()
        self.call("/target", self.b, {"at": 2_000_000})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.draw(self.a)
        self.call("/snooze", self.b, {"n": 2})
        self.call("/woke", self.b, {"state": "done"})
        self.assertEqual((2, "done"), (self.sync(self.a)["targets"][0]["snoozed"], self.sync(self.a)["targets"][0]["result"]))
        self.assertEqual((0, ""), (self.sync(c)["targets"][0]["snoozed"], self.sync(c)["targets"][0]["result"]))   # 沒參加的看不到
        self.assertStatus(400, lambda: self.call("/snooze", self.b, {"n": 9}))
        # 留言：送到、收下後刪除；沒同意的人不能留
        self.call("/note", self.a, {"peer": self.b["id"], "nick": "小橙🍊", "text": "快起來"})
        notes = self.sync(self.b)["notes"]
        self.assertEqual(("小橙🍊", "快起來"), (notes[0]["nick"], notes[0]["text"]))
        self.call("/ack", self.b, {"notes": [notes[0]["id"]]})
        self.assertEqual([], self.sync(self.b)["notes"])
        self.assertStatus(400, lambda: self.call("/note", self.a, {"peer": self.b["id"], "nick": "小橙"}))
        d = self.call("/register", None, {"name": "路人"})
        self.assertStatus(403, lambda: self.call("/note", d, {"peer": self.b["id"], "nick": "路人", "text": "嗨"}))
        for _ in range(r.MAX_NOTES):
            self.call("/note", self.a, {"peer": self.b["id"], "nick": "小橙", "sticker": "sun"})
        self.assertStatus(429, lambda: self.call("/note", self.a, {"peer": self.b["id"], "nick": "小橙", "sticker": "sun"}))

    def test_a_note_says_which_wake_time_it_was_written_for(self):
        """手機可能起床後才連上網路：要分得出留言是寫給今天的，不是明天的"""
        self.pair(); self.allow()
        at = int((self.now + 3600) * 1000)
        target = {"at": at, "wall": "2027-01-05T07:00", "tz": "Asia/Taipei", "ready": True}
        self.call("/target", self.b, target)
        self.call("/note", self.a, {"peer": self.b["id"], "nick": "小橙", "text": "快起來"})
        wakes = lambda: [n["wake"] for n in self.call("/sync", self.b, method="GET")["notes"]]
        self.assertEqual([at], wakes())
        # 同一個鬧鐘改時間：留言跟著走
        self.call("/target", self.b, {**target, "at": at + 600_000, "same": True})
        self.assertEqual([at + 600_000], wakes())
        # 換成明天之後才寫的，是寫給明天的；前一則還是今天的
        self.now += 7200
        tomorrow = at + 86_400_000
        self.call("/target", self.b, {"at": 0})
        self.call("/target", self.b, {**target, "at": tomorrow})
        self.call("/note", self.a, {"peer": self.b["id"], "nick": "小橙", "text": "明天也要早起"})
        self.assertEqual([at + 600_000, tomorrow], wakes())

    def test_revoking_consent_removes_packs_and_hides_time(self):
        self.pair(); self.allow()
        self.call("/target", self.b, {"at": 2_000_000})
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.call("/note", self.a, {"peer": self.b["id"], "nick": "小橙", "text": "嗨"})
        self.allow(False)
        mine = self.sync(self.b)
        self.assertEqual(([], []), (mine["packs"], mine["notes"]))
        self.assertEqual([], self.sync(self.a)["targets"])
        self.allow(True, blocked=False)
        self.call("/pack", self.a, {"peer": self.b["id"], "payload": dict(self.PACK)})
        self.call("/delete", self.b)
        self.assertEqual(([], []), (self.sync(self.a)["targets"], self.sync(self.a)["early"]))


if __name__ == "__main__":
    unittest.main()
