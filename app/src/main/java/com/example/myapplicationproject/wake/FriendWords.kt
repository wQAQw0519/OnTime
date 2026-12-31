package com.example.myapplicationproject.wake

import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.DayWords
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 朋友頁的說明：按下同意之前先知道他看得到什麼，封鎖之前先知道會怎樣。 */
object FriendWords {
    /** snooze：我有沒有開「貪睡時告訴參加的朋友」 */
    fun consent(snooze: Boolean) = "他會看到我幾點起床、起床了沒、" + (if (snooze) "貪睡幾次、" else "") + "我在哪個時區。幾點響還是我自己決定。"

    /** 他幾點起床。兩地時間一樣就說「明天早上」；不一樣就寫他當地的日期和時間，再寫我這邊幾點、有沒有跨日 */
    fun wakes(at: Long, theirs: TimeZone, now: Long, mine: TimeZone = TimeZone.getDefault()): String {
        val clock = WakeTime.clock(at, theirs)
        if (theirs.getOffset(at) == mine.getOffset(at)) return Paper.air("他${DayWords.whenIs(at, now, mine)} $clock 起床")
        val day = WakeTime.dayWord(WakeTime.dayOffset(at, mine, theirs)).let { if (it.isEmpty()) "" else "，$it" }
        return "他 ${SimpleDateFormat("M/d", Locale.TAIWAN).apply { timeZone = theirs }.format(Date(at))} $clock 起床（你這邊 ${WakeTime.clock(at, mine)}$day）"
    }

    /** 我改了同意或封鎖，但現在連不上 */
    fun later() = "改好了，這支手機馬上照做。現在連不上，等有網路再告訴伺服器。"

    fun block() = "他不能再叫醒你，他準備的驚喜也會拿掉。鬧鐘照樣會響，用其他朋友的驚喜，或你自己選的鈴聲。之後可以解除。"

    /** 移除是兩邊一起的。已經在他手機裡的，要等他的手機連上網路才拿得掉，先說清楚 */
    fun remove() = "你們會看不到對方，也不能再互相叫起床。還沒響的驚喜包和留言都會取消，但他的手機要連上網路才會照做。你自己的鬧鐘照樣會響。想加回來，再交換一次配對碼就好。"

    /** 我移除他了，但現在連不上 */
    fun removedLater() = "這支手機已經移除他了。現在連不上，等有網路才會告訴伺服器，在那之前他還看得到你幾點起床。"
}
