package com.example.myapplicationproject

import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.remote.RemoteRules
import com.example.myapplicationproject.utils.Review
import com.example.myapplicationproject.utils.TimeCalculator
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class NewFeatureTest {
    private fun at(day: Int, hour: Int) = Calendar.getInstance().apply { clear(); set(2026, Calendar.JUNE, day, hour, 0) }.timeInMillis
    private fun weekdayOf(millis: Long) = Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.DAY_OF_WEEK)

    @Test fun nextTripSkipsUncheckedDays() {
        // 2026-06-01 是週一；只勾週三
        val trip = Trip(arrivalDeadline = at(1, 8), weekdays = 1 shl (Calendar.WEDNESDAY - 1))
        val next = TimeCalculator.getNextTripTimes(trip, emptyList(), at(1, 5))!!
        assertEquals(Calendar.WEDNESDAY, weekdayOf(next.targetArrivalMillis))
        assertEquals(at(3, 8), next.targetArrivalMillis)
        assertFalse(next.isBetweenDepartureAndArrival)
    }

    @Test fun onlyTodayCheckedAndAlreadyPassedGoesToNextWeek() {
        val trip = Trip(arrivalDeadline = at(1, 8), weekdays = 1 shl (Calendar.MONDAY - 1))
        assertEquals(at(8, 8), TimeCalculator.getNextTripTimes(trip, emptyList(), at(1, 9))!!.targetArrivalMillis)
    }

    @Test fun geofenceWindowsIgnoreUncheckedDays() {
        val trip = Trip(arrivalDeadline = at(1, 8), weekdays = 1 shl (Calendar.WEDNESDAY - 1))
        assertEquals(1, TimeCalculator.getTripWindows(trip, emptyList(), at(2, 12)).size)
    }

    @Test fun reviewNamesTheBiggestGapFirst() {
        val log = TripLog(isComplete = true, actualPrepMins = 28, actualTravelMins = 30, actualLastMileMins = 5)
        assertEquals("比預估多花：路上 15 分鐘、準備 8 分鐘", Review.missed(20, 15, 10, log))
        assertEquals("每一段都在預估內。", Review.missed(30, 30, 10, log))
        assertEquals("這次打卡不完整，無法比較。", Review.missed(20, 15, 10, TripLog()))
    }

    @Test fun reviewOnlyListsWhatWasReallyRecorded() {
        val byHand = TripLog(isComplete = true, actualPrepMins = 28, actualTravelMins = 30, actualLastMileMins = 5)
        assertEquals(listOf("準備 28 分鐘", "路上 30 分鐘", "下車後走路 5 分鐘"), Review.parts(byHand))
        assertEquals("", Review.auto(byHand))
        // 定位記的是「到了附近」，那之後還有停車，不能寫成走路
        val auto = byHand.copy(leftHomeAuto = true, parkedAuto = true)
        assertEquals("到附近之後 5 分", Review.parts(auto, "分").last())
        assertEquals("出門、到附近的時間由定位自動記錄", Review.auto(auto))
        assertEquals("沒按到的不寫成 0 分鐘", listOf("準備 28 分鐘"), Review.parts(TripLog(actualPrepMins = 28)))
    }

    @Test fun releaseRequiresHttps() {
        assertEquals("https://a.example", RemoteRules.cleanUrl(" https://a.example/ ", false))
        assertNull(RemoteRules.cleanUrl("http://a.example", false))
        assertNotNull(RemoteRules.cleanUrl("http://10.0.2.2:8787", true))
        assertNull(RemoteRules.cleanUrl("file:///etc", true))
        assertNull(RemoteRules.cleanUrl("https://a.example?x=1", false))
        // 正式的朋友伺服器：前面多一個記號，其他規則一樣
        assertEquals("firebase+https://a.example", RemoteRules.cleanUrl("firebase+https://a.example/", false))
        assertNull(RemoteRules.cleanUrl("firebase+http://a.example", false))
        assertNull(RemoteRules.cleanUrl("firebase+", true))
    }

    @Test fun everyLocalStatusReportsSomethingTheServerAccepts() {
        val accepted = setOf("delivered", "scheduled", "ringing", "done", "stopped", "timeout", "missed", "declined")
        WakeStatus.entries.forEach { assertTrue(RemoteRules.report(it) in accepted) }
        assertEquals("done", RemoteRules.report(WakeStatus.COMPLETED))
        assertNotEquals("done", RemoteRules.report(WakeStatus.EMERGENCY))
    }

    @Test fun toneIdsCannotEscapeTheRecordingFolder() {
        assertTrue(WakeAudio.valid("duck"))
        assertTrue(WakeAudio.valid("rec:remote-12ab"))
        assertFalse(WakeAudio.valid("rec:../x"))
        assertFalse(WakeAudio.valid("content://private"))
    }

    @Test fun friendNicknameComesFromTheSenderId() {
        assertEquals("小葵", WakeStore.name("remote:abc:" + RemoteRules.safeName("小葵")))
        assertEquals("a：b", WakeStore.name("remote:abc:" + RemoteRules.safeName("a:b")))
    }

    @Test fun customDifficultyUsesWakerSettings() {
        val a = WakeAlarm("c","a","b",2000,"UTC","早","安","duck",true,WakeKind.MATH,WakeDifficulty.CUSTOM,12,true,7,
            custom = WakeCustom(max = 7, pairs = 5))
        assertNull(WakeRules.validate(a, 0))
        assertEquals(12, a.target)
        assertEquals(10, WakeRules.board(a).size)
        repeat(200) { seed ->
            val q = WakeRules.math(a.copy(seed = seed))
            val x = q.text.split(" ")[0].toInt()
            assertTrue(q.text, x in 2..14)
        }
        assertNotNull(WakeRules.validate(a.copy(count = 31), 0))
        assertNotNull(WakeRules.validate(a.copy(custom = WakeCustom(max = 100)), 0))
    }

    @Test fun customQuestionsWrittenByTheWaker() {
        val quiz = WakeRules.parseQuiz("我最愛喝什麼=珍奶\n\n 1+1 ＝ 2 ")!!
        assertEquals(listOf(com.example.myapplicationproject.wake.WakeQuiz("我最愛喝什麼", "珍奶"), com.example.myapplicationproject.wake.WakeQuiz("1+1", "2")), quiz)
        assertNull(WakeRules.parseQuiz("沒有答案"))
        var a = WakeAlarm("q","a","b",2000,"UTC","早","安","duck",true,WakeKind.QUIZ,WakeDifficulty.EASY,3,true,7,
            status = WakeStatus.RINGING, startedAt = 2000, quiz = quiz)
        assertNull(WakeRules.validate(a, 0))
        assertNotNull(WakeRules.validate(a.copy(quiz = emptyList()), 0))
        assertEquals(2, a.target)
        repeat(3) { a = WakeRules.answerText(a, "奶茶") }
        assertEquals(3, a.wrong)
        assertTrue(WakeRules.hint(a)!!.contains("珍"))
        a = WakeRules.answerText(a, " 珍 奶 ")
        assertEquals(1, a.round)
        assertNull(WakeRules.hint(a))  // 換題後重新計算，不會一開始就給提示
        assertEquals("7", WakeRules.parseQuiz("3+4=?=7")!![0].a)
        a = WakeRules.answerText(a, "2")
        assertTrue(WakeRules.canFinish(a))
    }

    @Test fun repeatingAlarmFindsNextDay() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val friday = 1_766_732_400_000L  // 2025-12-26（五）07:00 UTC
        val day = 86_400_000L
        fun next(repeat: com.example.myapplicationproject.wake.WakeRepeat, now: Long = friday) =
            com.example.myapplicationproject.wake.WakeTime.nextWall("2025-12-26T07:00", repeat, now, utc)?.second
        assertNull(next(com.example.myapplicationproject.wake.WakeRepeat.NONE))
        assertEquals(friday + day, next(com.example.myapplicationproject.wake.WakeRepeat.DAILY))
        assertEquals(friday + 3 * day, next(com.example.myapplicationproject.wake.WakeRepeat.WEEKDAYS))
        assertEquals(friday + 7 * day, next(com.example.myapplicationproject.wake.WakeRepeat.WEEKLY))
        // 手機關機好幾天：跳過已經過去的日子
        assertEquals(friday + 5 * day, next(com.example.myapplicationproject.wake.WakeRepeat.DAILY, friday + 4 * day + 1))
    }

}
