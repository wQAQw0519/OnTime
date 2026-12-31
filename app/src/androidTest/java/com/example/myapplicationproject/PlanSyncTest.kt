package com.example.myapplicationproject

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanChoice
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.utils.TripNow
import com.example.myapplicationproject.wake.SurpriseRules
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeReceiver
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeStats
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/** 「算時間」確認之後：鬧鐘、首頁的行程、提醒是同一套時間；再算一次是改原本的鬧鐘，不是多一個。 */
@RunWith(AndroidJUnit4::class)
class PlanSyncTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone get() = TimeZone.getDefault()
    private lateinit var borrowed: Borrowed

    @Before fun borrow() { borrowed = Borrowed(c, "plan_prefs") }
    @After fun giveBack() = borrowed.giveBack()

    private val routine = Routine("公司", listOf(Leg(Mode.SCOOTER, 20)), listOf(PrepItem("換衣服", 10)), 10)
    private val style = WakeOwn("早安", "duck", true, WakeKind.COLOR, WakeDifficulty.NORMAL, 4, WakeCustom(), emptyList())
    /** days 天後的 clock */
    private fun at(days: Int, clock: String) = WakeTime.instant(WakeTime.wall(System.currentTimeMillis() + days * 86_400_000L, zone).take(10) + "T" + clock, zone)!!
    private fun choice(arriveAt: Long, days: Int = 0, r: Routine = routine, own: WakeOwn = style) = PlanChoice(r, arriveAt, days, bring = "鑰匙", style = own)
    private fun trip() = DatabaseHelper(c).use { it.getTrips().single() }
    private fun pending() = borrowed.mine().filter { it.status in WakeRules.pending }
    /** 這個鬧鐘有沒有真的排進手機 */
    private fun booked(id: String) = PendingIntent.getBroadcast(c, 0, Intent(c, WakeReceiver::class.java).setAction("ontime.WAKE").setData(Uri.parse("ontime://wake/$id")),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null
    private fun change(a: WakeAlarm, how: (WakeAlarm) -> WakeAlarm) = WakeStore(c).use { it.change(a.id, action = how)!! }

    @Test fun aOneTimePlanSetsOneAlarmAndOneTrip() {
        val arrive = at(2, "09:00")
        val a = PlanSync.confirm(c, choice(arrive))
        assertEquals(listOf(a), borrowed.mine())
        assertEquals(PlanSync.plan(PlanStore(c), alarm = a)!!.wakeAt, a.triggerAt)
        assertEquals(WakeStatus.SCHEDULED, a.status)
        assertTrue(booked(a.id))
        assertEquals("去公司" to WakeRepeat.NONE, a.name to a.repeat)
        assertEquals(10, a.buffer)
        assertEquals(style, a.mine)
        val t = trip()
        assertEquals(listOf("公司", "鑰匙", TripRepeat.ONCE, WakeTime.wall(arrive, zone)), listOf(t.destinationName, t.mustBringItems, t.repeat, t.wall))
        assertEquals(listOf(a.id, arrive, 0, routine), PlanStore(c).let { listOf(it.alarmId, it.arriveAt, it.days, it.last) })
    }

    @Test fun planningAgainChangesTheSameAlarmSoTheSurpriseStays() {
        val first = PlanSync.confirm(c, choice(at(2, "09:00")))
        val second = PlanSync.confirm(c, choice(at(3, "10:30"), own = style.copy(tone = "gentle", count = 2)))
        assertEquals(listOf(second), borrowed.mine())
        assertEquals(first.id to first.seed, second.id to second.seed)
        assertEquals(PlanSync.plan(PlanStore(c), alarm = second)!!.wakeAt, second.triggerAt)
        assertEquals("gentle" to 2, second.tone to second.count)
        assertTrue(booked(second.id))
        assertEquals(WakeTime.wall(at(3, "10:30"), zone), trip().wall)
    }

    @Test fun aWeeklyPlanRepeatsTheAlarmAndTheTrip() {
        val monToFri = 0b0111110
        val arrive = PlanTrip.arrival(9 * 60, "", monToFri, System.currentTimeMillis() + 86_400_000L)
        val a = PlanSync.confirm(c, choice(arrive, monToFri))
        assertEquals(WakeRepeat.WEEKDAYS, a.repeat)
        assertEquals(TripRepeat.WEEKLY to monToFri, trip().let { it.repeat to it.weekdays })
        assertEquals(monToFri, PlanStore(c).days)
        // 改成只去一次：鬧鐘也不再重複
        assertEquals(WakeRepeat.NONE, PlanSync.confirm(c, choice(at(3, "09:00"))).repeat)
        assertEquals(TripRepeat.ONCE, trip().repeat)
    }

    @Test fun theNextMorningOfARepeatingPlanIsStillThePlansAlarm() {
        val a = PlanSync.confirm(c, choice(PlanTrip.arrival(9 * 60, "", 0b1111111, System.currentTimeMillis() + 86_400_000L), 0b1111111))
        val next = WakeRules.next(a, a.triggerAt, zone, 7)!!
        WakeStore(c).use { it.insert(next) }
        change(a) { it.copy(status = WakeStatus.COMPLETED, finishedAt = a.triggerAt, renewed = true) }
        assertEquals(next.id, PlanSync.alarm(c)?.id)
        // 出門時間照那一天算
        assertEquals(PlanSync.plan(PlanStore(c), alarm = a)!!.leaveAt + 86_400_000L, PlanSync.plan(PlanStore(c), alarm = next)!!.leaveAt)
        // 路上時間變了：改的是還沒響的那一次，之後也照樣每天響
        assertTrue(PlanSync.apply(c, PlanSync.alarm(c), routine.copy(legs = listOf(Leg(Mode.SCOOTER, 40)))))
        val moved = pending().single()
        assertEquals(next.id to WakeRepeat.DAILY, moved.id to moved.repeat)
        assertTrue(moved.triggerAt < next.triggerAt && moved.triggerAt > next.triggerAt - 60 * 60_000L)
        assertEquals(WakeTime.wall(moved.triggerAt, zone), moved.wall)
    }

    /** 每天 05:00 要到、前一晚就要起床：日光節約開始的那一晚少一小時，要早一小時叫，不然會遲到。其他天照平常的時間 */
    @Test fun theShortNightOfDaylightSavingStillGetsMeThereOnTime() {
        val home = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            fun day(n: Int) = WakeTime.wall(System.currentTimeMillis() + n * 86_400_000L, zone).take(10)
            val short = (3..400).first { WakeTime.wall(WakeTime.instant(day(it) + "T02:30", zone)!!, zone).takeLast(5) != "02:30" }
            fun arrive(n: Int) = WakeTime.instant(day(n) + "T05:00", zone)!!
            fun rang(a: WakeAlarm): WakeAlarm {
                change(a) { it.copy(status = WakeStatus.COMPLETED, finishedAt = it.triggerAt) }
                WakeStore(c).use { WakeScheduler.renew(c, it) }
                return PlanSync.alarm(c)!!
            }
            val far = routine.copy(legs = listOf(Leg(Mode.TRAIN, 300)))
            // 前一天開始的，和剛好從那一天開始的
            for (start in listOf(short - 1, short)) {
                val first = PlanSync.confirm(c, choice(arrive(start), 0b1111111, far))
                val need = arrive(start) - first.triggerAt
                val gaps = generateSequence(first) { rang(it) }.take(4).mapIndexed { i, a -> arrive(start + i) - a.triggerAt }.toList()
                assertEquals("從第 ${start - short} 天開始", List(4) { need }, gaps)
            }
        } finally { TimeZone.setDefault(home) }
    }

    @Test fun aSnoozeOfThisMorningStillRingsAfterPlanningAnotherDay() {
        val a = PlanSync.confirm(c, choice(at(2, "09:00")))
        change(a) { it.copy(snoozed = 1, origin = System.currentTimeMillis() - 60_000, triggerAt = System.currentTimeMillis() + 240_000) }
        val b = PlanSync.confirm(c, choice(at(3, "09:00")))
        assertNotEquals(a.id, b.id)
        assertEquals(setOf(a.id, b.id), pending().map { it.id }.toSet())
    }

    /** 貪睡中改成今天晚一點再起床：響過的那一次不是「取消」，紀錄要留、朋友的禮物拆得開 */
    @Test fun planningLaterTheSameMorningKeepsWhatAlreadyRang() {
        val a = PlanSync.confirm(c, choice(at(2, "08:00")))
        change(a) { it.copy(snoozed = 1, buffer = 10, triggerAt = it.triggerAt + 300_000) }
        val b = PlanSync.confirm(c, choice(at(2, "10:00")))
        assertEquals(listOf(b.id), pending().map { it.id })
        assertFalse("五分鐘後不用再響", booked(a.id))
        val rang = WakeStore(c).use { it.get(a.id) }!!
        assertTrue("朋友的禮物要拆得開", SurpriseRules.canReveal(rang))
        assertNotNull("紀錄要留", WakeStats.record(rang))
    }

    @Test fun aPlanThatIsTooLateChangesNothing() {
        val a = PlanSync.confirm(c, choice(at(2, "09:00")))
        val before = trip()
        val error = assertThrows(IllegalStateException::class.java) { PlanSync.confirm(c, choice(System.currentTimeMillis() + 600_000, r = routine.copy(destination = "牙醫"))) }
        assertTrue(error.message!!.contains("已經過了"))
        assertEquals(listOf(a), borrowed.mine())
        assertEquals(before, trip())
        assertEquals("公司", PlanStore(c).last.destination)
    }

    @Test fun aNewDestinationDoesNotUseTheOldPosition() {
        // 舊版把座標存在行程裡：升級時搬進「公司」名下一次
        borrowed.only(Trip(id = "old", destinationName = "公司", latitude = 23.6, longitude = 120.5, mustBringItems = ""))
        PlanSync.movePlace(c)
        assertEquals(23.6 to 120.5, PlanStore(c).place("公司"))
        assertEquals(Trip().latitude to Trip().longitude, trip().let { it.latitude to it.longitude })
        PlanSync.confirm(c, choice(at(2, "09:00"), r = routine.copy(destination = "牙醫")))
        PlanSync.movePlace(c)
        assertNull(PlanStore(c).place("牙醫"))
        assertEquals("old", trip().id)
        assertFalse(trip().latitude == 23.6)
    }

    @Test fun afterFlyingAbroadTheHomePageStillSeesOnePlan() {
        PlanSync.confirm(c, choice(at(3, "09:00")))
        val home = zone
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            WakeScheduler.restore(c)
            val a = PlanSync.alarm(c)!!
            assertEquals(PlanSync.plan(PlanStore(c), alarm = a)!!.wakeAt, a.triggerAt)
            assertEquals(0L, PlanSync.strayLeave(PlanStore(c), a, trip()))
        } finally { TimeZone.setDefault(home); WakeScheduler.restore(c) }
        // 行程真的被單獨改過，才算「分開設的」
        val a = PlanSync.alarm(c)!!
        assertEquals(PlanSync.plan(PlanStore(c), alarm = a)!!.leaveAt, PlanSync.strayLeave(PlanStore(c), a, trip().copy(travelMins = 90)))
        // 自己另外設的鬧鐘不比
        assertEquals(0L, PlanSync.strayLeave(PlanStore(c), a.copy(id = "other"), trip().copy(travelMins = 90)))
    }

    @Test fun aTripIsStoppedWithOrWithoutItsAlarm() {
        val a = PlanSync.confirm(c, choice(at(2, "09:00"), 0b1111111))
        PlanSync.stop(c, alarmToo = false)
        assertEquals(TripRepeat.OFF, trip().repeat)
        assertNull(TripNow.load(c, System.currentTimeMillis()))
        assertEquals(listOf(a.id), pending().map { it.id })
        // 留下來的鬧鐘變成自己的，之後再算別的行程，不能把它改掉
        assertEquals("", PlanStore(c).alarmId)
        val b = PlanSync.confirm(c, choice(at(2, "09:00")))
        assertEquals(TripRepeat.ONCE, trip().repeat)
        assertEquals(setOf(a.id, b.id), pending().map { it.id }.toSet())
        assertEquals(a, WakeStore(c).use { it.get(a.id) })
        PlanSync.stop(c, alarmToo = true)
        assertEquals(listOf(a.id), pending().map { it.id })
        assertFalse(booked(b.id))
        assertEquals("", PlanStore(c).alarmId)
    }

    /** 上一趟忘了按「到了」，又算了新的一趟：新的要從頭打卡，不然會以為已經出門了，就不提醒 */
    @Test fun aNewTripStartsWithFreshCheckIns() {
        val now = System.currentTimeMillis()
        PlanSync.confirm(c, choice(at(2, "09:00")))
        CheckInStore.update(c) { it.copy(tripId = trip().id, startPrep = now - 3_600_000, leftHome = now - 1_800_000) }
        PlanSync.confirm(c, choice(at(3, "15:00")))
        assertTrue(CheckInStore.load(c).isEmpty)
        // 還沒出門，只是把這一趟改一下：已經按過的「開始準備」留著
        CheckInStore.update(c) { it.copy(tripId = trip().id, startPrep = now - 600_000) }
        PlanSync.confirm(c, choice(at(3, "15:30")))
        assertEquals(now - 600_000, CheckInStore.load(c).startPrep)
    }

    /** 舊版把走路算在路上、停車算在下車之後。更新後第一次打開就分對，幾點出門不變 */
    @Test fun anOldTripIsSplitAgainWithoutMovingAnyTime() {
        fun repair() { c.getSharedPreferences("plan_prefs", 0).edit().remove("tripSplit").commit(); PlanSync.repairTrip(c) }
        PlanSync.confirm(c, choice(at(2, "09:00"), r = routine.copy(legs = listOf(Leg(Mode.SCOOTER, 20), Leg(Mode.WALK, 8)))))
        val right = trip()
        assertEquals("走路 8 分，慢慢走 10 分", 10, right.lastMileMins)
        val old = right.copy(travelMins = right.travelMins - 4 + 10, lastMileMins = 4)
        borrowed.only(old); repair()
        assertEquals(right, trip())
        // 舊版還把賴床緩衝寫進出門緩衝：一起修好
        borrowed.only(old.copy(bufferMins = routine.snoozeMins)); repair()
        assertEquals(right, trip())
        // 單獨改過的行程不知道該怎麼分，照原樣
        borrowed.only(old.copy(travelMins = 90)); repair()
        assertEquals(90 to 4, trip().let { it.travelMins to it.lastMileMins })
        // 修過一次就不再動
        borrowed.only(old); PlanSync.repairTrip(c)
        assertEquals(old, trip())
    }

    @Test fun aWeeklyAlarmCanStayWhenAOneTimeTripTakesOver() {
        val a = PlanSync.confirm(c, choice(at(2, "09:00"), 0b1111111))
        val b = PlanSync.confirm(c, choice(at(3, "15:00")).copy(keepOld = true))
        assertEquals(setOf(a.id, b.id), pending().map { it.id }.toSet())
        assertEquals(a, WakeStore(c).use { it.get(a.id) })
        assertEquals(b.id, PlanStore(c).alarmId)
        // 沒設成功就什麼都不改，舊的鬧鐘也還是連著
        runCatching { PlanSync.confirm(c, choice(System.currentTimeMillis() + 60_000).copy(keepOld = true)) }.let { assertTrue(it.isFailure) }
        assertEquals(b.id, PlanStore(c).alarmId)
    }
}
