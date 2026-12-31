package com.example.myapplicationproject.wake

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 跨時區叫醒用的時間換算（純 Kotlin，可單元測試）。
 * 「牆上時間」指某地時鐘上顯示的日期與時刻，格式 yyyy-MM-ddTHH:mm，不含時區。
 * 鬧鐘以接收者的牆上時間為準：日光節約或接收者換時區時，仍在當地同一個時刻響。
 */
object WakeTime {
    /** 只拿來在鐘面上加減：UTC 沒有日光節約，加一天就是一天 */
    private val utc = TimeZone.getTimeZone("UTC")
    private const val DAY_MS = 86_400_000L

    private fun format(pattern: String, zone: TimeZone) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = zone }

    fun wall(at: Long, zone: TimeZone): String = format("yyyy-MM-dd'T'HH:mm", zone).format(Date(at))

    /** 牆上時間在某時區對應的時刻。日光節約跳過的時刻會順延到之後第一個存在的時刻；結束那天有兩次的算第一次，寧可早也不要晚 */
    fun instant(wall: String, zone: TimeZone): Long? {
        if (!Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}").matches(wall)) return null
        val at = runCatching { format("yyyy-MM-dd'T'HH:mm", zone).parse(wall)?.time }.getOrNull() ?: return null
        val first = at - Math.abs(zone.dstSavings)
        return if (wall(first, zone) == wall) first else at
    }

    fun clock(at: Long, zone: TimeZone): String = format("HH:mm", zone).format(Date(at))

    /** 同一時刻，對方的日期比我晚幾天（-1 昨天、0 同一天、1 明天） */
    fun dayOffset(at: Long, mine: TimeZone, theirs: TimeZone): Int {
        fun day(zone: TimeZone) = Calendar.getInstance(zone).run {
            timeInMillis = at
            // 用 UTC 的午夜算日數，避開日光節約造成的 23、25 小時日
            Calendar.getInstance(utc).also { it.clear();it.set(get(Calendar.YEAR), get(Calendar.MONTH), get(Calendar.DAY_OF_MONTH)) }.timeInMillis / DAY_MS
        }
        return (day(theirs) - day(mine)).toInt().coerceIn(-1, 1)
    }

    fun dayWord(offset: Int) = when { offset > 0 -> "對方是明天";offset < 0 -> "對方是昨天";else -> "" }

    /** 好友卡上對方時間後面的註記：對方日期和你不同時要講明，例如「（昨天）」 */
    fun nowWord(at: Long, mine: TimeZone, theirs: TimeZone): String {
        fun day(z: TimeZone) = java.util.Calendar.getInstance(z).apply { timeInMillis = at }.let { it.get(java.util.Calendar.YEAR) * 400 + it.get(java.util.Calendar.DAY_OF_YEAR) }
        val gap = day(theirs) - day(mine)
        return when { gap > 0 -> "（明\u2060天）";gap < 0 -> "（昨\u2060天）";else -> "" }
    }

    /**
     * 選好的鐘點（HH:mm）是哪一天：自己挑過日期（day，yyyy-MM-dd）就照那天，沒挑過、或那天的這個時間已經過了，就是最近的下一次。
     * 回傳牆上時間。日光節約那天可能沒有這個鐘點，所以不能從響鈴的時刻反推，不然隔天會跟著錯。
     */
    fun picked(clock: String, day: String?, now: Long, zone: TimeZone): String =
        day?.let { "${it}T$clock" }?.takeIf { instant(it, zone)!! > now } ?: nextWall("${wall(now, zone).take(10)}T$clock", WakeRepeat.DAILY, now, zone)!!.first

    /**
     * 起床的鐘面：從抵達的鐘面往回扣。中間剛好遇到日光節約那一小時的話，起床那一刻的鐘面會和平常差一小時，
     * 拿它去排之後的每一天就會跟著錯。
     */
    fun before(arriveAt: Long, wakeAt: Long, zone: TimeZone): String = wall(instant(wall(arriveAt, zone), utc)!! - (arriveAt - wakeAt), utc)

    /**
     * 每週固定的行程，鬧鐘照鐘面（wall，排好的時刻是 at）排。日光節約開始的那一晚少一小時，照鐘面叫就會遲到，
     * 所以從幾點要到（arrive，一天中的第幾分鐘）往回扣，早一小時叫。多一小時的那一晚照舊：早到總比遲到好。
     */
    fun inTime(wall: String, at: Long, arrive: Int, zone: TimeZone): Long {
        val wake = instant(wall, utc)!!
        val need = Math.floorMod(arrive * 60_000L - wake, DAY_MS).let { if (it == 0L) DAY_MS else it }
        return minOf(at, instant(wall(wake + need, utc), zone)!! - need)
    }

    /**
     * 重複鬧鐘在 now 之後的第一次：（牆上時間, 時刻）。
     * 日期照日曆往後數、鐘面時刻不變，所以換了時區、或某一天遇到日光節約跳過的時刻，之後還是原本設的幾點幾分。
     */
    fun nextWall(wall: String, repeat: WakeRepeat, now: Long, zone: TimeZone): Pair<String, Long>? {
        if (repeat == WakeRepeat.NONE) return null
        val step = if (repeat == WakeRepeat.WEEKLY) 7 else 1
        val day = Calendar.getInstance(utc).apply {
            timeInMillis = instant(wall, utc) ?: return null
            add(Calendar.DAY_OF_YEAR, -7 - step) // 往西飛時當地的日期會退一天，所以從前一週開始找
        }
        repeat(800) {
            day.add(Calendar.DAY_OF_YEAR, step)
            val weekend = day.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
            val next = wall(day.timeInMillis, utc)
            val at = instant(next, zone) ?: return null
            if (at > now && !(repeat == WakeRepeat.WEEKDAYS && weekend)) return next to at
        }
        return null
    }

    /** 換時區後當地已經過了那個時間，但原本的時刻就在這段時間內：照原本的響 */
    private const val NEAR_MS = 3 * 3_600_000L

    /**
     * 手機時區變了以後的鬧鐘（響鈴時刻、原定時刻、時區一起改）。回傳 null 表示不用動。
     * 新時刻若已經過去：10 分鐘內就馬上響；更久就維持原本的時刻，寧可照舊響也不要漏掉。
     * 只有重複的鬧鐘、而且原本的時刻還很久（長途飛行）時，改等當地的下一次，才不會在晚上 11 點叫人起床。
     */
    fun rezone(a: WakeAlarm, zone: TimeZone, now: Long): WakeAlarm? {
        // 貪睡中的那 5 分鐘是實際時間，不跟著牆上時間搬
        if (a.wall.isEmpty() || a.zone == zone.id || a.snoozed > 0) return null
        // 時間已經到、正要響：照響，不能因為剛好換時區就變成幾小時後
        if (now - a.triggerAt in 0 until WakeRules.MAX_RING_MS) return null
        val same = instant(a.wall, zone) ?: return null
        val soonest = nextWall(a.wall, a.repeat, now, zone)
        fun moved(to: Pair<String, Long>) = a.copy(triggerAt = to.second, origin = to.second, wall = to.first, zone = zone.id)
        return when {
            // 已經在重複、又往西飛：當地日期退了一天，隔天早上就要響，照原本的日期會空一天。還沒響過的照自己選的那天開始
            soonest != null && soonest.second < same && WakeRules.renewed(a.id) -> moved(soonest)
            same > now -> moved(a.wall to same)
            now - same < WakeRules.MAX_RING_MS -> moved(a.wall to same).copy(triggerAt = now + 2000)
            soonest != null && a.triggerAt - now > NEAR_MS -> moved(soonest)
            else -> null
        }
    }
}
