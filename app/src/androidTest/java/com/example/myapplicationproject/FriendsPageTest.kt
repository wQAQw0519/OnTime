package com.example.myapplicationproject

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.wake.FriendFragment
import com.example.myapplicationproject.wake.FriendsFragment
import com.example.myapplicationproject.wake.Night
import com.example.myapplicationproject.wake.Note
import com.example.myapplicationproject.wake.Pack
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeEditorFragment
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/** 朋友服務還沒開通時的「朋友」頁：照實說，不叫一般人填伺服器網址。 */
@RunWith(AndroidJUnit4::class)
class FriendsPageTest {
    private var borrowed: Borrowed? = null
    private lateinit var screen: Screen

    @Before fun open() {
        assumeTrue("這一版已經內建朋友服務", BuildConfig.RELAY_URL.isEmpty())
        borrowed = Borrowed(InstrumentationRegistry.getInstrumentation().targetContext, "remote", "surprise")
        screen = Screen()
        screen.onMain { screen.activity.showFriendsTab() }
    }
    @After fun close() { borrowed?.let { screen.close(); it.giveBack() } }

    @Test fun beforeTheServiceOpensThePageSaysSoAndAsksForNothing() {
        screen.waitFor("朋友功能還沒開通")
        listOf("伺服器", "先取個名字", "開始使用").forEach { assertFalse("不該出現「$it」", screen.shows(it)) }
    }

    @Test fun aTesterCanStillTypeAnAddress() {
        screen.waitFor("朋友功能還沒開通")
        screen.hold("朋友功能還沒開通")
        screen.waitFor("伺服器網址（測試用）")
        assertTrue(screen.shows("開始使用"))
    }

    private val zone get() = TimeZone.getDefault()
    private fun friend(id: String, name: String) = JSONObject().put("id", id).put("name", name).put("iAllow", true).put("iBlock", false).put("allowsMe", true).put("tz", zone.id)
    /** 連過線、有兩位好友，小安三天後起床；現在沒有網路 */
    private fun offlineWithTwoFriends(at: Long, friends: List<JSONObject> = listOf(friend("a", "小安"), friend("b", "阿德"))) {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        Remote.prefs(c).edit().putString("url", "http://127.0.0.1:9").putString("id", "me").putString("name", "我").putString("token", "t")
            .putString("friends", JSONArray(friends).toString()).commit()
        c.getSharedPreferences("surprise", 0).edit().putString("targets", """[{"owner":"a","at":$at,"wall":"","tz":"${zone.id}"}]""").commit()
        screen.open(FriendsFragment())
    }

    /** 勿擾時段裡，朋友的消息照樣留在通知列，但不出聲、不震動 */
    @Test fun friendsNewsMakesNoSoundInQuietHours() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val shade = c.getSystemService(android.app.NotificationManager::class.java)
        val minute = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }
        fun news(id: Int, quiet: Boolean): android.app.NotificationChannel {
            Surprises.setQuiet(c, quiet, (minute + 1380) % 1440, (minute + 60) % 1440)   // 前後各一小時
            Remote.notify(c, id, "小橙抽完了", "今日鬧鐘主人是阿樂")
            screen.until("收到通知") { shade.activeNotifications.any { it.id == id } }
            return shade.getNotificationChannel(shade.activeNotifications.single { it.id == id }.notification.channelId)
        }
        try {
            news(4998, false).let { assertTrue("平常會出聲", it.importance >= android.app.NotificationManager.IMPORTANCE_DEFAULT && it.sound != null) }
            news(4999, true).let { assertEquals(Triple(android.app.NotificationManager.IMPORTANCE_LOW, null, false), Triple(it.importance, it.sound, it.shouldVibrate())) }
        } finally { shade.cancel(4998); shade.cancel(4999) }
    }

    /** 朋友半夜放驚喜包、國外的朋友早上起床，都不能把睡著的人「叮」醒：鬧鐘 9 小時內就要響、螢幕又關著，就只留在通知列（R-167） */
    @Test fun friendsNewsMakesNoSoundWhileISleep() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val shade = c.getSystemService(android.app.NotificationManager::class.java)
        fun loud(id: Int, hours: Int?): Boolean {
            val at = System.currentTimeMillis() + (hours ?: 0) * 3_600_000L
            Surprises.mark(c, if (hours == null) null else WakeAlarm("asleep", WakeStore.SELF, WakeStore.SELF, at, zone.id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at))
            Remote.notify(c, id, "有新的驚喜包", "1 位朋友幫你準備了驚喜，響鈴時才知道是什麼")
            screen.until("收到通知") { shade.activeNotifications.any { it.id == id } }
            return shade.getNotificationChannel(shade.activeNotifications.single { it.id == id }.notification.channelId).sound != null
        }
        try {
            assertTrue("8 小時後要起床，但螢幕還開著：還沒睡，照樣出聲", loud(4994, 8))
            TestPhone.shell("input keyevent 223")
            screen.until("螢幕關了") { !c.getSystemService(android.os.PowerManager::class.java).isInteractive }
            assertTrue("沒有鬧鐘：照樣出聲", loud(4995, null))
            assertFalse("8 小時後要起床：不出聲", loud(4996, 8))
            assertTrue("10 小時後才要起床：還沒睡", loud(4997, 10))
        } finally { TestPhone.shell("input keyevent 224"); listOf(4994, 4995, 4996, 4997).forEach(shade::cancel) }
    }

    /** 朋友貪睡時只有幾分鐘可以留言：點通知就直接到他那一頁，不用從首頁再找一次。兩位都有消息時，各自到各自的 */
    @Test fun tappingTheNewsOpensThatFriendsPage() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val shade = c.getSystemService(android.app.NotificationManager::class.java)
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        val news = mapOf(4990 to "小安", 4991 to "阿德")
        try {
            Remote.notify(c, 4990, "小安 貪睡了第 1 次", "點這裡留言叫他", friend = "a")
            Remote.notify(c, 4991, "阿德 貪睡了第 1 次", "點這裡留言叫他", friend = "b")
            screen.until("兩則都到了") { shade.activeNotifications.count { it.id in news } == 2 }
            news.forEach { (id, name) ->
                shade.activeNotifications.single { it.id == id }.notification.contentIntent.send()
                screen.waitFor("封鎖$name")
            }
        } finally { news.keys.forEach(shade::cancel) }
    }

    private val shade get() = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.app.NotificationManager::class.java)
    private fun titles() = shade.activeNotifications.mapNotNull { it.notification.extras.getCharSequence("android.title")?.toString() }.toSet()
    /** 我參加了這位朋友的抽籤：他貪睡幾次、起床了沒、回了什麼 */
    private fun round(owner: String, at: Long, snoozed: Int, result: String = "", reply: String = "") = JSONObject().put("owner", owner).put("at", at).put("tz", zone.id)
        .put("closed", true).put("mine", "in").put("ready", true).put("snoozed", snoozed).put("result", result).put("reply", reply)
    /** 就像剛和伺服器同步完。before：他上一次的結果，換了新的一次之後伺服器還會留著。
     *  先停兩秒：改已經有的通知，系統一秒只收五次左右，測試連發太多，多的會被丟掉（U-034）。真的用要幾秒內二十多則才會碰到 */
    private fun learn(vararg rounds: JSONObject, before: JSONObject? = null) {
        Thread.sleep(2_000)
        Surprises.afterSync(InstrumentationRegistry.getInstrumentation().targetContext,
            JSONObject().put("packs", JSONArray()).put("targets", JSONArray(rounds.toList())).put("finished", JSONArray(listOfNotNull(before))), mapOf("a" to "小安", "b" to "阿德"))
    }

    /** 好幾則消息會收成一疊（Android 16 是系統自己收）。直接點那一疊，要到最新那一位的頁面，不是首頁：貪睡時只有幾分鐘可以留言（R-172）。別位朋友的消息還沒看，要留著 */
    @Test fun tappingTheStackOpensTheNewestFriendsPage() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        try {
            Remote.notify(c, 4990, "小安 抽完了", "今日鬧鐘主人是阿德", friend = "a")
            Thread.sleep(1_200)
            Remote.notify(c, 4991, "阿德 貪睡了第 1 次", "點這裡，趁他再響之前留言叫他", friend = "b")
            Thread.sleep(4_500)   // Android 16 發出來 3 秒後才收
            TestPhone.tapInShade("阿德 貪睡了第 1 次")
            screen.waitFor("封鎖阿德")
            Thread.sleep(1_000)
            assertEquals("看過的收掉，別位的留著", setOf("小安 抽完了"), titles())
        } finally { shade.cancelAll() }
    }

    /** 從 App 打開手機的設定頁，沒按返回就去做別的事。之後點朋友的消息，要看到他那一頁；不能還停在設定頁，也不能疊出第二個 OnTime */
    private fun hisNewsAfterLeavingAtPhoneSettings(start: Intent) {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        screen.close(); screen = Screen(start.setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        try {
            screen.open(RingCheckFragment().apply { maker = "Google" })
            screen.tap("檢查 OnTime 的通知設定")
            screen.until("手機的設定頁蓋上來") { screen.onMain { !screen.activity.hasWindowFocus() } }
            Remote.notify(c, 4990, "小安 抽完了", "今日鬧鐘主人是阿德", friend = "a")
            screen.until("收到了") { "小安 抽完了" in titles() }
            TestPhone.tapInShade("小安 抽完了")
            screen.waitFor("封鎖小安")
            screen.until("就是原本那一個 OnTime") { screen.onMain { screen.activity.hasWindowFocus() } }
        } finally { shade.cancelAll() }
    }
    @Test fun hisNewsOpensHisPageAfterLeavingAtPhoneSettings() = hisNewsAfterLeavingAtPhoneSettings(Intent())
    @Test fun hisNewsOpensHisPageAfterLeavingAtPhoneSettingsWhenOpenedByTheIcon() =
        hisNewsAfterLeavingAtPhoneSettings(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))

    /** 開著視窗時點了別位朋友的通知：視窗是在問原本那一頁的事，頁面換了就一起收掉，留著的話一回答就閃退 */
    @Test fun openingAnotherFriendsNewsPutsTheOpenQuestionAway() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        try {
            screen.open(FriendFragment.newInstance("a"))
            screen.tap("封鎖小安"); screen.waitFor("封鎖小安？")
            Remote.notify(c, 4991, "阿德 貪睡了第 1 次", "點這裡，趁他再響之前留言叫他", friend = "b")
            screen.until("收到了") { "阿德 貪睡了第 1 次" in titles() }
            TestPhone.tapInShade("阿德 貪睡了第 1 次")
            screen.waitFor("封鎖阿德")
            screen.until("問小安的視窗收掉了") { !screen.shows("封鎖小安？") }
        } finally { shade.cancelAll() }
    }

    /** 把最後一則滑掉，通知欄裡就不能再冒出別的 */
    @Test fun swipingTheLastNewsAwayLeavesNothing() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        try {
            Remote.notify(c, 4990, "小安 抽完了", "今日鬧鐘主人是阿德", friend = "a")
            screen.until("收到了") { "小安 抽完了" in titles() }
            TestPhone.swipeAway("小安 抽完了") { shade.activeNotifications.none { it.id == 4990 } }
            screen.until("一則都不剩") { titles().isEmpty() }
        } finally { shade.cancelAll() }
    }

    /** 打開他的頁面就是看過了：他的消息收掉，別人的還在，那一疊也改成帶到還沒看的那一位。都看完，通知欄裡一則都不剩 */
    @Test fun openingHisPageClearsHisNews() {
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        val at = System.currentTimeMillis() - 60_000
        try {
            learn(round("a", at, 1), round("b", at, 1))
            screen.until("兩則都到了") { titles() == setOf("小安 貪睡了第 1 次", "阿德 貪睡了第 1 次") }
            Thread.sleep(1_000)   // 理由同 learn：打開頁面會改組長那一則
            screen.open(FriendFragment.newInstance("b"))
            screen.until("只剩小安的") { titles() == setOf("小安 貪睡了第 1 次") }
            screen.open(FriendFragment.newInstance("a"))
            screen.until("一則都不剩") { titles().isEmpty() }
        } finally { shade.cancelAll() }
    }

    /** 昨天和今天他都起床了、也都回了一句話：每一件只說一次，不能每次同步都再叮一次（伺服器會同時留著這一次和上一次的結果） */
    @Test fun eachMorningIsToldOnce() {
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        val today = System.currentTimeMillis() - 60_000; val yesterday = today - 86_400_000
        fun again(what: String, sync: () -> Unit) { shade.cancelAll(); Thread.sleep(300); sync(); Thread.sleep(500); assertEquals("又說了一次：$what", emptySet<String>(), titles()) }
        try {
            learn(round("a", yesterday, 0, "done"))
            screen.until("昨天起床了") { titles() == setOf("小安 起床了！") }
            learn(round("a", yesterday, 0, "done", "早安"))
            screen.until("昨天回了一句話") { titles() == setOf("小安 起床後回你們一句話") }
            shade.cancelAll()
            val before = round("a", yesterday, 0, "done", "早安")
            learn(round("a", today, 0, "done"), before = before)
            screen.until("今天起床了") { titles() == setOf("小安 起床了！") }
            again("今天起床了") { learn(round("a", today, 0, "done"), before = before) }
            learn(round("a", today, 0, "done", "謝謝"), before = before)
            screen.until("今天回了一句話") { titles() == setOf("小安 起床後回你們一句話") }
            again("今天回了一句話") { learn(round("a", today, 0, "done", "謝謝"), before = before) }
        } finally { shade.cancelAll() }
    }

    /** 中斷連線了：朋友的消息都過時了，整疊收掉 */
    @Test fun leavingClearsEveryFriendsNews() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        try {
            Remote.notify(c, 4990, "小安 起床了！", "點這裡看看", friend = "a"); Remote.notify(c, 4991, "阿德 起床了！", "點這裡看看", friend = "b")
            screen.until("兩則都到了") { titles() == setOf("小安 起床了！", "阿德 起床了！") }
            Remote.disconnect(c)
            screen.until("一則都不剩") { titles().isEmpty() }
        } finally { shade.cancelAll() }
    }

    /** 朋友請我設定時間：設好了，「設定起床時間就能收到」就過時了 */
    @Test fun theReminderToSetATimeGoesAwayOnceIHaveOne() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        fun noAlarm() = WakeStore(c).use { s -> s.list().filter { it.status !in WakeRules.terminals }.forEach { a -> s.change(a.id) { it.copy(status = WakeStatus.CANCELLED) } } }
        fun packs(vararg who: String) = Surprises.afterSync(c, JSONObject().put("packs", JSONArray(who.map { JSONObject().put("from", it).put("ver", 1).put("remind", true)
            .put("payload", JSONObject().put("nick", it).put("tone", "gentle").put("kind", "MATH").put("difficulty", "EASY").put("count", 2)) })), mapOf("a" to "小安", "b" to "阿德"))
        try {
            noAlarm()
            packs("a", "b")
            screen.until("說是誰") { titles() == setOf("小安、阿德 幫你準備了驚喜包") }
            val at = System.currentTimeMillis() + 3 * 3_600_000L
            WakeStore(c).use { it.insert(WakeAlarm("remind-me", WakeStore.SELF, WakeStore.SELF, at, zone.id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)) }
            packs()
            screen.until("設好了就收掉") { titles().none { "幫你準備了驚喜包" in it } }
        } finally { noAlarm(); shade.cancelAll() }
    }

    /** 沒有東西要收的時候，不要一直重貼那一疊：好友頁每 10 秒同步一次 */
    @Test fun theStackIsLeftAloneWhenNothingChanged() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        shade.cancelAll()
        fun leader() = shade.activeNotifications.firstOrNull { it.id == 4100 }?.postTime
        try {
            Remote.notify(c, 4990, "小安 起床了！", "點這裡看看", friend = "a")
            screen.until("收到了") { leader() != null }
            val before = leader(); Thread.sleep(1_100)
            Remote.forget(c, 4991); Thread.sleep(500)
            assertEquals(before, leader())
        } finally { shade.cancelAll() }
    }

    /** 「響鈴時才知道是什麼」：響了就不用再留著（R-173） */
    @Test fun theNewsAboutNewPacksGoesAwayWhenItRings() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val at = System.currentTimeMillis() + 60_000
        val alarm = WakeAlarm("pack-news", WakeStore.SELF, WakeStore.SELF, at, zone.id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)
        WakeStore(c).use { it.insert(alarm) }
        giftFor(c, alarm)
        shade.cancelAll()
        try {
            Remote.notify(c, 4101, "有新的驚喜包", "1 位朋友幫你準備了驚喜，響鈴時才知道是什麼")
            screen.until("收到了") { "有新的驚喜包" in titles() }
            assertEquals("小橙", Surprises.dressForRing(c, alarm).owner)
            screen.until("收掉了") { titles().isEmpty() }
        } finally { shade.cancelAll() }
    }

    /** 名單照手機裡存的走：同步完、剛放好驚喜包，兩三秒內就要寫對，不用等下一次連線（R-171） */
    @Test fun theListFollowsWhatThePhoneKnows() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val at = System.currentTimeMillis() + 86_400_000L
        offlineWithTwoFriends(at)
        screen.waitFor("還沒放驚喜包")
        Thread.sleep(1_000)
        c.getSharedPreferences("surprise", 0).edit().putString("targets", """[{"owner":"a","at":$at,"wall":"","tz":"${zone.id}","mine":"open"}]""").commit()
        screen.until("「等待對方手機收到」", 4_000) { screen.shows("等待對方手機收到") }
    }

    /** 通知還留著，那位朋友卻已經中斷連線了：點了不能閃退，要說他怎麼不見了 */
    @Test fun oldNewsAboutSomeoneWhoLeftIsHarmless() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val shade = c.getSystemService(android.app.NotificationManager::class.java)
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        try {
            Remote.notify(c, 4992, "阿花 起床了！", "點這裡看看", friend = "gone")
            screen.until("通知到了") { shade.activeNotifications.any { it.id == 4992 } }
            shade.activeNotifications.single { it.id == 4992 }.notification.contentIntent.send()
            screen.waitFor("他已經不在你的好友名單裡")
            assertTrue("不能只說他中斷連線：也可能是他移除了我", screen.shows("移除"))
        } finally { shade.cancel(4992) }
    }

    /** 我在準備驚喜包，他剛好中斷連線：按返回不能閃退，要說他怎麼不見了；再按一次回到好友名單 */
    @Test fun whenMyFriendLeavesWhileIPrepareAPackItSaysSo() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        screen.open(FriendFragment.newInstance("a"))
        screen.tap("幫他準備驚喜包"); screen.waitFor("‹ 返回")
        Remote.prefs(c).edit().putString("friends", JSONArray(listOf(friend("b", "阿德"))).toString()).commit()
        screen.onMain { screen.activity.goBack() }
        screen.waitFor("他已經不在你的好友名單裡")
        screen.onMain { screen.activity.goBack() }
        screen.waitFor("阿德")
    }

    /** 他起床了，「趁他再響之前留言」那一則就收掉；手機剛好沒網路、起床以後才一次收到的，也不用再說他貪睡 */
    @Test fun theSnoozeNewsGoesAwayOnceMyFriendIsUp() {
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        val now = System.currentTimeMillis()
        shade.cancelAll()
        try {
            learn(round("a", now - 60_000, 1))
            screen.until("說他貪睡了") { titles() == setOf("小安 貪睡了第 1 次") }
            learn(round("a", now - 60_000, 1, "done"))
            screen.until("說他起床了，貪睡那一則收掉") { titles() == setOf("小安 起床了！") }
            learn(round("a", now - 50_000, 2, "done"))
            Thread.sleep(500)
            assertTrue("已經起床了還說他貪睡：${titles()}", titles().none { "貪睡" in it })
            // 又過一天：昨天的「起床了」讓給今天的「貪睡了」。起床和他回的那句話一起到
            learn(round("a", now - 40_000, 1))
            screen.until("說他貪睡了，只有這一則") { titles() == setOf("小安 貪睡了第 1 次") }
            learn(round("a", now - 40_000, 1, "done", "謝謝你"))
            screen.until("說他回了一句話，貪睡那一則收掉") { titles() == setOf("小安 起床後回你們一句話") }
        } finally { shade.cancelAll() }
    }

    /** 沒網路時說看得懂的話，不會跳出英文的技術訊息，也講明自己的鬧鐘不受影響 */
    @Test fun withoutInternetThePageSaysSoInPlainWords() {
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        screen.waitFor("你的鬧鐘照常會響")
        listOf("Failed", "127.0.0.1").forEach { assertFalse("不該出現「$it」", screen.shows(it)) }
        // 按了「我的配對碼」這種要連線的按鈕，跳出來的提示也一樣
        val why = runCatching { Remote.pairingCode(InstrumentationRegistry.getInstrumentation().targetContext) }.exceptionOrNull()?.message.orEmpty()
        assertTrue(why, "連不上" in why && why.none { it in 'a'..'z' })
    }

    /** 封鎖和收回同意不用等網路：按下去，這支手機就不會再讓他叫。連上網才告訴伺服器 */
    @Test fun blockingCountsAtOnceEvenWithoutTheNetwork() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        val at = System.currentTimeMillis() + 5 * 3_600_000L
        val alarm = WakeAlarm("offline-block", WakeStore.SELF, WakeStore.SELF, at, zone.id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)
        WakeStore(c).use { it.insert(alarm) }
        val pack = Pack("p", "b", "阿德", "阿德", "duck", kind = WakeKind.MATH, message = "起來")
        c.getSharedPreferences("surprise", 0).edit().putString("night", Surprises.encode(Night(at, listOf(pack), closed = true, winner = "p", alarm = alarm.id))).commit()
        assertEquals("阿德", Surprises.dressForRing(c, alarm).owner)

        screen.open(FriendFragment.newInstance("b"))
        screen.tap("封鎖阿德")
        screen.tap("封鎖")
        screen.waitFor("解除封鎖")
        assertEquals(listOf(false, true), Remote.friends(c).first { it.id == "b" }.let { listOf(it.iAllow, it.iBlock) })
        assertEquals("用我自己選的響", listOf("", "gentle"), Surprises.dressForRing(c, alarm).let { listOf(it.owner, it.tone) })
        // 另一位只是收回同意
        screen.open(FriendFragment.newInstance("a"))
        screen.tap("讓他叫醒我")
        screen.until("收回了") { !Remote.friends(c).first { it.id == "a" }.iAllow }
        Thread.sleep(1500)
        assertFalse("不會自己跳回去", Remote.friends(c).first { it.id == "a" }.iAllow)
    }

    /** 移除好友：先問一次，按取消就什麼都不變。沒有網路也馬上算數，但照實說對方那邊還不知道；移除完回到名單，不是停在「已經不是好友」 */
    @Test fun removingAFriendAsksFirstAndCountsAtOnceEvenWithoutTheNetwork() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        val at = System.currentTimeMillis() + 5 * 3_600_000L
        val alarm = WakeAlarm("offline-remove", WakeStore.SELF, WakeStore.SELF, at, zone.id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)
        WakeStore(c).use { it.insert(alarm) }
        val pack = Pack("p", "b", "阿德", "阿德", "duck", kind = WakeKind.MATH, message = "起來")
        c.getSharedPreferences("surprise", 0).edit().putString("night", Surprises.encode(Night(at, listOf(pack), closed = true, winner = "p", alarm = alarm.id))).commit()
        assertEquals("阿德", Surprises.dressForRing(c, alarm).owner)

        screen.open(FriendFragment.newInstance("b"))
        screen.tap("移除好友"); screen.waitFor("移除阿德？"); screen.waitFor("自己的鬧鐘照樣會響")
        screen.tap("取消")
        assertEquals(listOf("a", "b"), Remote.friends(c).map { it.id })
        val confused = screen.glimpse { screen.shows("他已經不在你的好友名單裡") }
        screen.tap("移除好友"); screen.waitFor("移除阿德？"); screen.tap("移除")
        screen.told("現在連不上")
        screen.until("回到名單，只剩小安") { screen.shows("小安") && !screen.shows("阿德") && !screen.shows("移除好友") }
        assertFalse("我自己移除的，不用跟我說他不見了", confused.get())
        assertEquals(listOf("a"), Remote.friends(c).map { it.id })
        assertEquals("用我自己選的響", listOf("", "gentle"), Surprises.dressForRing(c, alarm).let { listOf(it.owner, it.tone) })
    }

    /** 已經不是好友的人，他的消息和他放的驚喜包都不用再留在通知列；另一位的照樣留著 */
    @Test fun theNewsOfSomeoneIRemovedGoesAway() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val now = System.currentTimeMillis(); val at = now + 5 * 3_600_000L
        offlineWithTwoFriends(now + 86_400_000L)
        val alarm = WakeAlarm("news-remove", WakeStore.SELF, WakeStore.SELF, at, zone.id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.SCHEDULED, origin = at)
        WakeStore(c).use { it.insert(alarm) }
        shade.cancelAll()
        try {
            learn(round("a", now - 60_000, 1), round("b", now - 60_000, 1))
            c.getSharedPreferences("surprise", 0).edit().putString("night", Surprises.encode(Night(at, listOf(Pack("p", "b", "阿德", "阿德", "duck")), alarm = alarm.id))).commit()
            Remote.notify(c, 4101, "有新的驚喜包", "1 位朋友幫你準備了驚喜，響鈴時才知道是什麼")
            screen.until("三則都到了") { titles() == setOf("小安 貪睡了第 1 次", "阿德 貪睡了第 1 次", "有新的驚喜包") }
            Remote.unfriend(c, "b")
            screen.until("只剩小安的") { titles() == setOf("小安 貪睡了第 1 次") }
            assertEquals("也不用再為了他醒來看", listOf("a"), Surprises.targets(c).map { it.owner })
        } finally { shade.cancelAll() }
    }

    /** 一次選好幾位時，每一位幾點起床都寫明是哪一天，不會只有「07:00」 */
    @Test fun pickingFriendsSaysWhichDayEachOneWakes() {
        val at = System.currentTimeMillis() + 3 * 86_400_000L
        offlineWithTwoFriends(at)
        screen.tap("準備驚喜包")
        screen.waitFor("要放驚喜包給誰？")
        screen.waitFor("${DayWords.whenIs(at, System.currentTimeMillis())} ${DayWords.clock(at)} 起床")
        assertTrue(screen.shows("還沒設定時間"))
    }

    /** 還沒設時間的朋友，也還不知道他收不收錄音：送出前先講清楚，不要等換掉了才發現 */
    @Test fun aRecordingForSomeoneWithoutATimeSaysItMayBeSwapped() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L)
        val file = WakeAudio.recording(c, WakeAudio.MY_RECORDING)
        assumeFalse("手機裡已經有自己錄的鈴聲，不要蓋掉", file.exists())
        file.writeBytes(ByteArray(2000) { 1 })
        try {
            fun told(friend: String): Boolean {
                screen.open(WakeEditorFragment.pack(listOf(friend))); screen.waitFor("自己錄的"); screen.tap("放進驚喜包"); screen.waitFor("幾點響由他決定")
                return screen.shows("會換成內建鈴聲").also { screen.tap("再改一下") }
            }
            assertTrue("阿德還沒設時間", told("b"))
            assertFalse("小安設好了，收不收已經知道", told("a"))
        } finally { file.delete() }
    }

    /** 同一位好友不管在哪一頁，頭像都塗同一個顏色。小安還沒同意、也沒分享統計，所以選朋友和統計那兩頁只有另外兩位 */
    @Test fun aFriendHasTheSameColourOnEveryPage() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        fun sharing(id: String, name: String) = friend(id, name).put("stats", JSONObject().put("rate", 80).put("avg", 400))
        offlineWithTwoFriends(System.currentTimeMillis() + 86_400_000L, listOf(friend("a", "小安").put("allowsMe", false), sharing("b", "阿德"), sharing("d", "大白")))
        screen.waitFor("大白")
        val list = listOf("阿", "大").map { screen.face(it) }
        assertNotEquals("相鄰的兩位顏色不一樣", list[0], list[1])
        screen.open(StatsFragment()); screen.waitFor("好友的起床統計")
        assertEquals("起床統計", list, listOf("阿", "大").map { screen.face(it) })
        screen.open(FriendFragment.newInstance("d")); screen.waitFor("我允許他做什麼")
        assertEquals("朋友自己那一頁", list[1], screen.face("大"))
        val now = System.currentTimeMillis()
        val a = WakeAlarm("colour", WakeStore.SELF, WakeStore.SELF, now - 300_000L, zone.id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7, status = WakeStatus.COMPLETED, startedAt = now - 300_000L, finishedAt = now - 240_000L)
        WakeStore(c).use { it.insert(a) }
        c.getSharedPreferences("surprise", 0).edit().putString("night", Surprises.encode(Night(a.firstAt, emptyList(), closed = true, notes = listOf(Note("d", "大白", "早安", at = now, id = 1)), alarm = a.id))).commit()
        screen.open(GiftFragment.newInstance(a.id)); screen.waitFor("早安")
        assertEquals("留言", list[1], screen.face("大"))
        screen.open(FriendsFragment()); screen.tap("準備驚喜包"); screen.waitFor("要放驚喜包給誰？")
        assertEquals("選朋友", list, listOf("阿", "大").map { screen.face(it) })
    }
}
