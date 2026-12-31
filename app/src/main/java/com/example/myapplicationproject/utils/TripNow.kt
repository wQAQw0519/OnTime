package com.example.myapplicationproject.utils

import android.content.Context
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog

/** 下一趟行程的三個時刻。首頁和「出門」頁都從這裡讀，兩邊的時間才會一樣。 */
class TripNow(val trip: Trip, val logs: List<TripLog>, val next: NextTripTimesResult) {
    val prepAt get() = next.calcResult.startPrepTime
    val leaveAt get() = next.calcResult.latestDepartureTime
    val arriveBy get() = next.targetArrivalMillis
    val place get() = trip.destinationName
    /** 哪一天去：看出門那天（00:30 要到的，前一天深夜就要出門）；已經該出門了就是今天 */
    fun day(now: Long) = DayWords.day(maxOf(leaveAt, now), now)
    /** 「09:00」；過了半夜才到的寫「隔天 00:30」 */
    val due get() = dueAt(arriveBy, leaveAt)

    companion object {
        /** 幾點要到，從出門那天看：過了半夜才到就多寫「隔天」 */
        fun dueAt(arrive: Long, leave: Long) = (if (DayWords.days(arrive, leave) > 0) "隔天 " else "") + DayWords.clock(arrive)
        /** 會讀資料庫，請在背景執行緒呼叫；還沒有行程、只去一次而且去過了、已經不用了，就是 null */
        fun load(c: Context, now: Long): TripNow? = DatabaseHelper(c).use { db ->
            val trip = db.getTrips().firstOrNull() ?: return null
            val logs = db.getTripLogsByTripId(trip.id)
            TimeCalculator.getNextTripTimes(trip, logs, now, checkingIn = !CheckInStore.load(c, now).isEmpty)?.let { TripNow(trip, logs, it) }
        }
    }
}
