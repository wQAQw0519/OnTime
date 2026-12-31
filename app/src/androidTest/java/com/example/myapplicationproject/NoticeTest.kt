package com.example.myapplicationproject

import android.app.NotificationManager
import android.content.Intent
import android.os.PowerManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.receiver.ReminderReceiver
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.utils.ReminderManager
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeService
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/**
 * 前一晚的通知還留在通知欄，早上的照樣要有用。
 * Android 16 會把同一個 App 的通知自動收成一組：收進去的不出聲、不震動，也不准跳出整頁。
 */
@RunWith(AndroidJUnit4::class)
class NoticeTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val notices get() = c.getSystemService(NotificationManager::class.java)
    private val power get() = c.getSystemService(PowerManager::class.java)
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    private fun showing(id: Int) = notices.activeNotifications.any { it.id == id }
    /** 系統自己的紀錄：最近一次收到這一則時，有沒有真的震動或出聲（號碼後面依序是震動、出聲、閃燈） */
    private fun heard(id: Int): Boolean {
        val line = TestPhone.shell("logcat -b events -d -v raw -s notification_alert").lines().last { it.startsWith("[0|${c.packageName}|$id|") }
        return "1" in line.substringAfterLast('|').split(",").subList(1, 3)
    }

    @Before fun lastNight() {
        borrowed = Borrowed(c); screen = Screen(); notices.cancelAll()
        Remote.notify(c, 4101, "有新的驚喜包", "1 位朋友幫你準備了驚喜，響鈴時才知道是什麼")
        Remote.notify(c, 4102, "小橙 留言給你", "你起床後才能看")
        screen.until("通知欄裡有昨晚的兩則") { showing(4101) && showing(4102) }
    }
    @After fun tidy() {
        TestPhone.shell("input keyevent 224")
        borrowed.mine().filter { it.status == WakeStatus.RINGING }.forEach { c.startService(Intent(c, WakeService::class.java).setAction("EMERGENCY").putExtra("id", it.id)) }
        screen.until("鈴聲停了") { borrowed.mine().none { it.status == WakeStatus.RINGING } }
        notices.cancelAll(); screen.close(); borrowed.giveBack()
    }

    private fun dark() {
        TestPhone.shell("input keyevent 3"); TestPhone.shell("input keyevent 223")
        screen.until("螢幕關了", 5_000) { !power.isInteractive }
    }

    private fun ring() {
        val at = System.currentTimeMillis() + 1500
        val a = WakeAlarm("notice-ring", WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "gentle", false,
            WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, wall = WakeTime.wall(at, TimeZone.getDefault()), origin = at)
        WakeStore(c).use { it.insert(a) }
        assertTrue("排不進系統鬧鐘", WakeScheduler.schedule(c, a))
        screen.until("響起來", 15_000) { WakeStore(c).use { it.get(a.id)!!.startedAt } > 0 }
    }

    @Test fun theRingLightsTheScreenAndShowsTheGame() {
        dark()
        ring()
        screen.until("螢幕自己亮起來", 6_000) { power.isInteractive }
        screen.waitFor("送出")
    }

    /** 睡前從「鬧鐘會不會響」去了手機的設定頁，沒按返回就直接關螢幕睡了：早上看到的要是小遊戲，不是那個設定頁 */
    private fun ringAfterLeavingAtPhoneSettings(asleep: (() -> Unit) -> Unit) {
        screen.open(RingCheckFragment().apply { maker = "Google" })
        screen.tap("檢查 OnTime 的通知設定")
        screen.until("手機的設定頁蓋上來") { screen.onMain { !screen.activity.hasWindowFocus() } }
        asleep {
            ring()
            screen.until("螢幕自己亮起來", 6_000) { power.isInteractive }
            screen.waitFor("送出")
            screen.until("真的在最前面") { screen.onMain { screen.activity.hasWindowFocus() } }
        }
    }
    @Test fun theRingShowsTheGameAfterLeavingAtPhoneSettings() = ringAfterLeavingAtPhoneSettings { then ->
        TestPhone.shell("input keyevent 223"); screen.until("螢幕關了", 5_000) { !power.isInteractive }; then()
    }
    @Test fun theRingShowsTheGameOverTheLockAfterLeavingAtPhoneSettings() = ringAfterLeavingAtPhoneSettings { then -> TestPhone.locked { then() } }

    /** 手機正在用（別的 App 開著）：響多久，上面的橫幅就要留多久。Android 16 發出來 3 秒後會再收一次組，收進去橫幅就不見了，只剩聲音 */
    @Test fun theBannerIsNotTakenAwayWhileThePhoneIsInUse() {
        TestPhone.shell("input keyevent 3"); Thread.sleep(1_500)
        ring()
        screen.until("通知", 6_000) { showing(WakeService.NOTIFICATION) }
        Thread.sleep(7_000)
        assertFalse("響到一半被收進別的通知裡", taken(WakeService.NOTIFICATION))
    }
    private fun taken(id: Int) = "SILENT" in TestPhone.shell("dumpsys notification --noredact").substringAfter(" id=$id ", "").substringBefore("mCreationTimeMs").lines().first { "flags=" in it }

    /** 滑手機滑到忘記時間的人最需要「該出門了」：手機正在用時只會出現橫幅，那條橫幅也要留著 */
    @Test fun theLeavingBannerIsNotTakenAwayWhileThePhoneIsInUse() {
        TestPhone.shell("input keyevent 3"); Thread.sleep(1_500)
        leave()
        screen.until("通知", 8_000) { showing(ReminderReceiver.DEPARTURE_NOTIFICATION_ID) }
        Thread.sleep(7_000)
        assertFalse("被收進別的通知裡", taken(ReminderReceiver.DEPARTURE_NOTIFICATION_ID))
    }
    private fun leave() = ReminderManager.scheduleReminder(c, "reminder-test", "該出門了", "去公司，09:00 要到", System.currentTimeMillis() + 500, TripScheduler.REQUEST_CODE_TEST_DEPARTURE, isTest = true, locked = "09:00 要到")
    private fun leaving() = notices.activeNotifications.filter { it.notification.group == "ontime-${ReminderReceiver.DEPARTURE_NOTIFICATION_ID}" }

    /** 為了留住橫幅，「該出門了」另外帶一則看不見的。滑掉的時候要一起不見，不能冒出第二則 */
    @Test fun swipingTheLeavingReminderAwayLeavesNothing() {
        TestPhone.shell("input keyevent 3"); Thread.sleep(1_500)
        leave()
        screen.until("通知", 8_000) { showing(ReminderReceiver.DEPARTURE_NOTIFICATION_ID) }
        val mine = leaving().first { it.id == ReminderReceiver.DEPARTURE_NOTIFICATION_ID }.notification
        notices.cancel(ReminderReceiver.DEPARTURE_NOTIFICATION_ID); mine.deleteIntent.send()   // 使用者滑掉時，系統做的就是這兩件事
        screen.until("都不見了", 5_000) { leaving().isEmpty() }
    }

    @Test fun leavingTimeLightsTheScreenAndShowsItsPage() {
        val i = InstrumentationRegistry.getInstrumentation()
        val page = i.addMonitor(DepartureActivity::class.java.name, null, false)
        try {
            dark()
            leave()
            screen.until("收到「該出門了」", 15_000) { showing(ReminderReceiver.DEPARTURE_NOTIFICATION_ID) }
            val opened = page.waitForActivityWithTimeout(8_000)
            assertNotNull("「該出門了」的整頁沒有跳出來", opened)
            assertTrue("螢幕沒有亮", power.isInteractive)
            i.runOnMainSync { opened.findViewById<android.view.View>(R.id.btnDepartureSnooze).performClick() }
            screen.until("按完，通知也收掉了", 5_000) { leaving().isEmpty() }
        } finally { i.removeMonitor(page) }
    }

    /** 每一種通知都要出得了聲：前一晚的提醒、出門提醒、朋友的事 */
    @Test fun noneOfThemIsSilencedByTheOnesAlreadyThere() = TestPhone.everyNoticeLoud {
        val evening = "reminder-test".hashCode()
        fun reminder(code: Int, title: String) = ReminderManager.scheduleReminder(c, "reminder-test", title, "去公司，09:00 要到", System.currentTimeMillis() + 500, code, isTest = true)
        val quiet = ArrayList<String>()
        fun check(name: String, id: Int, send: () -> Unit) {
            Thread.sleep(2_000)   // 同一個 App 一秒內連發兩則，系統本來就只讓第一則出聲
            send(); screen.until("收到「$name」", 15_000) { showing(id) }
            Thread.sleep(500)
            if (!heard(id)) quiet += name
        }
        check("明天幾點出門", evening) { reminder(TripScheduler.REQUEST_CODE_TEST, "明天 08:36 出門") }
        check("該出門了", ReminderReceiver.DEPARTURE_NOTIFICATION_ID) { reminder(TripScheduler.REQUEST_CODE_TEST_DEPARTURE, "該出門了") }
        check("朋友起床了", 4302) { Remote.notify(c, 4302, "小羅 起床了！", "點這裡看看") }
        assertEquals("沒有出聲的", emptyList<String>(), quiet)
    }
}
