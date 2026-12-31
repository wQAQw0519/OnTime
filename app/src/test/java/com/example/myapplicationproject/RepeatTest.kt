package com.example.myapplicationproject

import com.example.myapplicationproject.wake.*
import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

/** 重複鬧鐘的下一次：換時區、日光節約、響到一半關機，第二天都要在對的時間響 */
class RepeatTest {
    private val taipei = TimeZone.getTimeZone("Asia/Taipei")
    private val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
    private val la = TimeZone.getTimeZone("America/Los_Angeles")
    private val ny = TimeZone.getTimeZone("America/New_York")
    private fun at(wall: String, zone: TimeZone) = WakeTime.instant(wall, zone)!!
    private fun alarm(wall: String, zone: TimeZone, repeat: WakeRepeat = WakeRepeat.DAILY) = WakeAlarm("a", "local:self", "local:self", at(wall, zone), zone.id,
        "起床", "", "duck", true, WakeKind.MATH, WakeDifficulty.EASY, 3, true, 1, status = WakeStatus.SCHEDULED, repeat = repeat, wall = wall, origin = at(wall, zone))
    /** 響了之後排出來的下一次 */
    private fun next(a: WakeAlarm, zone: TimeZone, now: Long = a.triggerAt) = WakeRules.next(a, now, zone, 1)!!
    private fun clock(a: WakeAlarm, zone: TimeZone) = WakeTime.wall(a.triggerAt, zone)

    @Test fun secondDayAfterTravellingIsStillMyLocalTime() {
        // 台北設每天 07:00，前一晚飛到東京：每一天都要是東京 07:00
        val moved = WakeTime.rezone(alarm("2026-12-29T07:00", taipei), tokyo, at("2026-12-28T20:00", taipei))!!
        assertEquals("2026-12-29T07:00", clock(moved, tokyo))
        val second = next(moved, tokyo)
        assertEquals("2026-12-30T07:00", clock(second, tokyo))
        assertEquals("2026-12-31T07:00", clock(next(second, tokyo), tokyo))
        assertEquals("2026-12-30T07:00", second.wall)
        // 回台北：又是台北 07:00
        val home = WakeTime.rezone(second, taipei, at("2026-12-29T20:00", taipei))!!
        assertEquals("2026-12-30T07:00", clock(home, taipei))
        assertEquals("2026-12-31T07:00", clock(next(home, taipei), taipei))
    }

    @Test fun movedAlarmRemembersItsNewOriginalTime() {
        // 「原定幾點」也要跟著搬，貪睡的期限、朋友的抽籤結果都認這個時間
        val moved = WakeTime.rezone(alarm("2026-12-29T07:00", taipei), tokyo, at("2026-12-28T20:00", taipei))!!
        assertEquals(at("2026-12-29T07:00", tokyo), moved.firstAt)
        // 到的時候當地已經 07:05：馬上響，但原定時間還是 07:00
        val landed = at("2026-12-29T07:05", tokyo)
        val late = WakeTime.rezone(alarm("2026-12-29T07:00", taipei), tokyo, landed)!!
        assertEquals(landed + 2000, late.triggerAt)
        assertEquals(at("2026-12-29T07:00", tokyo), late.firstAt)
        assertEquals("2026-12-30T07:00", clock(next(late, tokyo), tokyo))
    }

    @Test fun flyingWestRingsTheNextLocalMorningInsteadOfSkippingADay() {
        // 台北 12/29 07:00 響過，下一次排在 12/30。到洛杉磯時當地才 12/28 晚上：隔天早上就要響，不能空一天
        val pending = next(alarm("2026-12-29T07:00", taipei), taipei)
        assertEquals("2026-12-30T07:00", clock(pending, taipei))
        val moved = WakeTime.rezone(pending, la, at("2026-12-28T20:00", la))!!
        assertEquals("2026-12-29T07:00", clock(moved, la))
        assertEquals("2026-12-29T07:00", moved.wall)
        assertEquals("2026-12-30T07:00", clock(next(moved, la), la))
    }

    @Test fun weekdayAndWeeklyAlarmsFollowTheLocalCalendar() {
        // 2027/1/1 是星期五。週五早上響過，下一次是週一；到洛杉磯時當地還是週四晚上，週五早上也要響
        val monday = next(alarm("2027-01-01T07:00", taipei, WakeRepeat.WEEKDAYS), taipei)
        assertEquals("2027-01-04T07:00", clock(monday, taipei))
        assertEquals("2027-01-01T07:00", clock(WakeTime.rezone(monday, la, at("2026-12-31T20:00", la))!!, la))
        // 週末到東京：還是週一
        assertEquals("2027-01-04T07:00", clock(WakeTime.rezone(monday, tokyo, at("2027-01-02T12:00", tokyo))!!, tokyo))
        // 每週三：不管人在哪裡都是星期三
        val weekly = next(alarm("2026-12-30T07:00", taipei, WakeRepeat.WEEKLY), taipei)
        assertEquals("2027-01-06T07:00", clock(weekly, taipei))
        assertEquals("2027-01-06T07:00", clock(WakeTime.rezone(weekly, tokyo, at("2027-01-01T12:00", tokyo))!!, tokyo))
    }

    @Test fun aLaterStartDayIChoseIsNotPulledForward() {
        // 選 1/5 才開始的每天鬧鐘，還沒響過：換時區不能提早開始
        val moved = WakeTime.rezone(alarm("2027-01-05T07:00", taipei), la, at("2026-12-28T20:00", la))!!
        assertEquals("2027-01-05T07:00", clock(moved, la))
    }

    @Test fun longFlightEastWaitsForTheNextLocalMorning() {
        // 洛杉磯每天 07:00，到台北時當地已經中午：等明天 07:00，不要照洛杉磯的時刻在晚上 11 點響
        val moved = WakeTime.rezone(alarm("2026-12-29T07:00", la), taipei, at("2026-12-29T12:00", taipei))!!
        assertEquals("2026-12-30T07:00", clock(moved, taipei))
        assertEquals(moved.triggerAt, moved.firstAt)
        // 只差一小時、原本的時刻快到了：照原本的響（可能只是住在邊界，人還在睡），寧可多響不要漏掉
        assertNull(WakeTime.rezone(alarm("2026-12-29T07:00", taipei), tokyo, at("2026-12-29T07:20", tokyo)))
        // 只響一次的不能丟掉，也照原本的時刻響
        assertNull(WakeTime.rezone(alarm("2026-12-29T07:00", la, WakeRepeat.NONE), taipei, at("2026-12-29T12:00", taipei)))
    }

    @Test fun turningTheClockBackDoesNotRingTheSameMorningTwice() {
        val a = alarm("2026-12-29T07:00", taipei)
        assertEquals("2026-12-30T07:00", clock(next(a, taipei, a.triggerAt - 5_000), taipei))
    }

    @Test fun skippedHourDoesNotShiftTheFollowingDays() {
        // 紐約 2027/3/14 沒有 02:30，那天順延到 03:30；隔天要回到 02:30
        val skipped = next(alarm("2027-03-13T02:30", ny), ny)
        assertEquals("2027-03-14T03:30", clock(skipped, ny))
        assertEquals("2027-03-15T02:30", clock(next(skipped, ny), ny))
    }

    @Test fun aPlannedWakeUpComesEarlierInTheShortNight() {
        // 每天 05:00 要到、平常 23:30 起床（中間 5 小時 30 分）。紐約 3/14 凌晨少一小時：那一晚要 22:30 就叫，照 23:30 會遲到一小時
        val five = 5 * 60
        fun next(a: WakeAlarm) = WakeRules.next(a, a.triggerAt, ny, 1, arrive = five)!!
        val short = next(alarm("2027-03-12T23:30", ny))
        assertEquals("2027-03-13T22:30" to "2027-03-13T23:30", clock(short, ny) to short.wall)
        assertEquals(short.triggerAt, short.firstAt)
        // 同一晚不會到了 23:30 又響一次；隔天回到 23:30
        assertEquals("2027-03-14T23:30", clock(next(short), ny))
        // 起床剛好是被跳過的 02:30，08:30 要到：照樣留 6 小時，01:30 叫
        val skipped = WakeRules.next(alarm("2027-03-13T02:30", ny), at("2027-03-13T02:30", ny), ny, 1, arrive = 8 * 60 + 30)!!
        assertEquals("2027-03-14T01:30" to "2027-03-14T02:30", clock(skipped, ny) to skipped.wall)
        // 11 月多一小時的那一晚照鐘面：早到總比遲到好
        assertEquals("2027-11-06T23:30", clock(next(alarm("2027-11-05T23:30", ny)), ny))
        // 沒有跨過那一小時、或沒有日光節約的地方，都和平常一樣
        assertEquals("2027-03-14T06:00", clock(WakeRules.next(alarm("2027-03-13T06:00", ny), at("2027-03-13T06:00", ny), ny, 1, arrive = 9 * 60)!!, ny))
        assertEquals("2027-03-13T23:30", clock(WakeRules.next(alarm("2027-03-12T23:30", taipei), at("2027-03-12T23:30", taipei), taipei, 1, arrive = five)!!, taipei))
    }

    @Test fun oldRecordsWithoutAWallTimeStillRepeat() {
        val old = alarm("2026-12-29T07:00", taipei).copy(wall = "")
        assertEquals("2026-12-30T07:00", clock(next(old, taipei), taipei))
        assertEquals("2026-12-30T07:00", next(old, taipei).wall)
    }

    @Test fun nextMorningIsBookedAsSoonAsThisOneRings() {
        // 響到一半手機沒電、App 被系統關掉，明天的也已經排好了，不必等這次結束
        val a = alarm("2026-12-29T07:00", taipei)
        assertFalse(WakeRules.needsNext(a))
        assertTrue(WakeRules.needsNext(a.copy(status = WakeStatus.RINGING)))
        for (s in listOf(WakeStatus.COMPLETED, WakeStatus.EMERGENCY, WakeStatus.TIMED_OUT, WakeStatus.MISSED, WakeStatus.INTERRUPTED))
            assertTrue(s.name, WakeRules.needsNext(a.copy(status = s)))
        // 自己取消就不再重複；排過了不再排；只響一次的不排
        assertFalse(WakeRules.needsNext(a.copy(status = WakeStatus.CANCELLED)))
        assertFalse(WakeRules.needsNext(a.copy(status = WakeStatus.RINGING, renewed = true)))
        assertFalse(WakeRules.needsNext(a.copy(status = WakeStatus.RINGING, repeat = WakeRepeat.NONE)))
    }

    @Test fun cancellingTomorrowLeavesTodaysSnoozeAlone() {
        val a = alarm("2026-12-29T07:00", taipei)
        val tomorrow = next(a, taipei).copy(status = WakeStatus.SCHEDULED)
        val snoozed = a.copy(snoozed = 1, buffer = 10, triggerAt = a.triggerAt + 300_000)
        val other = alarm("2026-12-29T08:00", taipei).copy(id = "b")
        val rung = a.copy(id = "a_r1", status = WakeStatus.COMPLETED)
        // 今天正在貪睡，五分鐘後還要叫：取消明天的，不能把今天也停掉，會睡過頭
        assertEquals(listOf(tomorrow.id), WakeRules.toCancel(listOf(snoozed, tomorrow, other, rung), tomorrow.id).map { it.id })
        assertEquals(listOf("b"), WakeRules.toCancel(listOf(snoozed, tomorrow, other, rung), "b").map { it.id })
    }

    @Test fun givingUpWhileSnoozingIsNotACancellation() {
        val a = alarm("2026-12-29T07:00", taipei).copy(status = WakeStatus.SCHEDULED, snoozed = 1, buffer = 10)
        val now = a.triggerAt + 60_000
        val ended = WakeRules.stopped(a, now)
        // 已經響過了：紀錄要留、朋友的禮物拆得開、明天的照常排
        assertEquals(WakeStatus.EMERGENCY to now, ended.status to ended.finishedAt)
        assertTrue(SurpriseRules.canReveal(ended))
        assertTrue(WakeRules.needsNext(ended))
        // 還沒響過的才是取消；正在響的由「緊急停止」去停，結束的不改
        assertEquals(WakeStatus.CANCELLED to now, WakeRules.stopped(a.copy(snoozed = 0), now).let { it.status to it.finishedAt })
        listOf(a.copy(status = WakeStatus.RINGING), a.copy(status = WakeStatus.COMPLETED, finishedAt = 5)).forEach { assertEquals(it, WakeRules.stopped(it, now)) }
    }

    @Test fun phoneOffForDaysSkipsToTheNextFutureDay() {
        val a = alarm("2026-12-29T07:00", taipei)
        assertEquals("2027-01-02T07:00", clock(next(a, taipei, at("2027-01-01T09:00", taipei)), taipei))
        assertNull(WakeRules.next(a.copy(repeat = WakeRepeat.NONE), a.triggerAt, taipei, 1))
    }

    @Test fun snoozingDoesNotDelayTheNextDay() {
        val a = alarm("2026-12-29T07:00", taipei)
        val snoozed = a.copy(triggerAt = a.triggerAt + 10 * 60_000, snoozed = 2, buffer = 10)
        val second = next(snoozed, taipei, a.triggerAt + 11 * 60_000)
        assertEquals("2026-12-30T07:00", clock(second, taipei))
        assertEquals(0, second.snoozed)
        assertEquals(10, second.buffer)
        assertEquals(second.triggerAt, second.firstAt)
    }

    @Test fun theEarliestAlarmIsTheOneToShow() {
        // 抽完籤之後又設了一個更早的：首頁要寫先響的那個
        val now = at("2026-12-28T22:00", taipei)
        val late = alarm("2026-12-29T07:30", taipei).copy(id = "drawn")
        val early = alarm("2026-12-29T06:30", taipei).copy(id = "early", status = WakeStatus.ACCEPTED)
        assertEquals("early", WakeRules.soonest(listOf(late, early), now)?.id)
        // 取消的、響完的、別人的邀請還沒答應的都不算
        assertEquals("drawn", WakeRules.soonest(listOf(late, early.copy(status = WakeStatus.CANCELLED), early.copy(status = WakeStatus.INVITED)), now)?.id)
        assertNull(WakeRules.soonest(listOf(early.copy(status = WakeStatus.COMPLETED)), now))
        // 正在響的一定最先，就算另一個的時間更早（錯過了、還沒收拾）
        assertEquals("ring", WakeRules.soonest(listOf(early, late.copy(id = "ring", status = WakeStatus.RINGING)), at("2026-12-29T07:31", taipei))?.id)
        assertNull(WakeRules.soonest(listOf(early), at("2026-12-29T06:41", taipei)))
    }

    @Test fun changingAnAlarmKeepsItsIdAndTheDrawnSurprise() {
        // 朋友的驚喜包認的是鬧鐘編號：改時間、改名字、改重複都不能換一個新的編號
        val a = alarm("2026-12-29T07:00", taipei, WakeRepeat.NONE).copy(buffer = 5)
        val at = at("2026-12-29T06:40", tokyo)
        val b = WakeRules.moved(a, at, tokyo, WakeRepeat.WEEKDAYS, 10, "去學校")
        assertEquals("a", b.id)
        assertEquals(listOf(at, at), listOf(b.triggerAt, b.firstAt))
        assertEquals("2026-12-29T06:40", b.wall)
        assertEquals("Asia/Tokyo", b.zone)
        assertEquals(WakeRepeat.WEEKDAYS, b.repeat)
        assertEquals(10, b.buffer)
        assertEquals("去學校", b.name)
        assertEquals(WakeStatus.ACCEPTED, b.status)   // 要重新排進手機
        assertEquals(a.mine, b.mine)                   // 鈴聲和遊戲不動
        assertEquals(a.seed, b.seed)
        // 只搬時間：其他都照舊
        assertEquals(a.copy(triggerAt = at, origin = at, wall = "2026-12-29T06:40", zone = "Asia/Tokyo", status = WakeStatus.ACCEPTED), WakeRules.moved(a, at, tokyo))
    }

    @Test fun changingTheRingtoneOnlyTouchesTheRingtone() {
        val a = alarm("2026-12-29T07:00", taipei)
        val style = WakeOwn("早安", "rooster", false, WakeKind.COLOR, WakeDifficulty.HARD, 5, WakeCustom(9), emptyList())
        val b = WakeRules.styled(a, style)
        assertEquals(style, b.mine)
        assertEquals(a, WakeRules.styled(b, a.mine))
        // 這一次正由朋友叫：改的是自己的那一份，朋友的照樣響
        val dressed = a.copy(tone = "rec:pack-x", own = a.mine)
        assertEquals("rec:pack-x", WakeRules.styled(dressed, style).tone)
        assertEquals(style, WakeRules.styled(dressed, style).mine)
    }

    @Test fun thePlansAlarmIsFollowedThroughItsRepeats() {
        val now = at("2026-12-29T07:00", taipei)
        val first = alarm("2026-12-29T07:00", taipei)
        val second = next(first, taipei)
        val other = alarm("2026-12-30T05:00", taipei).copy(id = "b")
        // 今天響完了：接下來那一次也是「算時間」設的
        assertEquals(second.id, WakeRules.upcoming(listOf(other, first.copy(status = WakeStatus.COMPLETED), second), "a", now)?.id)
        // 記的是中間某一次的編號也一樣認得
        assertEquals(second.id, WakeRules.upcoming(listOf(second), second.id, now)?.id)
        // 貪睡中的那一次改不了，等它響完
        assertNull(WakeRules.upcoming(listOf(first.copy(snoozed = 1, triggerAt = now + 300_000)), "a", now))
        assertNull(WakeRules.upcoming(listOf(second.copy(status = WakeStatus.CANCELLED), other), "a", now))
        assertNull(WakeRules.upcoming(listOf(other), "", now))
    }

    /** 重算時間要停掉哪些舊的：同一天早上的貪睡就不用再響；別天的不能動，不然會睡過頭 */
    @Test fun planningAgainStopsTheOldMorningButNotTheSnoozeOfAnotherDay() {
        val first = alarm("2026-12-29T07:00", taipei)
        val snoozed = first.copy(snoozed = 1, triggerAt = first.triggerAt + 300_000)
        val tomorrow = next(first, taipei)
        val other = alarm("2026-12-29T07:10", taipei).copy(id = "b")
        val all = listOf(snoozed, tomorrow, other)
        fun stop(keep: String, wake: String) = WakeRules.replaced(all, "a", keep, at(wake, taipei), taipei).map { it.id }
        // 重算的是明天：今天早上的貪睡照樣會再叫
        assertEquals(emptyList<String>(), stop(tomorrow.id, "2026-12-30T06:30"))
        // 重算成今天晚一點：等一下的貪睡就不用了
        assertEquals(listOf("a"), stop(tomorrow.id, "2026-12-29T09:00"))
        // 改成另外設一個新的：原本明天的也要停，不然會響兩次
        assertEquals(listOf(tomorrow.id), stop("new", "2026-12-31T06:30"))
        assertEquals(emptyList<String>(), WakeRules.replaced(all, "", "new", at("2026-12-29T09:00", taipei), taipei).map { it.id })
    }

    @Test fun editingKeepsTheClockIChoseEvenIfThatDaySkipsIt() {
        // 紐約 3/14 沒有 02:30，那天順延到 03:30 響；隔天要回到 02:30
        val draft = alarm("2027-03-14T02:30", ny).copy(id = "draft")
        val b = WakeRules.edited(alarm("2027-03-14T07:00", ny), draft, ny)!!
        assertEquals("2027-03-14T03:30" to "2027-03-14T02:30", clock(b, ny) to b.wall)
        assertEquals("2027-03-15T02:30", clock(next(b, ny), ny))
    }

    @Test fun editingAnAlarmKeepsItsIdAndRefusesOnceItRings() {
        val a = alarm("2026-12-29T07:00", taipei)
        val draft = alarm("2026-12-29T08:30", taipei, WakeRepeat.NONE).copy(id = "draft", seed = 9, name = "開會", message = "嗨", tone = "frog", kind = WakeKind.COLOR, buffer = 10, fadeIn = true)
        val b = WakeRules.edited(a, draft, taipei)!!
        assertEquals("a" to a.seed, b.id to b.seed)
        assertEquals("2026-12-29T08:30", clock(b, taipei)); assertEquals("2026-12-29T08:30", b.wall); assertEquals(b.triggerAt, b.firstAt)
        assertEquals(listOf("開會", WakeRepeat.NONE, 10, true), listOf(b.name, b.repeat, b.buffer, b.fadeIn))
        assertEquals(draft.mine, b.mine)
        // 這一次正由朋友叫：只換掉「自己選的」，朋友的照樣用
        val friend = WakeRules.edited(a.copy(own = a.mine, tone = "rec:pack-x", owner = "阿明"), draft, taipei)!!
        assertEquals("rec:pack-x" to draft.mine, friend.tone to friend.mine)
        // 正在響、貪睡中、已經結束的不能改
        listOf(a.copy(status = WakeStatus.RINGING), a.copy(snoozed = 1), a.copy(status = WakeStatus.COMPLETED), a.copy(status = WakeStatus.CANCELLED))
            .forEach { assertNull(WakeRules.edited(it, draft, taipei)) }
    }
}
