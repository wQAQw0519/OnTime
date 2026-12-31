package com.example.myapplicationproject.utils

import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.wake.WakeTime
import java.util.Calendar
import java.util.TimeZone

data class CalculationResult(
    val startPrepTime: Long, // 開始準備時間
    val latestDepartureTime: Long, // 最晚出門時間
    val estimatedArrivalAtStop: Long, // 預估抵達停車/下車地點時間
    val estimatedArrivalAtDestination: Long // 預估到達實際目的地時間
)

data class PersonalizedSuggestion(
    val suggestedPrepMins: Int,
    val suggestedTravelMins: Int,
    val suggestedLastMileMins: Int,
    val sampleCount: Int
)

data class NextTripTimesResult(
    val targetArrivalMillis: Long, // 這一趟的抵達期限
    val calcResult: CalculationResult, // 這一趟的起身／出門／預估抵達時間
    val isBetweenDepartureAndArrival: Boolean // 現在是否介於這一趟的出門時間與抵達時間之間
)

/**
 * 準時出門助手 - 時間計算與個人化數據分析工具
 * 時區：跟隨手機目前的時區設定（每次計算時重新讀取），支援跨午夜處理
 */
object TimeCalculator {

    private val timeZone: TimeZone get() = TimeZone.getDefault()

    /**
     * 核心時間計算公式：
     * 最晚出門時間 ＝ 抵達期限 － 交通時間 － 最後一段時間 (停車/步行) － 緩衝時間 － (雨天加算)
     * 開始準備時間 ＝ 最晚出門時間 － 準備時間
     */
    fun calculateTripTimes(
        arrivalDeadline: Long,
        prepMins: Int,
        travelMins: Int,
        lastMileMins: Int,
        bufferMins: Int,
        rainBufferMins: Int = 0,
        isRainyDay: Boolean = false
    ): CalculationResult {
        val totalMarginMins = travelMins + lastMileMins + bufferMins + (if (isRainyDay) rainBufferMins else 0)

        val latestDepartureCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = arrivalDeadline
            add(Calendar.MINUTE, -totalMarginMins)
        }
        val latestDepartureTime = latestDepartureCal.timeInMillis

        val startPrepCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = latestDepartureTime
            add(Calendar.MINUTE, -prepMins)
        }
        val startPrepTime = startPrepCal.timeInMillis

        val arrStopCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = latestDepartureTime
            add(Calendar.MINUTE, travelMins)
        }
        val estimatedArrivalAtStop = arrStopCal.timeInMillis

        val arrDestCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = estimatedArrivalAtStop
            add(Calendar.MINUTE, lastMileMins)
        }
        val estimatedArrivalAtDestination = arrDestCal.timeInMillis

        return CalculationResult(
            startPrepTime = startPrepTime,
            latestDepartureTime = latestDepartureTime,
            estimatedArrivalAtStop = estimatedArrivalAtStop,
            estimatedArrivalAtDestination = estimatedArrivalAtDestination
        )
    }

    /**
     * 可以拿來算建議的紀錄：完整，而且從開始準備到抵達至少 5 分鐘。
     * 連按四顆按鈕（測試或誤觸）會記成每段 1 分鐘，不能當成習慣。
     */
    fun isUsable(log: TripLog): Boolean {
        if (!log.isComplete || log.actualPrepMins <= 0) return false
        val start = log.startPrepTime
        val end = log.arrivedTime
        val span = if (start != null && end != null) ((end - start) / 60_000L).toInt()
        else log.actualPrepMins + log.actualTravelMins + log.actualLastMileMins
        return span >= MIN_USABLE_MINS
    }

    const val MIN_USABLE_MINS = 5

    /**
     * 首頁、提醒與預計抵達共用的時間。一律用行程自己設定的數字；
     * 個人化建議（[advice]）要使用者在「紀錄」頁按「套用」才會寫進行程，不會自動改。
     */
    fun getEffectiveTripTimes(trip: Trip, arrivalDeadline: Long = trip.arrivalDeadline): CalculationResult = calculateTripTimes(
        arrivalDeadline = arrivalDeadline,
        prepMins = trip.prepMins,
        travelMins = trip.travelMins,
        lastMileMins = trip.lastMileMins,
        bufferMins = trip.bufferMins,
        rainBufferMins = trip.rainBufferMins,
        isRainyDay = trip.isRainyDay
    )

    /** 抵達時間過了之後，這一趟還留在畫面上多久；和「會晚到」的提醒同樣是一小時 */
    private const val LINGER_MS = CheckInRules.WINDOW_AFTER_ARRIVAL_MS
    /** 已經開始打卡的留久一點，晚很多也按得到「到了」 */
    private const val LINGER_CHECKING_MS = 3 * 60 * 60 * 1000L

    /** 當地鐘面幾點要到（一天中的第幾分鐘）。舊資料沒有記鐘面時間，就用手機現在的時區看存的那個時刻 */
    fun arriveMinute(trip: Trip, zone: TimeZone = timeZone): Int =
        (WakeTime.instant(trip.wall, zone) ?: trip.arrivalDeadline).let { WakeTime.clock(it, zone) }.let { it.take(2).toInt() * 60 + it.takeLast(2).toInt() }

    /**
     * 每一趟要到的時刻，由早到晚。
     * 每週固定：今天起第 days 天之中有勾選的日子，而且不早於設定的第一次；只去一次：就是那一次，不管哪一天；不用了：沒有。
     */
    fun arrivals(trip: Trip, now: Long, days: IntRange): List<Long> = when (trip.repeat) {
        TripRepeat.OFF -> emptyList()
        TripRepeat.ONCE -> listOf(WakeTime.instant(trip.wall, timeZone) ?: trip.arrivalDeadline)
        TripRepeat.WEEKLY -> {
            val minute = arriveMinute(trip)
            days.map { offset ->
                Calendar.getInstance(timeZone).apply {
                    timeInMillis = now
                    add(Calendar.DAY_OF_YEAR, offset)
                    set(Calendar.HOUR_OF_DAY, minute / 60)
                    set(Calendar.MINUTE, minute % 60)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }.filter { isActiveDay(trip, it) }.map { it.timeInMillis }
                .filter { trip.wall.isEmpty() || WakeTime.wall(it, timeZone) >= trip.wall }
        }
    }

    /** 這一趟已經按過「到了」。同一天到了之後又算一趟，前一次的「到了」不算這一趟的 */
    fun reached(trip: Trip, logs: List<TripLog>, arrival: Long): Boolean {
        val from = getEffectiveTripTimes(trip, arrival).latestDepartureTime - CheckInRules.WINDOW_BEFORE_DEPARTURE_MS
        return logs.any { it.tripId == trip.id && it.arrivedTime != null && it.arrivedTime >= trip.createdAt && it.arrivedTime in from..arrival + LINGER_CHECKING_MS }
    }

    /**
     * 現在該看的那一趟：首頁的時間線、「出門」頁的倒數都從這裡來，兩邊才會一樣。
     * 出門時間過了還是同一趟，直到按了「到了」或抵達時間過了一小時（checkingIn：已經開始打卡，留三小時），才換下一趟。
     * 沒有下一趟（只去一次而且去過了、不用了）就回傳 null。
     */
    fun getNextTripTimes(
        trip: Trip,
        logs: List<TripLog>,
        now: Long = System.currentTimeMillis(),
        checkingIn: Boolean = false
    ): NextTripTimesResult? {
        val linger = if (checkingIn) LINGER_CHECKING_MS else LINGER_MS
        val arrival = arrivals(trip, now, -1..8).firstOrNull { now < it + linger && !reached(trip, logs, it) } ?: return null
        val calc = getEffectiveTripTimes(trip, arrival)
        return NextTripTimesResult(arrival, calc, isBetweenDepartureAndArrival = now >= calc.latestDepartureTime && now < arrival)
    }

    private fun isActiveDay(trip: Trip, day: Calendar): Boolean {
        val mask = if (trip.weekdays and 0b1111111 == 0) 0b1111111 else trip.weekdays
        return mask and (1 shl (day.get(Calendar.DAY_OF_WEEK) - 1)) != 0
    }

    /**
     * M3 定位圍欄用：昨天、今天、明天三次行程的（出門時間, 抵達期限）；只去一次的就是那一次。已經到了的不算。
     * 包含昨天與明天，是為了處理跨午夜的行程（例如 00:30 出門）。
     */
    fun getTripWindows(
        trip: Trip,
        logs: List<TripLog>,
        now: Long = System.currentTimeMillis()
    ): List<TripWindow> = arrivals(trip, now, -1..1).filterNot { reached(trip, logs, it) }.map { TripWindow(getEffectiveTripTimes(trip, it).latestDepartureTime, it) }

    /**
     * 首頁倒數文字。介於今天出門與抵達之間顯示「已過出門時間」，不使用「遲到」等負面字眼。
     * 剩餘分鐘無條件進位，出門前不會顯示 0 分鐘。超過一天就說幾天幾小時。
     */
    fun departureCountdownText(next: NextTripTimesResult, now: Long): String {
        if (next.isBetweenDepartureAndArrival) return "已過出門時間"
        val remainingMs = next.calcResult.latestDepartureTime - now
        if (remainingMs <= 0) return "已過出門時間"
        val mins = ((remainingMs + 59_999) / 60_000).toInt()
        return "距離出門還有 " + when {
            mins >= 1440 -> "${mins / 1440} 天 ${mins % 1440 / 60} 小時"
            mins >= 60 -> "${mins / 60} 小時 ${mins % 60} 分鐘"
            else -> "$mins 分鐘"
        }
    }

    /**
     * 根據過去累積 5+ 筆實際耗時紀錄，使用中位數 (Median) 提供個人化估算建議
     */
    fun calculatePersonalizedSuggestion(logs: List<TripLog>): PersonalizedSuggestion? {
        val completeLogs = logs.filter { isUsable(it) }
        if (completeLogs.size < 5) return null

        val prepList = completeLogs.map { it.actualPrepMins }.sorted()
        val travelList = completeLogs.map { it.actualTravelMins }.sorted()
        val lastMileList = completeLogs.map { it.actualLastMileMins }.sorted()

        val medianPrep = getMedian(prepList)
        val medianTravel = getMedian(travelList)
        val medianLastMile = getMedian(lastMileList)

        return PersonalizedSuggestion(
            suggestedPrepMins = medianPrep,
            suggestedTravelMins = medianTravel,
            suggestedLastMileMins = medianLastMile,
            sampleCount = completeLogs.size
        )
    }

    /**
     * 可以和這一趟比的紀錄：去同一個地方、用同樣的交通工具。換了目的地或改搭別的，以前花的時間就不能拿來用；很舊的紀錄沒記怎麼去，也不算。
     * 定位記的「到了附近」那一刻還沒停車，所以把停車算回路上，才能和自己按「停好車、下車了」的一起比。
     */
    fun alike(trip: Trip, logs: List<TripLog>): List<TripLog> {
        val ways = PlanTrip.ways(trip.transportMode)
        val park = ways.sumOf { it.parkMins }
        return logs.filter { it.tripId == trip.id && it.tripTitle == trip.destinationName && it.transportMode.isNotEmpty() && PlanTrip.ways(it.transportMode) == ways }.map {
            val parking = if (it.parkedAuto) minOf(park, it.actualLastMileMins) else 0
            it.copy(actualTravelMins = it.actualTravelMins + parking, actualLastMileMins = it.actualLastMileMins - parking)
        }
    }

    /** 依打卡紀錄，建議這一趟每一段要抓多少時間 */
    fun advice(trip: Trip, logs: List<TripLog>): PersonalizedSuggestion? = calculatePersonalizedSuggestion(alike(trip, logs))

    private fun getMedian(sortedList: List<Int>): Int {
        val size = sortedList.size
        return if (size % 2 == 1) {
            sortedList[size / 2]
        } else {
            (sortedList[size / 2 - 1] + sortedList[size / 2]) / 2
        }
    }
}
