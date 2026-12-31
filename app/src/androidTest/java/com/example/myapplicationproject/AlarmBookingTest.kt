package com.example.myapplicationproject

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.wake.LockedRingService
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeService
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/** 用手機真正的鬧鐘系統排、真的響：下一次有沒有排好、聲音有沒有出來。 */
@RunWith(AndroidJUnit4::class)
class AlarmBookingTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone get() = TimeZone.getDefault()
    private val hour = 3_600_000L
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { borrowed = Borrowed(c, "surprise", "remote"); screen = Screen() }
    @After fun close() {
        stopRinging()
        screen.close(); borrowed.giveBack()
    }
    private fun stopRinging() {
        borrowed.mine().filter { it.status == WakeStatus.RINGING }.forEach { c.startService(Intent(c, WakeService::class.java).setAction("EMERGENCY").putExtra("id", it.id)) }
        screen.until("鈴聲停了") { borrowed.mine().none { it.status == WakeStatus.RINGING } }
    }

    private fun alarm(id: String, at: Long, repeat: WakeRepeat = WakeRepeat.NONE, status: WakeStatus = WakeStatus.SCHEDULED, tone: String = "gentle", ended: Long = 0) =
        WakeAlarm("booking-$id", WakeStore.SELF, WakeStore.SELF, at, zone.id, "測試 $id", "", tone, false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = status,
            finishedAt = ended, repeat = repeat, renewed = status in WakeRules.terminals, wall = WakeTime.wall(at, zone), origin = at)
    private fun save(vararg all: WakeAlarm) = WakeStore(c).use { s -> all.forEach(s::insert) }
    private fun get(id: String) = WakeStore(c).use { it.get("booking-$id") }
    /** 排一個馬上就響的鬧鐘，等它真的響 */
    private fun ring(a: WakeAlarm) {
        save(a); assertTrue("排不進系統鬧鐘", WakeScheduler.schedule(c, a))
        screen.until("響起來", 15_000) { WakeStore(c).use { it.get(a.id)!!.startedAt > 0 } }
    }
    /** 系統裡最近的一個鬧鐘是幾點；沒有就是很久以後 */
    private fun nextInSystem() = (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextAlarmClock?.triggerTime ?: Long.MAX_VALUE
    /** 系統回報：現在有沒有以「鬧鐘」用途播放的聲音 */
    private fun sounding() = (c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    @Test fun aClockSetAheadAndBackDoesNotLoseTomorrow() {
        val now = System.currentTimeMillis() / 60_000 * 60_000
        val morning = now + 9 * hour
        // 手機時間調到兩天後，這兩個都被記成「錯過」；現在時間調回來了
        save(alarm("once", morning + hour, status = WakeStatus.MISSED, ended = now + 50 * hour),
            alarm("daily", morning, WakeRepeat.DAILY, WakeStatus.MISSED, ended = now + 50 * hour),
            alarm("daily_r9", morning + 72 * hour, WakeRepeat.DAILY))
        WakeScheduler.restore(c)
        assertEquals(WakeStatus.SCHEDULED, get("once")!!.status)
        assertNull("還沒到的早上不能留下「錯過」的紀錄", get("daily"))
        assertEquals(WakeTime.wall(morning, zone), WakeTime.wall(get("daily_r9")!!.triggerAt, zone))
        val others = WakeStore(c).use { it.list() }.filter { a -> a.status == WakeStatus.SCHEDULED && borrowed.mine().none { it.id == a.id } }.minOfOrNull { it.triggerAt }
        assertEquals("系統裡下一個鬧鐘就是明天早上", minOf(morning, others ?: morning), nextInSystem())
    }

    /** 手機整晚沒電、或 App 被系統停掉：沒響的鬧鐘要講出來，不能只留在紀錄裡等人自己發現 */
    @Test fun anAlarmThatNeverRangIsTold() {
        val notices = c.getSystemService(NotificationManager::class.java)
        fun told() = notices.activeNotifications.filter { "沒有響" in it.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
        told().forEach { notices.cancel(it.tag, it.id) }
        val at = System.currentTimeMillis() - 30 * 60_000
        save(alarm("off", at))
        WakeScheduler.restore(c)
        assertEquals(WakeStatus.MISSED, get("off")!!.status)
        screen.until("講一聲") { told().isNotEmpty() }
        val title = told().single().notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertTrue(title, title.endsWith("${DayWords.clock(at)} 的鬧鐘沒有響"))
        told().forEach { notices.cancel(it.tag, it.id) }
        screen.until("收掉") { told().isEmpty() }
        WakeScheduler.restore(c)
        Thread.sleep(500)
        assertTrue("講過就不再講", told().isEmpty())
    }

    @Test fun aRepeatingAlarmBooksTomorrowTheMomentItRings() {
        val at = System.currentTimeMillis() + 1500
        ring(alarm("daily", at, WakeRepeat.DAILY))
        screen.until("排好明天的") { borrowed.mine().any { it.status == WakeStatus.SCHEDULED } }
        val next = borrowed.mine().single { it.status == WakeStatus.SCHEDULED }
        assertTrue("隔天", (next.triggerAt - at) / hour in 22..25)
        assertEquals("同一個鐘面時刻", WakeTime.clock(at, zone), WakeTime.clock(next.triggerAt, zone))
        assertEquals("還在響，明天的就已經排進系統", WakeStatus.RINGING, get("daily")!!.status)
        stopRinging()
        assertEquals("用緊急停止關掉，明天照樣響", WakeStatus.SCHEDULED, WakeStore(c).use { it.get(next.id)!!.status })
    }

    @Test fun aLostRecordingStillMakesASound() {
        ring(alarm("lost", System.currentTimeMillis() + 1500, tone = "rec:does-not-exist"))
        screen.until("有鬧鐘的聲音", 5_000) { sounding() }
        stopRinging()
        screen.until("聲音停了", 5_000) { !sounding() }
    }

    @Test fun anAlarmCutOffHalfwayComesBackByItself() {
        screen.close() // 畫面開著的話，它自己會把鈴聲叫回來；要測的是沒有人在看手機的時候
        ring(alarm("cut", System.currentTimeMillis() + 1500))
        screen.until("有鬧鐘的聲音", 5_000) { sounding() }
        // 有些手機的省電功能會把正在響的 App 關掉：沒有人按任何按鈕，服務就不見了
        c.stopService(Intent(c, WakeService::class.java))
        screen.until("鈴聲真的斷了", 5_000) { !WakeService.running && !sounding() }
        screen.until("自己接著響", 40_000) { WakeService.running && sounding() }
        assertEquals("小遊戲還沒玩完，還是響鈴中", WakeStatus.RINGING, get("cut")!!.status)
        stopRinging()
        screen.until("停掉之後不再約下一次", 5_000) { nextInSystem() > System.currentTimeMillis() + 5 * 60_000 }
        assertEquals(WakeStatus.EMERGENCY, get("cut")!!.status)
    }

    @Test fun openingTheAppCarriesOnAnAlarmThatWasCutOff() {
        val now = System.currentTimeMillis()
        save(alarm("old", now - 20 * 60_000, status = WakeStatus.RINGING).copy(startedAt = now - 20 * 60_000),
            alarm("cut", now - 60_000, status = WakeStatus.RINGING).copy(startedAt = now - 60_000))
        WakeScheduler.restore(c)
        assertEquals("超過 10 分鐘的就算中斷", WakeStatus.INTERRUPTED, get("old")!!.status)
        screen.until("接著響", 10_000) { WakeService.running && sounding() }
        assertEquals(WakeStatus.RINGING, get("cut")!!.status)
    }

    @Test fun aRingThatCannotStartIsTriedAgain() {
        val now = System.currentTimeMillis()
        save(alarm("held", now - 1000))
        // 系統一時不讓鈴聲開始（剛開好機、手機很慢的時候會這樣）
        val busy = object : ContextWrapper(c) { override fun startForegroundService(service: Intent): ComponentName = throw IllegalStateException("現在不准") }
        WakeScheduler.ring(busy, "booking-held")
        assertEquals("還沒叫醒，不能就這樣算了", WakeStatus.RINGING, get("held")!!.status)
        assertTrue("半分鐘內再試一次", nextInSystem() - now in 0..45_000)
        screen.until("自己響起來", 40_000) { WakeService.running && sounding() }
    }

    /** 前一個剛玩完、正在收工的那一瞬間，第二個剛好到時間 */
    @Test fun anAlarmThatComesRightAsTheLastOneEndsStillRings() {
        screen.close()
        ring(alarm("first", System.currentTimeMillis() + 1500))
        screen.until("第一個有聲音", 5_000) { sounding() }
        save(alarm("second", System.currentTimeMillis() - 500))
        synchronized(WakeScheduler) { // 收工時要先排下一次：讓它停在這一步，第二個正好在這時候到
            WakeStore(c).use { s -> s.change("booking-first") { it.copy(status = WakeStatus.COMPLETED, finishedAt = System.currentTimeMillis()) } }
            screen.until("第一個安靜了", 5_000) { !sounding() }
            WakeScheduler.ring(c, "booking-second")
            Thread.sleep(500)
        }
        screen.until("第二個也響起來", 5_000) { get("second")!!.startedAt > 0 && sounding() }
    }

    /** 抽完之後取消、又在同一個時間重設，還沒同步就響了：朋友的驚喜包照樣用，而且不會自己把自己鎖住 */
    @Test fun settingTheSameTimeAgainStillRingsWithTheGift() {
        val at = System.currentTimeMillis() - 1000
        val again = alarm("again", at)
        save(alarm("first", at, status = WakeStatus.CANCELLED), again)
        giftFor(c, again, message = "起來吃早餐", drawnFor = "booking-first")
        val began = SystemClock.elapsedRealtime()
        WakeScheduler.ring(c, again.id)
        val took = SystemClock.elapsedRealtime() - began
        assertEquals(listOf("小橙", "duck", "起來吃早餐"), get("again")!!.let { listOf(it.owner, it.tone, it.message) })
        assertTrue("卡住了 $took 毫秒", took < 1500)
    }

    @Test fun aRingIsLookedAfterEvenBeforeItMakesASound() {
        save(alarm("due", System.currentTimeMillis() - 1000))
        var soon = false
        // 服務要等主執行緒有空才會開始：在這之前被手機關掉，也要有人再叫它
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            WakeScheduler.ring(c, "booking-due")
            soon = nextInSystem() - System.currentTimeMillis() in 0..45_000
        }
        assertTrue("半分鐘內會再看一眼", soon)
        screen.until("響起來", 10_000) { sounding() }
    }

    /** 真的存進資料庫的狀態，不是 App 暫時記著的 */
    private fun saved(id: String) = DatabaseHelper(c).use { db -> db.readableDatabase.rawQuery("SELECT status FROM WakeAlarm WHERE id='booking-$id'", null).use { if (it.moveToFirst()) it.getString(0) else null } }

    @Test fun aFullPhoneStillRingsAndStaysQuietOnceStopped() {
        screen.close()
        save(alarm("full", System.currentTimeMillis() - 1000))
        TestPhone.full {
            WakeScheduler.ring(c, "booking-full")
            screen.until("空間滿了也要響", 10_000) { sounding() }
            stopRinging()
            screen.until("聲音停了", 5_000) { !sounding() }
            screen.until("不再約下一次", 5_000) { nextInSystem() > System.currentTimeMillis() + 5 * 60_000 }
            assertEquals(WakeStatus.EMERGENCY, get("full")!!.status)
        }
        WakeScheduler.restore(c)
        assertEquals("清出空間後打開 App，結果要補存進去", "EMERGENCY", saved("full"))
        Thread.sleep(2_000)
        assertTrue("不會又響一次", !sounding())
    }

    /** 每天的鬧鐘：明天的那一筆存不進去，就連內容一起交給系統記著 */
    @Test fun aFullPhoneStillBooksTomorrow() {
        screen.close()
        val at = System.currentTimeMillis() - 1000
        save(alarm("daily", at, WakeRepeat.DAILY))
        TestPhone.full {
            WakeScheduler.ring(c, "booking-daily")
            screen.until("響起來", 10_000) { sounding() }
            stopRinging()
            val next = borrowed.mine().single { it.status == WakeStatus.SCHEDULED }
            assertTrue("隔天", (next.triggerAt - at) / hour in 22..25)
            screen.until("明天的已經排進系統", 5_000) { nextInSystem() == next.triggerAt }
        }
    }

    /** 明天的那一個存不進手機，App 又被手機關掉過：時間到照樣響，關掉之後 App 再被關掉一次也不會又響 */
    @Test fun anAlarmThatCouldNotBeSavedStillRingsAfterTheAppWasKilled() {
        screen.close()
        val a = alarm("ghost", System.currentTimeMillis() + 1500)
        TestPhone.full {
            WakeStore(c).use { it.insert(a, keep = true) }
            assertTrue("排不進系統鬧鐘", WakeScheduler.schedule(c, a))
            TestPhone.killed()
            screen.until("響起來", 15_000) { sounding() }
            stopRinging()
            TestPhone.killed()
            WakeScheduler.restore(c)
            assertEquals(WakeStatus.EMERGENCY, get("ghost")!!.status)
        }
    }

    @Test fun snoozingOnAFullPhoneComesBackInFiveMinutes() {
        screen.close()
        ring(alarm("nap", System.currentTimeMillis() + 1500).copy(buffer = 15))
        screen.until("有鬧鐘的聲音", 5_000) { sounding() }
        TestPhone.full {
            c.startService(Intent(c, WakeService::class.java).setAction("SNOOZE").putExtra("id", "booking-nap"))
            screen.until("先安靜", 5_000) { !sounding() }
            val nap = get("nap")!!
            assertEquals(WakeStatus.SCHEDULED to 1, nap.status to nap.snoozed)
            screen.until("五分鐘後的已經排進系統", 5_000) { nextInSystem() == nap.triggerAt }
        }
    }

    @Test fun openingTheAppOnAFullPhoneStillBooksEveryAlarm() {
        val now = System.currentTimeMillis() / 60_000 * 60_000
        save(alarm("one", now + 11 * 60_000, status = WakeStatus.ACCEPTED), alarm("two", now + 12 * 60_000, status = WakeStatus.ACCEPTED))
        TestPhone.full {
            WakeScheduler.restore(c)
            assertEquals(now + 11 * 60_000, nextInSystem())
            WakeScheduler.cancel(c, "booking-one")
            assertEquals("第二個也要排進去", now + 12 * 60_000, nextInSystem())
        }
    }

    /** 滿的時候先記在 App 裡的，清出空間、回到 App 就存好，不用等到下次重開 */
    @Test fun whatWasOnlyRememberedIsSavedWhenIComeBack() {
        save(alarm("kept", System.currentTimeMillis() + hour))
        TestPhone.full { WakeStore(c).use { s -> s.change("booking-kept", keep = true) { it.copy(status = WakeStatus.EMERGENCY) } } }
        assertEquals("SCHEDULED", saved("kept"))
        TestPhone.shell("input keyevent 3")
        screen.until("離開 App") { !screen.onMain { screen.activity.hasWindowFocus() } }
        TestPhone.shell("am start -n ${c.packageName}/${MainActivity::class.java.name}")
        screen.until("存好了") { saved("kept") == "EMERGENCY" }
    }

    /** 連鬧鐘的內容都讀不到：小遊戲和自己選的鈴聲沒辦法，但一定要有聲音，也要關得掉 */
    @Test fun anAlarmWhoseDataCannotBeReadStillMakesASound() {
        screen.close()
        val a = alarm("unreadable", System.currentTimeMillis() + 1500)
        fun rename(from: String, to: String) = DatabaseHelper(c).use { it.writableDatabase.execSQL("ALTER TABLE $from RENAME TO $to") }
        save(a); assertTrue("排不進系統鬧鐘", WakeScheduler.schedule(c, a))
        rename("WakeAlarm", "Gone")
        try {
            screen.until("有鬧鐘的聲音", 15_000) { sounding() }
            val note = c.getSystemService(NotificationManager::class.java).activeNotifications.single { it.id == LockedRingService.NOTIFICATION }.notification
            assertEquals("鬧鐘的資料打不開，先用內建鈴聲叫你", note.extras.getCharSequence("android.text").toString())
            note.actions.single { it.title == "緊急停止" }.actionIntent.send()
            screen.until("停了") { !sounding() }
        } finally { rename("Gone", "WakeAlarm") }
        WakeScheduler.restore(c)
        assertEquals("關掉過了，資料打得開之後也不再響", WakeStatus.EMERGENCY, get("unreadable")!!.status)
    }

    @Test fun ringingIsAllowedRightAfterARestart() {
        // Android 15 起，剛開好機的那一小段時間不准用這幾種前景服務；真的重新開機試過，那時到時間的鬧鐘會讓 App 當掉、不響
        val blocked = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        for (service in listOf(WakeService::class.java, LockedRingService::class.java)) {
            val type = c.packageManager.getServiceInfo(ComponentName(c, service), 0).foregroundServiceType
            assertEquals(service.simpleName, 0, type and blocked)
            assertTrue("Android 14 起一定要寫用途：${service.simpleName}", type != 0)
        }
    }

    @Test fun homeSaysTheEarliestAlarmFirst() {
        val day = System.currentTimeMillis() / 60_000 * 60_000
        val later = alarm("later", day + 20 * hour); val sooner = alarm("sooner", day + 11 * 60_000) // 比手機裡原本的鬧鐘都早
        save(later, sooner)
        screen.close(); screen = Screen()
        screen.waitFor(WakeTime.clock(sooner.triggerAt, zone))
        assertTrue("晚的那個不該是大字", !screen.shows(WakeTime.clock(later.triggerAt, zone)))
    }
}
