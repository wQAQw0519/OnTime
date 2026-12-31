package com.example.myapplicationproject

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDetailFragment
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeHistoryFragment
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone
import java.util.UUID

/** 用了一陣子、紀錄變多之後的「起床統計」 */
@RunWith(AndroidJUnit4::class)
class RecordsPageTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { borrowed = Borrowed(c); screen = Screen() }
    @After fun close() { screen.close(); borrowed.giveBack() }

    /** 用滿兩個星期：每一天的圓圈和日期都完整，不會互相擠掉一半 */
    @Test fun twoWeeksOfDaysAllFit() {
        val now = System.currentTimeMillis()
        WakeStore(c).use { s -> for (i in 1..20) { val at = now - i * 86_400_000L
            s.insert(WakeAlarm("records:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7,
                status = if (i % 3 == 0) WakeStatus.EMERGENCY else WakeStatus.COMPLETED, startedAt = at, finishedAt = at + 60_000)) } }
        screen.open(StatsFragment())
        screen.waitFor("最近 14 個有鬧鐘的日子")
        val days = screen.onMain {
            val all = ArrayList<ViewGroup>()
            fun walk(v: View) { if (v !is ViewGroup) return; if (Regex("\\d+ 月 \\d+ 日，.+").matches(v.contentDescription ?: "")) all.add(v); for (k in 0 until v.childCount) walk(v.getChildAt(k)) }
            walk(screen.activity.window.decorView); all
        }
        assertEquals(14, days.size)
        screen.onMain { days.forEach { day -> for (k in 0 until day.childCount) day.getChildAt(k).let { v ->
            assertTrue("${day.contentDescription} 被切掉：寬 ${v.width}，只有 ${day.width} 可以放", v.left >= 0 && v.right <= day.width && (v !is TextView || v.layout.lineCount == 1))
        } } }
    }

    /** 在台灣響過的鬧鐘，飛到倫敦再看：寫的還是當時牆上的時間，和「起床統計」說的一樣 */
    @Test fun aPastAlarmKeepsTheClockItRangBy() {
        val home = TimeZone.getDefault()
        val seven = WakeTime.instant("2026-12-20T07:00", TimeZone.getTimeZone("Asia/Taipei"))!!
        val a = WakeAlarm("records:taipei", WakeStore.SELF, WakeStore.SELF, seven + 5 * 60_000, "Asia/Taipei", "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7,
            status = WakeStatus.EMERGENCY, startedAt = seven + 5 * 60_000, finishedAt = seven + 8 * 60_000, origin = seven, snoozed = 1, buffer = 10)
        WakeStore(c).use { it.insert(a) }
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
            screen.open(WakeHistoryFragment())
            screen.waitFor("12 月 20 日（週日）07:00")
            screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
            screen.tap("詳細資料")
            screen.waitFor("響鈴時間：12 月 20 日（週日）07:00")
            screen.waitFor("最後一次 07:05")
            screen.waitFor("結束時間：12 月 20 日（週日）07:08")
        } finally { TimeZone.setDefault(home) }
    }
}
