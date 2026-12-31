package com.example.myapplicationproject

import com.example.myapplicationproject.wake.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.random.Random

class SurpriseTest {
    private val tz = TimeZone.getTimeZone("Asia/Taipei")
    private fun at(day: Int, h: Int, m: Int = 0) = Calendar.getInstance(tz).apply { clear(); set(2027, 0, day, h, m) }.timeInMillis
    private val wake = at(5, 7)
    private val night = at(4, 23)
    private fun pack(who: String, tone: String = "rooster", message: String = "", difficulty: WakeDifficulty = WakeDifficulty.EASY) =
        Pack("p-$who", "u-$who", "同學$who", who, tone, kind = WakeKind.MATH, difficulty = difficulty, message = message, at = night)
    private fun alarm(buffer: Int = 10, status: WakeStatus = WakeStatus.SCHEDULED) = WakeAlarm("a1", "local:self", "local:self", wake,
        tz.id, "起床", "", "gentle", true, WakeKind.MEMORY, WakeDifficulty.EASY, 3, false, 7, status = status, buffer = buffer, wall = "2027-01-05T07:00")
    private fun fill(vararg who: String): Night = who.fold(Night(wake)) { n, w -> SurpriseRules.offer(n, pack(w, message = "$w 的祕密留言"), Limits(), night).first }

    @Test fun oneFriendNeedsNoWheelAndNobodyKeepsOwnAlarm() {
        // 沒有人參加：不收單，鬧鐘原樣，用自己選的鈴聲和遊戲
        val empty = SurpriseRules.draw(Night(wake), Random(1), night)
        assertFalse(empty.closed)
        assertEquals(alarm(), SurpriseRules.dress(alarm(), empty))
        // 只有一位：直接是他
        val one = SurpriseRules.draw(fill("Aki"), Random(1), night)
        assertEquals("Aki", SurpriseRules.preview(one).winnerNick)
    }

    @Test fun packsFollowTheTimeTheOwnerChooses() {
        val later = wake + 30 * 60_000
        // 只是改時間：驚喜包照舊，還沒收單
        val moved = SurpriseRules.roll(fill("Aki", "Bo"), later, night)
        assertEquals(later, moved.wakeAt)
        assertEquals(listOf("Aki", "Bo"), SurpriseRules.preview(moved).nicks)
        // 同一個時間再看一次：不變（不會重抽）
        val drawn = SurpriseRules.draw(fill("Aki", "Bo"), Random(4), night)
        assertSame(drawn, SurpriseRules.roll(drawn, wake, night))
        // 抽完之後換下一個起床時間：只帶「來不及的那一包」過去，抽過的不再出現
        val (withLate, offer) = SurpriseRules.offer(drawn, pack("Cy", message = "晚到"), Limits(), night + 60_000)
        assertEquals(Offer.LATE, offer)
        val next = SurpriseRules.roll(withLate, wake + 86_400_000, wake + 3_600_000)
        assertEquals(listOf("Cy"), SurpriseRules.preview(next).nicks)
        assertFalse(next.closed)
        assertEquals("", next.packs.single().message)                 // 留言已經在上一次給過，不重複
        // 取消鬧鐘（沒有時間）：先留著，重新設定後回來
        val parked = SurpriseRules.roll(fill("Aki", "Bo"), 0, night)
        assertTrue(parked.packs.isEmpty() && parked.waiting.size == 2)
        assertEquals(listOf("Aki", "Bo"), SurpriseRules.preview(SurpriseRules.roll(parked, later, night)).nicks)
    }

    @Test fun drawSurvivesWhenTheSameAlarmMoves() {
        // 抽完之後同一個鬧鐘改了時間（睡前重算、換時區）：結果留著，不重抽
        val drawn = SurpriseRules.draw(SurpriseRules.roll(fill("Aki", "Bo"), wake, night, "alarm-1"), Random(4), night)
        val moved = SurpriseRules.roll(drawn, wake - 10 * 60_000, night, "alarm-1")
        assertTrue(moved.closed)
        assertEquals(SurpriseRules.winner(drawn)!!.nick, SurpriseRules.winner(moved)!!.nick)
        assertEquals(wake - 10 * 60_000, moved.wakeAt)
        assertEquals(wake - 10 * 60_000, SurpriseRules.dress(alarm().copy(triggerAt = wake - 10 * 60_000), moved).triggerAt)
        // 換成別的鬧鐘（上一個結束了）：抽過的不帶過去
        val other = SurpriseRules.roll(drawn, wake + 86_400_000, wake + 3_600_000, "alarm-2")
        assertFalse(other.closed)
        assertTrue(other.packs.isEmpty())
        assertEquals("alarm-2", other.alarm)
    }

    @Test fun cancellingBeforeItRingsKeepsEveryPack() {
        // 抽完又取消鬧鐘：還沒響過，驚喜一個都不能少，抽籤重來
        val drawn = SurpriseRules.draw(SurpriseRules.roll(fill("Aki", "Bo"), wake, night, "alarm-1"), Random(4), night)
        val late = SurpriseRules.offer(drawn, pack("Cy", message = "晚到的留言"), Limits(), night + 60_000).first
        val parked = SurpriseRules.roll(late, 0, night + 120_000)
        assertEquals(0L, parked.wakeAt)
        assertFalse(parked.closed)
        assertTrue(parked.packs.isEmpty())
        assertEquals(setOf("u-Aki", "u-Bo", "u-Cy"), parked.waiting.map { it.from }.toSet())
        // 再設一個：三位都在、還沒抽，先給過的留言也還在
        val again = SurpriseRules.roll(parked, wake + 3_600_000, night + 180_000, "alarm-2")
        assertEquals(3, again.packs.size)
        assertEquals(listOf<Any>(false, "", "alarm-2"), listOf(again.closed, again.winner, again.alarm))
        assertEquals(listOf("晚到的留言"), again.notes.map { it.text })
        assertTrue(SurpriseRules.draw(again, Random(1), night).closed)
        // 不取消，直接換成另一個鬧鐘也一樣
        assertEquals(again, SurpriseRules.roll(late, wake + 3_600_000, night + 120_000, "alarm-2"))
    }

    @Test fun aNightThatAlreadyRangIsOverEvenIfTheClockWasTurnedBack() {
        val drawn = SurpriseRules.draw(SurpriseRules.roll(fill("Aki", "Bo"), wake, night, "alarm-1"), Random(4), night)
        // 響完之後把手機時間往回調：原定的時刻又變成「還沒到」，但已經響過的不能再回來
        val next = SurpriseRules.roll(drawn, wake + 86_400_000, wake - 600_000, "alarm-2", rang = true)
        assertTrue(next.packs.isEmpty() && next.waiting.isEmpty())
        assertFalse(next.closed)
    }

    @Test fun afterCancellingOnlyTheNewestPackOfAFriendIsLeft() {
        // 抽完之後 Aki 又送了新的（本來要留到下一次），然後鬧鐘取消了
        val drawn = SurpriseRules.draw(fill("Aki", "Bo"), Random(4), night)
        val late = SurpriseRules.offer(drawn, pack("Aki", tone = "duck").copy(id = "p-Aki-2", at = night + 60_000), Limits(), night + 60_000).first
        val again = SurpriseRules.roll(late, wake + 3_600_000, night + 120_000, "alarm-2")
        assertEquals(2, again.packs.size)
        assertEquals("duck", again.packs.single { it.from == "u-Aki" }.tone)
    }

    @Test fun aBlockedFriendNeverRings() {
        val n = SurpriseRules.draw(fill("Aki", "Bo"), Random(4), night)
        val won = SurpriseRules.winner(n)!!.from
        val other = n.packs.single { it.from != won }.from
        // 封鎖抽中的人：重新開放，其他人還在，可以重抽
        val open = SurpriseRules.allowed(n, setOf(other))
        assertEquals(listOf<Any>(false, ""), listOf(open.closed, open.winner))
        assertEquals(listOf(other), open.packs.map { it.from })
        assertEquals(other, SurpriseRules.winner(SurpriseRules.draw(open, Random(1), night))!!.from)
        // 封鎖沒抽中的：結果不變，只是少一位
        val fewer = SurpriseRules.allowed(n, setOf(won))
        assertEquals(won, SurpriseRules.winner(fewer)!!.from)
        assertEquals(1, fewer.packs.size)
        // 留到下一次的驚喜和還沒聽的留言也一起拿掉
        val extra = n.copy(waiting = listOf(pack("Cy")), notes = listOf(Note("u-Cy", "Cy", "快起來"), Note(won, "x", "早")))
        val clean = SurpriseRules.allowed(extra, setOf(won, other))
        assertTrue(clean.waiting.isEmpty())
        assertEquals(listOf(won), clean.notes.map { it.from })
        // 沒有人被封鎖：原樣
        assertSame(n, SurpriseRules.allowed(n, setOf(won, other)))
    }

    /** 響鈴那一刻：回傳套好的鬧鐘和這一晚 */
    private fun ring(a: WakeAlarm, n: Night, friends: Set<String>, quiet: Boolean = false, seed: Int = 3) =
        SurpriseRules.ring(a, n, friends, quiet, Limits(), Random(seed), wake)

    @Test fun ringingDecidesByItselfEvenWithoutTheNetwork() {
        val all = setOf("u-Aki", "u-Bo")
        // 一直沒抽（手機整晚沒網路）：響的那一刻自己抽
        val (rang, drawn) = ring(alarm(), fill("Aki", "Bo"), all)
        assertTrue(drawn.closed && drawn.auto)
        assertEquals(SurpriseRules.winner(drawn)!!.nick, rang.owner)
        assertEquals("rooster", rang.tone)
        // 抽好的不重抽，就算後來才開勿擾
        assertEquals(rang to drawn, ring(alarm(), drawn, all, quiet = true, seed = 8))
        // 勿擾時段裡還沒抽的：用自己的鈴聲，驚喜留到下一次
        val (own, hushed) = ring(alarm(), fill("Aki", "Bo"), all, quiet = true)
        assertEquals(alarm(), own)
        assertEquals(2, hushed.waiting.size)
        // 抽中的人已經被封鎖：剩下的人當場再抽；一個都不剩就用自己的
        val left = all - SurpriseRules.winner(drawn)!!.from
        assertEquals(left, setOf(SurpriseRules.winner(ring(alarm(), drawn, left).second)!!.from))
        assertEquals(alarm(), ring(alarm(), drawn, emptySet()).first)
    }

    @Test fun snoozingNeverChangesWhoWakesMe() {
        val all = setOf("u-Aki", "u-Bo")
        val (rang, drawn) = ring(alarm(), fill("Aki"), all)
        // 貪睡後再響：還是同一位朋友的
        assertEquals(rang.copy(snoozed = 1), ring(rang.copy(snoozed = 1), drawn, all).first)
        // 第一次用自己的，貪睡時朋友才送來：那是下一次的，不能中途換掉
        val late = SurpriseRules.offer(Night(wake), pack("Bo"), Limits(), wake + 60_000).first
        assertEquals(alarm().copy(snoozed = 1) to late, ring(alarm().copy(snoozed = 1), late, all))
        // 貪睡時封鎖了正在叫我的朋友：下一次響換回自己的
        assertEquals(alarm().copy(snoozed = 1), ring(rang.copy(snoozed = 1), drawn, setOf("u-Bo")).first)
    }

    @Test fun quietHoursKeepPacksForNextTime() {
        // 23:00–07:00 跨過半夜
        assertTrue(SurpriseRules.inQuiet(23 * 60, 23 * 60, 7 * 60))
        assertTrue(SurpriseRules.inQuiet(6 * 60 + 59, 23 * 60, 7 * 60))
        assertFalse(SurpriseRules.inQuiet(7 * 60, 23 * 60, 7 * 60))
        assertFalse(SurpriseRules.inQuiet(12 * 60, 23 * 60, 7 * 60))
        assertTrue(SurpriseRules.inQuiet(13 * 60, 12 * 60, 14 * 60))
        assertFalse(SurpriseRules.inQuiet(14 * 60, 12 * 60, 14 * 60))
        // 勿擾：還沒抽的驚喜包不算這一次，響鈴用自己的鈴聲和遊戲
        val hushed = SurpriseRules.quiet(fill("Aki", "Bo"), true)
        assertTrue(hushed.packs.isEmpty())
        assertEquals(2, hushed.waiting.size)
        assertFalse(SurpriseRules.shouldAutoDraw(hushed, wake - 60_000))
        assertEquals(alarm(), SurpriseRules.dress(alarm(), hushed))
        assertTrue(SurpriseRules.preview(hushed).nicks.isEmpty())
        // 留到下一次
        assertEquals(2, SurpriseRules.roll(hushed, wake + 86_400_000, wake + 3_600_000).packs.size)
        // 離開勿擾時段：放回來
        assertEquals(2, SurpriseRules.quiet(hushed, false).packs.size)
        // 已經抽好的不動
        val drawn = SurpriseRules.draw(fill("Aki", "Bo"), Random(1), night)
        assertEquals(drawn, SurpriseRules.quiet(drawn, true))
    }

    @Test fun packArrivingBeforeAnyTimeIsHeldAndNeverSetsATime() {
        val held = SurpriseRules.hold(Night(0), pack("Aki", difficulty = WakeDifficulty.HARD), Limits(maxDifficulty = WakeDifficulty.NORMAL))
        assertEquals(0L, held.wakeAt)                                   // 朋友先放也不會幫我決定時間
        assertTrue(held.packs.isEmpty())
        assertEquals(WakeDifficulty.NORMAL, held.waiting.single().difficulty)
        assertFalse(SurpriseRules.shouldAutoDraw(held, wake))
        assertEquals(listOf("Aki"), SurpriseRules.preview(SurpriseRules.roll(held, wake, night)).nicks)
    }

    @Test fun everyNoteSentWhileISnoozeIsToldOnce() {
        val n = fill("Aki").copy(notes = listOf(Note("u-Aki", "Aki", "快起來", at = wake + 1, id = 7), Note("u-Bo", "Bo", sticker = "⏰", at = wake + 2, id = 8),
            Note("u-Cy", "Cy", voice = true, at = wake + 3, id = 9), Note("u-Dee", "Dee", "要遲到了", "🔥", at = wake + 4, id = 10),
            Note("u-Eve", "Eve", at = wake + 5, id = 11)))              // 我不收錄音，他只傳了錄音：沒有東西可以給我看
        val told = SurpriseRules.unheard(n, Limits())
        assertEquals("好幾個人都傳了，一個都不能漏，照先後來", listOf("Aki", "Bo", "Cy", "Dee"), told.map { it.nick })
        assertEquals("Aki：快起來\nBo：⏰\nCy 傳了一段語音\nDee：🔥 要遲到了", SurpriseRules.words(told))
        val after = SurpriseRules.heard(n)
        assertTrue(SurpriseRules.unheard(after, Limits()).isEmpty())
        assertEquals(5, after.notes.size)                               // 聽過還是留著，起床後看得到
    }

    /** 貪睡時沒有網路，起床後才收到的留言：放進今天的「拆禮物」，不會變成明天的 */
    @Test fun aNoteThatComesAfterIWokeUpStaysWithToday() {
        val today = SurpriseRules.draw(fill("Aki"), Random(1), night)
        val tomorrow = Night(wake + 86_400_000)
        val note = Note("Aki", "Aki", "快起來", at = wake + 300_000, id = 7)
        val (next, kept) = SurpriseRules.file(note, wake, tomorrow, today, wake + 600_000)
        assertEquals(listOf(note), kept!!.notes)
        assertEquals("明天的留言是 0 則", 0, SurpriseRules.preview(next).messages)
        // 伺服器沒收到「我收下了」又送一次：不會變成兩則，也不會跑到明天
        assertEquals(next to kept, SurpriseRules.file(note, wake, next, kept, wake + 700_000))
        // 寫給明天的就放明天；還在貪睡（還是同一晚）就放這一晚
        assertEquals(1, SurpriseRules.file(note, tomorrow.wakeAt, tomorrow, today, wake + 600_000).first.notes.size)
        assertEquals(1, SurpriseRules.file(note, wake, today, null, wake + 300_000).first.notes.size)
        // 那一晚還沒響就取消了：跟驚喜包一樣留到下一次
        assertEquals(1, SurpriseRules.file(note, wake, tomorrow, null, night).first.notes.size)
    }

    @Test fun manyNotesStillLeaveRoomForTheGame() {
        val six = (1..6).map { Note("u-$it", "朋友$it", "第 $it 則", at = wake + it, id = it.toLong()) }
        assertEquals("響鈴頁最多四行：最新的三則，加一行寫還有幾則", "朋友4：第 4 則\n朋友5：第 5 則\n朋友6：第 6 則\n還有 3 則，起床後看得到", SurpriseRules.words(six))
        assertEquals("念的和寫的是同幾則", six.takeLast(3), SurpriseRules.shown(six))
        assertEquals(six.take(4), SurpriseRules.shown(six.take(4)))
        // 每一則都很長也放得下，最後一行不會被切掉
        val long = six.map { it.copy(text = "快".repeat(200)) }
        assertTrue(SurpriseRules.tell(alarm(), SurpriseRules.words(long)).said.endsWith("…\n還有 3 則，起床後看得到"))
    }

    @Test fun aLongNoteLeavesRoomForTheOthers() {
        val told = listOf(Note("u-Aki", "Aki", "快".repeat(200)), Note("u-Bo", "Bo", "起床"))
        assertTrue(SurpriseRules.tell(alarm(), SurpriseRules.words(told)).said.endsWith("Bo：起床"))
        assertEquals("只有一則就整句都看得到", "Aki：" + "快".repeat(190), SurpriseRules.words(listOf(told[0].copy(text = "快".repeat(190)))))
    }

    @Test fun everyFriendHasTheSameChance() {
        val n = fill("Aki", "Bo", "Cy")
        val r = Random(20270105)
        val wins = HashMap<String, Int>()
        repeat(3000) { wins.merge(SurpriseRules.preview(SurpriseRules.draw(n, r, night)).winnerNick, 1, Int::plus) }
        assertEquals(setOf("Aki", "Bo", "Cy"), wins.keys)
        // 每人期望 1000 次；固定亂數種子下落在 900～1100
        wins.values.forEach { assertTrue("$wins", it in 900..1100) }
    }

    @Test fun sameWakeTimeIsDrawnOnlyOnce() {
        val first = SurpriseRules.draw(fill("Aki", "Bo", "Cy"), Random(3), night)
        repeat(50) { assertEquals(first, SurpriseRules.draw(first, Random(it), night + it)) }
    }

    @Test fun sameFriendKeepsOnlyTheNewestPack() {
        val (n, result) = SurpriseRules.offer(fill("Aki", "Bo"), pack("Aki", tone = "duck"), Limits(), night)
        assertEquals(Offer.REPLACED, result)
        assertEquals(2, n.packs.size)
        assertEquals("duck", n.packs.first { it.from == "u-Aki" }.tone)
    }

    @Test fun lateFriendCanOnlyLeaveANoteOrWaitForNextTime() {
        val closed = SurpriseRules.draw(fill("Aki", "Bo"), Random(1), night)
        val (after, result) = SurpriseRules.offer(closed, pack("Dee", message = "來晚了，早安"), Limits(), night + 60_000)
        assertEquals(Offer.LATE, result)
        assertEquals(closed.winner, after.winner)                 // 結果不變
        assertEquals(2, after.packs.size)                         // 不會加進這一次
        assertEquals("來晚了，早安", after.notes.single().text)   // 留言起床後看得到
        // 放到下一次
        val next = SurpriseRules.carry(after, at(6, 7))
        assertEquals(listOf("Dee"), next.packs.map { it.nick })
        assertFalse(next.closed)
        // 已經響過才到：一樣不影響這一次
        assertEquals(Offer.PASSED, SurpriseRules.offer(fill("Aki"), pack("Eve"), Limits(), wake + 1).second)
    }

    @Test fun phoneDrawsByItself30MinutesBeforeIfForgotten() {
        val n = fill("Aki", "Bo")
        assertFalse(SurpriseRules.shouldAutoDraw(n, wake - 31 * 60_000))
        assertTrue(SurpriseRules.shouldAutoDraw(n, wake - 30 * 60_000))
        assertFalse(SurpriseRules.shouldAutoDraw(Night(wake), wake - 60_000))          // 沒有驚喜包就不抽
        val drawn = SurpriseRules.draw(n, Random(9), wake - 30 * 60_000, auto = true)
        assertTrue(drawn.auto && drawn.closed)
        assertFalse(SurpriseRules.shouldAutoDraw(drawn, wake - 60_000))               // 抽過不再抽
    }

    @Test fun nothingLeaksBeforeRinging() {
        val n = SurpriseRules.draw(fill("Aki", "Bo", "Cy"), Random(2), night)
        val seen = SurpriseRules.preview(n).toString()
        // 看得到：幾點響、有哪些朋友、誰被抽中、有幾則留言
        val p = SurpriseRules.preview(n)
        assertEquals(Preview(wake, listOf("Aki", "Bo", "Cy"), SurpriseRules.winner(n)!!.nick, 3, p.names, p.winnerIndex), p)
        assertEquals(SurpriseRules.winner(n)!!.nick, p.nicks[p.winnerIndex])
        assertEquals(-1, SurpriseRules.preview(fill("Aki", "Bo")).winnerIndex)                // 還沒抽就沒有結果
        // 看不到：鈴聲、遊戲、留言內容
        listOf("rooster", "MATH", "EASY", "祕密留言").forEach { assertFalse("洩漏了 $it", seen.contains(it)) }
        // 響鈴前不能拆，起床後才行
        assertFalse(SurpriseRules.canReveal(alarm()))
        assertFalse(SurpriseRules.canReveal(alarm(status = WakeStatus.RINGING)))
        assertTrue(SurpriseRules.canReveal(alarm(status = WakeStatus.COMPLETED)))
        // 取消的鬧鐘沒響過：不能靠「取消」來偷看
        assertFalse(SurpriseRules.canReveal(alarm(status = WakeStatus.CANCELLED)))
        // 同一個時間先設過一個又取消：今晚只算在新的那個頭上
        val cancelled = alarm(status = WakeStatus.CANCELLED); val fresh = cancelled.copy(id = cancelled.id + "-2", status = WakeStatus.SCHEDULED)
        val night = Night(fresh.firstAt, alarm = fresh.id)
        assertTrue(SurpriseRules.isFor(night, fresh))
        assertFalse(SurpriseRules.isFor(night, cancelled))
        assertTrue(SurpriseRules.isFor(Night(fresh.firstAt), fresh))   // 沒有代號的舊資料才比時間
    }

    @Test fun friendCannotChangeWhenItRings() {
        val n = SurpriseRules.draw(fill("Aki"), Random(1), night)
        val before = alarm()
        val after = SurpriseRules.dress(before, n)
        assertEquals("rooster", after.tone)          // 怎麼叫：朋友決定
        assertEquals(WakeKind.MATH, after.kind)
        assertEquals("Aki", after.owner)
        assertEquals(before.triggerAt, after.triggerAt)   // 幾點叫：不變
        assertEquals(before.wall, after.wall)
        assertEquals(before.zone, after.zone)
        assertEquals(before.buffer, after.buffer)
        assertEquals(before.repeat, after.repeat)
    }

    @Test fun limitsOnlyNarrowTheRange() {
        val limits = Limits(maxDifficulty = WakeDifficulty.NORMAL, allowVoice = false)
        val hard = SurpriseRules.fit(pack("Aki", difficulty = WakeDifficulty.HARD), limits)
        assertEquals(WakeDifficulty.NORMAL, hard.difficulty)
        assertEquals(WakeDifficulty.EASY, SurpriseRules.fit(pack("Aki"), limits).difficulty)          // 比上限簡單的不動
        val custom = pack("Aki", difficulty = WakeDifficulty.CUSTOM).copy(custom = WakeCustom(99, WakeDifficulty.HARD, 6))
        assertEquals(WakeDifficulty.NORMAL, SurpriseRules.fit(custom, limits).difficulty)
        assertEquals(WakeDifficulty.CUSTOM, SurpriseRules.fit(custom, Limits()).difficulty)
    }

    /** 收到之後才關掉「收朋友的錄音和音樂」：已經在手機裡的也不能響，連貪睡到一半才關都算。只是不播，不刪，再打開還在 */
    @Test fun aRecordingIsNotPlayedAfterISwitchItOff() {
        val off = Limits(allowVoice = false)
        fun ring(a: WakeAlarm, n: Night, limits: Limits) = SurpriseRules.ring(a, n, setOf("u-Aki"), false, limits, Random(1), wake).first
        val n = SurpriseRules.draw(Night(wake, listOf(pack("Aki", tone = "rec:pack-u-1"))), Random(1), night)
        val rang = ring(alarm(), n, Limits())
        assertEquals("收的時候照他錄的響", "rec:pack-u-1", rang.tone)
        assertTrue("還沒響就關掉", ring(alarm(), n, off).tone in WakeAudio.ids)
        assertTrue("貪睡到一半才關掉", ring(rang.copy(snoozed = 1), n, off).tone in WakeAudio.ids)
        assertEquals("其他照他準備的", "Aki", ring(rang.copy(snoozed = 1), n, off).owner)
        assertEquals("我自己錄的不受影響", "rec:mine", ring(alarm().copy(tone = "rec:mine"), Night(wake), off).tone)
    }

    /** 關掉之後，之前收到的語音留言也不播：有打字的念字，只有聲音的跳過 */
    @Test fun aVoiceNoteIsNotPlayedAfterISwitchItOff() {
        val n = Night(wake, notes = listOf(Note("Aki", "Aki", "快起來", voice = true, at = 1, id = 1), Note("Aki", "Aki", voice = true, at = 2, id = 2)))
        assertEquals(listOf(true, true), SurpriseRules.unheard(n, Limits()).map { it.voice })
        assertEquals(listOf("快起來" to false), SurpriseRules.unheard(n, Limits(allowVoice = false)).map { it.text to it.voice })
    }

    @Test fun nicknameAllowsEmojiButIsLimited() {
        assertEquals("小葵🌻", SurpriseRules.cleanNick("  小葵🌻 \n", "同學"))
        assertEquals("同學", SurpriseRules.cleanNick("   ", "同學"))
        val long = SurpriseRules.cleanNick("🌻".repeat(30), "同學")
        assertEquals(SurpriseRules.NICK_MAX, long.codePointCount(0, long.length))
        assertEquals("🌻".repeat(SurpriseRules.NICK_MAX), long)      // emoji 沒有被切成一半
    }

    // ---- 貪睡 ----

    @Test fun snoozeIsFiveMinutesAndOnlyInsideTheBuffer() {
        var a = alarm(buffer = 10, status = WakeStatus.RINGING)
        assertEquals(2, SnoozeRules.left(a, wake + 20_000))          // 10 分鐘緩衝＝2 次
        a = SnoozeRules.snooze(a, wake + 20_000)
        assertEquals(WakeStatus.SCHEDULED, a.status)
        assertEquals(wake + 20_000 + 5 * 60_000, a.triggerAt)
        assertEquals(wake, a.firstAt)                                // 原定時間不變
        a = SnoozeRules.snooze(a.copy(status = WakeStatus.RINGING), a.triggerAt + 20_000)
        assertEquals(2, a.snoozed)
        val third = a.copy(status = WakeStatus.RINGING)
        assertFalse(SnoozeRules.canSnooze(third, a.triggerAt + 20_000))   // 用完了
        assertEquals(third, SnoozeRules.snooze(third, a.triggerAt + 20_000))
    }

    @Test fun snoozeStopsAtThreeEvenWithALongBuffer() {
        var a = alarm(buffer = 30, status = WakeStatus.RINGING)
        var now = wake + 10_000
        repeat(3) { a = SnoozeRules.snooze(a, now).copy(status = WakeStatus.RINGING); now = a.triggerAt + 10_000 }
        assertEquals(3, a.snoozed)
        assertEquals(0, SnoozeRules.left(a, now))
    }

    @Test fun noBufferMeansNoSnooze() {
        assertEquals(0, SnoozeRules.left(alarm(buffer = 0, status = WakeStatus.RINGING), wake))
        assertEquals(0, SnoozeRules.left(alarm(buffer = 4, status = WakeStatus.RINGING), wake))
        assertEquals(1, SnoozeRules.left(alarm(buffer = 5, status = WakeStatus.RINGING), wake))
    }

    @Test fun dawdlingUsesUpTheBuffer() {
        // 緩衝 10 分鐘，但第一次響了 9 分鐘才想貪睡：再睡 5 分鐘會超過緩衝
        val a = alarm(buffer = 10, status = WakeStatus.RINGING)
        assertEquals(0, SnoozeRules.left(a, wake + 9 * 60_000))
        assertEquals(1, SnoozeRules.left(a, wake + 4 * 60_000))
    }

    @Test fun snoozeNewsText() = assertEquals("Aki 貪睡了第 2 次", SnoozeRules.news("Aki", 2))

    /** 朋友響了、貪睡了，要來得及留言叫他：45 秒後看一次，之後每 90 秒；沒貪睡、響完了就不看，免得白白耗電（R-168） */
    @Test fun iLookOftenWhileMyFriendIsRinging() {
        val min = 60_000L
        fun after(now: Long, snoozed: Int = 0) = SnoozeRules.nextLook(wake, snoozed, wake + now)?.let { (it - wake) / 1000 }
        assertEquals("前一晚就先排好", 45L, after(-9 * 60 * min))
        assertEquals(45L, after(44_000))
        assertEquals("剛看過，下一次", 135L, after(45_000))
        assertEquals("貪睡 5 分鐘，至少看三次", listOf(135L, 225L, 315L), listOf(100_000L, 200_000L, 300_000L).map { after(it, 1) })
        assertEquals("響完 10 分鐘還是沒有消息：不看了", null, after(12 * min))
        assertTrue("貪睡過的要看久一點", after(12 * min, 1)!! < 14 * 60)
        assertEquals(null, after(30 * min, 3))
        assertEquals("朋友沒有公布時間", null, SnoozeRules.nextLook(0, 0, wake))
    }

    @Test fun repeatAlarmStartsFromTheOriginalTimeAfterSnooze() {
        val snoozed = SnoozeRules.snooze(alarm(buffer = 10, status = WakeStatus.RINGING).copy(repeat = WakeRepeat.DAILY), wake + 30_000)
        assertEquals(at(6, 7), WakeRules.next(snoozed, wake + 3_600_000, tz, 1)!!.triggerAt)
    }

    @Test fun nextDayGoesBackToMyOwnSettings() {
        // 朋友的驚喜包只換掉這一次：隔天的重複鬧鐘要變回自己選的，不能一直響朋友的錄音、做朋友出的題目
        val mine = alarm().copy(vibrate = false, difficulty = WakeDifficulty.NORMAL, count = 5, message = "今天要考試", repeat = WakeRepeat.DAILY,
            custom = WakeCustom(30, WakeDifficulty.HARD, 5))
        val friend = pack("Aki", tone = "rec:pack-u-Aki", message = "祕密").copy(kind = WakeKind.QUIZ, quiz = listOf(WakeQuiz("1+1", "2")), count = 1, vibrate = true, custom = WakeCustom(9))
        val rang = SurpriseRules.dress(mine, SurpriseRules.draw(Night(wake, packs = listOf(friend)), Random(1), night))
        assertEquals(listOf<Any>("rec:pack-u-Aki", WakeKind.QUIZ, "祕密", "Aki"), listOf(rang.tone, rang.kind, rang.message, rang.owner)) // 這一次用朋友的
        val tomorrow = WakeRules.next(rang, wake + 60_000, tz, 9)!!
        assertEquals(listOf<Any>("gentle", false, WakeKind.MEMORY, WakeDifficulty.NORMAL, 5, "今天要考試", WakeCustom(30, WakeDifficulty.HARD, 5)),
            listOf(tomorrow.tone, tomorrow.vibrate, tomorrow.kind, tomorrow.difficulty, tomorrow.count, tomorrow.message, tomorrow.custom))
        assertTrue(tomorrow.quiz.isEmpty())
        assertEquals("", tomorrow.owner)
        // 再隔一天也一樣
        assertEquals("gentle", WakeRules.next(tomorrow, tomorrow.triggerAt, tz, 9)!!.tone)
    }

    @Test fun snoozeNoteFromAFriendIsOnlyForThisMorning() {
        val mine = alarm(status = WakeStatus.RINGING).copy(message = "今天要考試", repeat = WakeRepeat.DAILY)
        val told = SurpriseRules.tell(mine, "小葵：快起來")
        assertEquals("小葵：快起來", told.said)
        assertEquals("今天要考試", WakeRules.next(told, wake + 60_000, tz, 9)!!.message)
        // 先被朋友叫、再收到留言：記得的還是自己最早的設定
        val both = SurpriseRules.tell(SurpriseRules.dress(mine, SurpriseRules.draw(fill("Aki"), Random(1), night)), "小葵：快起來")
        assertEquals("今天要考試", WakeRules.next(both, wake + 60_000, tz, 9)!!.message)
        assertEquals("gentle", WakeRules.next(both, wake + 60_000, tz, 9)!!.tone)
    }

    @Test fun aNoteIsOnlyWrittenForTheNextRing() {
        val rang = SurpriseRules.dress(alarm(buffer = 15, status = WakeStatus.RINGING), SurpriseRules.draw(fill("Aki"), Random(1), night))
        val told = SurpriseRules.tell(SnoozeRules.snooze(rang, wake + 20_000).copy(status = WakeStatus.RINGING), "小葵：快起來")
        assertEquals("小葵：快起來", told.said)
        // 又貪睡，這次沒有人留言：回到原本那句話，不能再寫一次舊的
        val again = SnoozeRules.snooze(told, wake + 6 * 60_000)
        assertEquals(2, again.snoozed)
        assertEquals("Aki 的祕密留言", again.said)
    }

    /** 改過的程式可以送來答案空白的題目：永遠答不對，只剩緊急停止。收到時就拿掉 */
    @Test fun aQuestionNobodyCanAnswerIsLeftOut() {
        val good = WakeQuiz("1+1", "2")
        val odd = listOf(good, WakeQuiz("猜猜看", " 　"), WakeQuiz("  ", "2"), WakeQuiz("題".repeat(81), "2"), WakeQuiz("很長", "答".repeat(21)))
        assertEquals(listOf(good), SurpriseRules.fit(pack("Aki").copy(kind = WakeKind.QUIZ, quiz = odd), Limits()).quiz)
        // 一題都不剩：照樣響，改玩算數學
        val none = SurpriseRules.draw(SurpriseRules.offer(Night(wake), pack("Aki").copy(kind = WakeKind.QUIZ, quiz = odd.drop(1)), Limits(), night).first, Random(1), night)
        assertEquals(WakeKind.MATH, WakeRules.kind(SurpriseRules.dress(alarm(), none)))
    }

    // ---- 統計 ----

    private fun rec(day: Int, h: Int, m: Int, status: WakeStatus = WakeStatus.COMPLETED, snoozed: Int = 0, buffer: Int = 10, friend: Boolean = false, late: Int = 1) =
        WakeRecord(at(day, h, m), at(day, h, m) + late * 60_000L, status, snoozed, buffer, friend, tz)

    @Test fun statsCountSelfAndFriendSeparately() {
        val s = WakeStats.of(listOf(
            rec(1, 7, 0), rec(2, 7, 0, snoozed = 2, late = 11),                    // 自己：兩次都準時（第二次貪睡 2 次，在緩衝內）
            rec(3, 7, 0, friend = true), rec(4, 7, 0, friend = true, status = WakeStatus.EMERGENCY),   // 朋友：一次準時、一次緊急停止
            rec(5, 7, 0, late = 25)                                                // 自己：超過緩衝才關
        ))
        assertEquals(5, s.all.total); assertEquals(3, s.all.onTime); assertEquals(60, s.all.rate)
        assertEquals(3, s.self.total); assertEquals(2, s.self.onTime); assertEquals(67, s.self.rate)
        assertEquals(2, s.friend.total); assertEquals(1, s.friend.onTime); assertEquals(50, s.friend.rate)
        assertEquals(2, s.all.snoozes)
        assertEquals(0, s.streak)                    // 最近一天沒成功
    }

    @Test fun streakSkipsDaysWithoutAlarms() {
        // 1、2 號成功，3 號沒設鬧鐘，4、5 號成功 → 連續 4 天
        val s = WakeStats.of(listOf(rec(1, 7, 0), rec(2, 7, 0), rec(4, 7, 0), rec(5, 7, 0)))
        assertEquals(4, s.streak)
        // 4 號那天失敗 → 只剩 5 號
        assertEquals(1, WakeStats.of(listOf(rec(1, 7, 0), rec(2, 7, 0), rec(4, 7, 0, status = WakeStatus.TIMED_OUT), rec(5, 7, 0))).streak)
    }

    @Test fun averageWakeTime() {
        // 07:01 和 07:31 起床 → 平均 07:16
        assertEquals("07:16", WakeStats.clock(WakeStats.of(listOf(rec(1, 7, 0), rec(2, 7, 30))).all.avgMinute!!))
        // 跨午夜：23:51 和 00:11 → 00:01，不是中午
        assertEquals("00:01", WakeStats.clock(WakeStats.of(listOf(rec(1, 23, 50), rec(3, 0, 10))).all.avgMinute!!))
        // 沒有成功起床的紀錄：沒有平均，也沒有準時率
        val none = WakeStats.of(emptyList())
        assertNull(none.all.avgMinute); assertNull(none.all.rate); assertEquals(0, none.streak)
    }

    /** 在台灣每天 07:00 起床，後來飛到倫敦：平均還是早上 7 點，日子也還是那幾天，不會變成前一天的 23:00 */
    @Test fun movingToAnotherZoneDoesNotChangeWhatAlreadyHappened() {
        val home = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
            val s = WakeStats.of((1..10).map { d -> WakeStats.record(alarm(status = WakeStatus.COMPLETED).copy(id = "d$d", triggerAt = at(d, 7), finishedAt = at(d, 7, 1)))!! })
            assertEquals("07:01", WakeStats.clock(s.all.avgMinute!!))
            assertEquals((1..10).map { 20270100 + it }, s.days.map { it.first })
        } finally { TimeZone.setDefault(home) }
    }

    @Test fun cancelledAlarmsAreNotCounted() {
        assertNull(WakeStats.record(alarm(status = WakeStatus.CANCELLED)))
        assertNull(WakeStats.record(alarm(status = WakeStatus.SCHEDULED)))
        val done = alarm(status = WakeStatus.COMPLETED).copy(finishedAt = wake + 60_000, owner = "Aki")
        assertTrue(WakeStats.record(done)!!.byFriend)
        assertFalse(WakeStats.record(done.copy(owner = ""))!!.byFriend)
    }
}
