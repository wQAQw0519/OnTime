package com.example.myapplicationproject

import com.example.myapplicationproject.models.ALL_DAYS
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.utils.CheckInRules
import com.example.myapplicationproject.utils.TimeCalculator
import com.example.myapplicationproject.utils.TripNow
import com.example.myapplicationproject.utils.TripReminders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** 只去一次、每週固定去、不用了：三種行程各自哪幾天算數、排哪些提醒。換了時區，幾點要到還是當地的那個時間。 */
class TripDaysTest {
    private lateinit var originalZone: TimeZone
    @Before fun setZone() { originalZone = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("Asia/Taipei")) }
    @After fun restoreZone() = TimeZone.setDefault(originalZone)

    /** 2026 年 12 月的某個時刻，照手機現在的時區。12/16 是週三 */
    private fun at(day: Int, h: Int, m: Int = 0) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, h, m, 0) }.timeInMillis
    private val wednesday = 1 shl 3

    // 09:00 要到；路上 20、停車 4 → 08:36 出門；準備 30 → 08:06 開始準備
    private fun trip(repeat: TripRepeat, days: Int = ALL_DAYS, wall: String = "2026-12-16T09:00") = Trip(id = "t", destinationName = "學校", wall = wall, repeat = repeat,
        weekdays = days, arrivalDeadline = 0, createdAt = 0, prepMins = 30, travelMins = 20, lastMileMins = 4, bufferMins = 0, mustBringItems = "鑰匙,學生證")
    private fun next(t: Trip, now: Long, logs: List<TripLog> = emptyList(), checkingIn: Boolean = false) = TimeCalculator.getNextTripTimes(t, logs, now, checkingIn)
    private fun arrived(time: Long) = listOf(TripLog(id = "l", tripId = "t", arrivedTime = time))

    @Test fun 只去一次_還沒到那天就看那一趟() {
        val r = next(trip(TripRepeat.ONCE), at(14, 20))!!
        assertEquals(at(16, 9), r.targetArrivalMillis)
        assertEquals(at(16, 8, 36), r.calcResult.latestDepartureTime)
        assertFalse(r.isBetweenDepartureAndArrival)
    }

    @Test fun 只去一次_過了就沒有行程_不會變成每天() {
        assertNull(next(trip(TripRepeat.ONCE), at(16, 10, 1)))
        assertNull(next(trip(TripRepeat.ONCE), at(17, 7)))
    }

    @Test fun 已經出門打卡_晚到也還留著_到得了按到了() {
        val t = trip(TripRepeat.ONCE)
        assertEquals(at(16, 9), next(t, at(16, 11, 30), checkingIn = true)?.targetArrivalMillis)
        assertNull(next(t, at(16, 12, 1), checkingIn = true))
    }

    @Test fun 打卡到了_這一趟就結束() {
        val now = at(16, 8, 56)
        assertNull(next(trip(TripRepeat.ONCE), now, arrived(at(16, 8, 55))))
        assertEquals(at(17, 9), next(trip(TripRepeat.WEEKLY), now, arrived(at(16, 8, 55)))?.targetArrivalMillis)
        // 昨天的打卡不能把今天這一趟也當成結束
        assertEquals(at(16, 9), next(trip(TripRepeat.WEEKLY), now, arrived(at(15, 8, 55)))?.targetArrivalMillis)
    }

    @Test fun 同一天到了之後又算一趟_新的那趟還在() {
        // 08:55 到學校按了「到了」；09:05 再算一趟，10:30 要到、10:06 出門
        val second = trip(TripRepeat.ONCE, wall = "2026-12-16T10:30").copy(createdAt = at(16, 9, 5))
        assertEquals(at(16, 10, 30), next(second, at(16, 9, 6), arrived(at(16, 8, 55)))?.targetArrivalMillis)
        assertNull("新的那趟自己到了才算結束", next(second, at(16, 10, 21), arrived(at(16, 10, 20))))
    }

    @Test fun 按了到了之後_進出住處就不再幫這一趟打卡() {
        fun counts(now: Long, logs: List<TripLog>) = CheckInRules.isWithinTripWindow(now, TimeCalculator.getTripWindows(trip(TripRepeat.ONCE), logs, now))
        assertTrue(counts(at(16, 9, 30), emptyList()))
        assertFalse(counts(at(16, 9, 30), arrived(at(16, 8, 55))))
    }

    @Test fun 提早到了_這一趟就不再提醒出門() {
        // 08:36 才該出門，08:20 就到了
        fun leave(t: Trip) = TripReminders.wanted(t, arrived(at(16, 8, 20)), at(16, 8, 21)).firstOrNull { it.kind == TripReminders.Kind.DEPARTURE }?.at
        assertNull(leave(trip(TripRepeat.ONCE)))
        assertEquals("每週固定的接著排明天", at(17, 8, 36), leave(trip(TripRepeat.WEEKLY)))
    }

    @Test fun 每週固定_出門時間過了還是看今天這一趟() {
        val r = next(trip(TripRepeat.WEEKLY), at(16, 8, 50))!!
        assertEquals(at(16, 9), r.targetArrivalMillis)
        assertTrue(r.isBetweenDepartureAndArrival)
        assertEquals("已過出門時間", TimeCalculator.departureCountdownText(r, at(16, 8, 50)))
    }

    @Test fun 每週固定_這一趟結束後換下一個有勾的日子() {
        assertEquals(at(23, 9), next(trip(TripRepeat.WEEKLY, wednesday), at(16, 10, 1))?.targetArrivalMillis)
        assertEquals(at(16, 9), next(trip(TripRepeat.WEEKLY, wednesday), at(14, 20))?.targetArrivalMillis)
    }

    @Test fun 剛設好的每週行程_從第一次那天才開始算() {
        // 今天 09:20 才設「每天 09:00」：第一次是明天，不能說今天已經過了出門時間
        val t = trip(TripRepeat.WEEKLY, wall = "2026-12-17T09:00")
        assertEquals(at(17, 9), next(t, at(16, 9, 20))?.targetArrivalMillis)
        assertFalse(CheckInRules.isWithinTripWindow(at(16, 8, 40), TimeCalculator.getTripWindows(t, emptyList(), at(16, 8, 40))))
        assertEquals(at(17, 8, 36), reminders(t, at(16, 7))[leave])
    }

    @Test fun 不用了_哪一天都沒有_也不記打卡() {
        val t = trip(TripRepeat.OFF)
        assertNull(next(t, at(14, 20)))
        assertNull(next(t, at(16, 8, 50)))
        assertTrue(TimeCalculator.getTripWindows(t, emptyList(), at(16, 8, 40)).isEmpty())
    }

    @Test fun 只去一次_只有那天進出住處才算打卡() {
        fun counts(now: Long) = CheckInRules.isWithinTripWindow(now, TimeCalculator.getTripWindows(trip(TripRepeat.ONCE), emptyList(), now))
        assertFalse(counts(at(15, 8, 40)))
        assertTrue(counts(at(16, 8, 40)))
        assertFalse(counts(at(17, 8, 40)))
    }

    @Test fun 換了時區_還是當地的九點要到() {
        val inTaipei = at(16, 9)
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        for (kind in listOf(TripRepeat.ONCE, TripRepeat.WEEKLY)) {
            val r = next(trip(kind).copy(arrivalDeadline = inTaipei), at(16, 6))!!
            assertEquals(at(16, 9), r.targetArrivalMillis)
            assertEquals(at(16, 8, 36), r.calcResult.latestDepartureTime)
        }
    }

    @Test fun 舊資料沒有牆上時間_照原本存的時刻() {
        val t = trip(TripRepeat.WEEKLY, wall = "").copy(arrivalDeadline = at(10, 8, 30))
        assertEquals(at(14, 8, 30), next(t, at(14, 6))?.targetArrivalMillis)
    }

    // ---- 提醒 ----
    private fun reminders(t: Trip, now: Long) = TripReminders.wanted(t, emptyList(), now).associate { it.kind to it.at }
    private val evening = TripReminders.Kind.EVENING
    private val leave = TripReminders.Kind.DEPARTURE

    @Test fun 只去一次_提醒只響那一次() {
        assertEquals(mapOf(evening to at(15, 21), leave to at(16, 8, 36)), reminders(trip(TripRepeat.ONCE), at(14, 20)))
        assertEquals(mapOf(leave to at(16, 8, 36)), reminders(trip(TripRepeat.ONCE), at(15, 22)))
        assertEquals(emptyMap<TripReminders.Kind, Long>(), reminders(trip(TripRepeat.ONCE), at(16, 8, 36)))
    }

    @Test fun 每週固定_響完就排下一個有勾的日子() {
        val t = trip(TripRepeat.WEEKLY, wednesday)
        assertEquals(mapOf(evening to at(15, 21), leave to at(16, 8, 36)), reminders(t, at(14, 20)))
        // 前一晚的已經過了，出門的還沒：兩個各自找下一次
        assertEquals(mapOf(evening to at(22, 21), leave to at(16, 8, 36)), reminders(t, at(15, 21)))
        assertEquals(mapOf(evening to at(22, 21), leave to at(23, 8, 36)), reminders(t, at(16, 8, 36)))
    }

    @Test fun 關掉的提醒不排_另一個照樣一直排下去() {
        val noLeave = trip(TripRepeat.WEEKLY).copy(remindDeparture = false)
        assertEquals(mapOf(evening to at(16, 21)), reminders(noLeave, at(15, 21)))
        val noEvening = trip(TripRepeat.WEEKLY).copy(remindEveningBefore = false)
        assertEquals(mapOf(leave to at(16, 8, 36)), reminders(noEvening, at(14, 20).coerceAtLeast(at(15, 9))))
        assertEquals(emptyMap<TripReminders.Kind, Long>(), reminders(noLeave.copy(remindEveningBefore = false), at(14, 20)))
    }

    @Test fun 不用了_什麼都不提醒() = assertEquals(emptyMap<TripReminders.Kind, Long>(), reminders(trip(TripRepeat.OFF), at(14, 20)))

    @Test fun 前一晚的提醒寫清楚去哪裡_幾點出門_帶什麼() {
        fun words(t: Trip) = TripReminders.wanted(t, emptyList(), at(14, 20)).first { it.kind == evening }.let { it.title to it.text }
        assertEquals("明天 08:36 出門" to "去學校，09:00 要到。記得帶：鑰匙、學生證", words(trip(TripRepeat.ONCE)))
        assertEquals("明天 08:36 出門" to "去學校，09:00 要到。早點休息。", words(trip(TripRepeat.ONCE).copy(mustBringItems = "")))
    }

    /** 00:30 要到、路上 46 分：前一天 23:44 就要出門。前一晚的提醒看的是出門那天，不是要到的那天，不然會叫人晚一天出門 */
    @Test fun 半夜前就要出門_提醒看的是出門那天() {
        val both = TripReminders.wanted(trip(TripRepeat.ONCE, wall = "2026-12-16T00:30").copy(travelMins = 42), emptyList(), at(14, 20)).associateBy { it.kind }
        both.getValue(evening).let {
            assertEquals("明天 23:44 出門" to "去學校，隔天 00:30 要到。記得帶：鑰匙、學生證", it.title to it.text)
            assertEquals(at(14, 21), it.at)
        }
        both.getValue(leave).let { assertEquals("去學校，隔天 00:30 要到" to at(15, 23, 44), it.text to it.at) }
    }

    /** 手機關機時錯過的提醒：開機後還有用的才補 */
    @Test fun 關機錯過的提醒_還有用才補() {
        fun evening(now: Long) = TripReminders.stillUseful(TripReminders.Kind.EVENING, at(15, 21), now)
        assertTrue(evening(at(15, 23, 50)))
        assertFalse("過了半夜，通知上的「明天」就不對了", evening(at(16, 0, 5)))
        fun leave(now: Long) = TripReminders.stillUseful(TripReminders.Kind.DEPARTURE, at(16, 8, 36), now)
        assertTrue(leave(at(16, 8, 45)))
        assertFalse("晚太多，人可能已經在路上了", leave(at(16, 8, 46)))
    }

    /** 首頁寫「今天去學校」：看的是出門那天，半夜已經在路上了也還是今天 */
    @Test fun 首頁說的是出門那一天() {
        val late = trip(TripRepeat.ONCE, wall = "2026-12-16T00:30").copy(travelMins = 42)
        fun says(t: Trip, now: Long) = TripNow(t, emptyList(), next(t, now)!!).day(now)
        assertEquals("今天", says(late, at(15, 20)))
        assertEquals("今天", says(late, at(16, 0, 10)))
        assertEquals("明天", says(trip(TripRepeat.ONCE), at(15, 20)))
    }

    @Test fun 每週固定而且半夜前就要出門_下一次的前一晚也排得到() {
        val t = trip(TripRepeat.WEEKLY, wednesday, wall = "2026-12-16T00:30").copy(travelMins = 42)
        assertEquals(mapOf(evening to at(21, 21), leave to at(15, 23, 44)), reminders(t, at(14, 21)))
    }

    /** 手機鎖著放在桌上，別人也看得到通知：標題不寫地方，另外有一份內容也不寫 */
    @Test fun 鎖著時的提醒不寫要去哪裡_時間和要帶的還在() {
        val both = TripReminders.wanted(trip(TripRepeat.ONCE), emptyList(), at(14, 20)).associateBy { it.kind }
        assertEquals("明天 08:36 出門" to "09:00 要到。記得帶：鑰匙、學生證", both.getValue(evening).let { it.title to it.locked })
        assertEquals("該出門了" to "09:00 要到", both.getValue(leave).let { it.title to it.locked })
    }

    @Test fun 試一次前一晚提醒_就算去過了或關掉了也看得到那則長怎樣() {
        val real = "明天 08:36 出門" to "去學校，09:00 要到。記得帶：鑰匙、學生證"
        for (t in TripRepeat.entries.map { trip(it) } + trip(TripRepeat.ONCE).copy(remindEveningBefore = false))
            for (now in listOf(at(14, 20), at(15, 22), at(18, 9))) TripReminders.example(t, now).let { assertEquals(real, it.title to it.text) }
    }
}
