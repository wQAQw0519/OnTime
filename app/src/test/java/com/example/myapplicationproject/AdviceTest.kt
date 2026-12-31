package com.example.myapplicationproject

import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.utils.TimeCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 打卡紀錄變成建議：只看同一個地方、同樣的交通工具。換了目的地，以前花的時間就不能拿來用 */
class AdviceTest {
    private val trip = Trip(id = "t", destinationName = "公司", transportMode = "機車＋走路", prepMins = 20, travelMins = 28, lastMileMins = 10)

    private fun logs(place: String = "公司", ways: String = "機車＋走路", travel: Int = 35, last: Int = 8, auto: Boolean = false) = (1..5).map {
        TripLog(id = "$place$ways$it", tripId = "t", tripTitle = place, transportMode = ways, isComplete = true, startPrepTime = 0, arrivedTime = (30 + travel + last) * 60_000L,
            actualPrepMins = 30, actualTravelMins = travel, actualLastMileMins = last, actualTotalMins = 30 + travel + last, parkedAuto = auto)
    }

    @Test fun 去同一個地方五次就有建議() {
        val s = TimeCalculator.advice(trip, logs())!!
        assertEquals(listOf(30, 35, 8, 5), listOf(s.suggestedPrepMins, s.suggestedTravelMins, s.suggestedLastMileMins, s.sampleCount))
        assertNull(TimeCalculator.advice(trip, logs().take(4)))
    }

    @Test fun 換了目的地_舊地方的紀錄不算() {
        assertNull(TimeCalculator.advice(trip, logs(place = "學校")))
        val s = TimeCalculator.advice(trip, logs(place = "學校", travel = 90) + logs())!!
        assertEquals(35 to 5, s.suggestedTravelMins to s.sampleCount)
    }

    @Test fun 改搭別的_之前的紀錄不算() = assertNull(TimeCalculator.advice(trip, logs(ways = "公車＋走路")))

    @Test fun 點選的先後_有沒有填走路_都是同一種去法() {
        assertNotNull(TimeCalculator.advice(trip, logs(ways = "走路＋機車")))
        assertNotNull(TimeCalculator.advice(trip, logs(ways = "機車")))
        assertNull("全程走路和騎車是兩種去法", TimeCalculator.advice(trip, logs(ways = "走路")))
    }

    @Test fun 很舊的紀錄沒記怎麼去_不拿來建議() = assertNull(TimeCalculator.advice(trip, logs(ways = "")))

    /** 定位只知道「到附近了」，那時候還沒停車；自己按的才是真的停好了。兩種紀錄混在一起也要算得出同樣的建議 */
    @Test fun 定位記的那一刻還沒停車_停車算在路上() {
        val s = TimeCalculator.advice(trip, logs(travel = 31, last = 12, auto = true))!!
        assertEquals(35 to 8, s.suggestedTravelMins to s.suggestedLastMileMins)
    }
}
