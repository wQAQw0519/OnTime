package com.example.myapplicationproject

import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.WheelView
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanChoice
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.wake.Night
import com.example.myapplicationproject.wake.Pack
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone
import java.util.UUID

/** 「我要睡了」：沒有人、一位、好幾位朋友參加，各看到什麼。轉盤只轉一次，響鈴前不洩漏內容。 */
@RunWith(AndroidJUnit4::class)
class SleepPageTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { borrowed = Borrowed(c, "surprise", "remote", "plan_prefs", "geofence_prefs"); screen = Screen() }
    @After fun close() { screen.close(); borrowed.giveBack() }

    private val secrets = listOf("祕密留言", WakeAudio.label("duck"), WakeKind.MEMORY.label)
    private fun nothingLeaks() = secrets.forEach { assertFalse("響鈴前不能看到「$it」", screen.shows(it)) }

    private fun pack(who: String) = Pack("p-$who", "u-$who", who, "暱稱$who", "duck", kind = WakeKind.MEMORY, message = "祕密留言")
    private fun keep(night: Night) { c.getSharedPreferences("surprise", 0).edit().putString("night", Surprises.encode(night)).commit() }
    /** 轉盤上寫了誰 */
    private fun wheel(): String = screen.onMain {
        fun look(v: View): String? = if (v is WheelView) v.contentDescription.toString() else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { look(g.getChildAt(it)) } }
        look(screen.activity.window.decorView).orEmpty()
    }

    /** 三小時後起床，這幾位朋友各放了一個驚喜包。現在沒有網路，只用手機裡已經收到的 */
    private fun tonight(vararg who: String, napping: Boolean = false) {
        val at = System.currentTimeMillis() + if (napping) 4 * 60_000L else 3 * 3_600_000L
        val a = WakeAlarm("sleep:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "gentle", false,
            WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = if (napping) at - 6 * 60_000 else at, snoozed = if (napping) 1 else 0, buffer = 10)
        WakeStore(c).use { s -> s.insert(a); assumeTrue("模擬器裡還有更早的鬧鐘", Surprises.target(c, s.list(), System.currentTimeMillis())?.id == a.id) }
        val friends = (who.toList() + "阿丹").map { JSONObject().put("id", "u-$it").put("name", it).put("iAllow", true).put("iBlock", false).put("allowsMe", true) }
        Remote.prefs(c).edit().putString("url", "http://127.0.0.1:9").putString("id", "me").putString("name", "我").putString("token", "t").putString("friends", JSONArray(friends).toString()).commit()
        val packs = who.map { pack(it) }
        keep(Night(a.firstAt, packs, closed = napping, winner = if (napping) packs[0].id else "", alarm = a.id))
        screen.open(SleepFragment())
    }

    /** 用「算時間」設好四小時後要到公司，再打開「我要睡了」：路上的時間沒有改，畫面要說清楚為什麼，鬧鐘不能動。住處和公司是公開地標 */
    private fun recheckSays(words: String, vararg legs: Leg, lookedUp: Boolean = true, agreed: Boolean = true, before: () -> Unit = {}) {
        val arrive = (System.currentTimeMillis() / 60_000 + 240) * 60_000
        val clock = WakeTime.wall(arrive, TimeZone.getDefault()).takeLast(5)
        val routine = Routine("公司", legs.map { it.copy(looked = lookedUp) }, listOf(PrepItem("換衣服", 10)), arrive = clock.take(2).toInt() * 60 + clock.takeLast(2).toInt())
        val alarm = PlanSync.confirm(c, PlanChoice(routine, arrive, 0, style = WakeOwn("", "gentle", true, WakeKind.MATH, WakeDifficulty.EASY, 2, WakeCustom(), emptyList())))
        GeofenceHelper.setHome(c, 23.4791, 120.4411)
        PlanStore(c).apply { setPlace("公司", 23.4690, 120.4860); routeOk = agreed }
        before()
        screen.open(SleepFragment())
        screen.until("「$words」", 25_000) { screen.shows(words) }
        assertEquals("鬧鐘不能自己改", alarm.triggerAt, WakeStore(c).use { it.get(alarm.id)!!.triggerAt })
        assertEquals(routine, PlanStore(c).last)
    }

    @Test fun theTimeITypedMyselfIsNotLookedUpAgain() = recheckSays("路上時間是你自己填的 20 分，沒有重查。", Leg(Mode.SCOOTER, 20), lookedUp = false)
    @Test fun severalPartsAreNotLookedUpAgain() = recheckSays("路上時間是好幾段組合的，沒有重查，照你填的算。", Leg(Mode.SCOOTER, 10), Leg(Mode.TRAIN, 30))
    @Test fun lookingUpStaysOffOnceITurnItOff() = recheckSays("你關掉了「幫我查路上要多久」，照上次查到的 20 分算。", Leg(Mode.SCOOTER, 20), agreed = false)
    /** 同一趟第二天晚上再算一次：路上時間還是查來的那個數字，睡前照樣要重查，不能說成是自己填的 */
    @Test fun planningTheSameTripAgainIsStillALookedUpTime() = recheckSays("你關掉了「幫我查路上要多久」，照上次查到的 20 分算。", Leg(Mode.SCOOTER, 20), agreed = false) {
        screen.open(PlanFragment())
        repeat(3) { screen.tap("下一步") }; screen.tap("算起床時間"); screen.tap("確認，設成鬧鐘")
        screen.until("設好了") { !screen.shows("怎麼叫你") }
    }
    @Test fun withoutTheNetworkTheAlarmStaysAsItWas() = TestPhone.offline { recheckSays("查不到路線（可能沒有網路），照原本的 20 分算。", Leg(Mode.SCOOTER, 20)) }

    @Test fun nobodyJoinedSoMyOwnChoiceRings() {
        tonight()
        screen.waitFor("今晚還沒有驚喜包")
        assertTrue(screen.shows("會用你自己選的鈴聲和小遊戲"))
        assertFalse(screen.shows("轉！"))
    }

    @Test fun oneFriendNeedsNoWheel() {
        tonight("小橙")
        screen.waitFor("有一個驚喜包等你")
        assertFalse(screen.shows("轉！"))
        nothingLeaks()
    }

    /** 貪睡中打開這一頁：驚喜剛才響過了，不能再說「響了才知道」；人已經起來的，找得到停掉的地方 */
    @Test fun whileSnoozingItSaysItAlreadyRang() {
        tonight("小橙", napping = true)
        screen.waitFor("再叫你一次")
        assertFalse(screen.shows("才知道"))
        screen.tap("已經起來了")
        screen.waitFor("不用再叫我了")
    }

    /** 這一頁開著時又有朋友加入：轉的就是現在這幾位，不會停在某個人、結果卻寫另一個人 */
    @Test fun aFriendWhoJoinsWhileThePageIsOpenIsOnTheWheel() = TestPhone.animations(true) {
        tonight("小橙", "阿樂", "小樹")
        screen.waitFor("每個人的機會一樣，只會轉這一次")
        val night = Surprises.night(c)!!
        keep(night.copy(packs = night.packs + pack("阿丹")))
        val turning = screen.glimpse { "暱稱阿丹" in wheel() && screen.shows("轉！") }
        screen.tap("轉！")
        screen.waitFor("今日鬧鐘主人：")
        assertTrue("今日鬧鐘主人不對", screen.shows("今日鬧鐘主人：${Surprises.preview(c)!!.winnerNick}"))
        assertTrue("轉的時候轉盤上就要有四位，不是轉完才出現", turning.get())
    }

    @Test fun theWheelTurnsOnceAndTheOwnerStays() {
        tonight("小橙", "阿樂", "小樹")
        screen.waitFor("每個人的機會一樣，只會轉這一次")
        nothingLeaks()
        screen.tap("轉！")
        screen.waitFor("今日鬧鐘主人：")
        val owner = Surprises.preview(c)!!.winnerNick
        assertTrue(screen.shows("今日鬧鐘主人：$owner"))
        // 離開再進來：還是同一位，也不能再轉
        screen.onMain { screen.activity.closeDetailFragment() }
        screen.open(SleepFragment())
        screen.waitFor("今日鬧鐘主人：$owner")
        assertFalse(screen.shows("轉！"))
        assertEquals(owner, Surprises.preview(c)!!.winnerNick)
        nothingLeaks()
    }
}
