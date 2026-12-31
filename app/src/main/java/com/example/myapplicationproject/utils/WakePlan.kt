package com.example.myapplicationproject.utils

import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeTime
import java.util.Calendar
import java.util.TimeZone

/** 交通工具。jamPeak／jamOff：尖峰、平日離峰的塞車放寬比例；parkMins：停車；waitMins：等車。皆為估計值。 */
enum class Mode(val label: String, val jamPeak: Double, val jamOff: Double, val parkMins: Int, val waitMins: Int) {
    WALK("走路", 0.0, 0.0, 0, 0),
    BIKE("腳踏車", 0.0, 0.0, 2, 0),
    SCOOTER("機車", 0.20, 0.05, 4, 0),
    CAR("汽車", 0.35, 0.10, 8, 0),
    BUS("公車", 0.25, 0.10, 0, 10),
    TRAIN("火車", 0.0, 0.0, 0, 10),
    METRO("捷運", 0.0, 0.0, 0, 5);
}

enum class WalkSpeed(val label: String, val factor: Double) { SLOW("慢慢走", 1.25), NORMAL("一般", 1.0), FAST("走很快", 0.85) }

/** 一段路。mins：不塞車、一般步速要多久。looked：這個分鐘數是查路線查到的，不是自己填的，睡前才會重查。 */
data class Leg(val mode: Mode, val mins: Int, val looked: Boolean = false)

/** 使用者自己加的項目（出門前要做的事），系統不會自己新增。 */
data class PrepItem(val name: String, val mins: Int)

/** changed：本來是估計的，使用者改成自己知道的數字 */
data class Segment(val name: String, val mins: Int, val estimated: Boolean, val changed: Boolean = false)

enum class PlanWarning(val text: String) {
    PASSED("這個時間已經過了"),
    PREVIOUS_DAY("要在前一天起床"),
    SHORT_SLEEP("睡不到 6 小時"),
    MAY_BE_LATE("改晚了，可能會遲到")
}

data class Plan(
    val wakeAt: Long,
    val leaveAt: Long,
    /** 不塞車、不多抓時的最晚起床時間 */
    val fastestWakeAt: Long,
    val fastestTravelMins: Int,
    val segments: List<Segment>,
    val warnings: List<PlanWarning>,
    /** 停好車、下車之後還要走幾分鐘。全程走路沒有「下車」這一步，就是 0 */
    val afterMins: Int,
    /** 起床之後真的還能賴床幾分鐘：自己改晚了，就先從賴床的時間扣 */
    val snoozeMins: Int
)

/**
 * 起床時間 ＝ 抵達時間 − 車程 − 塞車與停車（或等車）− 走路 − 準備流程 − 賴床緩衝
 * 每種放寬時間只加一次。adjustMins 是使用者自己改早（負）或改晚（正）。改晚了出門時間不變：先用掉賴床的時間，用完了才會遲到。
 */
object WakePlan {
    private const val MINUTE = 60_000L
    private const val RUSH_MINS = 120.0
    /** 下雨多抓的那一段在「怎麼算的」裡的名字 */
    const val RAIN = "下雨多抓"
    const val JAM = "塞車放寬"
    const val PARK = "停車"
    const val WAIT = "等車轉乘"
    const val SNOOZE = "賴床緩衝"
    /** 照公式估的這幾段，使用者可以一段一段改成自己知道的數字 */
    val ADJUSTABLE = listOf(JAM, PARK, WAIT)

    fun isPeak(at: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        val c = Calendar.getInstance(zone).apply { timeInMillis = at }
        if (!isWeekday(c)) return false
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return m in 7 * 60 until 9 * 60 || m in 17 * 60 until 19 * 60
    }

    private fun isWeekday(c: Calendar) = c.get(Calendar.DAY_OF_WEEK) !in listOf(Calendar.SATURDAY, Calendar.SUNDAY)

    private fun up(value: Double) = Math.ceil(value - 1e-9).toInt()

    /** 一般步速要走 [mins] 分鐘的路，照這個速度走要多久 */
    fun afoot(mins: Int, walk: WalkSpeed) = up(mins * walk.factor)

    fun plan(
        arriveAt: Long,
        legs: List<Leg>,
        prep: List<PrepItem>,
        snoozeMins: Int,
        walk: WalkSpeed = WalkSpeed.SLOW,
        adjustMins: Int = 0,
        now: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault(),
        /** 下雨天使用者自己要多抓的時間（出門提早這麼多）；沒開就是 0 */
        rainMins: Int = 0,
        /** 用哪一次的路況算塞車；每週固定去的要照最塞的那天（見 [PlanTrip.busiest]） */
        busyAt: Long = arriveAt,
        /** 使用者自己改過的塞車、停車、等車（名稱 → 分鐘），其他照估的 */
        fixed: Map<String, Int> = emptyMap()
    ): Plan {
        val rides = legs.filter { it.mode != Mode.WALK }
        val ride = rides.sumOf { it.mins.coerceAtLeast(0) }
        val walkBase = legs.filter { it.mode == Mode.WALK }.sumOf { it.mins.coerceAtLeast(0) }
        val walkMins = afoot(walkBase, walk)

        // 路上會不會碰到尖峰：從上路那一刻起每小時看一眼（尖峰一次兩小時，不會漏掉），最後看抵達前一分鐘
        val onRoad = busyAt - (ride + walkMins) * MINUTE
        val peak = (generateSequence(onRoad) { it + 60 * MINUTE }.takeWhile { it < busyAt } + (busyAt - MINUTE)).any { isPeak(it, zone) }
        // 尖峰最多兩小時：車程再長，也只有那兩小時照尖峰抓
        val rush = if (peak && ride > 0) minOf(1.0, RUSH_MINS / ride) else 0.0
        val weekday = isWeekday(Calendar.getInstance(zone).apply { timeInMillis = busyAt - MINUTE })
        fun own(name: String, guess: Int) = fixed[name]?.coerceAtLeast(0) ?: guess
        val jam = own(JAM, up(rides.sumOf {
            val off = if (weekday) it.mode.jamOff else it.mode.jamOff / 2
            it.mins.coerceAtLeast(0) * (off + (it.mode.jamPeak - off) * rush)
        }))
        // 有要停的車就算停車，等車每搭一段大眾運輸算一次。畫面上點選的先後不代表先搭哪一種，所以不看順序
        val park = own(PARK, rides.sumOf { it.mode.parkMins })
        val wait = own(WAIT, rides.sumOf { it.mode.waitMins })
        val prepMins = prep.sumOf { it.mins.coerceAtLeast(0) }
        val snooze = snoozeMins.coerceAtLeast(0)
        val spare = (snooze - adjustMins.coerceAtLeast(0)).coerceAtLeast(0)
        val rain = rainMins.coerceAtLeast(0)

        val segments = buildList {
            rides.forEach { add(Segment(it.mode.label, it.mins, true)) }
            // 自己改成 0 的也列著，才改得回來
            for ((name, mins) in listOf(JAM to jam, PARK to park, WAIT to wait)) if (mins > 0 || name in fixed) add(Segment(name, mins, true, name in fixed))
            if (walkMins > 0) add(Segment("走路（${walk.label}）", walkMins, true))
            prep.forEach { add(Segment(it.name, it.mins, false)) }
            if (rain > 0) add(Segment(RAIN, rain, false))
            if (snooze > 0) add(Segment(SNOOZE, spare, false))
        }

        val travel = ride + jam + park + wait + walkMins
        val leaveAt = arriveAt - (travel + rain) * MINUTE
        val wakeAt = leaveAt - (prepMins + snooze - adjustMins) * MINUTE
        val fastestTravel = ride + walkBase
        val fastestWakeAt = arriveAt - (fastestTravel + prepMins + snooze) * MINUTE

        val warnings = buildList {
            if (wakeAt <= now) add(PlanWarning.PASSED)
            if (dayOf(wakeAt, zone) != dayOf(arriveAt, zone)) add(PlanWarning.PREVIOUS_DAY)
            if (wakeAt > now && wakeAt - now < 6 * 60 * MINUTE) add(PlanWarning.SHORT_SLEEP)
            // 賴床的時間用完還不夠，準備的時間就不夠了
            if (adjustMins > snooze) add(PlanWarning.MAY_BE_LATE)
        }
        return Plan(wakeAt, leaveAt, fastestWakeAt, fastestTravel, segments, warnings, if (rides.isEmpty()) 0 else walkMins, spare)
    }

    private fun dayOf(at: Long, zone: TimeZone): Int =
        Calendar.getInstance(zone).apply { timeInMillis = at }.let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }
}

/** 鬧鐘和行程的關係：對得上、是分開設的兩趟、起床比開始準備還晚 */
enum class Clash { NONE, OTHER_TRIP, TOO_LATE }

/**
 * 把算好的結果寫成首頁和提醒用的行程，讓兩邊只有一套時間。
 *
 * 賴床緩衝是「鬧鐘響到開始準備」之間的時間，不是路上的緩衝，所以行程的出門緩衝一律是 0。
 * 舊版把賴床緩衝存進出門緩衝，首頁的「出門」就比這裡算的早，「開始準備」會等於甚至早於起床時間。
 */
object PlanTrip {
    /** 怎麼去：不看先後，也不管走路那一段有沒有填。全程走路就是走路；舊資料看不出來就是空的 */
    fun ways(text: String): Set<Mode> = text.split("＋").mapNotNull { t -> Mode.entries.firstOrNull { it.label == t } }.toSet().let { if (it.size > 1) it - Mode.WALK else it }

    /** 全程走路：沒有「停好車、下車了」這一步 */
    fun onFoot(text: String) = ways(text) == setOf(Mode.WALK)

    /**
     * 勾選的日子（days）換成鬧鐘的重複方式；鬧鐘沒有這種重複方式就是 null，只會響一次，畫面要講清楚。
     * shift：起床是抵達那天（0）還是前一天（-1）。
     */
    fun repeat(days: Int, shift: Int): WakeRepeat? {
        val wake = (0..6).filter { days(days) and (1 shl it) != 0 }.map { 1 shl Math.floorMod(it + shift, 7) }.sum()
        return when {
            wake == 0b1111111 -> WakeRepeat.DAILY
            wake == 0b0111110 -> WakeRepeat.WEEKDAYS
            wake.countOneBits() == 1 -> WakeRepeat.WEEKLY
            else -> null
        }
    }

    /** 照抵達的日子（days；0＝只去一次）換成鬧鐘的重複方式。null＝鬧鐘沒有這種重複，只能響一次 */
    fun wakeRepeat(days: Int, wakeAt: Long, arriveAt: Long, zone: TimeZone = TimeZone.getDefault()): WakeRepeat? {
        if (days == 0) return WakeRepeat.NONE
        fun day(at: Long) = Math.floorDiv(at + zone.getOffset(at), 86_400_000L)
        return repeat(days, (day(wakeAt) - day(arriveAt)).toInt())
    }

    /** 確認之前先講清楚：這樣選，鬧鐘會響一次還是一直重複 */
    fun rings(days: Int, wakeAt: Long, arriveAt: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String = when (wakeRepeat(days, wakeAt, arriveAt, zone)) {
        WakeRepeat.NONE -> "鬧鐘只響這一次。"
        WakeRepeat.DAILY -> "鬧鐘每天都會響。"
        WakeRepeat.WEEKDAYS -> "鬧鐘週一到週五都會響。"
        WakeRepeat.WEEKLY -> "鬧鐘每週${WEEK[Calendar.getInstance(zone).apply { timeInMillis = wakeAt }.get(Calendar.DAY_OF_WEEK) - 1]}都會響。"
        null -> "鬧鐘還不能只挑「${WEEK.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString("、")}」重複，這次只響${DayWords.spaced(wakeAt, now, zone)}。時間線和出門提醒會照這幾天。"
    }
    val WEEK = listOf("日", "一", "二", "三", "四", "五", "六")

    /** 這次起床是為了幾點要到：起床之後第一個鐘面 minute（一天中的第幾分鐘） */
    fun arriveAfter(wakeAt: Long, minute: Int, zone: TimeZone = TimeZone.getDefault()): Long = Calendar.getInstance(zone).apply {
        timeInMillis = wakeAt
        set(Calendar.HOUR_OF_DAY, minute / 60); set(Calendar.MINUTE, minute % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= wakeAt) add(Calendar.DAY_OF_YEAR, 1)
    }.timeInMillis

    /**
     * 「算時間」選的是哪一次：每週固定（days 不是 0）→ 接下來第一個有勾、而且還來得及叫的日子；
     * 選了日期（yyyy-MM-dd）→ 就是那天，過去了也照實回傳，由畫面提醒；都沒選 → 最近的那一次。
     * wakeAt：要在那個時刻到的話，幾點要起床。
     */
    fun arrival(minute: Int, date: String, days: Int, now: Long, zone: TimeZone = TimeZone.getDefault(), wakeAt: (Long) -> Long = { it }): Long {
        if (days == 0) return WakeTime.instant("%sT%02d:%02d".format(java.util.Locale.US, date, minute / 60, minute % 60), zone) ?: arriveAfter(now, minute, zone)
        return generateSequence(arriveAfter(now, minute, zone)) { arriveAfter(it, minute, zone) }
            .first { days(days) and weekday(it, zone) != 0 && wakeAt(it) > now }
    }

    /** 換掉舊鬧鐘會不會讓別天沒人叫：會就要先問過本人。wakeAt 是 null＝人已經起床，這次不設新的 */
    fun leavesGap(old: WakeRepeat, oldAt: Long, repeat: WakeRepeat, wakeAt: Long?, now: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        fun days(r: WakeRepeat, at: Long) = when (r) { WakeRepeat.NONE -> 0; WakeRepeat.DAILY -> 0b1111111; WakeRepeat.WEEKDAYS -> 0b0111110; WakeRepeat.WEEKLY -> weekday(at, zone) }
        fun date(at: Long) = WakeTime.wall(at, zone).take(10)
        val at = wakeAt ?: now   // 已經起床了：只有今天不用叫
        return when {
            old != WakeRepeat.NONE -> days(old, oldAt) and days(repeat, at).inv() != 0
            repeat == WakeRepeat.NONE -> date(oldAt) != date(at)
            else -> weekday(oldAt, zone) and days(repeat, at) == 0 || date(oldAt) < date(at)
        }
    }

    /** 那一天是星期幾（bit0＝週日） */
    private fun weekday(at: Long, zone: TimeZone) = 1 shl (Calendar.getInstance(zone).apply { timeInMillis = at }.get(Calendar.DAY_OF_WEEK) - 1)

    fun from(base: com.example.myapplicationproject.models.Trip, routine: Routine, plan: Plan, arriveAt: Long, zone: TimeZone = TimeZone.getDefault()): com.example.myapplicationproject.models.Trip {
        // 跟打卡的四個步驟一樣分：塞車、停車、等車都在「停好車、下車了」之前，之後只剩走路
        val travel = plan.segments.filter { it.estimated }.sumOf { it.mins } - plan.afterMins
        val rain = plan.segments.firstOrNull { it.name == WakePlan.RAIN }?.mins ?: 0
        return base.copy(
            title = routine.destination, destinationName = routine.destination, arrivalDeadline = arriveAt, wall = WakeTime.wall(arriveAt, zone),
            transportMode = routine.legs.joinToString("＋") { it.mode.label },
            prepMins = routine.prep.sumOf { it.mins }, travelMins = travel, lastMileMins = plan.afterMins,
            bufferMins = 0, isRainyDay = rain > 0, rainBufferMins = if (rain > 0) rain else base.rainBufferMins
        )
    }

    /**
     * 塞車照哪一次算。每週固定去（days 不是 0）的只有一個起床時間，所以第一次剛好是週末時，改照之後第一個有勾的平日，
     * 不然週一尖峰就會不夠。只去一次、或只有週末去，就照那一次。
     */
    fun busiest(arriveAt: Long, days: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val weekdays = days and 0b0111110
        val day = Calendar.getInstance(zone).apply { timeInMillis = arriveAt }
        if (weekdays == 0) return arriveAt
        while (weekdays and (1 shl (day.get(Calendar.DAY_OF_WEEK) - 1)) == 0) day.add(Calendar.DAY_OF_YEAR, 1)
        return day.timeInMillis
    }

    /**
     * 同一個行程只換了路上或準備的時間（睡前重查、套用紀錄建議）。
     * 每週固定的還是從原本那天開始算，今天這一趟才不會因為改到明天的鬧鐘就從首頁不見。
     */
    fun retime(old: com.example.myapplicationproject.models.Trip, routine: Routine, plan: Plan, arriveAt: Long, zone: TimeZone = TimeZone.getDefault()) =
        from(old, routine, plan, arriveAt, zone).let {
            if (old.repeat == TripRepeat.WEEKLY && TimeCalculator.arriveMinute(old, zone) == TimeCalculator.arriveMinute(it, zone)) it.copy(wall = old.wall, arrivalDeadline = old.arrivalDeadline) else it
        }

    /** 必帶物品整理成「最多三樣、用逗號分開」：全形逗號、頓號也算分隔，空的和重複的拿掉 */
    fun items(raw: String): String = raw.split(',', '，', '、').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(3).joinToString(",")

    /** 每週哪幾天（bit0＝週日 … bit6＝週六）。一天都沒勾等於沒有行程，所以當成每天 */
    fun days(mask: Int): Int = (mask and 0b1111111).let { if (it == 0) 0b1111111 else it }

    /** 首頁的行程是不是就是這次算的那一趟（同一個地方、同樣幾點要到，準備和路上的時間也一樣） */
    fun agrees(trip: com.example.myapplicationproject.models.Trip, routine: Routine, plan: Plan, arriveAt: Long): Boolean {
        val want = from(trip, routine, plan, arriveAt)
        val sameClock = TimeCalculator.arriveMinute(trip) == TimeCalculator.arriveMinute(want)
        fun rain(t: com.example.myapplicationproject.models.Trip) = if (t.isRainyDay) t.rainBufferMins else 0
        return trip.destinationName == want.destinationName && sameClock &&
            trip.prepMins == want.prepMins && trip.bufferMins == 0 && rain(trip) == rain(want) &&
            trip.travelMins + trip.lastMileMins == want.travelMins + want.lastMileMins
    }

    /**
     * 鬧鐘和首頁的行程對不對得上。鬧鐘響在抵達之後、或早了 16 小時以上，就不是同一趟，不比。
     * planLeave：算這個鬧鐘時的出門時間；自己直接設的鬧鐘沒有，填 0。
     */
    fun clash(wakeAt: Long, planLeave: Long, prepAt: Long, leaveAt: Long, arriveAt: Long): Clash = when {
        !sameTrip(wakeAt, arriveAt) || leaveAt <= 0 -> Clash.NONE
        planLeave > 0 && kotlin.math.abs(planLeave - leaveAt) >= 60_000L -> Clash.OTHER_TRIP
        wakeAt > prepAt -> Clash.TOO_LATE
        else -> Clash.NONE
    }
    fun sameTrip(wakeAt: Long, arriveAt: Long) = wakeAt > 0 && arriveAt - wakeAt in 1..16 * 3_600_000L

    /**
     * 把打卡得到的「實際花的時間」換回一套出門流程，之後每個地方都從這裡算，才只有一套時間。
     * 下車後走路直接換成紀錄的時間；塞車、停車、等車照舊只加一次，所以路上改的是最長那段車程，讓合計剛好夠（road 算出某一組車程的路上合計）。
     * 這是照實際紀錄來的，不再是查到的估計值，睡前不會用查到的蓋掉。
     */
    fun fit(routine: Routine, prepMins: Int, travelMins: Int, afterMins: Int, road: (List<Leg>) -> Int): Routine {
        val roadMins = travelMins + afterMins
        val (walks, rides) = routine.legs.partition { it.mode == Mode.WALK }
        // 停在門口的打卡最少也記 1 分鐘，本來沒填走路就不用硬加一段
        val base = if (rides.isEmpty() || walks.isEmpty() && afterMins <= 1) routine.legs
            else rides + listOf(Leg(Mode.WALK, (0..240).firstOrNull { WakePlan.afoot(it, routine.walk) >= afterMins } ?: 240)).filter { it.mins > 0 }
        val main = base.withIndex().filter { it.value.mode != Mode.WALK }.maxByOrNull { it.value.mins } ?: base.withIndex().maxByOrNull { it.value.mins }
        val legs = if (main == null) base else {
            fun with(m: Int) = base.mapIndexed { i, leg -> if (i == main.index) leg.copy(mins = m) else leg }
            with((1..240).minByOrNull { m -> (road(with(m)) - roadMins).let { if (it >= 0) it * 2 else -it * 2 + 1 } } ?: main.value.mins)
        }
        val now = routine.prep.sumOf { it.mins }
        val prep = when {
            prepMins == now -> routine.prep
            now <= 0 -> listOf(PrepItem("準備", prepMins))
            prepMins > now -> routine.prep.filterNot { it.name == MORE }.let { it + PrepItem(MORE, prepMins - it.sumOf { i -> i.mins }) }
            else -> routine.prep.map { it.copy(mins = it.mins * prepMins / now) }.let { less ->
                val big = less.indices.maxByOrNull { less[it].mins } ?: 0
                less.mapIndexed { i, item -> if (i == big) item.copy(mins = item.mins + prepMins - less.sumOf { it.mins }) else item }.filter { it.mins > 0 }
            }
        }
        return routine.copy(legs = legs.map { it.copy(looked = false) }, prep = prep)
    }
    const val MORE = "照紀錄多留"

    /** 出門緩衝剛好等於賴床緩衝的，就是舊版寫錯的那一筆（見 [PlanSync.repairTrip]） */
    fun needsRepair(tripBuffer: Int, snoozeMins: Int, plannedBefore: Boolean) = plannedBefore && tripBuffer > 0 && tripBuffer == snoozeMins
}
