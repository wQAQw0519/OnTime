package com.example.myapplicationproject

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.wake.Night
import com.example.myapplicationproject.wake.Pack
import com.example.myapplicationproject.wake.SurpriseRules
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/**
 * 朋友半夜才放的驚喜包，手機睡最深的時候也要收得到。
 * 手機睡著時，系統只在「準時的鬧鐘」響的那幾秒給 App 網路；不準時的照樣叫醒手機，卻連不上（A-016）。
 */
@RunWith(AndroidJUnit4::class)
class SyncTimingTest {
    init { TestPhone.allow() }

    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed

    /** 手機現在排好、之後要醒來和朋友服務連線的時刻。sharp：準時的那種 */
    private data class Look(val at: Long, val sharp: Boolean)
    private fun looks(): List<Look> = Regex("""Alarm\{\S+ type \d+ origWhen (\d+) [^}]*\}\s+tag=\S*:${Regex.escape(c.packageName)}/\S*SyncReceiver\s+type=.*? window=(\S+)""")
        .findAll(TestPhone.shell("dumpsys alarm")).map { Look(it.groupValues[1].toLong(), it.groupValues[2] == "0") }.toList()

    @Before fun borrow() {
        borrowed = Borrowed(c, "surprise", "remote")
        val friend = JSONObject().put("id", "u-小安").put("name", "小安").put("iAllow", true).put("iBlock", false).put("allowsMe", true)
        // 沒有人在聽的網址：這裡只看手機排了什麼，不用真的連上
        Remote.prefs(c).edit().putString("url", "http://127.0.0.1:9").putString("id", "me").putString("name", "我").putString("token", "t").putString("friends", JSONArray().put(friend).toString()).commit()
    }
    @After fun giveBack() { Remote.prefs(c).edit().clear().commit(); Remote.scheduleSync(c); borrowed.giveBack() }

    private fun alarmIn(minutes: Int) = (System.currentTimeMillis() + minutes * 60_000L).let { at ->
        WakeAlarm("sync-timing", WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)
    }.also { a -> WakeStore(c).use { it.insert(a) } }

    private fun plan(): List<Look> { Surprises.autoDraw(c); Remote.scheduleSync(c); return looks() }
    private fun soon(looks: List<Look>) = looks.filter { it.at <= System.currentTimeMillis() + 15 * 60_000L }

    @Test fun whileFriendsCanStillAddAPackEveryLookIsSharp() {
        val alarm = alarmIn(180)
        val looks = plan()
        assertTrue("一刻鐘內會看一次：$looks", soon(looks).isNotEmpty())
        assertTrue("每一次都要準時，不然睡著的手機連不上：$looks", soon(looks).all { it.sharp })
        assertTrue("響鈴前 30 分鐘抽籤的那一次要先排好：$looks", Look(alarm.firstAt - SurpriseRules.AUTO_DRAW_MS + 5_000, true) in looks)
    }

    /** 抽好了就不會再有新的驚喜包，不用整晚一直準時醒來耗電；響鈴前一分多鐘收留言的那一次照樣準時 */
    @Test fun afterTheDrawOnlyTheLastLookIsSharp() {
        val alarm = alarmIn(180)
        c.getSharedPreferences("surprise", 0).edit().putString("night",
            Surprises.encode(Night(alarm.firstAt, listOf(Pack("p", "u-小安", "小安", "小安", "duck")), closed = true, winner = "p", alarm = alarm.id))).commit()
        val looks = plan()
        assertTrue("還是會看，只是不用準時：$looks", soon(looks).isNotEmpty() && soon(looks).none { it.sharp })
        assertTrue("響鈴前收留言的那一次：$looks", Look(alarm.triggerAt - 75_000, true) in looks)
    }

    /** 我放了驚喜包的朋友響了、貪睡了：一刻鐘看一次，看到時他早就響第二次了，來不及留言。他響的時候要準時一直看，看到他起床為止（R-168） */
    @Test fun whileMyFriendIsRingingILookOftenEnoughToLeaveANote() {
        val now = System.currentTimeMillis()
        fun after(at: Long, mine: String, result: String = ""): List<Look> {
            val friend = JSONObject().put("owner", "u-小安").put("at", at).put("wall", "").put("tz", TimeZone.getDefault().id).put("closed", mine == "in").put("people", 1).put("mine", mine).put("ready", true).put("result", result)
            c.getSharedPreferences("surprise", 0).edit().putString("targets", JSONArray().put(friend).toString()).commit()
            return plan()
        }
        val tonight = now + 40 * 60_000
        after(tonight, "open").let { assertTrue("他還沒響，那一刻就先排好：$it", Look(tonight + 45_000, true) in it) }
        after(now - 180_000, "in").let { looks -> assertTrue("他響了 3 分鐘，兩分鐘內再看一次：$looks", looks.any { it.sharp && it.at < now + 120_000 }) }
        after(now - 180_000, "in", "done").let { looks -> assertEquals("他起床了，不用再看：$looks", emptyList<Look>(), looks.filter { it.sharp }) }
        after(now - 180_000, "").let { looks -> assertEquals("我沒有放驚喜包給他：$looks", emptyList<Look>(), looks.filter { it.sharp }) }
    }

    /** 還要很久才響（例如星期五晚上，下一個鬧鐘是星期一）：先不用準時，免得白白耗電 */
    @Test fun whenTheAlarmIsFarAwayItSavesPower() {
        alarmIn(40 * 60)
        val looks = plan()
        assertEquals("一刻鐘內準時的：$looks", emptyList<Look>(), soon(looks).filter { it.sharp })
    }

    /** 沒有朋友可以叫我（還沒配對，或都收回同意了）：不會有驚喜包，不用準時醒來 */
    @Test fun withoutFriendsItSavesPower() {
        alarmIn(180)
        Remote.prefs(c).edit().putString("friends", "[]").commit()
        val looks = plan()
        assertEquals("一刻鐘內準時的：$looks", emptyList<Look>(), soon(looks).filter { it.sharp })
    }
}
