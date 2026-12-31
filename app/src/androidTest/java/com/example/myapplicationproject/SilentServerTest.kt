package com.example.myapplicationproject

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.remote.SyncReceiver
import com.example.myapplicationproject.wake.FriendFragment
import com.example.myapplicationproject.wake.FriendsFragment
import com.example.myapplicationproject.wake.Night
import com.example.myapplicationproject.wake.Pack
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeEditorFragment
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** 訊號很弱、伺服器當住的時候：連得上，卻一直等不到回答，或慢到講不完。不能一直等下去，也不能讓人以為壞了 */
@RunWith(AndroidJUnit4::class)
class SilentServerTest {
    init { TestPhone.allow() }

    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private var screen: Screen? = null

    /** 假的伺服器：接起來、聽完第一句，之後照 then 做。heard 是它被問過什麼 */
    private val door = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val calls = CopyOnWriteArrayList<Socket>()
    private val heard = CopyOnWriteArrayList<String>()
    private fun answering(token: String? = "t", then: (Socket) -> Unit) = answers(token) { _, call -> then(call) }
    private fun answers(token: String? = "t", then: (path: String, call: Socket) -> Unit) {
        thread(isDaemon = true) { runCatching { while (true) door.accept().let { call -> calls += call; thread(isDaemon = true) { runCatching { val path = call.getInputStream().bufferedReader().readLine().split(' ')[1]; heard += path; then(path, call) } } } } }
        val friends = listOf("小安", "阿德", "小橙").map { JSONObject().put("id", "u-$it").put("name", it).put("iAllow", true).put("iBlock", false).put("allowsMe", true) }
        Remote.prefs(c).edit().putString("url", "http://127.0.0.1:${door.localPort}").putString("id", "me").putString("name", "我").putString("token", token).putString("friends", JSONArray(friends).toString()).commit()
    }
    private val silent: (Socket) -> Unit = { }
    private val hangsUp: (Socket) -> Unit = { it.close() }
    private val neverEnds: (Socket) -> Unit = { call ->
        call.getOutputStream().run { write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 1000000\r\n\r\n".toByteArray()); while (true) { write(' '.code); flush(); Thread.sleep(500) } }
    }

    @Before fun borrow() { borrowed = Borrowed(c, "surprise", "remote") }
    @After fun giveBack() {
        screen?.close()
        door.close(); calls.forEach { it.close() }
        runCatching { Remote.sync(c) } // 等還在連線的那一條真的結束，才不會寫進還給使用者的資料
        borrowed.giveBack()
    }

    private fun alarmIn(minutes: Int) = (System.currentTimeMillis() + minutes * 60_000L).let { at ->
        WakeAlarm("silent-server", WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)
    }.also { a -> WakeStore(c).use { it.insert(a) } }

    /** 背景同步系統只給一分鐘，超過就把整個 App 關掉，正在響的鬧鐘也會停。時間到了先交差；響鈴前 30 分鐘該抽籤的照抽 */
    @Test fun aServerThatNeverFinishesDoesNotGetTheAppClosed() {
        val alarm = alarmIn(20)
        c.getSharedPreferences("surprise", 0).edit().putString("night", Surprises.encode(Night(alarm.firstAt, listOf(Pack("p", "u-小安", "小安", "小安", "duck")), alarm = alarm.id))).commit()
        answering(then = neverEnds)
        val done = CountDownLatch(1)
        c.sendOrderedBroadcast(Intent(c, SyncReceiver::class.java), null, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = done.countDown()
        }, null, 0, null, null)
        assertTrue("55 秒了還沒交差", done.await(55, TimeUnit.SECONDS))
        assertFalse("真的有去連", heard.isEmpty())
        assertTrue("該抽籤的沒有抽", Surprises.night(c)!!.closed)
    }

    private fun says(status: String, body: String): (Socket) -> Unit = { call -> call.getOutputStream().run { write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray()); flush() }; call.shutdownOutput() }
    private fun wakesInTheBackground() {
        val done = CountDownLatch(1)
        c.sendOrderedBroadcast(Intent(c, SyncReceiver::class.java), null, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = done.countDown()
        }, null, 0, null, null)
        assertTrue(done.await(20, TimeUnit.SECONDS))
    }

    /** 手機睡著時被叫醒，網路可能晚一兩秒才通，系統又只給 10 秒：第一次連不上就隔一下再試一次，不要白等下一個 15 分鐘 */
    @Test fun whenTheNetworkComesASecondLateItTriesOnceMore() {
        val first = AtomicLong()
        answering { call ->
            first.compareAndSet(0, SystemClock.elapsedRealtime())
            if (SystemClock.elapsedRealtime() - first.get() < 1_000) call.close() else says("200 OK", """{"friends":[]}""")(call)
        }
        assertEquals(3, Remote.friends(c).size)
        wakesInTheBackground()
        assertEquals("第二次連上，名單換成伺服器說的", 0, Remote.friends(c).size)
    }

    /** 連上了、伺服器說不行：再問一次也一樣 */
    @Test fun aServerThatSaysNoIsNotAskedAgain() {
        answering(then = says("403 Forbidden", """{"error":"no"}"""))
        wakesInTheBackground()
        assertEquals(1, heard.count { it == "/sync" })
    }

    /** 第一句話就連不上了，不用再試下一句：每一句都要等半分鐘 */
    @Test fun onceItCannotGetThroughItStopsTrying() {
        answering(then = hangsUp)
        assertTrue(runCatching { Remote.sync(c) }.isFailure)
        assertEquals(setOf("/tz"), heard.toSet())
    }

    /** 睡前：等一下子還是收不到，就先用手機裡有的，讓人去睡 */
    @Test fun atBedtimeIAmNotKeptWaiting() {
        alarmIn(180)
        answering(then = silent)
        screen = Screen().apply {
            open(SleepFragment())
            until("「晚安」", 20_000) { shows("晚安") }
            assertTrue(shows("網路連不上或太慢，先用手機裡已經收到的驚喜包。"))
        }
    }

    /** 按了要等的按鈕：講一聲還在處理，等的時候不能再按（按兩次會要到兩組配對碼） */
    @Test fun whileWaitingItSaysSoAndTheButtonRests() {
        answering(then = silent)
        screen = Screen().apply {
            open(FriendsFragment())
            tap("我的配對碼")
            assertFalse("還在等的時候不能再按", enabled("我的配對碼"))
            told("還在處理，請等一下")
        }
    }

    /** 「開始使用」按兩次，伺服器上會多出一個沒有人用的帳號 */
    @Test fun pressingStartTwiceSignsUpOnce() {
        answering(token = null, then = silent)
        screen = Screen().apply {
            open(FriendsFragment())
            tap("開始使用")
            assertFalse("還在等的時候不能再按", enabled("開始使用"))
            until("送出一次") { heard.isNotEmpty() }
            assertEquals(listOf("/register"), heard.toList())
        }
    }

    /** 小安已經收單了：打開他的頁面，寫好一則留言，按送出 */
    private fun Screen.leaveANote() {
        c.getSharedPreferences("surprise", 0).edit().putString("targets", JSONArray().put(JSONObject().put("owner", "u-小安").put("at", System.currentTimeMillis() + 3_600_000L)
            .put("tz", "Asia/Taipei").put("closed", true).put("mine", "in").put("ready", true).put("snoozed", 0)).toString()).commit()
        open(FriendFragment.newInstance("u-小安"))
        tap("留言叫他起床")
        type("打一句話", "WakeUp")
        tap("送出")
        until("真的去送了") { "/note" in heard }
    }

    /** 留言沒送出去：視窗和打好的字都還在，再按一次就好，不用重打（錄好的音也一樣） */
    @Test fun aNoteThatCouldNotBeSentIsStillThere() {
        answering(then = hangsUp)
        screen = Screen().apply {
            leaveANote()
            until("可以再送一次") { enabled("送出") }
            assertTrue("打好的字不能不見", shows("WakeUp"))
            tap("取消")
        }
    }

    /** 送到了，視窗才關 */
    @Test fun aNoteThatWasSentClosesTheWindow() {
        answering { it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}".toByteArray()) }
        screen = Screen().apply {
            leaveANote()
            told("送出了，他下一次響鈴前會收到")
            until("視窗關了") { !shows("留言給") }
        }
    }

    /** 伺服器收下了我的驚喜包，之後網路就斷了：名單照樣寫對，不會還說「還沒放」（R-171）。收回也一樣 */
    @Test fun oncePlacedTheListSaysSoWithoutAskingAgain() {
        c.getSharedPreferences("surprise", 0).edit().putString("targets", JSONArray().put(JSONObject().put("owner", "u-小安").put("at", System.currentTimeMillis() + 3_600_000L).put("tz", "Asia/Taipei")).toString()).commit()
        val taken = says("200 OK", """{"state":"open"}""")
        answers { path, call -> if (path in setOf("/pack", "/unpack")) taken(call) else call.close() }
        screen = Screen().apply {
            onMain { activity.showFriendsTab() }
            waitFor("還沒放驚喜包")
            open(WakeEditorFragment.pack(listOf("u-小安")))
            tap("放進驚喜包")
            tap("放進去")
            told("放好了，等他的手機收到")
            until("名單寫等他收到", 4_000) { shows("等待對方手機收到") && !shows("還沒放驚喜包") }
            open(FriendFragment.newInstance("u-小安"))
            tap("收回我的驚喜包")
            told("已收回")
            until("這一頁也寫回還沒放", 4_000) { shows("還沒放驚喜包") && !shows("收回我的驚喜包") }
        }
    }

    /** 送給好幾位朋友：第一位就連不上，不用一位一位再等 */
    @Test fun aPackForThreeFriendsGivesUpAfterTheFirstFailure() {
        answering(then = hangsUp)
        screen = Screen().apply {
            open(WakeEditorFragment.pack(listOf("u-小安", "u-阿德", "u-小橙")))
            tap("放進驚喜包")
            tap("放進去")
            waitFor("沒有送出")
            assertEquals(1, heard.count { it == "/pack" })
            assertTrue("可以再送一次", enabled("放進驚喜包"))
        }
    }
}
