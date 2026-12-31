package com.example.myapplicationproject

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.wake.LockedReceiver
import com.example.myapplicationproject.wake.LockedRingService
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeService
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.TimeZone

/** 規則本身另外有測；這裡測的是有沒有真的接到手機上：還沒解鎖的代班、沒聲音的錄音、完全靜音、響到一半調時間。 */
@RunWith(AndroidJUnit4::class)
class RealPhoneTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { borrowed = Borrowed(c); screen = Screen() }
    @After fun close() {
        borrowed.mine().filter { it.status == WakeStatus.RINGING }.forEach { c.startService(Intent(c, WakeService::class.java).setAction("EMERGENCY").putExtra("id", it.id)) }
        screen.until("鈴聲停了") { borrowed.mine().none { it.status == WakeStatus.RINGING } }
        LockedRingService.end(c)
        screen.close(); borrowed.giveBack()
    }

    /** 正在放的鬧鐘聲，一個聲音一個編號（換了喇叭還是同一個編號） */
    private fun players() = (c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).activePlaybackConfigurations.filter { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }
        .map { p -> Regex("piid:\\d+").find(p.toString())?.value ?: error("看不出是哪一個聲音：$p") }
    private fun get(id: String) = WakeStore(c).use { it.get(id)!! }
    private fun alarm(id: String, at: Long = System.currentTimeMillis() + 1500) = WakeAlarm("phone-$id", WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試 $id", "", "gentle", false,
        WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, wall = WakeTime.wall(at, TimeZone.getDefault()), origin = at)
    private fun ring(a: WakeAlarm) {
        WakeStore(c).use { it.insert(a) }
        assertTrue("排不進系統鬧鐘", WakeScheduler.schedule(c, a))
        screen.until("響起來", 15_000) { get(a.id).startedAt > 0 && players().isNotEmpty() }
    }

    /** 半夜自動重新開機、還沒有人解鎖：系統只叫得動寫了 directBootAware 的這兩個 */
    @Test fun theStandInIsReadyBeforeAnyoneUnlocks() {
        val pm = c.packageManager
        val flags = PackageManager.MATCH_DIRECT_BOOT_AWARE
        val called = pm.queryBroadcastReceivers(Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED).setPackage(c.packageName), flags).map { it.activityInfo.name }
        assertEquals("一開機就要排代班的鬧鐘", listOf(LockedReceiver::class.java.name), called)
        assertTrue(pm.getReceiverInfo(ComponentName(c, LockedReceiver::class.java), 0).directBootAware)
        assertTrue(pm.getServiceInfo(ComponentName(c, LockedRingService::class.java), 0).directBootAware)
    }

    @Test fun theStandInRingsAndItsStopButtonCounts() {
        val a = alarm("locked", System.currentTimeMillis() - 5_000)
        WakeStore(c).use { it.insert(a) }
        ContextCompat.startForegroundService(c, Intent(c, LockedRingService::class.java).putExtra("id", a.id))
        screen.until("代班的鈴聲", 5_000) { players().isNotEmpty() }
        screen.until("也會震動", 5_000) { TestPhone.vibrating() }
        val note = c.getSystemService(NotificationManager::class.java).activeNotifications.single { it.id == LockedRingService.NOTIFICATION }.notification
        assertEquals("緊急停止", note.actions.single().title)
        note.actions.single().actionIntent.send()
        screen.until("停了", 5_000) { players().isEmpty() }
        // 解鎖後交回真正的鬧鐘：已經停過的不要再響一次
        WakeScheduler.restore(c)
        assertEquals(WakeStatus.EMERGENCY, get(a.id).status)
        Thread.sleep(1500)
        assertTrue(players().isEmpty())
    }

    /** 重新開機後沒有人解鎖，代班的響滿 10 分鐘就停；半小時後才解鎖：紀錄寫「逾時停止」，不會跳出「沒有響」 */
    @Test fun aRingNobodyAnsweredBeforeUnlockingIsNotCalledSilent() {
        val notices = c.getSystemService(NotificationManager::class.java)
        notices.cancelAll()
        val a = alarm("unanswered", System.currentTimeMillis() - 5_000)
        WakeStore(c).use { it.insert(a) }
        ContextCompat.startForegroundService(c, Intent(c, LockedRingService::class.java).putExtra("id", a.id))
        screen.until("代班的鈴聲", 5_000) { players().isNotEmpty() }
        LockedRingService.end(c)
        screen.until("響完了", 5_000) { players().isEmpty() }
        // 半小時後
        val earlier = System.currentTimeMillis() - 30 * 60_000L
        WakeStore(c).use { it.change(a.id) { old -> old.copy(triggerAt = earlier, origin = earlier) } }
        WakeScheduler.restore(c)
        assertEquals(WakeStatus.TIMED_OUT, get(a.id).status)
        Thread.sleep(500)
        assertTrue("不能說沒有響", notices.activeNotifications.none { "沒有響" in it.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString() })
    }

    /** 朋友錄到一段沒有聲音的，又關掉震動：一分鐘後要換回我自己的鈴聲，並且震動 */
    @Test fun aSilentRecordingGivesWayToMyOwnRingtone() {
        val file = WakeAudio.recording(c, "rec:silent-test")
        val data = 16_000 * 2
        file.writeBytes(ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(data).array())
        try {
            val mine = WakeOwn("早安", "classic", true, WakeKind.MATH, WakeDifficulty.EASY, 2, WakeCustom(), emptyList())
            ring(alarm("silent").copy(owner = "aki", tone = "rec:silent-test", own = mine))
            val friends = players()
            assertFalse("朋友關掉了震動", TestPhone.vibrating())
            Thread.sleep(50_000)
            assertEquals("還不到一分鐘，先放朋友的", friends, players())
            screen.until("開始震動", 25_000) { TestPhone.vibrating() }
            assertEquals(1, players().size)
            assertNotEquals("換成我自己的鈴聲", friends, players())
        } finally { file.delete() }
    }

    @Test fun theCheckPageReadsThisPhone() {
        val audio = c.getSystemService(AudioManager::class.java)
        val volume = audio.getStreamVolume(AudioManager.STREAM_ALARM) * 100 / audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        screen.open(RingCheckFragment())
        screen.waitFor("現在是 $volume%")
        assertFalse(screen.shows("完全靜音"))
        val ready = RingCheckFragment.missing(c)
        try {
            TestPhone.shell("cmd notification set_dnd none")
            screen.until("手機真的靜音了") { c.getSystemService(NotificationManager::class.java).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE }
            screen.onMain { screen.activity.goBack() }
            screen.open(RingCheckFragment())
            screen.waitFor("現在是「完全靜音」")
            assertEquals(ready + 1, RingCheckFragment.missing(c))
            assertTrue("首頁也要提醒", "完全靜音" in RingCheckFragment.blocked(c))
        } finally { TestPhone.shell("cmd notification set_dnd off") }
    }

    /** 響鈴的 10 分鐘照手機開機以來的時間算，調時間不會讓它提早停 */
    @Test fun movingTheClockWhileItRingsDoesNotStopIt() {
        assumeTrue("只在模擬器上調時間，不動真的手機", Build.HARDWARE in setOf("ranchu", "goldfish"))
        val a = alarm("clock")
        ring(a)
        var moved = 0
        try {
            for (minutes in listOf(20, -40)) {
                TestPhone.moveClock(minutes); moved += minutes
                Thread.sleep(2500)
                assertEquals("調了 $minutes 分鐘", WakeStatus.RINGING, get(a.id).status)
                assertTrue("調了 $minutes 分鐘，還是要有聲音", players().isNotEmpty())
            }
        } finally { TestPhone.moveClock(-moved) }
    }

    /** 手機時間調快一小時再調回來：先說那個鬧鐘沒有響，調回來就知道是假的，通知收掉、照樣排好 */
    @Test fun theNoticeAboutASilentAlarmGoesAwayWhenTheClockComesBack() {
        assumeTrue("只在模擬器上調時間，不動真的手機", Build.HARDWARE in setOf("ranchu", "goldfish"))
        val notices = c.getSystemService(NotificationManager::class.java)
        fun told() = notices.activeNotifications.any { "沒有響" in it.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
        notices.cancelAll()
        val a = alarm("silent", System.currentTimeMillis() + 30 * 60_000L)
        WakeStore(c).use { it.insert(a) }
        assertTrue("排不進系統鬧鐘", WakeScheduler.schedule(c, a))
        var moved = false
        try {
            TestPhone.moveClock(60); moved = true
            screen.until("講一聲沒有響", 20_000) { told() }
            assertEquals(WakeStatus.MISSED, get(a.id).status)
            TestPhone.moveClock(-60); moved = false
            screen.until("收掉通知", 20_000) { !told() }
            screen.until("馬上又排好") { get(a.id).status == WakeStatus.SCHEDULED }   // 先收通知、再排進系統，中間差幾毫秒
        } finally { if (moved) TestPhone.moveClock(-60) }
    }
}
