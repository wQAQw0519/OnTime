package com.example.myapplicationproject.utils

import com.example.myapplicationproject.models.ALL_DAYS
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.models.TripRepeat
import java.util.Calendar

/** 這個行程現在該排哪些提醒（純計算，排進系統由 [TripScheduler] 做）。關掉的、只去一次而且過了的、已經到了的、不用了的都不排。 */
object TripReminders {
    enum class Kind { EVENING, DEPARTURE }
    /** locked：手機鎖著時別人也看得到通知，改用這一句，不寫要去哪裡。標題兩種情況都一樣，所以也不寫 */
    data class Reminder(val kind: Kind, val at: Long, val title: String, val text: String, val locked: String)

    /** 兩種提醒各自找下一次：關掉其中一個，另一個響完還是接得下去 */
    fun wanted(trip: Trip, logs: List<TripLog>, now: Long): List<Reminder> {
        // 看到第 9 天：每週一次、又是前一天深夜出門的，下一次的「前一晚」最遠是為了 9 天後要到的那一趟
        val trips = TimeCalculator.arrivals(trip, now, 0..9).filterNot { TimeCalculator.reached(trip, logs, it) }.map { arrive ->
            val leave = TimeCalculator.getEffectiveTripTimes(trip, arrive).latestDepartureTime
            val due = "${TripNow.dueAt(arrive, leave)} 要到"
            val items = PlanTrip.items(trip.mustBringItems).replace(",", "、")
            fun reminder(kind: Kind, at: Long, title: String, text: String) = Reminder(kind, at, title, "去${trip.destinationName}，$text", text)
            reminder(Kind.EVENING, eveningBefore(leave), "明天 ${DayWords.clock(leave)} 出門", "$due。" + if (items.isEmpty()) "早點休息。" else "記得帶：$items") to
                reminder(Kind.DEPARTURE, leave, "該出門了", due)
        }
        return listOfNotNull(
            if (trip.remindEveningBefore) trips.map { it.first }.firstOrNull { it.at > now } else null,
            if (trip.remindDeparture) trips.map { it.second }.firstOrNull { it.at > now } else null)
    }

    /** 關機時錯過的提醒，開機後還要不要補：前一晚的到半夜為止（過了半夜，上面寫的「明天」就不對了），叫人出門的只補 10 分鐘內的 */
    fun stillUseful(kind: Kind, at: Long, now: Long) = if (kind == Kind.EVENING) DayWords.days(at, now) == 0 else now - at < 10 * 60_000L

    /** 「試一次」用的前一晚提醒，和真的會收到的一模一樣。這個行程沒有下一次了（去過、不用了），就當成每天去來舉例 */
    fun example(trip: Trip, now: Long): Reminder = trip.copy(remindEveningBefore = true).let { t ->
        (wanted(t, emptyList(), now) + wanted(t.copy(repeat = TripRepeat.WEEKLY, weekdays = ALL_DAYS, arrivalDeadline = TimeCalculator.arrivals(t.copy(repeat = TripRepeat.ONCE), now, 0..0).first(), wall = ""), emptyList(), now))
            .first { it.kind == Kind.EVENING }
    }

    /** 出門前一天的晚上 9 點 */
    private fun eveningBefore(leave: Long) = Calendar.getInstance().apply {
        timeInMillis = leave
        add(Calendar.DAY_OF_YEAR, -1)
        set(Calendar.HOUR_OF_DAY, 21); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
