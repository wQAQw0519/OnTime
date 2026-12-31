package com.example.myapplicationproject

import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.utils.Clash
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.utils.TimeCalculator
import com.example.myapplicationproject.utils.WakePlan
import com.example.myapplicationproject.wake.WakeRepeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** 首頁（行程）和「算起床時間」要是同一套時間：出門一樣、開始準備不會早於起床。 */
class PlanTripTest {
    private val zone = TimeZone.getTimeZone("Asia/Taipei")
    private val minute = 60_000L
    private fun at(h: Int, m: Int) = Calendar.getInstance(zone).apply { set(2026, Calendar.DECEMBER, 30, h, m, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private val routine = Routine("嘉義大學", listOf(Leg(Mode.SCOOTER, 20), Leg(Mode.WALK, 4)), listOf(PrepItem("刷牙洗臉", 15), PrepItem("吃早餐", 15)), snoozeMins = 10)

    private fun both(adjust: Int): Pair<com.example.myapplicationproject.utils.Plan, com.example.myapplicationproject.utils.CalculationResult> {
        val arrive = at(9, 0)
        val plan = WakePlan.plan(arrive, routine.legs, routine.prep, routine.snoozeMins, routine.walk, adjust, now = at(9, 0) - 86_400_000L, zone = zone)
        val trip = PlanTrip.from(Trip(id = "t", mustBringItems = ""), routine, plan, arrive)
        return plan to TimeCalculator.calculateTripTimes(arrive, trip.prepMins, trip.travelMins, trip.lastMileMins, trip.bufferMins)
    }

    @Test
    fun 首頁的出門時間和算起床時間那裡一樣() {
        val (plan, home) = both(0)
        assertEquals(plan.leaveAt, home.latestDepartureTime)
    }

    @Test
    fun 開始準備是起床之後過了賴床時間_不會和起床同一分鐘也不會更早() {
        val (plan, home) = both(0)
        assertEquals(plan.wakeAt + 10 * minute, home.startPrepTime)
        assertEquals(plan.leaveAt - 30 * minute, home.startPrepTime)
    }

    @Test
    fun 自己把起床改晚四分鐘_開始準備還是在起床之後() {
        val (plan, home) = both(4)
        assertTrue(home.startPrepTime > plan.wakeAt)
        assertEquals(plan.leaveAt, home.latestDepartureTime)
    }

    private fun planned(r: Routine = routine) = WakePlan.plan(at(9, 0), r.legs, r.prep, r.snoozeMins, r.walk, 0, now = at(9, 0) - 86_400_000L, zone = zone)

    @Test
    fun 鬧鐘和行程對不上要認得出來() {
        val plan = planned()
        val trip = PlanTrip.from(Trip(id = "t", mustBringItems = ""), routine, plan, at(9, 0))
        val home = TimeCalculator.calculateTripTimes(at(9, 0), trip.prepMins, trip.travelMins, trip.lastMileMins, trip.bufferMins)
        fun check(wake: Long, planLeave: Long) = PlanTrip.clash(wake, planLeave, home.startPrepTime, home.latestDepartureTime, at(9, 0))
        assertEquals(Clash.NONE, check(plan.wakeAt, plan.leaveAt))
        // 使用者看到的例子：08:14 起床，卻寫 08:10 開始準備
        assertEquals(Clash.TOO_LATE, PlanTrip.clash(at(8, 14), 0, at(8, 10), at(8, 30), at(9, 0)))
        // 模擬器遇到的例子：07:58 是照別趟算的，首頁的行程 08:56 出門
        assertEquals(Clash.OTHER_TRIP, PlanTrip.clash(at(7, 58), at(8, 28), at(8, 41), at(8, 56), at(9, 16)))
        // 自己直接設、比較早的鬧鐘沒有問題；不是同一天的不比
        assertEquals(Clash.NONE, check(at(6, 0), 0))
        assertEquals(Clash.NONE, check(at(9, 0) - 25 * 60 * minute, at(9, 0) - 24 * 60 * minute))
        assertEquals(Clash.NONE, check(at(10, 0), 0))
    }

    @Test
    fun 首頁的行程是不是這次算的那一趟() {
        val plan = planned()
        val trip = PlanTrip.from(Trip(id = "t", mustBringItems = ""), routine, plan, at(9, 0))
        assertTrue(PlanTrip.agrees(trip, routine, plan, at(9, 0)))
        assertTrue(PlanTrip.agrees(trip.copy(arrivalDeadline = at(9, 0) + 86_400_000L), routine, plan, at(9, 0)))   // 隔天同一個時間
        assertFalse(PlanTrip.agrees(trip.copy(prepMins = trip.prepMins + 5), routine, plan, at(9, 0)))
        assertFalse(PlanTrip.agrees(trip.copy(destinationName = "別的地方"), routine, plan, at(9, 0)))
        assertFalse(PlanTrip.agrees(trip.copy(wall = "2026-12-30T09:16"), routine, plan, at(9, 0)))
        // 以前的版本沒有存牆上時間，照存的那個時刻比
        assertFalse(PlanTrip.agrees(trip.copy(wall = "", arrivalDeadline = at(9, 16)), routine, plan, at(9, 0)))
        assertTrue(PlanTrip.agrees(trip.copy(wall = ""), routine, plan, at(9, 0)))
    }

    private fun inZone(id: String, block: () -> Unit) { val old = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone(id)); try { block() } finally { TimeZone.setDefault(old) } }

    @Test
    fun 換了時區_行程和鬧鐘還是同一趟() {
        val trip = PlanTrip.from(Trip(id = "t", mustBringItems = ""), routine, planned(), at(9, 0), zone)
        assertEquals("2026-12-30T09:00", trip.wall)
        inZone("Asia/Tokyo") {
            val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
            val nine = Calendar.getInstance(tokyo).apply { clear(); set(2026, Calendar.DECEMBER, 30, 9, 0, 0) }.timeInMillis
            val plan = WakePlan.plan(nine, routine.legs, routine.prep, routine.snoozeMins, routine.walk, 0, now = nine - 86_400_000L, zone = tokyo)
            assertTrue(PlanTrip.agrees(trip, routine, plan, nine))
        }
    }

    @Test
    fun 每週固定去_鬧鐘有的重複方式就一起重複() {
        val all = 0b1111111; val work = 0b0111110; val friday = 1 shl 5
        assertEquals(WakeRepeat.DAILY, PlanTrip.repeat(all, 0))
        assertEquals(WakeRepeat.WEEKDAYS, PlanTrip.repeat(work, 0))
        assertEquals(WakeRepeat.WEEKLY, PlanTrip.repeat(friday, 0))
        assertEquals(null, PlanTrip.repeat(0b0101010, 0))              // 週一、三、五：鬧鐘沒有這種重複方式
        // 前一天晚上就要起床：看的是起床那天
        assertEquals(WakeRepeat.WEEKDAYS, PlanTrip.repeat(0b1111100, -1)) // 週二到週六要到 → 週一到週五起床
        assertEquals(null, PlanTrip.repeat(work, -1))
        assertEquals(WakeRepeat.DAILY, PlanTrip.repeat(all, -1))
        assertEquals(WakeRepeat.WEEKLY, PlanTrip.repeat(1, -1))           // 週日要到 → 每週六起床
    }

    @Test
    fun 這個鬧鐘是為了起床之後第一個九點() {
        fun on(day: Int, h: Int, m: Int) = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, day, h, m, 0) }.timeInMillis
        assertEquals(on(30, 9, 0), PlanTrip.arriveAfter(on(30, 7, 10), 9 * 60, zone))
        assertEquals(on(31, 9, 0), PlanTrip.arriveAfter(on(31, 7, 10), 9 * 60, zone))
        assertEquals(on(31, 0, 30), PlanTrip.arriveAfter(on(30, 23, 0), 30, zone))
        assertEquals(on(31, 9, 0), PlanTrip.arriveAfter(on(30, 9, 0), 9 * 60, zone))
    }

    private fun on(day: Int, h: Int, m: Int = 0) = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, day, h, m, 0) }.timeInMillis

    @Test
    fun 沒選哪一天_就是最近的那一次() {
        assertEquals(on(30, 9), PlanTrip.arrival(9 * 60, "", 0, on(30, 6), zone))
        assertEquals(on(31, 9), PlanTrip.arrival(9 * 60, "", 0, on(30, 9), zone))
    }

    @Test
    fun 選了日期_就是那一天() {
        assertEquals(on(31, 9), PlanTrip.arrival(9 * 60, "2026-12-31", 0, on(20, 6), zone))
        // 已經過去的也照實回傳，由畫面提醒，不能偷偷改成別天
        assertEquals(on(30, 9), PlanTrip.arrival(9 * 60, "2026-12-30", 0, on(30, 10), zone))
    }

    @Test
    fun 每週固定時今天來不及叫了_就從下一次開始() {
        val wake: (Long) -> Long = { it - 48 * 60_000L }   // 09:00 要到，08:12 起床
        assertEquals(on(30, 9), PlanTrip.arrival(9 * 60, "", 0b0111110, on(30, 8, 0), zone, wake))
        assertEquals(on(31, 9), PlanTrip.arrival(9 * 60, "", 0b0111110, on(30, 8, 40), zone, wake))
        assertEquals(on(28, 9), PlanTrip.arrival(9 * 60, "", 0b0111110, on(25, 8, 40), zone, wake))   // 週五 → 下週一
        // 只去一次的照實回傳今天，由畫面提醒，使用者自己決定
        assertEquals(on(30, 9), PlanTrip.arrival(9 * 60, "", 0, on(30, 8, 40), zone, wake))
    }

    private fun gap(old: Pair<WakeRepeat, Long>, new: Pair<WakeRepeat, Long>?) = PlanTrip.leavesGap(old.first, old.second, new?.first ?: WakeRepeat.NONE, new?.second, on(30, 8, 30), zone)

    @Test
    fun 換掉舊鬧鐘會讓別天沒人叫_就要先問() {
        val once = WakeRepeat.NONE
        // 同一天重算一次，只是換時間，不用問
        assertFalse(gap(once to on(31, 7), once to on(31, 8)))
        // 明天的還沒響，又算了後天的：明天會沒人叫
        assertTrue(gap(once to on(31, 7), once to on(32, 8)))
        // 每週一到週五 → 只去一次；每週一到週五 → 每週六（2026/12/31 是週四）
        assertTrue(gap(WakeRepeat.WEEKDAYS to on(31, 7), once to on(31, 7)))
        assertTrue(gap(WakeRepeat.WEEKDAYS to on(31, 7), WakeRepeat.WEEKLY to on(33, 7)))
        // 新的每一天都有顧到
        assertFalse(gap(WakeRepeat.WEEKDAYS to on(31, 7), WakeRepeat.WEEKDAYS to on(31, 8)))
        assertFalse(gap(WakeRepeat.WEEKLY to on(31, 7), WakeRepeat.DAILY to on(31, 8)))
        assertFalse(gap(once to on(31, 7), WakeRepeat.WEEKDAYS to on(31, 8)))
        // 明天響一次 → 每週五：明天沒人叫。這個週四響一次 → 下週四才開始的每週四：也沒人叫
        assertTrue(gap(once to on(31, 7), WakeRepeat.WEEKLY to on(32, 7)))
        assertTrue(gap(once to on(31, 7), WakeRepeat.WEEKLY to on(38, 7)))
        // 人已經起床、這次不設新的：今天的不用問，別天的要問
        assertFalse(gap(once to on(30, 9), null))
        assertTrue(gap(once to on(31, 7), null))
        assertTrue(gap(WakeRepeat.DAILY to on(31, 7), null))
    }

    @Test
    fun 週五晚上勾週一到週五_是下週一_不是明天週六() {
        // 2026/12/25 是週五
        assertEquals(on(28, 9), PlanTrip.arrival(9 * 60, "", 0b0111110, on(25, 22), zone))
        assertEquals(on(25, 9), PlanTrip.arrival(9 * 60, "", 0b0111110, on(25, 6), zone))
        assertEquals(on(30, 9), PlanTrip.arrival(9 * 60, "2026-12-26", 1 shl 3, on(25, 22), zone))   // 每週固定時不看日期
    }

    @Test
    fun 每週固定從週末開始_照平日的塞車算_週一才不會遲到() {
        val every = 0b1111111
        // 12/26 是週六、12/28 是週一
        assertEquals(on(28, 9), PlanTrip.busiest(on(26, 9), every, zone))
        assertEquals(on(30, 9), PlanTrip.busiest(on(26, 9), 0b1001000, zone))   // 只有週三和週六去
        assertEquals(on(26, 9), PlanTrip.busiest(on(26, 9), 0b1000001, zone))   // 只有週末去：不用照平日算
        assertEquals(on(26, 9), PlanTrip.busiest(on(26, 9), 0, zone))           // 只去這一次
        assertEquals(on(28, 9), PlanTrip.busiest(on(28, 9), every, zone))
        fun leaveBefore(day: Int) = on(day, 9) - WakePlan.plan(on(day, 9), routine.legs, routine.prep, routine.snoozeMins, routine.walk, 0,
            now = on(25, 22), zone = zone, busyAt = PlanTrip.busiest(on(day, 9), every, zone)).leaveAt
        assertEquals(leaveBefore(28), leaveBefore(26))
        // 只去那個週六的話，路上本來就比較順
        val once = on(26, 9) - WakePlan.plan(on(26, 9), routine.legs, routine.prep, routine.snoozeMins, routine.walk, 0, now = on(25, 22), zone = zone).leaveAt
        assertTrue(once < leaveBefore(26))
    }

    @Test
    fun 只換了路上的時間_每週固定的行程還是從原本那天開始() {
        // 今天（12/30）早上套用建議、改到明天的鬧鐘：今天這一趟不能從首頁不見
        val old = PlanTrip.from(Trip(id = "t", mustBringItems = "", weekdays = 0b0111110), routine, planned(), at(9, 0), zone)
        val later = WakePlan.plan(on(31, 9), routine.legs, routine.prep, routine.snoozeMins, routine.walk, 0, now = at(8, 0), zone = zone)
        val same = PlanTrip.retime(old, routine, later, on(31, 9), zone)
        assertEquals("2026-12-30T09:00", same.wall)
        assertEquals(old.arrivalDeadline, same.arrivalDeadline)
        assertEquals(0b0111110, same.weekdays)
        // 只去一次的、或幾點要到不一樣了：照新的
        assertEquals("2026-12-31T09:00", PlanTrip.retime(old.copy(repeat = TripRepeat.ONCE), routine, later, on(31, 9), zone).wall)
        assertEquals("2026-12-31T09:30", PlanTrip.retime(old, routine, later, on(31, 9, 30), zone).wall)
    }

    @Test
    fun 套用紀錄建議後_起床出門準備還是同一套時間() {
        fun road(r: Routine) = planned(r).segments.filter { it.estimated }.sumOf { it.mins }
        for ((prep, travel) in listOf(45 to 50, 12 to 18, 30 to road(routine), 3 to 40)) {
            val fitted = PlanTrip.fit(routine, prep, travel - 5, 5) { legs -> road(routine.copy(legs = legs)) }
            assertEquals(prep, fitted.prep.sumOf { it.mins })
            assertTrue(fitted.prep.all { it.mins > 0 })
            // 塞車用倍數算，不一定湊得出剛好的分鐘；寧可多抓一點，最多差 2 分鐘
            assertTrue("$travel -> ${road(fitted)}", road(fitted) - travel in 0..2)
            val plan = planned(fitted); val trip = PlanTrip.from(Trip(id = "t", mustBringItems = ""), fitted, plan, at(9, 0))
            val home = TimeCalculator.calculateTripTimes(at(9, 0), trip.prepMins, trip.travelMins, trip.lastMileMins, trip.bufferMins)
            assertTrue(PlanTrip.agrees(trip, fitted, plan, at(9, 0)))
            assertEquals(Clash.NONE, PlanTrip.clash(plan.wakeAt, plan.leaveAt, home.startPrepTime, home.latestDepartureTime, at(9, 0)))
        }
        // 套用兩次不會一直疊「照紀錄多留」
        val once = PlanTrip.fit(routine, 45, 45, 5) { road(routine.copy(legs = it)) }
        val twice = PlanTrip.fit(once, 50, 45, 5) { road(once.copy(legs = it)) }
        assertEquals(1, twice.prep.count { it.name == PlanTrip.MORE })
        assertEquals(50, twice.prep.sumOf { it.mins })
    }

    /** 查來的分鐘數照實際紀錄改過以後，就不是查到的了：睡前不能又用查到的蓋回去 */
    @Test
    fun 照紀錄改過的路上時間_不再當成查到的() {
        val looked = routine.copy(legs = routine.legs.map { it.copy(looked = true) })
        for (travel in listOf(20, 45)) assertTrue(PlanTrip.fit(looked, 45, travel, 5) { legs -> planned(looked.copy(legs = legs)).segments.filter { it.estimated }.sumOf { it.mins } }.legs.none { it.looked })
    }

    /** 路上、下車後走路要各自對得上紀錄，不能只有合計一樣；不然「和設定差了一些」永遠不會消失 */
    @Test
    fun 套用紀錄建議後_路上和下車後走路各自對得上() {
        fun apply(r: Routine, travel: Int, after: Int): Trip {
            val fitted = PlanTrip.fit(r, 30, travel, after) { legs -> planned(r.copy(legs = legs)).segments.filter { it.estimated }.sumOf { it.mins } }
            return PlanTrip.from(Trip(id = "t", mustBringItems = ""), fitted, planned(fitted), at(9, 0))
        }
        val noWalk = routine.copy(legs = listOf(Leg(Mode.SCOOTER, 20)))
        for (r in listOf(routine, noWalk)) for ((travel, after) in listOf(40 to 3, 30 to 15, 26 to 8)) {
            val trip = apply(r, travel, after)
            assertTrue("下車後走路 $after -> ${trip.lastMileMins}", trip.lastMileMins - after in 0..1)
            assertTrue("路上 $travel -> ${trip.travelMins}", trip.travelMins - travel in -1..2)
        }
        assertEquals("停在門口的（最少記 1 分鐘），不用硬加一段走路", 0, apply(noWalk, 30, 1).lastMileMins)
        // 全程走路沒有「下車」這一步，合計就是走路
        val onFoot = apply(routine.copy(legs = listOf(Leg(Mode.WALK, 20))), 30, 0)
        assertEquals(0, onFoot.lastMileMins)
        assertTrue(onFoot.travelMins - 30 in 0..2)
    }

    @Test
    fun 舊版寫錯的行程才需要修() {
        assertTrue(PlanTrip.needsRepair(tripBuffer = 10, snoozeMins = 10, plannedBefore = true))
        assertFalse(PlanTrip.needsRepair(5, 10, true))
        assertFalse(PlanTrip.needsRepair(0, 0, true))
        assertFalse(PlanTrip.needsRepair(10, 10, false))
    }

    @Test
    fun 必帶物品最多三樣_各種逗號都能分開_空的和重複的拿掉() {
        assertEquals("鑰匙,學生證,安全帽", PlanTrip.items(" 鑰匙，學生證、安全帽, 雨衣 "))
        assertEquals("鑰匙", PlanTrip.items("鑰匙,,鑰匙，"))
        assertEquals("", PlanTrip.items("  "))
    }

    @Test
    fun 每週哪幾天_一天都沒勾就當成每天_多出來的位元不算() {
        assertEquals(0b0111110, PlanTrip.days(0b0111110))
        assertEquals(0b1111111, PlanTrip.days(0))
        assertEquals(0b0000001, PlanTrip.days(0b10000001))
    }

    @Test
    fun 換一次行程_帶什麼和星期幾不會被洗掉() {
        val old = Trip(id = "t", mustBringItems = "鑰匙,學生證", weekdays = 0b0111110)
        val arrive = at(9, 0)
        val plan = WakePlan.plan(arrive, routine.legs, routine.prep, routine.snoozeMins, routine.walk, 0, now = arrive - 86_400_000L, zone = zone)
        val trip = PlanTrip.from(old, routine, plan, arrive)
        assertEquals("鑰匙,學生證", trip.mustBringItems)
        assertEquals(0b0111110, trip.weekdays)
        assertEquals("t", trip.id)
    }

    @Test
    fun 下雨天多抓十分鐘_出門和起床都提早十分鐘_首頁的出門時間也一樣() {
        val arrive = at(9, 0)
        val now = arrive - 86_400_000L
        val dry = WakePlan.plan(arrive, routine.legs, routine.prep, routine.snoozeMins, routine.walk, 0, now = now, zone = zone)
        val wet = WakePlan.plan(arrive, routine.legs, routine.prep, routine.snoozeMins, routine.walk, 0, now = now, zone = zone, rainMins = 10)
        assertEquals(dry.leaveAt - 10 * minute, wet.leaveAt)
        assertEquals(dry.wakeAt - 10 * minute, wet.wakeAt)
        assertEquals(dry.fastestWakeAt, wet.fastestWakeAt)
        assertEquals(1, wet.segments.count { it.name == WakePlan.RAIN && it.mins == 10 && !it.estimated })
        assertEquals(0, dry.segments.count { it.name == WakePlan.RAIN })
        val trip = PlanTrip.from(Trip(id = "t", mustBringItems = ""), routine, wet, arrive)
        assertTrue(trip.isRainyDay)
        val home = TimeCalculator.calculateTripTimes(arrive, trip.prepMins, trip.travelMins, trip.lastMileMins, trip.bufferMins, trip.rainBufferMins, trip.isRainyDay)
        assertEquals(wet.leaveAt, home.latestDepartureTime)
        assertEquals(wet.wakeAt + 10 * minute, home.startPrepTime)
        // 沒下雨的那次不會被上一次的設定影響
        assertFalse(PlanTrip.from(trip, routine, dry, arrive).isRainyDay)
    }

    @Test
    fun 算時間設的鬧鐘照起床那天重複() {
        val monToFri = 0b0111110
        // 早上起床、早上要到：同一天
        assertEquals(WakeRepeat.WEEKDAYS, PlanTrip.wakeRepeat(monToFri, at(8, 0), at(9, 0), zone))
        assertEquals(WakeRepeat.WEEKLY, PlanTrip.wakeRepeat(1 shl 3, at(8, 0), at(9, 0), zone))
        // 凌晨 00:30 要到，前一天 23:30 就要起床：週一到週五變成週日到週四，鬧鐘沒有這種重複，只能響一次
        assertEquals(null, PlanTrip.wakeRepeat(monToFri, at(23, 30) - 86_400_000L, at(0, 30), zone))
        assertEquals(WakeRepeat.DAILY, PlanTrip.wakeRepeat(0b1111111, at(23, 30) - 86_400_000L, at(0, 30), zone))
        // 只去一次：本來就只響一次
        assertEquals(WakeRepeat.NONE, PlanTrip.wakeRepeat(0, at(8, 0), at(9, 0), zone))
    }

    @Test
    fun 確認之前就講清楚鬧鐘會響幾次() {
        fun words(days: Int, wake: Long = at(8, 0), arrive: Long = at(9, 0)) = PlanTrip.rings(days, wake, arrive, at(8, 0) - 86_400_000L * 5, zone)
        assertEquals("鬧鐘只響這一次。", words(0))
        assertEquals("鬧鐘每天都會響。", words(0b1111111))
        assertEquals("鬧鐘週一到週五都會響。", words(0b0111110))
        // 2026/12/30 是星期三
        assertEquals("鬧鐘每週三都會響。", words(1 shl 3))
        // 前一天晚上就要起床：說的是鬧鐘響的那一天
        assertEquals("鬧鐘每週二都會響。", words(1 shl 3, at(23, 30) - 86_400_000L, at(0, 30)))
        // 鬧鐘沒有這種重複：說清楚只響一次，不能讓人以為星期五也會響
        assertEquals("鬧鐘還不能只挑「一、三、五」重複，這次只響 12 月 30 日（週三）。時間線和出門提醒會照這幾天。", words(0b0101010))
    }
}
