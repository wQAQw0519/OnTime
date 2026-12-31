package com.example.myapplicationproject

import com.example.myapplicationproject.remote.*
import org.junit.Assert.*
import org.junit.Test

/**
 * 正式伺服器只放資料，不會算；原本 relay.py 在伺服器上算的，改在被叫的人的手機裡算（CloudBook）。
 * 這裡的情境和 relay/test_relay.py 是同一批：小葵被叫，小橙（A）和阿奇（C）放驚喜包。看的都是「朋友那邊的畫面」。
 */
class CloudBookTest {
    private val a = "A"; private val c = "C"
    private val night = 2_000_000L; private val tomorrow = 90_000_000L
    private var now = 1_000_000L
    /** 小葵的信箱裡現在有哪些驚喜包：朋友 → 版本、要不要提醒 */
    private val mail = LinkedHashMap<String, Pair<Long, Boolean>>()
    /** 兩位朋友自己記得送出的是哪一版 */
    private val sent = HashMap<String, Long>()
    private var ver = 100L
    private var b = CloudBook(links = mapOf(a to CloudLink("小橙", allow = true), c to CloudLink("阿奇", allow = true)))

    private fun sync() { b = b.meet(b.links).arrived(mail) }
    private fun send(who: String, remind: Boolean = false) = (++ver).also { mail[who] = it to remind; sent[who] = it }
    private fun withdraw(who: String) { mail.remove(who); sent.remove(who); sync() }
    /** 小葵的手機收下信箱裡全部的驚喜包 */
    private fun receive() { sync(); b = b.got(mail.mapValues { it.value.first }) }
    private fun target(at: Long, ready: Boolean = true, quiet: Boolean = false, keep: Set<String> = emptySet(), same: Boolean = false, level: String = "HARD", voice: Boolean = true) {
        b = b.target(CloudRound(at, ready = ready, quiet = quiet, maxLevel = level, voice = voice), keep, same)
    }
    private fun draw(winner: String, vararg others: String, at: Long = night, nick: String = "小橙", had: Map<String, Long> = mail.mapValues { it.value.first }): Triple<String, String, Boolean> =
        b.draw(at, (others.toList() + winner).associateWith { had.getValue(it) }, winner, nick, now).let { b = it.first; it.second }
    private fun woke(state: String = "done", at: Long? = night, reply: String = "") { b = b.woke(state, at, reply) }
    /** 這位朋友的手機看到的 */
    private fun seen(who: String): FriendSees = FriendSees(b.shown(who), sent[who] ?: 0)
    private fun refused(code: Int, f: () -> Unit) = try { f(); fail("應該不行") } catch (e: Refused) { assertEquals(code, e.code) }

    /** 兩位都放了、手機收下並抽完（抽中 winner） */
    private fun drawn(winner: String = c) {
        target(night); send(a); send(c); receive()
        draw(winner, if (winner == a) c else a, nick = if (winner == a) "小橙" else "阿奇")
    }

    @Test fun aFriendSeesTheTimeOnlyAfterISayYes() {
        b = CloudBook(tz = "Asia/Tokyo", links = mapOf(a to CloudLink("小橙")))
        target(night)
        assertEquals(mapOf("allow" to false), b.shown(a))
        assertNull(seen(a).target)
        b = b.permission(a, true, false)
        assertEquals("Asia/Tokyo", b.shown(a)["tz"])
        assertEquals(night, seen(a).target!!["at"])
        b = b.permission(a, true, true)                 // 封鎖比同意大
        assertEquals(mapOf("allow" to false), b.shown(a))
        refused(404) { b.permission("nobody", true, false) }
    }

    @Test fun aFriendSeesTheTimeAndOnlyTheirOwnSurprise() {
        target(night, level = "NORMAL", voice = false)
        send(a)
        // 小葵的手機還沒連上：小橙自己的畫面先寫「等待對方手機收到」，人數也先算自己
        assertEquals(listOf("open", 1, false), seen(a).target!!.let { listOf(it["mine"], it["people"], it["ready"]) })
        send(c); sync()
        val t = seen(a).target!!
        assertEquals(listOf(night, false, 2, "open", false, "NORMAL", false), listOf("at", "closed", "people", "mine", "ready", "maxLevel", "voice").map { t[it] })
        receive()
        assertEquals(true, seen(a).target!!["ready"])
        assertFalse(b.shown(a).toString().contains("阿奇"))   // 看不到還有誰放
    }

    @Test fun drawingOnceClosesAndALatePackWaits() {
        target(night); send(a); send(c); receive()
        assertEquals(Triple(c, "阿奇", true), draw(c, a, nick = "阿奇"))
        assertEquals(Triple(c, "阿奇", false), draw(a, c))    // 再回報一次（換人）：結果不變
        assertEquals(listOf("阿奇", false, true, "in"), seen(a).target!!.let { listOf(it["winnerNick"], it["iWon"], it["closed"], it["mine"]) })
        assertEquals(listOf("阿奇", true), seen(c).target!!.let { listOf(it["winnerNick"], it["iWon"]) })
        // 收單後才放：留到下一次
        send(a); sync()
        assertEquals("waiting", b.offers[a]!!.state)
        target(tomorrow); sync()
        assertEquals(listOf(a), b.offers.keys.toList())       // 用過的那一包還在信箱裡，也不會再算一次
        assertEquals(listOf(tomorrow, false, "open"), seen(a).target!!.let { listOf(it["at"], it["closed"], it["mine"]) })
        assertEquals("", seen(c).target!!["mine"])
    }

    @Test fun cancellingBeforeItRingsBringsThePacksBack() {
        drawn()
        target(0, keep = setOf(a, c))
        for (who in listOf(a, c)) assertEquals(listOf(null, null, true), seen(who).let { listOf(it.target, it.finished, it.early) })
        assertEquals(listOf("open", "open"), b.offers.values.map { it.state })
        target(3_000_000)
        assertEquals(listOf(false, 2, "open", true), seen(c).target!!.let { t -> listOf("closed", "people", "mine", "ready").map { t[it] } })
        assertTrue(draw(a, c, at = 3_000_000).third)
        assertEquals("小橙", seen(c).target!!["winnerNick"])
    }

    @Test fun cancelledAndSetAgainAtTheSameTimeIsANewDraw() {
        drawn()
        target(night, keep = setOf(a, c))
        assertEquals(listOf(night, false, "", "open"), seen(a).target!!.let { t -> listOf("at", "closed", "winnerNick", "mine").map { t[it] } })
        assertTrue(draw(a, c).third)
    }

    @Test fun packsThatRangDoNotComeBack() {
        drawn(); woke(); sync()
        assertTrue(b.offers.isEmpty())
        assertEquals(listOf("in", "done"), seen(a).target!!.let { listOf(it["mine"], it["result"]) })
        target(tomorrow); sync()
        assertEquals(listOf(false, 0, ""), seen(a).target!!.let { listOf(it["closed"], it["people"], it["mine"]) })
    }

    @Test fun onlyPacksThePhoneStillHasComeBack() {
        drawn()
        target(0, keep = setOf(a, "nobody")); sync()
        assertEquals(listOf("open", null), listOf(b.offers[a]?.state, b.offers[c]?.state))
        assertEquals(listOf(true, false), listOf(seen(a).early, seen(c).early))
    }

    @Test fun blockingTonightsOwnerOpensTheDrawAgain() {
        drawn()
        send(a); sync()                                       // 抽完才換的，本來要等下一次
        b = b.permission(c, false, true)
        assertEquals(listOf(false, 1, "open", ""), seen(a).target!!.let { t -> listOf("closed", "people", "mine", "winnerNick").map { t[it] } })
        assertTrue(draw(a).third)
        assertEquals(true, seen(a).target!!["iWon"])
    }

    @Test fun blockingTonightsOwnerDuringQuietHoursKeepsTheOthersForNextTime() {
        drawn()
        target(night, quiet = true, same = true)
        b = b.permission(c, false, true)
        assertEquals("waiting", b.offers[a]!!.state)
    }

    @Test fun blockingSomeoneElseKeepsTheResult() {
        drawn(winner = a)
        b = b.permission(c, false, true)
        assertEquals(listOf(true, true, 1), seen(a).target!!.let { listOf(it["closed"], it["iWon"], it["people"]) })
    }

    @Test fun blockingAfterWakingKeepsTheRecord() {
        drawn(); woke()
        b = b.permission(c, false, true)
        assertEquals(listOf(true, "阿奇", "done"), seen(a).target!!.let { listOf(it["closed"], it["winnerNick"], it["result"]) })
    }

    @Test fun aFriendWhoLeftIsNamedNowhere() {
        drawn()                                               // 抽中阿奇，還沒響，阿奇刪除帳號
        mail.remove(c); b = b.meet(b.links - c).arrived(mail)
        assertEquals(listOf(false, "open", ""), seen(a).target!!.let { listOf(it["closed"], it["mine"], it["winnerNick"]) })
        assertFalse(b.save().toString().contains("阿奇"))
        // 已經響過的：結果還在，但不再寫是阿奇叫的
        b = CloudBook(links = mapOf(a to CloudLink("小橙", allow = true), c to CloudLink("阿奇", allow = true)))
        drawn(); woke(); target(tomorrow); draw(a.also { send(a); receive() }, at = tomorrow)
        b = b.meet(b.links - c)
        assertEquals(listOf("done", ""), seen(a).finished!!.let { listOf(it["result"], it["winnerNick"]) })
        assertFalse(b.save().toString().contains("阿奇") || b.save().toString().contains("[C"))
    }

    /** 伺服器照代號排，不是照配對的先後。順序一變，朋友的頭像顏色就跟著換 */
    /** 移除好友：名單、驚喜包都沒有他了。還沒響、抽中的是他就讓其他人重抽 */
    @Test fun removingTonightsOwnerOpensTheDrawAgain() {
        drawn(winner = c)
        b = b.without(c)
        assertEquals(setOf(a), b.links.keys)
        assertEquals(listOf(false, "open", ""), seen(a).target!!.let { listOf(it["closed"], it["mine"], it["winnerNick"]) })
        assertFalse(c in b.save().toString())
        assertEquals("再移除一次也沒關係", b, b.without(c))
    }
    /** 已經響過的是紀錄：結果留著，但不再寫是他 */
    @Test fun removingAFriendAfterWakingKeepsTheResultButNotTheName() {
        drawn(winner = c)
        woke()
        b = b.without(c)
        assertEquals(listOf(true, "done", ""), seen(a).target!!.let { listOf(it["closed"], it["result"], it["winnerNick"]) })
        assertFalse(c in b.save().toString() || "阿奇" in b.save().toString())
    }

    /** 移除後馬上又加回來，我的手機中間沒連過線：名單上還是同一個人，但之前同意給他看的不算了，要重新問我 */
    @Test fun someoneWhoWasAddedBackNeedsANewYes() {
        fun added(code: String, allow: Boolean = false) = b.links + (a to CloudLink("小橙", allow = allow, code = code))
        b = b.meet(added("AAAA2222")).share(a, true)
        b = b.meet(added("AAAA2222"))
        assertTrue("還是同一次加的", b.links[a]!!.share)
        b = b.meet(added("", allow = true))                 // 我按過同意，信箱裡那一行就不再寫是哪一組
        assertTrue(b.links[a]!!.share)
        assertTrue(CloudBook.load(b.save()).meet(added("AAAA2222")).links[a]!!.share)
        b = b.meet(added("BBBB3333"))
        assertFalse("重新加的", b.links[a]!!.share)
        assertEquals("先後不變", listOf(a, c), b.links.keys.toList())
    }

    @Test fun friendsKeepTheOrderTheyWereAdded() {
        b = CloudBook(links = mapOf("Z" to CloudLink("小橙", allow = true, share = true)))
        b = b.meet(mapOf("B" to CloudLink("阿奇"), "Z" to CloudLink("小橙", allow = true)))
        assertEquals(listOf("Z", "B"), b.links.keys.toList())
        b = b.meet(mapOf("A" to CloudLink("阿樂"), "B" to CloudLink("阿奇"), "Z" to CloudLink("小橙", allow = true)))
        assertEquals(listOf("Z", "B", "A"), b.links.keys.toList())
        assertEquals(listOf(true, false, false), b.links.values.map { it.share })
    }

    @Test fun movingTheSameAlarmKeepsTheDraw() {
        target(night); send(a); receive(); draw(a)
        target(2_300_000, same = true)
        assertEquals(listOf(2_300_000L, true, true, "小橙"), seen(a).target!!.let { t -> listOf("at", "closed", "iWon", "winnerNick").map { t[it] } })
        target(2_600_000)                                     // 沒有 same：當成新的一晚
        assertEquals(listOf(2_600_000L, false, ""), seen(a).target!!.let { t -> listOf("at", "closed", "mine").map { t[it] } })
    }

    @Test fun theResultStaysVisibleAfterTheNextTimeIsSet() {
        target(night); send(a); receive(); draw(a)
        b = b.snooze(1, null); woke(); target(tomorrow)
        assertEquals(mapOf("at" to night, "winnerNick" to "小橙", "iWon" to true, "snoozed" to 1, "result" to "done", "reply" to ""), seen(a).finished)
        assertEquals(listOf(tomorrow, false, ""), seen(a).target!!.let { t -> listOf("at", "closed", "result").map { t[it] } })
        assertNull(seen(c).finished)                          // 沒參加的看不到
        woke("stopped")                                       // 結果比新時間晚到也補得上
        assertEquals("stopped", seen(a).finished!!["result"])
        b = b.permission(a, false, false)
        assertNull(seen(a).finished)
    }

    @Test fun aReplyNeedsWakingUpAndIsWrittenOnce() {
        target(night); send(a); receive(); draw(a)
        refused(403) { woke("stopped", reply = "還沒醒") }
        woke(reply = "謝謝你！")
        assertEquals("謝謝你！", seen(a).target!!["reply"])
        assertEquals("", seen(c).target!!["reply"])
        woke(reply = "改一下")
        assertEquals("謝謝你！", seen(a).target!!["reply"])
        target(tomorrow)
        assertEquals(listOf("謝謝你！", ""), listOf(seen(a).finished!!["reply"], seen(a).target!!["reply"]))
        send(a); receive(); draw(a, at = tomorrow)
        woke(reply = "晚到的")                                 // 下一晚也收單了，才補送上一次的：不能算到這一晚
        assertEquals(listOf("", ""), seen(a).target!!.let { listOf(it["result"], it["reply"]) })
    }

    @Test fun quietHoursKeepPacksForNextTime() {
        send(a); sync()
        target(night, quiet = true)
        assertEquals(listOf(true, 0, "waiting"), seen(a).target!!.let { listOf(it["quiet"], it["people"], it["mine"]) })
        send(c)                                               // 小葵的手機還沒連上，阿奇自己也知道要等下一次
        assertEquals("waiting", seen(c).target!!["mine"])
        sync()
        assertEquals("waiting", b.offers[c]!!.state)
        target(night)
        assertEquals(listOf(false, 2, "open"), seen(a).target!!.let { listOf(it["quiet"], it["people"], it["mine"]) })
    }

    @Test fun statsNeedMyConsentForEachFriend() {
        val data = mapOf("rate" to 80L, "avg" to 425L)
        refused(403) { b.stats(data) }
        b = b.share(a, true).stats(data)
        assertEquals(data, b.shown(a)["stats"])
        assertNull(b.shown(c)["stats"])
        assertTrue(b.share(a, false).let { it.shown(a)["stats"] == null && it.stats.isEmpty() })
        b = b.permission(a, false, false)                     // 不讓他叫，還是可以讓他看統計
        assertEquals(data, b.shown(a)["stats"])
        b = b.permission(a, false, true)                      // 封鎖就一起關掉
        assertNull(b.shown(a)["stats"])
        refused(403) { b.share(a, true) }
        refused(404) { b.share("nobody", true) }
        assertTrue(b.meet(b.links).links[a]!!.block)
    }

    @Test fun drawingRejectsAStrangerAndAChangedTime() {
        target(night); send(a); receive()
        refused(409) { draw(a, at = 2_100_000) }
        refused(400) { draw("nobody", had = mapOf("nobody" to 5L)) }
        send(c); sync()                                       // 信箱裡有、但手機還沒算進去的那一包：留到下一次
        draw(a)
        assertEquals(listOf("", "waiting"), seen(c).target!!.let { listOf(it["winnerNick"], it["mine"]) })
    }

    @Test fun takingItBackAfterThePhoneDrewDoesNotChangeTheResult() {
        target(night); send(a); send(c); receive()
        val had = mail.mapValues { it.value.first }
        withdraw(a)
        assertTrue(draw(a, c, had = had).third)
        assertEquals(listOf(true, true), listOf(seen(a).target!!["iWon"], seen(c).target!!["closed"]))
        woke(); target(tomorrow); sync()
        for (who in listOf(a, c)) assertEquals(listOf("done", "", false), listOf(seen(who).finished!!["result"], seen(who).target!!["mine"], seen(who).target!!["ready"]))
    }

    @Test fun aNewerPackSentAfterThePhoneDrewWaitsForNextTime() {
        target(night); send(a); send(c); receive()
        val had = mail.mapValues { it.value.first }
        send(a); receive()                                    // 連上網先收下新的，才回報抽籤
        draw(a, c, had = had)
        assertEquals(listOf("waiting", "in"), listOf(b.offers[a]!!.state, b.offers[c]!!.state))
        woke(); target(tomorrow); sync()
        assertEquals(listOf("open", ""), listOf(seen(a).target!!["mine"], seen(c).target!!["mine"]))
        assertEquals(true, seen(a).target!!["ready"])         // 內容早就在手機裡了
    }

    @Test fun aNightThatMovedAndRangOfflineIsToldTheNextMorning() {
        target(night); send(a); send(c); receive()
        val moved = 1_700_000L; val had = mail.mapValues { it.value.first }
        refused(409) { draw(a, c, at = moved, had = had) }    // 還沒到的時間要先公布，不能這樣改
        now = 1_900_000
        assertTrue(draw(a, c, at = moved, had = had).third)
        woke(at = moved, reply = "謝謝"); target(0); sync()
        for ((who, won) in listOf(a to true, c to false)) {
            assertEquals(listOf(null, false), listOf(seen(who).target, seen(who).early))
            assertEquals(listOf(moved, "小橙", won, "done", "謝謝"), seen(who).finished!!.let { f -> listOf("at", "winnerNick", "iWon", "result", "reply").map { f[it] } })
        }
        target(tomorrow)
        assertFalse(draw(a, c, at = moved, had = had).third)  // 同一份回報又送來一次：不能把明天的蓋掉
        assertEquals(listOf(tomorrow, false), seen(c).target!!.let { listOf(it["at"], it["closed"]) })
    }

    @Test fun changingTheTimeBeforeTheDrawKeepsPacks() {
        target(night); send(a); sync(); target(2_600_000)
        assertEquals(listOf<Any?>(2_600_000L, 1), seen(a).target!!.let { listOf(it["at"], it["people"]) })
        target(0)
        assertEquals(listOf(null, true), listOf(seen(a).target, seen(a).early))
    }

    @Test fun lastNightsSnoozesDoNotCountForTonight() {
        target(night); b = b.snooze(1, night); target(tomorrow); send(a); receive(); draw(a, at = tomorrow)
        assertEquals(0, seen(a).target!!["snoozed"])
        b = b.snooze(2, night)                                // 上一次的，現在才送到
        assertEquals(0, seen(a).target!!["snoozed"])
        b = b.snooze(1, tomorrow)
        assertEquals(1, seen(a).target!!["snoozed"])
        target(tomorrow, same = true, level = "EASY")         // 只是重送設定：次數留著
        assertEquals(1, seen(a).target!!["snoozed"])
    }

    @Test fun aNoteFollowsTheNightItWasWrittenFor() {
        target(night); send(a); receive(); draw(a)
        target(2_300_000, same = true); target(2_400_000, same = true)
        assertEquals(listOf(2_400_000L, 2_400_000L, 2_400_000L, 5L, 0L), listOf(night, 2_300_000L, 2_400_000L, 5L, 0L).map { b.wake(it) })
        woke(at = 2_400_000); target(tomorrow)                // 換成明天了：寫給今天的還是今天的
        assertEquals(listOf(2_400_000L, tomorrow), listOf(night, tomorrow).map { b.wake(it) })
    }

    @Test fun takingBackPermissionRemovesTheSurprise() {
        target(night); send(a); receive()
        val gone = mail.getValue(a).first
        b = b.permission(a, false, false)
        assertEquals(mapOf("allow" to false), b.shown(a))
        assertEquals(listOf(null, false), listOf(seen(a).target, seen(a).early))
        b = b.permission(a, true, false)                      // 又同意了：之前那一包已經刪掉，不能還寫「等待對方手機收到」
        assertEquals("", FriendSees(b.shown(a), gone).target!!["mine"])
        assertEquals(0, seen(a).target!!["people"])
    }

    @Test fun oldPacksAndResultsDoNotStayForever() {
        val day = 86_400_000L
        now = 400 * day; ver = now
        target(now + 1000); send(a); receive()
        assertEquals(1, b.tidy(now + 6 * day).offers.size)
        assertEquals(CloudBook(), b.tidy(now + 8 * day).copy(links = emptyMap(), used = emptyMap()))
        draw(a, at = now + 1000); woke(at = now + 1000); target(now + day)
        assertNotNull(b.tidy(now + 6 * day).last)
        assertNull(b.tidy(now + 8 * day).last)
        b = b.target(CloudRound(0)); send(c); receive()       // 對方一直沒設時間：最多留 30 天
        assertEquals(1, b.tidy(now + 29 * day).offers.size)
        assertEquals(0, b.tidy(now + 31 * day).offers.size)
    }

    @Test fun aReminderIsOnlyForSomeoneWithoutATime() {
        send(a, remind = true); sync()
        assertTrue(b.offers[a]!!.remind)
        target(night); assertFalse(b.offers[a]!!.remind)
        send(a, remind = true); sync()
        assertFalse(b.offers[a]!!.remind)
    }

    /** 存不進來的（例如他用比較新的版本，有這支手機沒有的遊戲）不能每 15 分鐘白載一次 */
    @Test fun aPackThatCannotBeKeptIsNotDownloadedForever() {
        send(a); send(c); sync()
        repeat(2) { b = b.tried(mapOf(a to mail.getValue(a).first, c to 1L)) }
        sync()
        assertEquals(listOf(2, 0), listOf(b.offers[a]!!.tried, b.offers[c]!!.tried))
        send(a); sync()                                       // 他換了新的一包：重新算
        assertEquals(0, b.offers[a]!!.tried)
    }

    @Test fun everyNoteHasItsOwnNumber() {
        val at = 1_798_700_000_000L
        val numbers = listOf("Kui", "Cheng", "Luo").flatMap { who -> (0..9).flatMap { listOf(CloudBook.noteId(who, "n$it", at), CloudBook.noteId(who, "n$it", at + 1)) } }
        assertEquals(60, numbers.toSet().size)
        assertTrue(numbers.all { it > 0 })
        assertEquals(CloudBook.noteId("Kui", "n3", at), CloudBook.noteId("Kui", "n3", at))
    }

    @Test fun theBookIsTheSameAfterSaving() {
        b = b.share(a, true).stats(mapOf("rate" to 80L)).copy(tz = "Asia/Taipei")
        drawn(); woke(reply = "謝謝"); target(tomorrow, quiet = true); send(a, remind = true); receive()
        assertEquals(b, CloudBook.load(b.save()))
        assertEquals(CloudBook(), CloudBook.load(emptyMap()))
    }
}
