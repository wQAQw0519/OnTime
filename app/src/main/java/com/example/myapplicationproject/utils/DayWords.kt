package com.example.myapplicationproject.utils

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 把時刻說成人話：「明天早上」「後天」「1 月 2 日（週六）早上」。鐘點另外寫。 */
object DayWords {
    fun part(hour: Int) = when (hour) { in 0..4 -> "凌晨"; in 5..10 -> "早上"; in 11..12 -> "中午"; in 13..17 -> "下午"; else -> "晚上" }

    private fun start(at: Long, zone: TimeZone) = Calendar.getInstance(zone).apply {
        timeInMillis = at; set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    /** at 是 now 之後的第幾天（同一天是 0）。用中午來算，日光節約時間換的那天也不會差一天。 */
    fun days(at: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): Int =
        Math.round((start(at, zone).timeInMillis - start(now, zone).timeInMillis) / 86_400_000.0).toInt()

    fun day(at: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String = when (days(at, now, zone)) {
        0 -> "今天"; 1 -> "明天"; 2 -> "後天"
        else -> SimpleDateFormat("M 月 d 日（EEE）", Locale.TAIWAN).apply { timeZone = zone }.format(Date(at))
    }

    /** 接在中文字後面的 [day]：數字開頭的日期前面空一格 */
    fun spaced(at: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String = day(at, now, zone).let { if (it[0].isDigit()) " $it" else it }

    /** 「明天早上」 */
    fun whenIs(at: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): String =
        day(at, now, zone) + part(Calendar.getInstance(zone).apply { timeInMillis = at }.get(Calendar.HOUR_OF_DAY))

    fun clock(at: Long): String = SimpleDateFormat("HH:mm", Locale.TAIWAN).format(Date(at))

    /** 「07:00」；不是今天的前面寫哪一天 */
    fun short(at: Long, now: Long) = (if (days(at, now) == 0) "" else day(at, now) + " ") + clock(at)
}
