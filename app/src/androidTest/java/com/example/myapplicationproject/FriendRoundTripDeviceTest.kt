package com.example.myapplicationproject

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Cloud
import com.example.myapplicationproject.remote.Refused
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.wake.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * 這支手機是「被叫的人」，朋友由測試直接對伺服器說話扮演。要先在電腦開測試伺服器並設 adb reverse tcp:8787；
 * 連不到、或這支手機已經連著自己的伺服器時會略過，不動使用者的資料。
 *
 * 正式的伺服器（Firebase）也要一模一樣：電腦開 firebase/fake_rtdb.py、設 adb reverse tcp:8789，加 -e server firebase+http://127.0.0.1:8789 再跑一次。
 * 對真的 Firebase：用 -PontimeReal 建置（App 裡才有網址和金鑰），加 -e server real。只用匿名帳號和假資料，每一項測完都刪掉。
 */
@RunWith(AndroidJUnit4::class)
class FriendRoundTripDeviceTest {
    init { TestPhone.allow() }

    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val base = InstrumentationRegistry.getArguments().getString("server", "http://127.0.0.1:8787").let { if (it == "real") BuildConfig.RELAY_URL else it }
    /** Firebase 沒有自己的一套回答，朋友也是用 App 的 Cloud 說話，只是身分不同 */
    private val pal by lazy { Cloud(c, base, "test-friend") }
    private var friendToken = ""
    private var alarmId = ""
    private var ran = false
    private var surpriseBefore: Map<String, Any?> = emptyMap()

    /** 回傳狀態碼和內容 */
    private fun friend(path: String, body: JSONObject? = null): Pair<Int, JSONObject> {
        if (Cloud.speaks(base)) return try { 200 to JSONObject(pal.call(path, body ?: JSONObject()).toString()) } catch (e: Refused) { e.code to JSONObject().put("error", e.message) }
        val conn = URL(base + path).openConnection() as HttpURLConnection
        conn.connectTimeout = 3000; conn.readTimeout = 8000
        if (friendToken.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $friendToken")
        if (body != null) { conn.requestMethod = "POST"; conn.doOutput = true; conn.outputStream.use { it.write(body.toString().toByteArray()) } }
        val code = conn.responseCode
        val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        return code to (runCatching { JSONObject(text) }.getOrDefault(JSONObject()))
    }

    @Before fun connectOnlyWhenNothingIsConnected() {
        assumeTrue("this phone already uses a server; not touching it", !Remote.connected(c))
        val reply = runCatching { friend("/register", JSONObject().put("name", "測試朋友")) }.getOrNull()
        assumeTrue("test relay unreachable", reply != null)
        assumeTrue("test relay allows 10 sign-ups an hour; restart it to run again", reply!!.first != 429)
        assertEquals(200, reply.first)
        friendToken = reply.second.getString("token")
        surpriseBefore = HashMap(c.getSharedPreferences("surprise", 0).all)
        c.getSharedPreferences("surprise", 0).edit().clear().commit()
        ran = true
        Remote.connect(c, base, "測試被叫的人")
    }

    @After fun leaveNothingBehind() {
        val friendGone = friendToken.isEmpty() || runCatching { friend("/delete", JSONObject()).first }.getOrNull() == 200
        if (!ran) return
        if (alarmId.isNotEmpty()) for (id in family()) {
            if (stored(id).status == WakeStatus.RINGING) c.startService(android.content.Intent(c, WakeService::class.java).setAction("EMERGENCY").putExtra("id", id))
            WakeScheduler.cancel(c, id)
            change(id) { if (it.status in WakeRules.terminals || it.status == WakeStatus.RINGING) it else it.copy(status = WakeStatus.CANCELLED, finishedAt = System.currentTimeMillis()) }
        }
        val gone = Remote.disconnect(c)
        c.getSharedPreferences("remote", 0).edit().clear().commit()
        val e = c.getSharedPreferences("surprise", 0).edit().clear()
        surpriseBefore.forEach { (k, v) -> when (v) { is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is Long -> e.putLong(k, v); is Float -> e.putFloat(k, v); is String -> e.putString(k, v) } }
        e.commit()
        assertTrue("測試帳號和假資料都要從伺服器刪掉", friendGone && gone)
    }

    /** 配對，並且由我同意讓他叫醒。回傳我在伺服器上的代號 */
    private fun pairAndAllow(): String {
        Remote.pair(c, friend("/code", JSONObject()).second.getString("code"))
        Remote.permission(c, Remote.friends(c).single().id, allowed = true, blocked = false)
        return friend("/sync").second.getJSONArray("friends").getJSONObject(0).getString("id")
    }

    /** 朋友放一個驚喜包給我（me 是我的代號）。audio 有內容就是他錄的鈴聲 */
    private fun gift(me: String, message: String = "", audio: ByteArray? = null) {
        val pack = JSONObject().put("nick", "小橙").put("kind", "MATH").put("difficulty", "EASY").put("count", 3).put("message", message)
        if (audio == null) pack.put("tone", "duck") else pack.put("tone", "rec:mine").put("audio", android.util.Base64.encodeToString(audio, android.util.Base64.NO_WRAP))
        assertEquals(200, friend("/pack", JSONObject().put("peer", me).put("payload", pack)).first)
    }
    /** 朋友手機上看到的我的起床時間；沒有就是 null */
    private fun seenByFriend(): JSONObject? = friend("/sync").second.getJSONArray("targets").optJSONObject(0)
    /** 今晚的鬧鐘，和它響了以後排出來的下一次 */
    private fun family() = WakeStore(c).use { s -> s.list().map { it.id }.filter { it.startsWith(alarmId) } }
    private fun stored(id: String) = WakeStore(c).use { it.get(id)!! }
    private fun change(id: String, how: (WakeAlarm) -> WakeAlarm) = WakeStore(c).use { it.change(id, action = how) }

    /** 我自己設的鬧鐘。要排在手機裡其他鬧鐘之前，才會是「今晚的那一個」；但不能在 30 分鐘內，不然會自動抽籤 */
    private fun tonight(sameTime: Long = 0, repeat: WakeRepeat = WakeRepeat.NONE, message: String = ""): WakeAlarm {
        val now = System.currentTimeMillis()
        val others = WakeStore(c).use { s -> s.list().filter { it.status !in WakeRules.terminals && it.firstAt > now }.minOfOrNull { it.firstAt } } ?: Long.MAX_VALUE
        val at = if (sameTime > 0) sameTime else minOf(now / 60_000L + 180, others / 60_000L - 5) * 60_000L
        assumeTrue("another alarm rings too soon", at > now + 35 * 60_000L)
        val alarm = WakeAlarm("device-test:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, "Asia/Taipei", "來回測試", message, "gentle", true,
            WakeKind.MATH, WakeDifficulty.EASY, 3, false, 42, status = WakeStatus.SCHEDULED, origin = at, repeat = repeat)
        alarmId = alarm.id
        WakeStore(c).use { it.insert(alarm) }
        assertTrue(WakeScheduler.schedule(c, alarm))
        assertEquals(alarm.id, Surprises.target(c, WakeStore(c).use { it.list() }, System.currentTimeMillis())?.id)
        return alarm
    }

    /** 這段時間我的手機沒有網路，朋友那邊照常 */
    private fun offline(what: () -> Unit) {
        val url = Remote.url(c)
        Remote.prefs(c).edit().putString("url", (if (Cloud.speaks(url)) Cloud.PREFIX else "") + "http://127.0.0.1:9").commit()
        try { assertTrue("真的沒有網路", runCatching { Remote.sync(c) }.isFailure); what() } finally { Remote.prefs(c).edit().putString("url", url).commit() }
    }
    /** 鬧鐘響過了，小遊戲也玩完了 */
    private fun wakeUp(id: String) {
        val rung = Surprises.dressForRing(c, stored(id))
        WakeScheduler.cancel(c, id)
        change(id) { rung.copy(status = WakeStatus.COMPLETED, startedAt = rung.triggerAt, finishedAt = System.currentTimeMillis()) }
    }
    private fun lastSeenByFriend() = friend("/sync").second.getJSONArray("finished").optJSONObject(0)

    /** 整晚沒有網路：改時間、抽籤、響鈴都在手機裡做完。早上連上，朋友看得到結果，用過的那一包不會又算到明天 */
    @Test fun aWholeNightOfflineReachesTheFriendInTheMorning() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me)
        Remote.sync(c)
        val moved = System.currentTimeMillis() - 60_000L
        offline {
            assertTrue(Surprises.spin(c)!!.closed)
            change(alarm.id) { WakeRules.moved(it, moved, java.util.TimeZone.getDefault()).copy(status = WakeStatus.SCHEDULED) }
            wakeUp(alarm.id)
            assertEquals("小橙", stored(alarm.id).owner)
        }
        Remote.sync(c)
        lastSeenByFriend().let { assertNotNull("朋友看不到結果", it); assertEquals(listOf<Any>(true, "done", moved), listOf(it!!.getBoolean("iWon"), it.getString("result"), it.getLong("at"))) }
        assertEquals("用過的不算先留著", 0, friend("/sync").second.getJSONArray("early").length())
        tonight()
        Remote.sync(c)
        assertEquals(listOf<Any>("", false), seenByFriend()!!.let { listOf(it.getString("mine"), it.getBoolean("closed")) })
    }

    /** 手機沒網路時抽好了，朋友剛好收回：那一次照算，他也看得到 */
    @Test fun takingItBackWhileIWasOfflineDoesNotLoseTheResult() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me)
        Remote.sync(c)
        offline {
            assertTrue(Surprises.spin(c)!!.closed)
            assertEquals(200, friend("/unpack", JSONObject().put("peer", me)).first)
        }
        Remote.sync(c)
        assertTrue(seenByFriend()!!.getBoolean("iWon"))
        wakeUp(alarm.id)
        Remote.sync(c)
        assertEquals("done", lastSeenByFriend()!!.getString("result"))
    }

    /** 手機沒網路時抽好了，朋友又換了新的一包：這次響的是舊的，新的留到下一次，不會不見 */
    @Test fun aNewPackSentWhileIWasOfflineIsForNextTime() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me, "今天的")
        Remote.sync(c)
        offline {
            assertTrue(Surprises.spin(c)!!.closed)
            gift(me, "明天的")
        }
        repeat(2) { Remote.sync(c) }
        assertEquals("今天的", Surprises.dressForRing(c, stored(alarm.id)).message)
        wakeUp(alarm.id)
        repeat(2) { Remote.sync(c) }
        val next = tonight()
        repeat(2) { Remote.sync(c) }
        assertEquals("open", seenByFriend()!!.getString("mine"))
        assertTrue(Surprises.spin(c)!!.closed)
        assertEquals("小橙", Surprises.dressForRing(c, stored(next.id)).owner)
    }

    @Test fun disconnectingDeletesFriendsVoicesButMyAlarmStays() {
        val me = pairAndAllow()
        val alarm = tonight()
        Remote.sync(c)
        val sound = android.util.Base64.encodeToString(ByteArray(2000) { it.toByte() }, android.util.Base64.NO_WRAP)
        val pack = JSONObject().put("nick", "小橙").put("tone", "rec:mine").put("audio", sound).put("kind", "MATH").put("difficulty", "EASY").put("count", 3).put("message", "")
        assertEquals(200, friend("/pack", JSONObject().put("peer", me).put("payload", pack)).first)
        assertEquals(200, friend("/note", JSONObject().put("peer", me).put("nick", "小橙").put("audio", sound)).first)
        Remote.sync(c)
        val folder = WakeAudio.recording(c, "rec:x").parentFile!!
        fun voices() = folder.list().orEmpty().filter { it.startsWith("pack-") || (it.startsWith("note-") && it != "note-out.m4a") }.sorted()
        assertEquals("one pack ringtone and one voice note", 2, voices().size)
        // 同步時會清掉沒有人用的舊錄音，但今晚要用的留著
        java.io.File(folder, "note-999999.m4a").writeText("old")
        Remote.sync(c)
        assertEquals(2, voices().size)
        assertFalse("note-999999.m4a" in voices())
        // 只刪錄音：驚喜包還在，鈴聲改成內建的
        Remote.deleteFriendRecordings(c)
        assertEquals(emptyList<String>(), voices())
        assertEquals("duck", Surprises.night(c)!!.packs.single().tone)
        assertFalse(Surprises.night(c)!!.notes.single().voice)
        // 中斷連線：朋友的東西都不留，我的鬧鐘照樣排著
        Surprises.setMaxLevel(c, WakeDifficulty.NORMAL)
        assertTrue(Remote.disconnect(c))
        assertNull(Surprises.night(c))
        assertEquals(WakeDifficulty.NORMAL, Surprises.limits(c).maxDifficulty)
        assertEquals(WakeStatus.SCHEDULED, WakeStore(c).use { it.get(alarm.id)!!.status })
    }

    @Test fun packsSurviveMovingAndCancellingTheAlarm() {
        val me = pairAndAllow()
        val alarm = tonight()
        Remote.sync(c)
        gift(me)
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        Remote.sync(c)
        assertTrue(seenByFriend()!!.getBoolean("iWon"))
        // 重算起床時間（同一個鬧鐘提早 10 分鐘）：抽好的結果還在，朋友看到新的時間
        val earlier = alarm.triggerAt - 10 * 60_000L
        change(alarm.id) { WakeRules.moved(it, earlier, java.util.TimeZone.getDefault()).copy(status = WakeStatus.SCHEDULED) }
        Remote.sync(c)
        assertEquals(earlier, seenByFriend()!!.getLong("at"))
        assertTrue(seenByFriend()!!.getBoolean("iWon"))
        assertEquals("小橙", Surprises.dressForRing(c, stored(alarm.id)).owner)
        // 還沒響就取消：驚喜先留著，朋友看到的也是「先留著」，不是一次沒有結果的紀錄
        WakeScheduler.cancel(c, alarm.id)
        change(alarm.id) { it.copy(status = WakeStatus.CANCELLED, finishedAt = System.currentTimeMillis()) }
        Remote.sync(c)
        Surprises.night(c)!!.let { assertEquals(listOf<Any>(1, false), listOf((it.waiting + it.packs).size, it.closed)) }
        friend("/sync").second.let { r ->
            assertEquals(0, r.getJSONArray("finished").length())
            // 手機裡還有別的鬧鐘時，驚喜會跟著換到那一個；沒有就先留著
            val other = r.getJSONArray("targets").optJSONObject(0)
            if (other == null) assertEquals(1, r.getJSONArray("early").length())
            else assertEquals(listOf<Any>(false, "open"), listOf(other.getBoolean("closed"), other.getString("mine")))
        }
        // 再設一個鬧鐘：可以重抽，抽中了照樣由他叫我
        val again = tonight()
        Remote.sync(c)
        assertEquals(listOf("小橙"), Surprises.preview(c)!!.nicks)
        assertEquals(listOf<Any>(false, "open"), seenByFriend()!!.let { listOf(it.getBoolean("closed"), it.getString("mine")) })
        assertTrue(Surprises.spin(c)!!.closed)
        Remote.sync(c)
        assertTrue(seenByFriend()!!.getBoolean("iWon"))
        assertEquals("小橙", Surprises.dressForRing(c, stored(again.id)).owner)
    }

    @Test fun aBlockedFriendCannotRingEvenAfterTheDraw() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me, "起來吃早餐")
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        assertEquals("小橙", Surprises.dressForRing(c, stored(alarm.id)).owner)
        Remote.permission(c, Remote.friends(c).single().id, allowed = false, blocked = true)
        val rung = Surprises.dressForRing(c, stored(alarm.id))
        assertEquals(listOf("", "gentle", ""), listOf(rung.owner, rung.tone, rung.message))
        assertEquals(emptyList<Pack>(), Surprises.night(c)!!.packs)
        assertNull("he can no longer see when I get up", seenByFriend())
    }

    /** 沒網路時封鎖和關掉統計分享：連上網的第一件事就是補送，伺服器上舊的狀態不會把它蓋回去 */
    @Test fun whatIDecidedOfflineReachesTheServerLater() {
        val me = pairAndAllow()
        val his = Remote.friends(c).single().id
        tonight()
        Remote.shareStats(c, his, true)
        gift(me, "起來吃早餐")
        Remote.sync(c)
        assertNotNull(seenByFriend())
        offline {
            assertFalse("還沒告訴伺服器", Remote.shareStats(c, his, false))
            assertFalse(Remote.permission(c, his, allowed = false, blocked = true))
            assertEquals(listOf(false, true, false), Remote.friends(c).single().let { listOf(it.iAllow, it.iBlock, it.iShare) })
        }
        assertNotNull("伺服器還不知道", seenByFriend())
        Remote.sync(c)
        assertNull("連上之後他就看不到了", seenByFriend())
        assertEquals(listOf(false, true, false), Remote.friends(c).single().let { listOf(it.iAllow, it.iBlock, it.iShare) })
        assertEquals("他的驚喜包也刪掉了", 0, friend("/sync").second.getJSONArray("early").length())
        // 補送過就結束：之後在別的地方解除，不會又被舊的蓋掉
        assertTrue(Remote.permission(c, his, allowed = true, blocked = false))
        Remote.sync(c)
        assertEquals(listOf(true, false), Remote.friends(c).single().let { listOf(it.iAllow, it.iBlock) })
    }

    private fun friendVoices() = WakeAudio.recording(c, "rec:x").parentFile!!.list().orEmpty().filter { it.startsWith("pack-") || (it.startsWith("note-") && it != "note-out.m4a") }

    /** 移除好友：兩邊的名單馬上都沒有對方，誰也讀不到、寫不到對方的。還沒響的驚喜包取消，就算抽中的是他；我自己的鬧鐘照樣排著，用我自己選的響 */
    @Test fun removingAFriendEndsItForBothAndMyAlarmStillRings() {
        val me = pairAndAllow()
        val his = Remote.friends(c).single().id
        val alarm = tonight()
        // 他也讓我叫，我們都放了一包給對方
        val peer = JSONObject().put("peer", me)
        assertEquals(200, friend("/permission", JSONObject().put("peer", me).put("allowed", true).put("blocked", false)).first)
        assertEquals(200, friend("/target", JSONObject().put("at", alarm.triggerAt + 3_600_000L).put("wall", "").put("tz", "Asia/Taipei").put("ready", true)).first)
        Remote.sync(c)
        Surprises.sendPack(c, Remote.friends(c).single(), Pack("x", "me", "我", "我", "duck", message = "換我叫你"), false)
        gift(me, "起來吃早餐", ByteArray(1500) { 1 })
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        Remote.sync(c)
        assertEquals("小橙", Surprises.dressForRing(c, stored(alarm.id)).owner)
        assertEquals("他收到我的了", 1, friend("/sync").second.getJSONArray("packs").length())

        assertTrue(Remote.unfriend(c, his))

        friend("/sync").second.let { r -> for (what in listOf("friends", "targets", "finished", "early", "packs", "notes")) assertEquals("他那邊的 $what", 0, r.getJSONArray(what).length()) }
        assertEquals(403, friend("/pack", JSONObject(peer.toString()).put("payload", JSONObject().put("nick", "小橙").put("tone", "duck").put("kind", "MATH").put("difficulty", "EASY").put("count", 3).put("message", ""))).first)
        assertEquals(403, friend("/note", JSONObject(peer.toString()).put("nick", "小橙").put("text", "快起床")).first)
        assertEquals(emptyList<String>(), Remote.friends(c).map { it.name } + Surprises.targets(c).map { it.owner } + friendVoices())
        assertNull("我放給他的那一包也不留", Surprises.myPack(c, his))
        assertEquals(listOf("", "gentle", ""), Surprises.dressForRing(c, stored(alarm.id)).let { listOf(it.owner, it.tone, it.message) })
        assertEquals(WakeStatus.SCHEDULED, stored(alarm.id).status)
        assertEquals("手機的鬧鐘還排在原來的時間", alarm.triggerAt, c.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime)
    }

    /** 他移除我：我的手機下一次連線，他的就不會響了。那之前一直沒有網路的話，已經收到手機裡的還是會響一次（沒辦法遠端叫一支沒連線的手機刪東西） */
    @Test fun whenMyFriendRemovesMeHisSurpriseIsCancelledAtTheNextSync() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me, audio = ByteArray(1500) { 1 })
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        offline {
            assertEquals(200, friend("/unfriend", JSONObject().put("peer", me)).first)
            assertEquals("沒有網路就還不知道，照抽到的響", "小橙", Surprises.dressForRing(c, stored(alarm.id)).owner)
        }
        Remote.sync(c)
        assertEquals(emptyList<String>(), Remote.friends(c).map { it.name } + friendVoices())
        assertEquals(listOf("", "gentle"), Surprises.dressForRing(c, stored(alarm.id)).let { listOf(it.owner, it.tone) })
    }

    /** 沒有網路時移除：這支手機馬上算數，連上網的第一件事就是告訴伺服器 */
    @Test fun removingAFriendOfflineReachesTheServerLater() {
        val me = pairAndAllow()
        val his = Remote.friends(c).single().id
        val alarm = tonight()
        gift(me)
        Remote.sync(c)
        offline {
            Remote.shareStats(c, his, true)
            assertFalse("還沒告訴伺服器", Remote.unfriend(c, his))
            assertEquals(0, Remote.friends(c).size)
            assertEquals("", Surprises.dressForRing(c, stored(alarm.id)).owner)
        }
        assertNotNull("伺服器還不知道", seenByFriend())
        Remote.sync(c)
        assertEquals(0, friend("/sync").second.getJSONArray("friends").length())
        Remote.sync(c)
        assertEquals(0, Remote.friends(c).size)
    }

    /** 我們剛好都移除了對方：連上以後就是不在名單上了，不用跳出「已經不是好友了」 */
    @Test fun whenWeBothRemoveEachOtherNothingIsSaid() {
        val me = pairAndAllow()
        val his = Remote.friends(c).single().id
        offline { Remote.permission(c, his, allowed = false, blocked = false); Remote.unfriend(c, his) }
        assertEquals(200, friend("/unfriend", JSONObject().put("peer", me)).first)
        Remote.sync(c)
        assertEquals(0, Remote.friends(c).size)
    }

    /** 沒有網路時移除了他，後來又交換配對碼加回來：不能等一下又被移除；之前的同意不算，要重新按 */
    @Test fun someoneAddedBackAfterAnOfflineRemovalStays() {
        pairAndAllow()
        val his = Remote.friends(c).single().id
        offline { Remote.unfriend(c, his) }
        Remote.pair(c, friend("/code", JSONObject()).second.getString("code"))
        repeat(2) { Remote.sync(c) }
        assertEquals(listOf(his to false), Remote.friends(c).map { it.id to it.iAllow })
    }

    /** 我沒有網路時按了「讓他叫醒我」，那時他已經移除我了：不能又變回好友。說清楚為什麼，名單也馬上對 */
    @Test fun aYesThatArrivesAfterHeRemovedMeDoesNotBringHimBack() {
        val me = pairAndAllow()
        val his = Remote.friends(c).single().id
        offline { assertFalse(Remote.permission(c, his, allowed = true, blocked = false)) }
        assertEquals(200, friend("/unfriend", JSONObject().put("peer", me)).first)
        val why = runCatching { Remote.sync(c) }.exceptionOrNull()
        assertTrue("說的是「$why」", why is Refused && "不是好友" in why.message.orEmpty())
        assertEquals(0, Remote.friends(c).size)
        assertEquals(0, friend("/sync").second.getJSONArray("friends").length())
        Remote.sync(c)   // 說過一次就好，不會每次都說
    }

    @Test fun aLaterRecordingDoesNotReplaceTheOneChosenForTonight() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me, audio = ByteArray(1500) { 1 })
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        Remote.sync(c)
        gift(me, audio = ByteArray(1800) { 2 })        // 抽完才送來的：留到下一次
        Remote.sync(c)
        assertEquals(1, Surprises.night(c)!!.waiting.size)
        val tone = Surprises.dressForRing(c, stored(alarm.id)).tone
        assertEquals(1500L, WakeAudio.recording(c, tone).length())
        assertEquals(1800L, WakeAudio.recording(c, Surprises.night(c)!!.waiting.single().tone).length())
    }

    @Test fun thePhoneDrawsByItselfWithoutTheNetwork() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me)
        Remote.sync(c)
        assertFalse(Surprises.night(c)!!.closed)
        // 離響鈴剩不到 30 分鐘，這時手機沒有網路，定時的同步來了
        val soon = System.currentTimeMillis() + 20 * 60_000L
        change(alarm.id) { WakeRules.moved(it, soon, java.util.TimeZone.getDefault()).copy(status = WakeStatus.SCHEDULED) }
        offline {
            c.sendBroadcast(android.content.Intent(c, com.example.myapplicationproject.remote.SyncReceiver::class.java))
            val end = System.currentTimeMillis() + 8000
            while (System.currentTimeMillis() < end && Surprises.night(c)?.closed != true) Thread.sleep(100)
            val night = Surprises.night(c)!!
            assertTrue(night.closed && night.auto)
            assertEquals(soon, night.wakeAt)
            assertEquals("小橙", Surprises.preview(c)!!.winnerNick)
        }
        // 連上網路後朋友也看得到結果
        Remote.sync(c)
        assertTrue(seenByFriend()!!.getBoolean("iWon"))
    }

    @Test fun aFriendsPackReallyRingsAndTomorrowIsMineAgain() {
        val me = pairAndAllow()
        val alarm = tonight(repeat = WakeRepeat.DAILY, message = "我寫給自己的")
        Remote.sync(c)
        gift(me, "起來吃早餐")
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        // 不等三個小時：把同一個鬧鐘移到幾秒後，讓手機的鬧鐘系統真的叫它響
        val soon = System.currentTimeMillis() + 5000
        change(alarm.id) { WakeRules.moved(it, soon, java.util.TimeZone.getDefault()).copy(status = WakeStatus.SCHEDULED) }
        Remote.sync(c)
        assertTrue(WakeScheduler.schedule(c, stored(alarm.id)))
        Screen().use { screen ->
            screen.until("響起來", 20_000) { stored(alarm.id).startedAt > 0 }
            stored(alarm.id).let { assertEquals("響的是朋友準備的", listOf("小橙", "duck", "起來吃早餐"), listOf(it.owner, it.tone, it.message)) }
            // 還在響，明天的就已經排好，而且是我自己的設定
            screen.until("排好明天的") { family().size == 2 }
            val tomorrow = stored(family().single { it != alarm.id })
            val mine = listOf("", "gentle", "我寫給自己的", WakeStatus.SCHEDULED)
            assertEquals(mine, listOf(tomorrow.owner, tomorrow.tone, tomorrow.message, tomorrow.status))
            // 一題一題答對才停
            screen.open(WakeRingFragment.newInstance(alarm.id))
            repeat(3) { round ->
                screen.until("第 ${round + 1} 題") { stored(alarm.id).round == round && screen.shows(WakeRules.math(stored(alarm.id)).text) }
                screen.onMain { screen.activity.findViewById<android.widget.EditText>(R.id.wakeAnswer).setText(WakeRules.math(stored(alarm.id)).answer.toString()) }
                screen.tap("送出")
            }
            screen.until("玩完就停") { stored(alarm.id).status == WakeStatus.COMPLETED && !WakeService.running }
            // 明天那一次輪到要響時，也不會又放朋友這份
            assertEquals(mine, Surprises.dressForRing(c, stored(tomorrow.id)).let { listOf(it.owner, it.tone, it.message, it.status) })
        }
        Remote.sync(c)
        val seen = friend("/sync").second.let { it.getJSONArray("finished").optJSONObject(0) ?: it.getJSONArray("targets").getJSONObject(0) }
        assertEquals("朋友看到我起床了", "done", seen.getString("result"))
    }

    /** 這個鬧鐘真的響一次，我按「再睡 5 分鐘」 */
    private fun snooze(alarm: WakeAlarm) {
        val soon = System.currentTimeMillis() + 3000
        change(alarm.id) { WakeRules.moved(it, soon, java.util.TimeZone.getDefault(), buffer = 15).copy(status = WakeStatus.SCHEDULED) }
        Remote.sync(c)
        assertTrue(WakeScheduler.schedule(c, stored(alarm.id)))
        until("響起來") { stored(alarm.id).startedAt > 0 && ringing() }
        c.startService(android.content.Intent(c, WakeService::class.java).setAction("SNOOZE").putExtra("id", alarm.id))
        until("貪睡") { stored(alarm.id).let { it.snoozed == 1 && it.status == WakeStatus.SCHEDULED } && !WakeService.running }
    }
    /** 今晚的鬧鐘響了、我按「再睡 5 分鐘」，朋友趁這時候傳了 notes（文字 to 貼圖），然後馬上再響 */
    private fun snoozeThenRingWith(vararg notes: Pair<String, String>): WakeAlarm {
        val me = pairAndAllow()
        val alarm = tonight()
        Remote.sync(c)
        snooze(alarm)
        for ((text, sticker) in notes) assertEquals(200, friend("/note", JSONObject().put("peer", me).put("nick", "小橙").put("text", text).put("sticker", sticker)).first)
        Remote.sync(c)
        // 不等五分鐘
        change(alarm.id) { it.copy(triggerAt = System.currentTimeMillis() + 2000) }
        assertTrue(WakeScheduler.schedule(c, stored(alarm.id)))
        until("再響") { stored(alarm.id).let { it.status == WakeStatus.RINGING && it.startedAt > 0 } }
        return alarm
    }
    private fun until(what: String, timeout: Long = 20_000, done: () -> Boolean) {
        val end = System.currentTimeMillis() + timeout
        while (!done()) { assertTrue("等不到：$what", System.currentTimeMillis() < end); Thread.sleep(100) }
    }
    private fun sounding(type: Int) = c.getSystemService(android.media.AudioManager::class.java).activePlaybackConfigurations
        .any { it.audioAttributes.usage == android.media.AudioAttributes.USAGE_ALARM && it.audioAttributes.contentType == type }
    /** 真的在放鈴聲（念留言的聲音不算） */
    private fun ringing() = sounding(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
    /** 手機正在把留言念出來 */
    private fun reading() = sounding(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)

    @Test fun everyNoteSentWhileISnoozeIsToldAndThenItRings() {
        val alarm = snoozeThenRingWith("快起來" to "", "" to "⏰", "要遲到了" to "🔥")
        until("三則都寫在響鈴頁") { stored(alarm.id).said == "小橙：快起來\n小橙：⏰\n小橙：🔥 要遲到了" }
        until("說完就開始響", 40_000) { ringing() }
        assertEquals(WakeStatus.RINGING, stored(alarm.id).status)
    }

    /** 貪睡時手機沒有網路，起床後才收到留言：今天的「拆禮物」看得到，明天不會再念一次 */
    @Test fun aNoteThatArrivesAfterIWokeUpIsInTodaysGift() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me, "起來吃早餐")
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        Remote.sync(c)
        assertEquals(200, friend("/note", JSONObject().put("peer", me).put("nick", "小橙").put("text", "快起來")).first)
        // 手機還沒連上網路就玩完了
        WakeScheduler.cancel(c, alarm.id)
        change(alarm.id) { Surprises.dressForRing(c, it).copy(status = WakeStatus.COMPLETED, startedAt = alarm.triggerAt, finishedAt = System.currentTimeMillis()) }
        Remote.sync(c)
        assertEquals(listOf("快起來"), Surprises.reveal(c, stored(alarm.id))!!.notes.map { it.text })
        tonight()
        Remote.sync(c)
        assertEquals("下一次還沒有人留言", 0, Surprises.preview(c)!!.messages)
        assertEquals("今天的還在", 1, Surprises.reveal(c, stored(alarm.id))!!.notes.size)
    }

    @Test fun stoppingWhileANoteIsBeingReadStopsAtOnce() {
        val alarm = snoozeThenRingWith("快點起床，今天不能遲到。".repeat(12) to "", "還有一句".repeat(20) to "")
        until("寫在響鈴頁") { stored(alarm.id).said.startsWith("小橙：快點起床") }
        until("開始念") { reading() }
        c.startService(android.content.Intent(c, WakeService::class.java).setAction("EMERGENCY").putExtra("id", alarm.id))
        until("整個停下來，不會把剩下的念完", 3_000) { !WakeService.running }
        assertEquals(WakeStatus.EMERGENCY, stored(alarm.id).status)
    }

    /** 關掉「貪睡後念出朋友的留言」：字還是看得到，但不念，直接開始響 */
    @Test fun withReadingOffANoteIsShownButNotRead() {
        Surprises.setReadAloud(c, false)
        var read = false
        val alarm = snoozeThenRingWith("快點起床，今天不能遲到。".repeat(6) to "")
        until("寫在響鈴頁，接著就響") { read = read || reading(); stored(alarm.id).said.startsWith("小橙：快點起床") && ringing() }
        assertFalse("關掉了還是念出來", read)
    }

    /** 「貪睡時告訴參加的朋友」關著，他就不知道我貪睡；打開才會告訴他 */
    @Test fun theFriendHearsAboutMySnoozeOnlyIfIShareIt() {
        val me = pairAndAllow()
        val alarm = tonight()
        gift(me)
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        Surprises.setShareSnooze(c, false)
        snooze(alarm)
        Remote.sync(c)
        assertEquals("關掉了還是告訴他", 0, seenByFriend()!!.getInt("snoozed"))
        Surprises.setShareSnooze(c, true)
        Remote.sync(c)
        assertEquals(1, seenByFriend()!!.getInt("snoozed"))
    }

    /** 昨天沒有朋友參加，我自己貪睡過一次。今天參加的朋友不能收到「貪睡了 1 次」 */
    @Test fun yesterdaysSnoozeIsNotToldToTodaysFriend() {
        val me = pairAndAllow()
        val yesterday = tonight()
        snooze(yesterday)
        Remote.sync(c)
        wakeUp(yesterday.id)
        tonight()
        Remote.sync(c)
        gift(me)
        Remote.sync(c)
        assertTrue(Surprises.spin(c)!!.closed)
        Remote.sync(c)
        assertEquals(0, seenByFriend()!!.getInt("snoozed"))
    }

    /** 我還沒設起床時間，朋友先放好驚喜包、按「提醒他設定」：通知只說有人準備了，不說內容，也不會幫我填時間。我設好了，那一包就跟上 */
    @Test fun aFriendCanRemindMeToSetATimeButTheTimeIsMine() {
        val me = pairAndAllow()
        assumeTrue("手機裡沒有別的鬧鐘才試得出來", Surprises.target(c, WakeStore(c).use { it.list() }, System.currentTimeMillis()) == null)
        val shade = c.getSystemService(android.app.NotificationManager::class.java)
        shade.cancelAll()
        val alarms = WakeStore(c).use { it.list().size }
        val pack = JSONObject().put("nick", "小橙").put("tone", "duck").put("kind", "MATH").put("difficulty", "EASY").put("count", 3).put("message", "起來吃早餐")
        assertEquals(200, friend("/pack", JSONObject().put("peer", me).put("payload", pack).put("remind", true)).first)
        Remote.sync(c)
        // 一疊裡帶頭的那一則（組長）平常看不見，不算
        fun told() = shade.activeNotifications.filter { it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }.map { n -> n.notification.extras.let { "${it.getCharSequence("android.title")}／${it.getCharSequence("android.text")}" } }
        until("提醒我設時間") { told().any { "設定起床時間" in it } }
        until("上一個測試的響鈴通知收完") { told().size == 1 }
        assertEquals(listOf("測試朋友 幫你準備了驚喜包／設定起床時間就能收到"), told())
        assertEquals("朋友不能代填時間", alarms, WakeStore(c).use { it.list().size })
        assertNull("沒有時間就沒有可以看的", seenByFriend())
        tonight()
        Remote.sync(c)
        assertEquals("我設好了，那一包就跟上", listOf("小橙"), Surprises.preview(c)!!.nicks)
        until("「設定起床時間就能收到」過時了，要收掉") { told().none { "設定起床時間" in it } }
        assertEquals("open", seenByFriend()!!.getString("mine"))
    }

    @Test fun packWakesMeAndMyReplyReachesTheFriendWhoCannotSetTheTime() {
        val me = pairAndAllow()
        // 先在同一個時間設過一個又取消（重算起床時間時很常見），不能影響今晚真正的那一個
        val dropped = tonight()
        WakeScheduler.cancel(c, dropped.id)
        WakeStore(c).use { s -> s.change(dropped.id) { it.copy(status = WakeStatus.CANCELLED, finishedAt = System.currentTimeMillis()) } }
        val alarm = tonight(dropped.triggerAt)
        val at = alarm.triggerAt
        assertEquals(dropped.firstAt, alarm.firstAt)
        Remote.sync(c)
        assertEquals(at, friend("/sync").second.getJSONArray("targets").getJSONObject(0).getLong("at"))

        // 朋友想直接幫我設幾點響：伺服器拒絕，我的手機也不會多出鬧鐘
        val count = WakeStore(c).use { it.list().size }
        val forced = friend("/wake", JSONObject().put("peer", me).put("id", "forced-1").put("payload", JSONObject().put("triggerAt", at - 3_600_000L).put("name", "提早叫你")))
        assertEquals(if (Cloud.speaks(base)) 404 else 410, forced.first)
        // 正式的伺服器沒有「幫他設時間」這條路。他拿自己的通行證，直接去改資料庫裡我的時間，也要被擋下來
        if (Cloud.speaks(base)) {
            val his = c.getSharedPreferences("test-friend", 0)
            val place = "${base.removePrefix(Cloud.PREFIX)}/box/${his.getString("id", "")}/view/$me/target/at.json?auth=${his.getString("token", "")}"
            val said = Remote.http(place, "PUT", mapOf("Content-Type" to "application/json"), "${at - 3_600_000L}".toByteArray())
            assertTrue("要說不行：${said.code}", said.code == 401 && "Permission denied" in said.text)
            assertEquals(at, seenByFriend()!!.getLong("at"))
        }
        Remote.sync(c)
        assertEquals(count, WakeStore(c).use { it.list().size })
        assertEquals(at, WakeStore(c).use { it.get(alarm.id)!!.triggerAt })

        // 朋友放驚喜包 → 收到 → 我轉轉盤
        val pack = JSONObject().put("nick", "小橙").put("tone", "duck").put("kind", "MATH").put("difficulty", "EASY").put("count", 3).put("message", "起來吃早餐")
        assertEquals(200, friend("/pack", JSONObject().put("peer", me).put("payload", pack)).first)
        Remote.sync(c)
        assertEquals(1, Surprises.night(c)!!.packs.size)
        // 手機收下了：朋友看得到「對方手機已準備好」，內容也不再留在伺服器上（拿我自己的通行證去看）
        assertTrue("朋友還在「等待對方手機收到」", seenByFriend()!!.getBoolean("ready"))
        if (Cloud.speaks(base)) assertEquals("內容還留在伺服器", "null",
            Remote.http("${base.removePrefix(Cloud.PREFIX)}/big/$me.json?auth=${c.getSharedPreferences("cloud", 0).getString("token", "")}", "GET", emptyMap(), null).text.trim())
        assertTrue(Surprises.spin(c)!!.closed)
        // 響鈴前：不管是今晚的還是剛才取消的，都拆不開
        assertNull(Surprises.reveal(c, WakeStore(c).use { it.get(alarm.id)!! }))
        assertNull(Surprises.reveal(c, WakeStore(c).use { it.get(dropped.id)!! }))
        Remote.sync(c)
        assertTrue(friend("/sync").second.getJSONArray("targets").getJSONObject(0).getBoolean("iWon"))

        // 響鈴時換成他的內容；起床後回一句話
        val rung = Surprises.dressForRing(c, WakeStore(c).use { it.get(alarm.id)!! })
        assertEquals("小橙", rung.owner)
        assertEquals("duck", rung.tone)
        WakeScheduler.cancel(c, alarm.id)
        WakeStore(c).use { s -> s.change(alarm.id) { rung.copy(status = WakeStatus.COMPLETED, startedAt = at, finishedAt = System.currentTimeMillis()) } }
        Remote.sync(c)
        fun seen(): JSONObject = friend("/sync").second.let { r ->
            (r.getJSONArray("finished").optJSONObject(0) ?: r.getJSONArray("targets").getJSONObject(0)) }
        assertEquals("done", seen().getString("result"))
        assertEquals("", seen().getString("reply"))
        // 結果送出之後才寫的話，也要送得到：真的在完成頁按按鈕
        assertEquals(1, Surprises.reveal(c, WakeStore(c).use { it.get(alarm.id)!! })!!.packs.size)
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(android.content.Intent(c, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            i.runOnMainSync { activity.openDetailFragment(WakeDetailFragment.newInstance(alarm.id, WakeStore.SELF)) }
            i.waitForIdleSync(); Thread.sleep(1200)
            onView(says("回朋友一句話")).perform(scrollTo(), click())
            onView(says("我起床了，謝謝你！")).inRoot(isDialog()).perform(click())
            val end = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < end && WakeStore(c).use { it.get(alarm.id)!!.reply.isEmpty() }) Thread.sleep(100)
            i.waitForIdleSync(); Thread.sleep(600)
            // 只能寫一次：寫完按鈕就不見了
            onView(says("回朋友一句話")).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist())
        } finally { i.runOnMainSync { activity.finish() } }
        Remote.sync(c)
        assertEquals("我起床了，謝謝你！", seen().getString("reply"))
        assertTrue(WakeStore(c).use { it.get(alarm.id)!!.replySent })
    }
}
