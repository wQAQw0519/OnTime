package com.example.myapplicationproject

import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.Plan
import com.example.myapplicationproject.utils.PlanWarning
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.WakePlan
import com.example.myapplicationproject.utils.WalkSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WakePlanTest {
    private val tw = TimeZone.getTimeZone("Asia/Taipei")

    /** 2026-12-28 是星期一 */
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        Calendar.getInstance(tw).apply { clear(); set(2026, Calendar.DECEMBER, day, hour, minute) }.timeInMillis

    private fun clock(t: Long) = Calendar.getInstance(tw).apply { timeInMillis = t }
        .let { "%02d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }

    private fun plan(arrive: Long, legs: List<Leg>, prep: List<PrepItem> = emptyList(), snooze: Int = 0,
                     walk: WalkSpeed = WalkSpeed.SLOW, adjust: Int = 0, now: Long = at(27, 12)) =
        WakePlan.plan(arrive, legs, prep, snooze, walk, adjust, now, tw)

    @Test fun peakScooterWithWalk() {
        // 機車 20 ＋ 塞車 4（20%）＋ 停車 4 ＋ 走路 8×1.25=10 ＋ 準備 45 ＋ 賴床 10 ＝ 93 分
        val p = plan(at(28, 8), listOf(Leg(Mode.SCOOTER, 20), Leg(Mode.WALK, 8)), listOf(PrepItem("洗澡", 20), PrepItem("早餐", 25)), 10)
        assertEquals("06:27", clock(p.wakeAt))
        assertEquals("07:22", clock(p.leaveAt))
        assertEquals("06:37", clock(p.fastestWakeAt))
        assertEquals(28, p.fastestTravelMins)
        assertEquals(93, p.segments.sumOf { it.mins })
        assertTrue(p.warnings.isEmpty())
    }

    @Test fun offPeakAndWeekendAreShorter() {
        val legs = listOf(Leg(Mode.CAR, 30))
        assertEquals(30 + 11 + 8, plan(at(28, 8), legs).segments.sumOf { it.mins })   // 尖峰 35%
        assertEquals(30 + 3 + 8, plan(at(28, 14), legs).segments.sumOf { it.mins })   // 平日離峰 10%
        assertEquals(30 + 2 + 8, plan(at(27, 14), legs, now = at(27, 1)).segments.sumOf { it.mins }) // 週日 5%
    }

    @Test fun transitAddsWaitPerRide() {
        val p = plan(at(28, 14), listOf(Leg(Mode.WALK, 4), Leg(Mode.TRAIN, 25), Leg(Mode.METRO, 10)))
        assertEquals(25 + 10 + 15 + 5, p.segments.sumOf { it.mins })
    }

    private fun Plan.of(name: String) = segments.firstOrNull { it.name == name }?.mins ?: 0

    /** 路上碰到尖峰就照尖峰抓；一次尖峰兩小時，再長的車程也只多抓那兩小時 */
    @Test fun aRideAcrossTheWholeRushHourCountsIt() {
        fun jam(arrive: Long, mins: Int) = plan(arrive, listOf(Leg(Mode.CAR, mins))).of(WakePlan.JAM)
        // 09:30 到、開 160 分鐘：06:50 上路，7 點到 9 點都在路上。離峰 16 ＋ 尖峰那兩小時多的 120×25%＝30
        assertEquals(46, jam(at(30, 9, 30), 160))
        // 10:00 到、開 90 分鐘：08:30 上路就碰到尖峰，跟以前一樣 90×35%
        assertEquals(32, jam(at(30, 10), 90))
        assertEquals("週末沒有尖峰", 8, jam(at(27, 9, 30), 160))
    }

    @Test fun aLongerRideNeverLeavesLater() {
        for (mode in listOf(Mode.CAR, Mode.SCOOTER, Mode.BUS)) for (day in listOf(26, 28, 30)) for (hour in 0..23) {
            var before = Long.MAX_VALUE
            for (mins in 1..240) {
                val leave = plan(at(day, hour, 30), listOf(Leg(mode, mins), Leg(Mode.WALK, 5)), now = at(20, 0)).leaveAt
                assertTrue("$day 日 $hour:30 到，${mode.label} $mins 分反而比較晚出門", leave <= before)
                before = leave
            }
        }
    }

    /** 點選的先後不代表先搭哪一種：有要停的車就算停車 */
    @Test fun parkingDoesNotDependOnWhichWasTappedFirst() {
        fun park(vararg legs: Leg) = plan(at(28, 14), legs.toList()).of(WakePlan.PARK)
        assertEquals(4, park(Leg(Mode.TRAIN, 40), Leg(Mode.SCOOTER, 10)))
        assertEquals(4, park(Leg(Mode.SCOOTER, 10), Leg(Mode.TRAIN, 40)))
        assertEquals(0, park(Leg(Mode.TRAIN, 40), Leg(Mode.BUS, 10)))
    }

    @Test fun walkSpeedChoices() {
        val legs = listOf(Leg(Mode.WALK, 20))
        assertEquals(25, plan(at(28, 14), legs).segments.sumOf { it.mins })
        assertEquals(20, plan(at(28, 14), legs, walk = WalkSpeed.NORMAL).segments.sumOf { it.mins })
        assertEquals(17, plan(at(28, 14), legs, walk = WalkSpeed.FAST).segments.sumOf { it.mins })
    }

    @Test fun removingAnItemRecalculates() {
        val legs = listOf(Leg(Mode.BIKE, 15))
        val both = plan(at(28, 14), legs, listOf(PrepItem("洗澡", 20), PrepItem("化妝", 15)))
        val one = plan(at(28, 14), legs, listOf(PrepItem("洗澡", 20)))
        assertEquals(15 * 60_000L, one.wakeAt - both.wakeAt)
    }

    /** 塞車、停車、等車是估的，每一段都能改成自己知道的數字；改成 0 也還列著，才改得回來 */
    @Test fun eachEstimateCanBeChanged() {
        fun plan(fixed: Map<String, Int>) = WakePlan.plan(at(28, 14), listOf(Leg(Mode.TRAIN, 20), Leg(Mode.CAR, 30)), emptyList(), 0, now = at(27, 12), zone = tw, fixed = fixed)
        val estimated = plan(emptyMap())
        assertEquals(listOf("火車" to 20, "汽車" to 30, "塞車放寬" to 3, "停車" to 8, "等車轉乘" to 10), estimated.segments.map { it.name to it.mins })
        val mine = plan(mapOf(WakePlan.PARK to 0, WakePlan.WAIT to 4, WakePlan.JAM to 5))
        assertEquals(listOf("火車" to 20, "汽車" to 30, "塞車放寬" to 5, "停車" to 0, "等車轉乘" to 4), mine.segments.map { it.name to it.mins })
        assertEquals("起床和出門一起跟著動", 12 * 60_000L to 12 * 60_000L, mine.wakeAt - estimated.wakeAt to mine.leaveAt - estimated.leaveAt)
        assertEquals("看得出哪幾項是自己改的", listOf("塞車放寬", "停車", "等車轉乘"), mine.segments.filter { it.changed }.map { it.name })
        assertTrue(mine.segments.all { it.estimated })
    }

    @Test fun nothingAddedByTheSystemToPrepOrSnooze() {
        val p = plan(at(28, 14), listOf(Leg(Mode.WALK, 10)))
        assertTrue(p.segments.all { it.estimated })
    }

    @Test fun veryLongPrepCrossesToPreviousDay() {
        val p = plan(at(28, 6), listOf(Leg(Mode.CAR, 60)), listOf(PrepItem("整理行李", 400)))
        assertTrue(PlanWarning.PREVIOUS_DAY in p.warnings)
    }

    @Test fun warnsWhenPassedShortSleepOrAdjustedLater() {
        val legs = listOf(Leg(Mode.SCOOTER, 20))
        assertTrue(PlanWarning.PASSED in plan(at(28, 8), legs, now = at(28, 7, 50)).warnings)
        assertTrue(PlanWarning.SHORT_SLEEP in plan(at(28, 8), legs, now = at(28, 3)).warnings)
        val later = plan(at(28, 8), legs, adjust = 15)
        assertTrue(PlanWarning.MAY_BE_LATE in later.warnings)
        assertEquals(15 * 60_000L, later.wakeAt - plan(at(28, 8), legs).wakeAt)
        assertTrue(plan(at(28, 8), legs, adjust = -15).warnings.isEmpty())
    }

    /** 09:00 到、路上 28（20＋塞車 4＋停車 4）、準備 30、賴床 10：建議 07:52。往後延先用掉賴床的時間，用完了才會遲到 */
    @Test fun gettingUpLaterUsesUpTheSnoozeTimeFirst() {
        val plans = listOf(-5, 0, 5, 10, 15).map { plan(at(28, 9), listOf(Leg(Mode.SCOOTER, 20)), listOf(PrepItem("換衣服", 30)), 10, adjust = it) }
        assertEquals(listOf("07:47", "07:52", "07:57", "08:02", "08:07"), plans.map { clock(it.wakeAt) })
        assertEquals(List(5) { "08:32" }, plans.map { clock(it.leaveAt) })
        assertEquals(listOf(10, 10, 5, 0, 0), plans.map { it.of(WakePlan.SNOOZE) })
        assertEquals(listOf(false, false, false, false, true), plans.map { PlanWarning.MAY_BE_LATE in it.warnings })
    }

    /** 使用者截圖的「準備 07:52、出門 07:53」：5 次連按的打卡被當成習慣（每段 1 分鐘），不是算式錯。 */
    @Test fun rapidCheckInsAreNotTreatedAsHabit() {
        val trip = com.example.myapplicationproject.models.Trip(id = "t", prepMins = 20, travelMins = 15, lastMileMins = 10, bufferMins = 5)
        val t0 = at(28, 7)
        val rapid = (1..6).map {
            com.example.myapplicationproject.models.TripLog(id = "r$it", tripId = "t", isComplete = true, startPrepTime = t0, leftHomeTime = t0 + 2000,
                parkedTime = t0 + 4000, arrivedTime = t0 + 6000, actualPrepMins = 1, actualTravelMins = 1, actualLastMileMins = 1, actualTotalMins = 3)
        }
        val calc = com.example.myapplicationproject.utils.TimeCalculator
        // 舊版把這些紀錄的中位數（每段 1 分鐘）直接拿來算：08:00 − 1 − 1 − 緩衝 5 = 07:53 出門，再 − 1 = 07:52 準備
        val old = calc.calculateTripTimes(at(28, 8), 1, 1, 1, 5)
        assertEquals("07:53", clock(old.latestDepartureTime))
        assertEquals("07:52", clock(old.startPrepTime))
        // 現在不採用這些紀錄
        assertEquals(null, calc.calculatePersonalizedSuggestion(rapid))
        val times = calc.getEffectiveTripTimes(trip, at(28, 8))
        assertEquals("07:30", clock(times.latestDepartureTime))
        assertEquals("07:10", clock(times.startPrepTime))
        // 真的花了時間的紀錄才會變成建議，而且只是建議，不會自動改行程
        val real = (1..5).map {
            com.example.myapplicationproject.models.TripLog(id = "g$it", tripId = "t", isComplete = true, startPrepTime = t0, arrivedTime = t0 + 50 * 60_000L,
                actualPrepMins = 30, actualTravelMins = 12, actualLastMileMins = 8, actualTotalMins = 50)
        }
        assertEquals(30, calc.calculatePersonalizedSuggestion(real)?.suggestedPrepMins)
        assertEquals("07:10", clock(calc.getEffectiveTripTimes(trip, at(28, 8)).startPrepTime))
    }

    @Test fun routeLookupParsesAndRoundsUp() {
        val look = com.example.myapplicationproject.utils.RouteLookup
        // 2026-12-28 實際查詢嘉義車站到嘉義大學蘭潭校區的回應（去掉 waypoints）：開車 657.9 秒
        val ok = """{"code":"Ok","routes":[{"legs":[{"steps":[],"weight":657.9,"summary":"","duration":657.9,"distance":6373.2}],"weight_name":"routability","weight":657.9,"duration":657.9,"distance":6373.2}],"waypoints":[]}"""
        assertEquals(11, look.parseMinutes(ok))
        assertEquals(null, look.parseMinutes("""{"code":"NoRoute","message":"Impossible route between points"}"""))
        assertEquals(null, look.parseMinutes("<html>502 Bad Gateway</html>"))
        assertEquals(null, look.profile(Mode.BUS))
        assertEquals("routed-car", look.profile(Mode.SCOOTER))
        assertEquals("https://routing.openstreetmap.de/routed-foot/route/v1/driving/120.44110,23.47910;120.48550,23.46970?overview=false",
            look.url("routed-foot", 23.4791, 120.4411, 23.4697, 120.4855))
    }
}
