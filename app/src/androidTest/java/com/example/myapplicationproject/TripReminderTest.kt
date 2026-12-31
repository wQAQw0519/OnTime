package com.example.myapplicationproject

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.receiver.GeofenceReceiver
import com.example.myapplicationproject.receiver.ReminderReceiver
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.ReminderManager
import com.example.myapplicationproject.utils.TripNow
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.wake.WakeTime
import com.google.android.gms.location.Geofence
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/** 出門提醒真的排進系統，也真的停得掉。 */
@RunWith(AndroidJUnit4::class)
class TripReminderTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed

    init { TestPhone.allow() }

    @Before fun borrow() { borrowed = Borrowed(c) }
    @After fun giveBack() = borrowed.giveBack()

    /** hours 小時後要到公司的行程 */
    private fun trip(hours: Int, repeat: TripRepeat = TripRepeat.ONCE) = (System.currentTimeMillis() + hours * 3_600_000L).let { at ->
        Trip(id = "reminder-test", destinationName = "公司", arrivalDeadline = at, wall = WakeTime.wall(at, TimeZone.getDefault()), prepMins = 10, travelMins = 20,
            lastMileMins = 0, bufferMins = 0, mustBringItems = "鑰匙", repeat = repeat)
    }

    /** 這個提醒現在有沒有排在系統裡 */
    private fun waiting(code: Int) = PendingIntent.getBroadcast(c, code, Intent(c, ReminderReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null
    private fun waiting() = listOf(TripScheduler.REQUEST_CODE_EVENING, TripScheduler.REQUEST_CODE_DEPARTURE).map { waiting(it) }

    @Test fun openingTheAppKeepsTheFiveMinuteSnooze() {
        borrowed.only(trip(48))
        ReminderManager.scheduleReminder(c, "reminder-test", "該出門了", "5 分鐘到了", System.currentTimeMillis() + 300_000, TripScheduler.REQUEST_CODE_SNOOZE, isSnooze = true)
        TripScheduler.rescheduleCurrentTrip(c)
        assertTrue(waiting(TripScheduler.REQUEST_CODE_SNOOZE))
        assertEquals(listOf(true, true), waiting())
    }

    @Test fun aTripThatIsOverHasNoReminders() {
        borrowed.only(trip(48))
        TripScheduler.rescheduleCurrentTrip(c)
        assertEquals(listOf(true, true), waiting())
        borrowed.only(trip(-5))
        TripScheduler.rescheduleCurrentTrip(c)
        assertEquals(listOf(false, false), waiting())
    }

    @Test fun aTripIDoNotUseAnyMoreHasNoReminders() {
        borrowed.only(trip(48, TripRepeat.WEEKLY))
        TripScheduler.rescheduleCurrentTrip(c)
        borrowed.only(trip(48, TripRepeat.OFF))
        TripScheduler.rescheduleCurrentTrip(c)
        assertEquals(listOf(false, false), waiting())
    }

    @Test fun oneReminderCanBeSwitchedOff() {
        borrowed.only(trip(48).copy(remindDeparture = false))
        TripScheduler.rescheduleCurrentTrip(c)
        assertEquals(listOf(true, false), waiting())
        borrowed.only(trip(48).copy(remindEveningBefore = false))
        TripScheduler.rescheduleCurrentTrip(c)
        assertEquals(listOf(false, true), waiting())
    }

    private fun until(what: String, done: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 15_000
        while (!done()) { assertTrue("等不到：$what", SystemClock.elapsedRealtime() < end); Thread.sleep(100) }
    }

    /** 手機關過機：系統把排好的提醒都忘了 */
    private fun switchedOff() = listOf(TripScheduler.REQUEST_CODE_EVENING, TripScheduler.REQUEST_CODE_DEPARTURE, TripScheduler.REQUEST_CODE_SNOOZE).forEach { code ->
        PendingIntent.getBroadcast(c, code, Intent(c, ReminderReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let { c.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }
    }

    /** 該出門的那一刻手機正好在重新開機：開好機馬上補，不能就這樣沒有了 */
    @Test fun aReminderMissedDuringARestartComesRightAfter() {
        val manager = c.getSystemService(NotificationManager::class.java)
        fun shown() = manager.activeNotifications.any { it.id == ReminderReceiver.DEPARTURE_NOTIFICATION_ID }
        ReminderReceiver.clearDeparture(c)
        until("舊的收掉") { !shown() }
        // 路上 20 分，一秒後就要出門
        borrowed.only(trip(1).copy(arrivalDeadline = System.currentTimeMillis() + 1_000 + 20 * 60_000L, wall = ""))
        TripScheduler.rescheduleCurrentTrip(c)
        switchedOff()
        Thread.sleep(2_000)
        assertFalse("系統忘了，不會自己出來", shown())
        TripScheduler.afterBoot(c)
        until("開好機就提醒") { shown() }
        ReminderReceiver.clearDeparture(c)
        until("收掉") { !shown() }
        TripScheduler.afterBoot(c)
        Thread.sleep(1_500)
        assertFalse("講過就不再講", shown())
    }

    /** 按了「5 分鐘後再提醒我」就重新開機：五分鐘到了照樣要提醒 */
    @Test fun theFiveMinuteSnoozeSurvivesARestart() {
        borrowed.only(trip(48))
        ReminderManager.scheduleReminder(c, "reminder-test", "該出門了", "5 分鐘到了", System.currentTimeMillis() + 300_000, TripScheduler.REQUEST_CODE_SNOOZE, isSnooze = true)
        switchedOff()
        assertFalse(waiting(TripScheduler.REQUEST_CODE_SNOOZE))
        TripScheduler.afterBoot(c)
        assertTrue(waiting(TripScheduler.REQUEST_CODE_SNOOZE))
    }

    /** 真的發出去的出門通知 */
    private fun departure(): Notification {
        val manager = c.getSystemService(NotificationManager::class.java)
        fun shown() = manager.activeNotifications.firstOrNull { it.id == ReminderReceiver.DEPARTURE_NOTIFICATION_ID }?.notification
        ReminderReceiver.clearDeparture(c)
        until("舊的收掉") { shown() == null }
        ReminderManager.scheduleReminder(c, "reminder-test", "該出門了", "去公司，09:00 要到", System.currentTimeMillis() + 500, TripScheduler.REQUEST_CODE_TEST_DEPARTURE, isTest = true)
        until("出門通知") { shown() != null }
        return shown()!!.also { ReminderReceiver.clearDeparture(c) }
    }

    @Test fun theDepartureReminderSaysWhereAndWhen() {
        val words = departure().extras
        assertEquals("該出門了", words.getString(Notification.EXTRA_TITLE))
        assertEquals("去公司，09:00 要到", words.getString(Notification.EXTRA_TEXT))
    }

    /** 提早出門、也打卡了（自己按的、定位記的都算）：時間到了、或延後的五分鐘到了，都不用再催 */
    @Test fun nobodyIsToldToLeaveAfterLeaving() {
        val manager = c.getSystemService(NotificationManager::class.java)
        fun shown() = manager.activeNotifications.any { it.id == ReminderReceiver.DEPARTURE_NOTIFICATION_ID }
        fun rings(snooze: Boolean): Boolean {
            ReminderReceiver.clearDeparture(c)
            until("舊的收掉") { !shown() }
            c.sendBroadcast(Intent(c, ReminderReceiver::class.java).putExtra("EXTRA_TITLE", "該出門了").putExtra("EXTRA_TRIP_ID", "reminder-test")
                .putExtra("EXTRA_REQUEST_CODE", TripScheduler.REQUEST_CODE_DEPARTURE).putExtra("EXTRA_IS_SNOOZE", snooze))
            val end = SystemClock.elapsedRealtime() + 4_000
            while (SystemClock.elapsedRealtime() < end) { if (shown()) return true.also { ReminderReceiver.clearDeparture(c) }; Thread.sleep(100) }
            return false
        }
        borrowed.only(trip(1))
        assertTrue("還沒出門：會提醒", rings(snooze = false))
        CheckInStore.update(c) { it.copy(tripId = "reminder-test", leftHome = System.currentTimeMillis()) }
        assertFalse("已經出門了", rings(snooze = false))
        assertFalse("延後的那一次也一樣", rings(snooze = true))
    }

    /** 「該出門了」會留在通知欄，等人確認起身。沒確認、直接打卡出門的，也要跟著收掉 */
    @Test fun theReminderGoesAwayOnceIHaveLeft() {
        val manager = c.getSystemService(NotificationManager::class.java)
        fun shown() = manager.activeNotifications.any { it.id == ReminderReceiver.DEPARTURE_NOTIFICATION_ID }
        borrowed.only(trip(1))
        ReminderManager.scheduleReminder(c, "reminder-test", "該出門了", "去公司，09:00 要到", System.currentTimeMillis() + 500, TripScheduler.REQUEST_CODE_TEST_DEPARTURE, isTest = true)
        until("出門通知") { shown() }
        CheckInStore.update(c) { it.copy(tripId = "reminder-test", leftHome = System.currentTimeMillis()) }
        until("收掉") { !shown() }
    }

    /** 手機鎖著放在桌上：別人看得到「該出門了」，看不到要去哪裡 */
    @Test fun aLockedPhoneDoesNotTellOthersWhereIAmGoing() {
        val shown = departure()
        assertEquals(Notification.VISIBILITY_PRIVATE, shown.visibility)
        val cover = shown.publicVersion.extras
        assertEquals("該出門了", cover.getString(Notification.EXTRA_TITLE))
        assertFalse("公司" in cover.getString(Notification.EXTRA_TEXT).orEmpty())
    }

    /** 手機設成「鎖定時也顯示全部內容」的人也一樣：鎖著時發的通知不寫要去哪裡，時間和要帶的照樣寫 */
    @Test fun whatIsPostedWhileLockedDoesNotNameThePlace() {
        val manager = c.getSystemService(NotificationManager::class.java)
        val evening = "reminder-test".hashCode()
        borrowed.only(trip(1))
        fun posted(id: Int, code: Int, title: String, text: String, locked: String): String {
            manager.cancel(id)
            until("舊的收掉") { manager.activeNotifications.none { it.id == id } }
            ReminderManager.scheduleReminder(c, "reminder-test", title, text, System.currentTimeMillis() + 500, code, isTest = true, locked = locked)
            until("收到通知") { manager.activeNotifications.any { it.id == id } }
            return manager.activeNotifications.first { it.id == id }.notification.extras.let { "${it.getCharSequence(Notification.EXTRA_TITLE)}｜${it.getCharSequence(Notification.EXTRA_TEXT)}" }.also { manager.cancel(id) }
        }
        fun both() = posted(evening, TripScheduler.REQUEST_CODE_TEST, "明天 08:36 出門", "去公司，09:00 要到。記得帶：鑰匙", "09:00 要到。記得帶：鑰匙") to
            posted(ReminderReceiver.DEPARTURE_NOTIFICATION_ID, TripScheduler.REQUEST_CODE_TEST_DEPARTURE, "該出門了", "去公司，09:00 要到", "09:00 要到")
        assertEquals("明天 08:36 出門｜去公司，09:00 要到。記得帶：鑰匙" to "該出門了｜去公司，09:00 要到", both())
        TestPhone.locked { assertEquals("明天 08:36 出門｜09:00 要到。記得帶：鑰匙" to "該出門了｜09:00 要到", both()) }
    }

    /** 定位記到了附近：人已經在那裡了，不用寫是哪裡 */
    @Test fun arrivingByLocationDoesNotNameThePlace() {
        val manager = c.getSystemService(NotificationManager::class.java)
        val now = System.currentTimeMillis()
        borrowed.only(trip(1))
        CheckInStore.update(c, now) { it.copy(tripId = "reminder-test", leftHome = now - 20 * 60_000L) }
        GeofenceReceiver().handle(c, Geofence.GEOFENCE_TRANSITION_ENTER, listOf(GeofenceHelper.DESTINATION_ID), now)
        until("收到通知") { manager.activeNotifications.any { it.id == GeofenceReceiver.NOTIFICATION_ID } }
        val words = manager.activeNotifications.first { it.id == GeofenceReceiver.NOTIFICATION_ID }.notification.extras
        manager.cancel(GeofenceReceiver.NOTIFICATION_ID)
        val title = words.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertTrue(title, title.startsWith("已到目的地附近 "))
    }

    /** 整頁的「現在起身」也會蓋在鎖定畫面上：解鎖之後才寫要去哪裡 */
    @Test fun theLeavePageWaitsForUnlockingToSayWhere() {
        borrowed.only(trip(1))
        TestPhone.locked { unlock ->
            val i = InstrumentationRegistry.getInstrumentation()
            val page = i.startActivitySync(Intent(c, DepartureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(DepartureActivity.EXTRA_TRIP_ID, "reminder-test"))
            fun read(id: Int): String { var text = ""; i.runOnMainSync { text = Paper.spoken(page.findViewById<TextView>(id).text) }; return text }
            until("寫出要帶什麼") { "鑰匙" in read(R.id.tvDepartureAction) }
            assertEquals(ReminderReceiver.HIDDEN_PLACE, read(R.id.tvDepartureDestination))
            unlock()
            until("解鎖後寫出要去哪裡") { read(R.id.tvDepartureDestination) == "要去公司" }
            i.runOnMainSync { page.finish() }
        }
    }

    /** 拿起手機時剛好是橫的：要帶什麼、滑到底關掉的那一條，不用捲就看得到 */
    @Test fun theLeavePageFitsWhenThePhoneIsHeldSideways() {
        borrowed.only(trip(1))
        val hidden = TestPhone.sideways {
            val i = InstrumentationRegistry.getInstrumentation()
            val page = i.startActivitySync(Intent(c, DepartureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(DepartureActivity.EXTRA_TRIP_ID, "reminder-test"))
            i.waitForIdleSync(); Thread.sleep(1_000)
            var out = emptyList<String>()
            i.runOnMainSync {
                out = mapOf("要帶什麼" to R.id.tvDepartureAction, "滑到底" to R.id.sbDepartureConfirm).filterValues { id ->
                    val v = page.findViewById<android.view.View>(id); val seen = android.graphics.Rect()
                    !v.getGlobalVisibleRect(seen) || seen.height() < v.height
                }.keys.toList()
                page.finish()
            }
            out
        }
        assertEquals("手機橫著時要捲才看得到的", emptyList<String>(), hidden)
    }

    @Test fun theHomePageHasNoTripOnceItIsOver() {
        val now = System.currentTimeMillis()
        borrowed.only(trip(1))
        assertNotNull(TripNow.load(c, now))
        borrowed.only(trip(-2))
        assertNull(TripNow.load(c, now))
        // 已經開始打卡，晚到兩小時也還按得到「到了」
        CheckInStore.update(c, now) { it.copy(tripId = "reminder-test", leftHome = now - 3 * 3_600_000L) }
        assertNotNull(TripNow.load(c, now))
        assertFalse(waiting(TripScheduler.REQUEST_CODE_SNOOZE))
    }
}
