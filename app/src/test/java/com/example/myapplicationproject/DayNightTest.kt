package com.example.myapplicationproject

import com.example.myapplicationproject.utils.DayNight
import com.example.myapplicationproject.utils.DayWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DayNightTest {
    private fun at(h: Int, m: Int = 0) = h * 60 + m
    private val taipei = TimeZone.getTimeZone("Asia/Taipei")
    private fun time(month: Int, day: Int, h: Int, m: Int = 0, zone: TimeZone = taipei) = Calendar.getInstance(zone).apply { clear(); set(2026, month - 1, day, h, m) }.timeInMillis

    @Test fun 晚上八點半到清晨五點算夜裡() {
        assertFalse(DayNight.isNight(at(20, 29)))
        assertTrue(DayNight.isNight(at(20, 30)))
        assertTrue(DayNight.isNight(at(0)))
        assertTrue(DayNight.isNight(at(4, 59)))
        assertFalse(DayNight.isNight(at(5)))
        assertFalse(DayNight.isNight(at(12)))
    }

    @Test fun 時刻說成人話_跨日和跨年都對() {
        val now = time(12, 29, 23, 50)
        assertEquals("今天晚上", DayWords.whenIs(time(12, 29, 23, 59), now, taipei))
        // 過了午夜就是明天，不會因為只差十幾分鐘就說成今天
        assertEquals("明天凌晨", DayWords.whenIs(time(12, 30, 0, 5), now, taipei))
        assertEquals("明天早上", DayWords.whenIs(time(12, 30, 6), now, taipei))
        assertEquals("後天中午", DayWords.whenIs(time(12, 31, 12), now, taipei))
        assertEquals(3, DayWords.days(time(12, 32, 6), now, taipei))
        assertTrue(DayWords.day(time(12, 32, 6), now, taipei).startsWith("1 月 1 日"))
        assertEquals(-1, DayWords.days(time(12, 28, 6), now, taipei))
    }

    @Test fun 換日光節約時間的那一天也不會差一天() {
        val zone = TimeZone.getTimeZone("America/New_York")
        // 2026-03-08 凌晨 2 點撥快一小時，那天只有 23 小時
        assertEquals("明天早上", DayWords.whenIs(time(3, 8, 7, 0, zone), time(3, 7, 23, 30, zone), zone))
        assertEquals("明天早上", DayWords.whenIs(time(3, 9, 7, 0, zone), time(3, 8, 0, 30, zone), zone))
        // 2026-11-01 撥慢一小時，那天有 25 小時
        assertEquals("明天早上", DayWords.whenIs(time(11, 1, 7, 0, zone), time(10, 31, 23, 30, zone), zone))
    }
}
