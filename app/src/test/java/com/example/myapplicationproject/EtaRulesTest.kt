package com.example.myapplicationproject

import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.utils.CheckInProgress
import com.example.myapplicationproject.utils.EtaAudience
import com.example.myapplicationproject.utils.EtaRules
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.utils.TripWindow
import com.example.myapplicationproject.utils.WakePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** S1 預計抵達通知：預計抵達時間、是否提醒告知、訊息範本。 */
class EtaRulesTest {
    private val m = 60 * 1000L

    // 出門 08:00（第 480 分鐘）、抵達期限 08:30；路上 15、最後一哩 10、緩衝 5
    private val window = TripWindow(departure = 480 * m, arrival = 510 * m)

    private fun est(progress: CheckInProgress, nowMin: Long) =
        EtaRules.estimate(window, travelMins = 15, lastMileMins = 10, progress = progress, now = nowMin * m)

    @Test fun notLeftYet_beforeDeparture_isOnTime() {
        val e = est(CheckInProgress(), 470)
        assertEquals(505 * m, e.etaMillis) // 08:00 + 25 = 08:25，緩衝 5 分鐘還在
        assertEquals(0, e.lateMinutes)
    }

    @Test fun notLeftYet_afterDeparture_becomesLate() {
        val e = est(CheckInProgress(), 492) // 08:12 還沒出門
        assertEquals(517 * m, e.etaMillis) // 08:37
        assertEquals(7, e.lateMinutes)
    }

    @Test fun leftHome_usesDepartureTimePlusRemainingSegments() {
        val e = est(CheckInProgress(leftHome = 490 * m), 495)
        assertEquals(515 * m, e.etaMillis) // 08:10 出門 + 25 = 08:35
        assertEquals(5, e.lateMinutes)
        // 路上比預期久：現在 08:40 還沒到，至少還要最後一哩
        assertEquals(530 * m, est(CheckInProgress(leftHome = 490 * m), 520).etaMillis)
    }

    @Test fun parked_onlyLastMileRemains() {
        val e = est(CheckInProgress(leftHome = 480 * m, parked = 494 * m), 495)
        assertEquals(504 * m, e.etaMillis)
        assertEquals(0, e.lateMinutes)
    }

    @Test fun lateMinutesRoundUp() {
        val e = EtaRules.estimate(window, 15, 10, CheckInProgress(leftHome = 485 * m + 1), 486 * m)
        assertEquals(1, e.lateMinutes) // 晚 1 毫秒也算晚 1 分鐘
        assertEquals(511 * m, e.etaMillis) // 預計抵達也進位到整分鐘，與「晚 1 分鐘」一致
    }

    @Test fun offerShare_onlyWhenLateAndNotYetSharedOrFiveMinutesWorse() {
        val late = est(CheckInProgress(), 492) // 08:37，晚 7 分鐘
        assertTrue(EtaRules.shouldOfferShare(late, null))
        assertFalse(EtaRules.shouldOfferShare(late, 517 * m)) // 已告知 08:37
        assertFalse(EtaRules.shouldOfferShare(late, 513 * m)) // 只多晚 4 分鐘
        assertTrue(EtaRules.shouldOfferShare(late, 512 * m)) // 多晚 5 分鐘 → 再提醒
        assertFalse(EtaRules.shouldOfferShare(est(CheckInProgress(), 470), null)) // 來得及不提醒
    }

    @Test fun currentWindow_picksTheWindowContainingNow() {
        val tomorrow = TripWindow(window.departure + 1440 * m, window.arrival + 1440 * m)
        assertEquals(window, EtaRules.currentWindow(listOf(window, tomorrow), 495 * m))
        assertNull(EtaRules.currentWindow(listOf(window, tomorrow), 1000 * m))
    }

    @Test fun messages_haveEtaAndNoSelfBlameWords() {
        for (audience in EtaAudience.values()) {
            for (late in listOf(0, 12)) {
                val msg = EtaRules.message(audience, "08:42", late, "嘉義大學蘭潭校區")
                assertTrue(msg, msg.contains("08:42"))
                if (late > 0) assertTrue(msg, msg.contains("12 分鐘"))
                listOf("抱歉", "對不起", "不好意思", "歹勢", "sorry", "Sorry").forEach { assertFalse("$audience 含有「$it」", msg.contains(it)) }
            }
        }
        // 中文和中文之間不空格，和數字之間才空
        assertEquals("老師好，我預計明天 09:00 到教室。", EtaRules.message(EtaAudience.TEACHER, "明天 09:00", 0, ""))
        assertEquals("老師好，我預計 09:00 到教室。", EtaRules.message(EtaAudience.TEACHER, "09:00", 0, ""))
    }

    /** 用「算時間」真的排出來的行程：08:00 到、照 [legs] 去。路上按到哪一步，就只剩後面的時間 */
    private fun eta(legs: List<Leg>, left: Int, parked: Int? = null, auto: Boolean = false, now: Int = parked ?: left): String {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Taipei"))
        try {
            val day = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 30, 0, 0, 0) }.timeInMillis
            val r = Routine("學校", legs)
            val trip = PlanTrip.from(Trip(id = "t", createdAt = 0), r, WakePlan.plan(day + 480 * m, r.legs, r.prep, 0, now = day), day + 480 * m)
            val e = EtaRules.currentEstimate(trip, emptyList(), CheckInProgress("t", leftHome = day + left * m, parked = parked?.let { day + it * m }, parkedAuto = auto), day + now * m)!!
            return ((e.etaMillis - day) / m).let { "%02d:%02d".format(it / 60, it % 60) }
        } finally { TimeZone.setDefault(zone) }
    }

    /** 機車 20 ＋ 塞車 4 ＋ 停車 4 ＋ 走路 8×1.25＝10：07:22 該出門。晚 4 分鐘出門就會晚 4 分鐘到，按不按「停好車了」都一樣 */
    @Test fun afterParkingTheWalkIsStillAhead() {
        val scooter = listOf(Leg(Mode.SCOOTER, 20), Leg(Mode.WALK, 8))
        assertEquals("08:04", eta(scooter, left = 446))
        assertEquals("08:04", eta(scooter, left = 446, parked = 474))
        assertEquals("定位只知道到附近了：還要停車，再走過去", "08:04", eta(scooter, left = 446, parked = 470, auto = true))
        // 等車在上車前就等完了，下車之後不會再等一次。火車 20 ＋ 等車 10 ＋ 走路 10
        assertEquals("08:04", eta(listOf(Leg(Mode.WALK, 8), Leg(Mode.TRAIN, 20)), left = 444, parked = 474))
    }

    /** 全程走路沒有「下車」這一步：定位說到附近了，還是要走完 */
    @Test fun onFootThereIsNothingToGetOff() {
        val walk = listOf(Leg(Mode.WALK, 20))
        assertEquals("08:05", eta(walk, left = 460))
        assertEquals("08:05", eta(walk, left = 460, parked = 480, auto = true))
    }

    @Test fun currentEstimate_skipsAfterArrivalAndOutsideWindow() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Taipei"))
        try {
            fun at(h: Int, min: Int) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 17, h, min, 0) }.timeInMillis
            val trip = Trip(id = "t", arrivalDeadline = at(8, 30), createdAt = 0, prepMins = 20, travelMins = 15, lastMileMins = 10, bufferMins = 5)
            // 08:12 還沒出門 → 08:37 到，晚 7 分鐘
            assertEquals(7, EtaRules.currentEstimate(trip, emptyList(), CheckInProgress(), at(8, 12))!!.lateMinutes)
            // 雨天：路上多 10 分鐘 → 晚 17 分鐘
            assertEquals(17, EtaRules.currentEstimate(trip.copy(isRainyDay = true), emptyList(), CheckInProgress(), at(8, 12))!!.lateMinutes)
            // 已按過到達 → 不再顯示
            val arrived = TripLog(id = "l", tripId = "t", arrivedTime = at(8, 20))
            assertNull(EtaRules.currentEstimate(trip, listOf(arrived), CheckInProgress(), at(8, 25)))
            // 不在行程時段
            assertNull(EtaRules.currentEstimate(trip, emptyList(), CheckInProgress(), at(14, 0)))
        } finally {
            TimeZone.setDefault(zone)
        }
    }
}
