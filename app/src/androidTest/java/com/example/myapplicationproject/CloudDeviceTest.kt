package com.example.myapplicationproject

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Cloud
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * 只有正式的伺服器（Firebase）才會遇到的事：通行證過期、朋友刪除帳號、伺服器停擺、沒人收的舊資料、沒有網路時中斷連線。
 * 對電腦上的 firebase/fake_rtdb.py 測（adb reverse tcp:8789 tcp:8789），它可以假裝停擺、通行證過期、現在是別的日子。連不到就略過。
 */
@RunWith(AndroidJUnit4::class)
class CloudDeviceTest {
    init { TestPhone.allow() }

    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val place = "http://127.0.0.1:8789"
    private val base = "firebase+$place"
    /** 我的手機怎麼和伺服器說話；pal、mate 是兩位朋友 */
    private val mine get() = Cloud(c, base)
    private val pal by lazy { Cloud(c, base, "test-friend") }
    private val mate by lazy { Cloud(c, base, "test-mate") }
    private lateinit var borrowed: Borrowed

    /** 測試伺服器的開關。回傳現在放著什麼、有幾個帳號、被問過什麼 */
    private fun server(vararg set: Pair<String, Any>): JSONObject {
        val conn = URL("$place/_test").openConnection() as HttpURLConnection
        conn.connectTimeout = 3000; conn.readTimeout = 8000
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.outputStream.use { it.write(JSONObject(mapOf(*set)).toString().toByteArray()) }
        return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
    }
    private fun tree() = server().optJSONObject("tree")?.toString().orEmpty()
    private fun idOf(store: String) = c.getSharedPreferences(store, 0).getString("id", "")!!

    @Before fun freshServer() {
        assumeTrue("電腦上的測試伺服器沒開", runCatching { server("tree" to JSONObject.NULL, "users" to JSONObject(), "seen" to JSONArray(), "down" to false, "ahead" to 0, "spent" to 0) }.isSuccess)
        borrowed = Borrowed(c, "surprise", "remote", "cloud", "test-friend", "test-mate", "left")
        Remote.connect(c, base, "我")
        pal.call("/register", JSONObject().put("name", "小橙"))
    }
    @After fun giveBack() {
        if (!::borrowed.isInitialized) return
        runCatching { server("tree" to JSONObject.NULL, "users" to JSONObject(), "down" to false, "ahead" to 0, "spent" to 0) }
        Remote.prefs(c).edit().clear().commit(); Remote.scheduleSync(c)
        borrowed.giveBack()
    }

    /** 配對，我同意讓他叫醒。回傳他在伺服器上的代號 */
    private fun pairWith(friend: Cloud, store: String): String {
        Remote.pair(c, friend.call("/code", JSONObject()).getString("code"))
        Remote.permission(c, idOf(store), allowed = true, blocked = false)
        return idOf(store)
    }
    private fun pack(message: String) = JSONObject().put("nick", "小橙").put("tone", "duck").put("kind", "MATH").put("difficulty", "EASY").put("count", 3).put("message", message)
    private fun gift(message: String) { pal.call("/pack", JSONObject().put("peer", idOf("cloud")).put("payload", pack(message))) }
    private fun target(at: Long) = JSONObject().put("at", at).put("wall", "2027-01-04T07:00").put("tz", "Asia/Taipei").put("ready", true)
    private fun first(list: String, from: Cloud): JSONObject? = from.call("/sync", JSONObject()).getJSONArray(list).optJSONObject(0)
    private fun alarm(minutes: Int): WakeAlarm = (System.currentTimeMillis() / 60_000L + minutes) .let { it * 60_000L }.let { at ->
        WakeAlarm("cloud-test:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, "Asia/Taipei", "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)
    }.also { a -> WakeStore(c).use { it.insert(a) } }
    private fun until(what: String, timeout: Long = 15_000, done: () -> Boolean) {
        val end = System.currentTimeMillis() + timeout
        while (!done()) { assertTrue("等不到：$what", System.currentTimeMillis() < end); Thread.sleep(100) }
    }

    /** 通行證一小時就過期：自己換一張新的，畫面上什麼都不用做 */
    @Test fun aPassThatRanOutIsRenewedByItself() {
        pairWith(pal, "test-friend")
        server("spent" to 1, "seen" to JSONArray())
        Remote.sync(c)
        assertTrue("有去換新的", "POST /v1/token" in server().getJSONArray("seen").toString().replace("\\/", "/"))
        assertEquals("小橙", Remote.friends(c).single().name)
    }

    /** 我的帳號在伺服器那邊被刪掉了（例如在主控台清測試帳號時清到自己的）：寫清楚去哪裡重新開始，照著做就好了 */
    @Test fun whenMyAccountIsGoneItSaysHowToStartAgain() {
        pairWith(pal, "test-friend")
        server("users" to JSONObject(), "spent" to 1)
        val why = runCatching { Remote.sync(c) }.exceptionOrNull()?.message.orEmpty()
        assertTrue("只說「$why」", "資料與隱私" in why && "中斷連線" in why)
        Remote.disconnect(c)
        Remote.connect(c, base, "我")
        Remote.sync(c)
        assertTrue(Remote.connected(c))
        assertEquals(emptyList<String>(), Remote.friends(c).map { it.name })
    }

    /** 一位朋友刪除帳號了：我的起床時間照樣要送到另一位那裡 */
    @Test fun oneFriendLeavingDoesNotKeepTheOthersFromSeeingMyTime() {
        mate.call("/register", JSONObject().put("name", "小羅"))
        pairWith(pal, "test-friend"); pairWith(mate, "test-mate")
        pal.call("/delete", JSONObject())
        val at = System.currentTimeMillis() + 5 * 3_600_000L
        mine.call("/target", target(at))
        assertEquals(at, first("targets", mate)!!.getLong("at"))
        Remote.sync(c)
        assertEquals(listOf("小羅"), Remote.friends(c).map { it.name })
    }

    /** 移除一位好友：我的信箱裡沒有他，他的信箱裡也沒有我，連錄音都不留。另一位照樣看得到我幾點起床 */
    @Test fun removingAFriendLeavesNothingInEitherBox() {
        mate.call("/register", JSONObject().put("name", "小羅"))
        val his = pairWith(pal, "test-friend"); pairWith(mate, "test-mate")
        val me = idOf("cloud")
        pal.call("/sync", JSONObject())
        pal.call("/permission", JSONObject().put("peer", me).put("allowed", true).put("blocked", false))
        alarm(180)
        Remote.sync(c)
        gift("起來吃早餐")
        pal.call("/note", JSONObject().put("peer", me).put("nick", "小橙").put("text", "快起床").put("audio", "AAAA"))
        mine.call("/pack", JSONObject().put("peer", his).put("payload", pack("換我叫你")))
        assertTrue(Remote.unfriend(c, his))
        val left = server().getJSONObject("tree")
        for ((box, other) in listOf(me to his, his to me)) for (part in listOf("box", "big"))
            assertFalse("$part 裡還有對方", other in left.optJSONObject(part)?.opt(box)?.toString().orEmpty())
        assertEquals(listOf("小羅"), Remote.friends(c).map { it.name })
        assertTrue(first("targets", mate)!!.getLong("at") > System.currentTimeMillis())
        assertTrue("再移除一次也沒關係", mine.call("/unfriend", JSONObject().put("peer", his)).getBoolean("ok"))
    }

    /** 他移除我以後，馬上又用配對碼加回來，我的手機中間沒連過線：名單上還是他，但之前同意的都不算，要重新問我 */
    @Test fun someoneAddedBackNeedsANewYesEvenIfMyPhoneNeverNoticed() {
        for (iType in listOf(false, true)) {
            val his = if (iType) idOf("test-friend").also { Remote.permission(c, it, allowed = true, blocked = false) } else pairWith(pal, "test-friend")
            Remote.shareStats(c, his, true)
            pal.call("/unfriend", JSONObject().put("peer", idOf("cloud")))
            if (iType) Remote.pair(c, pal.call("/code", JSONObject()).getString("code"))
            else pal.call("/pair", JSONObject().put("code", mine.call("/code", JSONObject()).getString("code")))
            Remote.sync(c)
            assertEquals("我輸入他的碼：$iType", listOf(false, false), Remote.friends(c).single().let { listOf(it.iAllow, it.iShare) })
        }
    }

    /** 我的手機正在收他的驚喜包，他剛好換了一包：新的那包不能一起刪掉 */
    @Test fun aPackThatChangedWhileIWasSavingItIsKept() {
        val his = pairWith(pal, "test-friend")
        gift("舊的")
        val old = first("packs", mine)!!
        assertEquals("舊的", old.getJSONObject("payload").getString("message"))
        gift("新的")
        mine.call("/ack", JSONObject().put("packs", JSONArray().put(JSONObject().put("from", his).put("ver", old.getLong("ver")))))
        assertEquals("新的", first("packs", mine)!!.getJSONObject("payload").getString("message"))
    }

    /** 收下以後，內容就不在伺服器上了 */
    @Test fun whatMyPhoneSavedIsGoneFromTheServer() {
        pairWith(pal, "test-friend")
        alarm(180)
        gift("起來吃早餐")
        assertTrue("起來吃早餐" in tree())
        Remote.sync(c)
        assertEquals("起來吃早餐", Surprises.night(c)!!.packs.single().message)
        assertFalse("內容還留在伺服器", "起來吃早餐" in tree())
    }

    /** 伺服器停擺（或這個月的免費用量用完）時封鎖他：手機馬上算數，伺服器好了再補送 */
    @Test fun whatIDecideWhileTheServerIsDownIsSentLater() {
        val his = pairWith(pal, "test-friend")
        for (trouble in listOf(503, 402)) {
            Remote.permission(c, his, allowed = true, blocked = false)
            server("down" to trouble)
            assertFalse("$trouble：伺服器還不知道", Remote.permission(c, his, allowed = false, blocked = true))
            assertTrue("$trouble：手機馬上算數", Remote.friends(c).single().iBlock)
            server("down" to false)
            assertTrue(first("friends", pal)!!.getBoolean("allowsMe"))
            Remote.sync(c)
            assertFalse("$trouble：補送出去了", first("friends", pal)!!.getBoolean("allowsMe"))
        }
    }

    /** 放了 7 天沒人收的留言（手機一直沒開）：不再拿出來念，伺服器上也刪掉 */
    @Test fun aNoteNobodyPickedUpForAWeekIsThrownAway() {
        pairWith(pal, "test-friend")
        alarm(180)
        server("ahead" to -8 * 86_400_000L)
        pal.call("/note", JSONObject().put("peer", idOf("cloud")).put("nick", "小橙").put("text", "上週的話").put("audio", "AAAA"))
        server("ahead" to 0)
        assertTrue("上週的話" in tree() && "AAAA" in tree())
        Remote.sync(c)
        assertEquals(0, Surprises.night(c)!!.notes.size)
        assertFalse("上週的話" in tree() || "AAAA" in tree())
    }

    /** 朋友很久沒開 App 了，他的手機沒辦法自己清：過了 7 天的起床時間和結果，由我這邊拿掉 */
    @Test fun aTimeFromLastWeekIsNotKeptOnTheServer() {
        val his = pairWith(pal, "test-friend")
        pal.call("/sync", JSONObject())   // 他的手機要先知道我們是朋友
        pal.call("/permission", JSONObject().put("peer", idOf("cloud")).put("allowed", true).put("blocked", false))
        val at = System.currentTimeMillis() - 8 * 86_400_000L
        pal.call("/target", target(at))
        assertTrue("$at" in tree())
        assertNull("上週的不給看", first("targets", mine))
        assertFalse("伺服器上也要拿掉", "$at" in tree())
        assertTrue("他還是我的朋友，也還讓我叫他", first("friends", mine)!!.let { it.getString("id") == his && it.getBoolean("allowsMe") })
    }

    /** 配對碼 10 分鐘就沒用了，上面有我的暱稱：過期以後不留在伺服器上 */
    @Test fun anUnusedPairingCodeIsTakenDown() {
        val code = Remote.pairingCode(c)
        Remote.sync(c)
        assertTrue("還沒過期，朋友要用", code in tree())
        c.getSharedPreferences("cloud", 0).edit().putLong("codeAt", System.currentTimeMillis() - 601_000).commit()
        Remote.sync(c)
        assertFalse(code in tree())
    }

    /** 過期的配對碼會被別人重用。那一組已經不是我的：別人的不能動 */
    private fun someoneElseGets(code: String) {
        val all = server().getJSONObject("tree")
        all.getJSONObject("codes").put(code, JSONObject().put("owner", "someone-else").put("name", "別人").put("made", System.currentTimeMillis()))
        server("tree" to all)
    }
    private fun ownerOf(code: String) = server().getJSONObject("tree").getJSONObject("codes").getJSONObject(code).getString("owner")

    @Test fun iGetANewCodeEvenIfSomeoneReusedMyOldOne() {
        val old = Remote.pairingCode(c)
        someoneElseGets(old)
        val new = Remote.pairingCode(c)
        assertEquals(idOf("cloud"), ownerOf(new))
        assertEquals("someone-else", ownerOf(old))
    }

    @Test fun iCanLeaveEvenIfSomeoneReusedMyCode() {
        pairWith(pal, "test-friend")
        val me = idOf("cloud")
        val code = Remote.pairingCode(c)
        someoneElseGets(code)
        assertTrue(Remote.disconnect(c))
        assertFalse("我的都刪掉了", me in tree())
        assertEquals("someone-else", ownerOf(code))
    }

    /** 沒有網路時按「中斷連線並刪除」：手機馬上中斷；下次打開 App、有網路時，伺服器上的才真的刪掉 */
    @Test fun leavingWithoutTheNetworkIsFinishedTheNextTimeIOpenTheApp() {
        pairWith(pal, "test-friend")
        val me = idOf("cloud")
        gift("還沒收的")
        server("down" to true)
        assertFalse("還沒刪掉", Remote.disconnect(c))
        assertFalse(Remote.connected(c))
        Remote.syncSoon(c); Thread.sleep(1_500)
        server("down" to false)
        assertTrue("伺服器上還有我", me in tree())
        screen { until("有網路時打開 App 就刪") { me !in tree() } }
        assertEquals("帳號也刪掉，只剩朋友的", 1, server().getInt("people"))
        assertFalse("還沒收的" in tree())
        server("seen" to JSONArray())
        Remote.syncSoon(c); Thread.sleep(1_500)
        assertEquals("刪完就不再問", 0, server().getJSONArray("seen").length())
    }

    /** 沒有網路時中斷，又馬上用新的名字開始：刪掉的是舊的，新的不能一起不見 */
    @Test fun startingAgainDoesNotLoseTheNewMe() {
        pairWith(pal, "test-friend")
        val old = idOf("cloud")
        server("down" to true)
        Remote.disconnect(c)
        server("down" to false)
        Remote.connect(c, base, "新的我")
        val now = idOf("cloud")
        pairWith(pal, "test-friend")
        Remote.sync(c)
        assertFalse("舊的刪掉了", old in tree())
        assertTrue("新的還在", now in tree())
        assertEquals(listOf("小橙"), Remote.friends(c).map { it.name })
        assertEquals(listOf("新的我"), pal.call("/sync", JSONObject()).getJSONArray("friends").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } })
    }

    private fun screen(what: () -> Unit) = Screen().use { what() }
}
