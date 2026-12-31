package com.example.myapplicationproject

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.wake.Note
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDetailFragment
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
import java.util.UUID

/** 起床後：朋友的留言晚一點才收到（手機剛連上網路），也要看得到。 */
@RunWith(AndroidJUnit4::class)
class GiftPageTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val shade get() = c.getSystemService(NotificationManager::class.java)
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { borrowed = Borrowed(c, "surprise", "remote"); screen = Screen(); shade.cancelAll() }
    @After fun close() { screen.close(); shade.cancelAll(); borrowed.giveBack() }

    /** 五分鐘前響過，剛剛起床了 */
    private fun up(): WakeAlarm {
        val now = System.currentTimeMillis()
        return WakeAlarm("gift:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, now - 5 * 60_000L, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7,
            status = WakeStatus.COMPLETED, startedAt = now - 5 * 60_000L, finishedAt = now - 4 * 60_000L, owner = "小橙").also { a -> WakeStore(c).use { it.insert(a) } }
    }
    private fun note(id: Long, text: String) = Note("u", "小橙", text, at = id, id = id)

    @Test fun aLateNoteShowsUpWithoutLeavingThePage() {
        val a = up()
        giftFor(c, a)
        screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
        screen.waitFor("拆禮物（1 包）")
        giftFor(c, a, notes = listOf(note(1, "第一則晚到的")))
        screen.waitFor("拆禮物（1 包、1 則留言）")
        screen.tap("拆禮物（1 包、1 則留言）")
        screen.waitFor("第一則晚到的")
        giftFor(c, a, notes = listOf(note(1, "第一則晚到的"), note(2, "第二則更晚")))
        screen.waitFor("第二則更晚")
    }

    /** 手機空間滿了：說沒有記下來，清出空間可以再回一次 */
    @Test fun aReplyThatCannotBeSavedCanBeSentAgain() {
        val a = up()
        screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
        fun reply() { screen.tap("回朋友一句話"); screen.tap("我起床了，謝謝你！") }
        TestPhone.full { reply(); screen.told("存不進手機") }
        reply(); screen.told("記下了")
        assertEquals("我起床了，謝謝你！", WakeStore(c).use { it.get(a.id) }!!.reply)
    }

    /** 已經離開那一頁了：用通知講一聲，不然不會知道要再去看 */
    @Test fun aNoteThatComesAfterIGotUpIsAnnounced() {
        val a = up()
        giftFor(c, a)
        val note = JSONObject().put("id", 7).put("from", "u").put("nick", "小橙").put("text", "早安").put("wake", a.firstAt)
        Surprises.afterSync(c, JSONObject().put("packs", JSONArray()).put("notes", JSONArray().put(note)), mapOf("u" to "小橙"))
        assertTrue("留言要放在剛響過的那一晚", Surprises.reveal(c, a)!!.notes.any { it.text == "早安" })
        val end = System.currentTimeMillis() + 3000
        fun titles() = shade.activeNotifications.map { it.notification.extras.getCharSequence("android.title").toString() }
        while (titles().none { it == "小橙 留言給你" } && System.currentTimeMillis() < end) Thread.sleep(100)
        assertTrue("通知只有：${titles()}", titles().any { it == "小橙 留言給你" })
        TestPhone.tapInShade("小橙 留言給你")   // 點了就到拆禮物那一頁，不用自己找
        screen.waitFor("早安")
        screen.until("看過了，通知收掉") { titles().none { it == "小橙 留言給你" } }
    }
}
