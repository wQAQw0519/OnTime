package com.example.myapplicationproject

import com.example.myapplicationproject.wake.*
import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

class WakeTimeTest {
    @Test fun anAlarmThatIsAlreadyDueIsNotPushedLaterByAZoneChange() {
        // 時間已經到、正要響的那一刻剛好換時區：照響，不能變成幾小時後才響
        val due = WakeTime.instant("2026-12-30T07:00", taipei)!!
        val a = seven(due)
        for (zone in listOf("Europe/London", "Asia/Tokyo")) assertNull(zone, WakeTime.rezone(a, TimeZone.getTimeZone(zone), due + 60_000))
        // 飛行時手機關機、早就過了：到了當地還沒到 07:00，就等當地的 07:00
        assertEquals(WakeTime.instant("2026-12-30T07:00", la), WakeTime.rezone(a, la, due + 2 * 3_600_000)!!.triggerAt)
    }
    private fun seven(at: Long) = WakeAlarm("a", "local:self", "local:self", at, "Asia/Taipei", "起床", "", "gentle", true, WakeKind.MATH, WakeDifficulty.EASY, 3, true, 1,
        status = WakeStatus.SCHEDULED, wall = "2026-12-30T07:00", origin = at)

    private val taipei = TimeZone.getTimeZone("Asia/Taipei")
    private val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
    private val la = TimeZone.getTimeZone("America/Los_Angeles")
    private val ny = TimeZone.getTimeZone("America/New_York")
    private fun at(wall: String, zone: TimeZone) = WakeTime.instant(wall, zone)!!
    private fun alarm(wall: String, zone: TimeZone) = WakeAlarm("a", "local:self", "local:self", at(wall, zone), zone.id,
        "起床", "", "duck", true, WakeKind.MATH, WakeDifficulty.EASY, 3, true, 1, wall = wall)

    @Test fun wallTimeRoundTrips() {
        val t = at("2026-12-28T07:00", tokyo)
        assertEquals("2026-12-28T07:00", WakeTime.wall(t, tokyo))
        assertEquals("2026-12-28T06:00", WakeTime.wall(t, taipei))
        assertNull(WakeTime.instant("明天七點", tokyo))
    }

    @Test fun theClockIPickIsTheNextTimeItComes() {
        val now = at("2026-12-28T07:00", tokyo) + 20_000 // 07:00:20 選 07:01，40 秒後就要響
        assertEquals("2026-12-28T07:01", WakeTime.picked("07:01", null, now, tokyo))
        // 已經到了的那一分鐘才算明天
        assertEquals("2026-12-29T07:00", WakeTime.picked("07:00", null, now, tokyo))
        assertEquals("2026-12-29T07:00", WakeTime.picked("07:00", null, at("2026-12-28T07:00", tokyo), tokyo))
        // 自己挑過日期就照那天；那天的這個時間已經過了，就是最近的下一次
        assertEquals("2026-12-31T07:00", WakeTime.picked("07:00", "2026-12-31", now, tokyo))
        assertEquals("2026-12-29T06:30", WakeTime.picked("06:30", "2026-12-28", now, tokyo))
    }

    @Test fun theClockIPickSurvivesTheDayThatSkipsIt() {
        // 紐約 2027/3/14 的 02:00 直接跳到 03:00。前一晚設每天 02:30：那天順延到 03:30，但記得的還是 02:30，隔天才不會跟著變成 03:30
        val night = at("2027-03-13T23:30", ny)
        assertEquals("2027-03-14T02:30", WakeTime.picked("02:30", null, night, ny))
        assertEquals("2027-03-14T02:30", WakeTime.picked("02:30", "2027-03-14", at("2027-03-01T12:00", ny), ny))
        assertEquals("03:30", WakeTime.clock(at("2027-03-14T02:30", ny), ny))
        assertEquals("2027-03-15T02:30", WakeTime.nextWall("2027-03-14T02:30", WakeRepeat.DAILY, at("2027-03-14T02:30", ny), ny)!!.first)
    }

    @Test fun aClockThatComesTwiceMeansTheFirstTime() {
        // 紐約 2027/11/7 的 02:00 退回 01:00，01:30 有兩次：第一次就響，寧可早也不要晚一小時；第二次不再響
        val first = at("2027-11-07T00:30", ny) + 3_600_000L
        assertEquals(first, at("2027-11-07T01:30", ny))
        assertEquals("2027-11-08T01:30", WakeTime.nextWall("2027-11-07T01:30", WakeRepeat.DAILY, first, ny)!!.first)
        // 02:00 以後只有一次，照平常；沒有日光節約的地方不受影響
        assertEquals(first + 2 * 3_600_000L, at("2027-11-07T02:30", ny))
        assertEquals("2027-11-07T01:30", WakeTime.wall(at("2027-11-07T01:30", taipei), taipei))
    }

    @Test fun theWakeUpClockIsCountedBackFromTheArrivalClock() {
        // 05:00 要到、要 5 小時 30 分：鐘面上是前一晚 23:30。少一小時的那一晚實際 22:30 就要起來，但記的還是 23:30，之後每天才對
        val long = 330 * 60_000L
        for (day in listOf("2027-03-13", "2027-03-14", "2027-03-15", "2027-11-07")) {
            val arrive = at("${day}T05:00", ny)
            assertEquals(day, "23:30", WakeTime.before(arrive, arrive - long, ny).takeLast(5))
        }
        assertEquals("2027-03-13T23:30", WakeTime.before(at("2027-03-14T05:00", ny), at("2027-03-14T05:00", ny) - long, ny))
        assertEquals("22:30", WakeTime.clock(at("2027-03-14T05:00", ny) - long, ny))
    }

    @Test fun aFriendsClockShowsWhichDayItIsThere() {
        val now = at("2026-12-28T08:08", taipei)
        assertEquals("（昨\u2060天）", WakeTime.nowWord(now, taipei, la))
        assertEquals("", WakeTime.nowWord(now, taipei, tokyo))
        assertEquals("（明\u2060天）", WakeTime.nowWord(at("2026-12-28T23:30", taipei), taipei, tokyo))
    }

    @Test fun taiwanToJapanShowsBothClocks() {
        val t = at("2026-12-28T07:00", tokyo)
        assertEquals("07:00", WakeTime.clock(t, tokyo))
        assertEquals("06:00", WakeTime.clock(t, taipei))
        assertEquals(0, WakeTime.dayOffset(t, taipei, tokyo))
    }

    @Test fun taiwanToUsCrossesTheDateLine() {
        // 洛杉磯 12/27 早上 7 點，台灣已經是 12/27 晚上 11 點（同一天）
        val morning = at("2026-12-27T07:00", la)
        assertEquals("23:00", WakeTime.clock(morning, taipei))
        assertEquals(0, WakeTime.dayOffset(morning, taipei, la))
        // 洛杉磯 12/27 晚上 9 點，台灣是 12/28 下午 1 點：對方是昨天
        val evening = at("2026-12-27T21:00", la)
        assertEquals("13:00", WakeTime.clock(evening, taipei))
        assertEquals(-1, WakeTime.dayOffset(evening, taipei, la))
        assertEquals("對方是昨天", WakeTime.dayWord(-1))
        // 反過來：人在洛杉磯幫台灣朋友設明早 7 點
        val forTaiwan = at("2026-12-28T07:00", taipei)
        assertEquals(1, WakeTime.dayOffset(forTaiwan, la, taipei))
        assertEquals("對方是明天", WakeTime.dayWord(1))
    }

    @Test fun daylightSavingKeepsTheLocalClock() {
        // 紐約 2027/3/14 開始日光節約：前一天與當天早上 7 點相隔 23 小時，不是 24
        val before = at("2027-03-13T07:00", ny)
        val after = at("2027-03-14T07:00", ny)
        assertEquals(23 * 3_600_000L, after - before)
        // 每天重複的鬧鐘跨過日光節約，仍是當地 7 點
        val next = WakeTime.nextWall("2027-03-13T07:00", WakeRepeat.DAILY, before + 1, ny)!!.second
        assertEquals("2027-03-14T07:00", WakeTime.wall(next, ny))
        // 台灣這邊看到的時刻跟著差一小時：前一天是晚上 8 點，當天是晚上 7 點
        assertEquals("20:00", WakeTime.clock(before, taipei))
        assertEquals("19:00", WakeTime.clock(after, taipei))
        // 被跳過的 02:30 順延，不會回傳 null
        assertNotNull(WakeTime.instant("2027-03-14T02:30", ny))
    }

    @Test fun travellingKeepsTheSameLocalTime() {
        val a = alarm("2026-12-28T07:00", taipei)
        val now = at("2026-12-27T20:00", taipei)
        // 飛到東京：改成東京早上 7 點，比原本早一小時
        val moved = WakeTime.rezone(a, tokyo, now)!!.triggerAt
        assertEquals("2026-12-28T07:00", WakeTime.wall(moved, tokyo))
        assertEquals(a.triggerAt - 3_600_000L, moved)
        // 沒換時區、或舊資料沒有牆上時間：不動
        assertNull(WakeTime.rezone(a, taipei, now))
        assertNull(WakeTime.rezone(a.copy(wall = ""), tokyo, now))
    }

    @Test fun travellingPastTheLocalTimeRingsSoonOrKeepsTheOldMoment() {
        val a = alarm("2026-12-28T07:00", taipei)
        // 到東京時當地已經 07:05：馬上響
        val justPast = at("2026-12-28T07:05", tokyo)
        assertEquals(justPast + 2000, WakeTime.rezone(a, tokyo, justPast)!!.triggerAt)
        // 當地已經 07:30（超過 10 分鐘）：維持原本的時刻，不漏掉
        assertNull(WakeTime.rezone(a, tokyo, at("2026-12-28T07:30", tokyo)))
    }
}
