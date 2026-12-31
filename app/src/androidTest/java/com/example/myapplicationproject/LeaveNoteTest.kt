package com.example.myapplicationproject

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.wake.FriendFragment
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeEditorFragment
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** 我是叫人的那一方：在朋友的頁面留言叫他起床。朋友和他的起床時間直接寫進手機的快取，不需要伺服器。 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class LeaveNoteTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { borrowed = Borrowed(c, "remote", "surprise"); screen = Screen() }
    @After fun close() { screen.close(); borrowed.giveBack(); WakeAudio.recording(c, "rec:note-out").delete() }

    /** mine：我的驚喜包（空的＝沒放、waiting＝留到下一次、in＝有參加抽籤） */
    private fun friend(closed: Boolean, mine: String) { learn(closed, mine); screen.open(FriendFragment.newInstance("aki")) }

    /** 就像剛和伺服器同步完 */
    private fun learn(closed: Boolean, mine: String, snoozed: Int = 0) {
        c.getSharedPreferences("remote", 0).edit().putString("friends", JSONArray().put(JSONObject().put("id", "aki").put("name", "Aki")
            .put("iAllow", true).put("iBlock", false).put("allowsMe", true)).toString()).commit()
        c.getSharedPreferences("surprise", 0).edit().putString("targets", JSONArray().put(JSONObject().put("owner", "aki").put("at", System.currentTimeMillis() + 3_600_000L)
            .put("tz", "Asia/Taipei").put("closed", closed).put("mine", mine).put("ready", true).put("snoozed", snoozed)).toString()).commit()
    }

    /** 朋友的頁面開著時他貪睡了：同步收到就寫出來，「留言叫他起床」也跟著出現，不用先離開再進來 */
    @Test fun thePageFollowsMyFriendWhileItIsOpen() {
        friend(closed = false, mine = "open")
        screen.waitFor("對方手機已準備好")
        assertFalse(screen.shows("留言叫他起床"))
        learn(closed = true, mine = "in", snoozed = 2)
        screen.waitFor("貪睡了 2 次")
        assertTrue(screen.shows("留言叫他起床"))
    }

    @Test fun afterTheDrawALatecomerCanStillLeaveANote() {
        friend(closed = true, mine = "")
        screen.waitFor("他已經收單了，這次只能留言")
        assertTrue(screen.shows("留言叫他起床"))
        friend(closed = true, mine = "waiting")
        screen.waitFor("他已經收單了，你的驚喜包留到下一次")
        assertTrue(screen.shows("留言叫他起床"))
        // 還沒抽籤：放驚喜包就好，裡面就能寫留言
        friend(closed = false, mine = "open")
        screen.waitFor("對方手機已準備好")
        assertFalse(screen.shows("留言叫他起床"))
    }

    /** 不用先去設鬧鐘那一頁按「錄我的聲音」才會問 */
    @Test fun recordingAsksForTheMicrophoneOnTheSpotAndGoesOn() {
        assertFalse("這支手機已經允許過麥克風，測不出來", ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        friend(closed = true, mine = "in")
        screen.tap("留言叫他起床")
        screen.tap("錄一段語音")
        TestPhone.allowMicrophone()
        // 答應了就直接開始錄，不用再按一次
        record(stop = "錄音中", saved = "已錄好，點一下重錄", missed = "沒有錄到聲音")
        // 重錄時一按就停，什麼都沒錄到：要講出來，不能像沒按過一樣
        screen.tapBoth("已錄好", "錄音中")
        screen.waitFor("沒有錄到聲音，點一下重錄")
        screen.tap("沒有錄到聲音")
        record(stop = "錄音中", saved = "已錄好，點一下重錄", missed = "沒有錄到聲音")
        assertTrue(WakeAudio.recording(c, "rec:note-out").length() > 0)
        screen.tap("取消")
    }

    /** 什麼都還沒填就按送出：講一聲要先填什麼，視窗留著讓人接著填 */
    @Test fun sendingNothingKeepsTheWindowOpen() {
        friend(closed = true, mine = "in")
        screen.tap("留言叫他起床")
        screen.tap("送出")
        screen.told("先打字、選貼圖或錄音")
        assertTrue("視窗不能關掉", screen.shows("留言給 Aki"))
        screen.tap("取消")
    }

    /** 自己錄的鈴聲也一樣。放在問麥克風的測試後面，那時已經允許了 */
    @Test fun theRingtoneIRecordIsChosenRightAway() {
        val file = WakeAudio.recording(c, WakeAudio.MY_RECORDING)
        assumeFalse("手機裡已經有自己錄的鈴聲，不要蓋掉", file.exists())
        try {
            // 先占住放鈴聲的位置，讓這一次一定存不起來（快的手機一按就停也可能錄到一點點，不能靠那個）
            File(file, "x").mkdirs()
            screen.open(WakeEditorFragment.newInstance())
            screen.tapBoth("重新錄音", "停止（最長 2 分鐘）")
            screen.waitFor("剛剛沒有錄到聲音，再按一次重錄")
            file.deleteRecursively()
            screen.tap("重新錄音")
            record(stop = "停止（最長 2 分鐘）", saved = "重新錄音", missed = "剛剛沒有錄到聲音", again = "錄我的聲音")
            assertTrue(file.length() > 0)
            assertFalse(screen.shows("剛剛沒有錄到聲音"))
            screen.until("錄好的鈴聲直接選起來") { screen.enabled("自己錄的鈴聲，已選") }
        } finally { file.deleteRecursively() }
    }

    /** 模擬器的麥克風有時要好幾秒才有聲音進來：沒錄到就照畫面說的再錄一次，錄久一點 */
    private fun record(stop: String, saved: String, missed: String, again: String = missed) {
        for (seconds in listOf(3L, 6L, 12L)) {
            screen.waitFor(stop)
            Thread.sleep(seconds * 1000)
            screen.tap(stop)
            screen.until("「$saved」或「$missed」") { screen.shows(saved) || screen.shows(missed) }
            if (screen.shows(saved)) return
            screen.tap(again)
        }
        fail("錄了三次都沒有聲音")
    }
}
