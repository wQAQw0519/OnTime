package com.example.myapplicationproject

import androidx.fragment.app.Fragment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.pet.PetIntroFragment
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanChoice
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.wake.FriendFragment
import com.example.myapplicationproject.wake.Night
import com.example.myapplicationproject.wake.Note
import com.example.myapplicationproject.wake.Pack
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDetailFragment
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeEditorFragment
import com.example.myapplicationproject.wake.WakeHistoryFragment
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeQuiz
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeStartFragment
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/** 名字、地名、留言都寫到最長：每一頁的字都要看得完整。不能被切掉、不能變成「…」，也不能把一個詞拆成兩行 */
@RunWith(AndroidJUnit4::class)
class LongWordsTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone get() = TimeZone.getDefault()
    private lateinit var borrowed: Borrowed
    private lateinit var coming: WakeAlarm
    private lateinit var past: WakeAlarm

    private val place = "中央圖書館總館自然科學書庫西側閱覽室三樓三零一討論室後門旁"
    private val words = "起床囉！今天早八不要再遲到了，昨天說好要一起吃早餐的，我在校門口的早餐店等你，記得帶傘，外面在下雨。".repeat(5).take(200)
    private val title = "早八資管課，要帶筆電和充電器，記得先餵貓再出門，不要忘記關瓦斯，還有昨天洗好的衣服要收進來，順便把垃圾拿下樓丟掉"
    private val quiz = listOf(WakeQuiz("我們第一次一起去旅行的時候，在火車上掉了一樣東西，後來是誰幫忙撿到的？那個東西是什麼顏色、什麼形狀、最後放在哪裡？請寫出那個人的綽號。", "住在隔壁班而且很會打籃球的小胖同學"))
    private val friends = listOf("住在東京的表姊的同事的同學的妹妹小安子", "Christopher Robinson", "早八救星本人")
    private val nicks = listOf("全班最早起床的那個人喔喔", "Christopher", "早安我是小明")

    @Before fun fill() {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        borrowed = Borrowed(c, "surprise", "remote", "plan_prefs", "pet")
        PetStore(c).apply { name = "愛睡覺的一隻貓貓"; owner = "很會賴床的大學生同學一號"; met = true }
        val routine = Routine(place, listOf(Leg(Mode.WALK, 8), Leg(Mode.BUS, 25), Leg(Mode.TRAIN, 35), Leg(Mode.BIKE, 12)),
            listOf("刷牙洗臉", "化妝做造型順便敷臉呀", "整理書包和筆記型電腦").mapIndexed { i, n -> PrepItem(n, 5 + i * 2) }, 15, arrive = 9 * 60 + 10)
        coming = PlanSync.confirm(c, PlanChoice(routine, WakeTime.instant(WakeTime.wall(now + 2 * day, zone).take(10) + "T09:10", zone)!!, 0b1111111, rainMins = 10,
            bring = "裝著提款卡和健保卡還有悠遊卡的咖啡色長皮夾,筆記型電腦的充電器,實驗課要用的護目鏡", style = WakeOwn(words, "duck", true, WakeKind.QUIZ, WakeDifficulty.HARD, 1, WakeCustom(), quiz)))
        PlanStore(c).last = routine
        fun alarm(id: String, at: Long, status: WakeStatus) = WakeAlarm(id, WakeStore.SELF, WakeStore.SELF, at, zone.id, title, words, "duck", true, WakeKind.QUIZ, WakeDifficulty.EASY, 1, false, 0, status = status,
            round = if (status == WakeStatus.COMPLETED) 1 else 0, wrong = 3, startedAt = if (status == WakeStatus.COMPLETED) at else 0, finishedAt = if (status == WakeStatus.COMPLETED) at + 250_000 else 0,
            buffer = 15, repeat = WakeRepeat.NONE, origin = at, owner = if (status == WakeStatus.COMPLETED) nicks[0] else "", quiz = quiz)
        past = alarm("long-past", now - 2 * 3_600_000L, WakeStatus.COMPLETED)
        WakeStore(c).use { it.insert(past); it.insert(alarm("long-next", now + 4 * day, WakeStatus.SCHEDULED)) }
        // 三位朋友：都公布了起床時間、給你看統計，也回了話
        c.getSharedPreferences("remote", 0).edit().putString("url", "http://127.0.0.1:9").putString("id", "me").putString("name", "很會賴床的大學生同學一號").putString("token", "t")
            .putString("friends", JSONArray(friends.mapIndexed { i, n -> JSONObject().put("id", "f$i").put("name", n).put("iAllow", true).put("iBlock", false).put("allowsMe", true).put("tz", if (i == 1) "America/New_York" else "Asia/Tokyo")
                .put("iShare", true).put("stats", JSONObject().put("rate", 82).put("avg", 402).put("snoozes", 124).put("streak", 128).put("total", 200)) }).toString()).commit()
        fun packs(tag: String) = nicks.mapIndexed { i, n -> Pack("$tag$i", "f$i", friends[i], n, "duck", kind = WakeKind.QUIZ, difficulty = WakeDifficulty.HARD, count = 1, message = words, quiz = quiz) }
        val targets = friends.mapIndexed { i, _ -> val tz = if (i == 1) "America/New_York" else "Asia/Tokyo"; val at = now + (i + 3) * 3_600_000L
            JSONObject().put("owner", "f$i").put("at", at).put("wall", WakeTime.wall(at, TimeZone.getTimeZone(tz))).put("tz", tz).put("closed", i > 0).put("people", 8).put("mine", if (i == 0) "open" else "in").put("ready", true)
                .put("winnerNick", if (i > 0) nicks[0] else "").put("iWon", false).put("snoozed", 3 * i).put("result", if (i == 2) "done" else "").put("maxLevel", "HARD").put("voice", true).put("reply", if (i == 2) words.take(60) else "") }
        c.getSharedPreferences("surprise", 0).edit().putString("targets", JSONArray(targets).toString())
            .putString("last", Surprises.encode(Night(past.firstAt, packs("o"), closed = true, winner = "o0", notes = friends.mapIndexed { i, n -> Note("f$i", n, words, "", voice = false, at = past.firstAt, id = 900L + i, heard = true) }, alarm = past.id)))
            .putString("night", Surprises.encode(Night(coming.firstAt, packs("n"), alarm = coming.id))).commit()
        DatabaseHelper(c).use { db -> val trip = db.getTrips().first(); for (i in 1..6) { val t = now - i * day
            db.insertTripLog(TripLog("long-$i", trip.id, place, WakeTime.wall(t, zone).take(10).replace('-', '/'), t, t + 25 * 60_000, t + 60 * 60_000, t + 70 * 60_000, 25, 35, 10, 70, i == 1, true, false, trip.transportMode)) } }
    }

    @After fun giveBack() {
        DatabaseHelper(c).use { db -> db.writableDatabase.delete(DatabaseHelper.TABLE_TRIP_LOG, "id LIKE 'long-%'", null) }
        borrowed.giveBack()
    }

    @Test fun everyWordIsWholeOnEveryPage() = assertEquals(emptyList<String>(), look())
    @Test fun alsoOnASmallPhoneWithBiggerText() = TestPhone.display("720x1280", 320, 1.3f) { assertEquals(emptyList<String>(), look()) }
    /** Android 14 以前，系統設定最大只到 1.3 倍 */
    @Test fun alsoWithTheBiggestText() = TestPhone.display(null, null, if (android.os.Build.VERSION.SDK_INT >= 34) 2f else 1.3f) { assertEquals(emptyList<String>(), look()) }

    /** 每一頁走一遍，回報哪一頁的哪一句看不完整 */
    private fun look(): List<String> {
        val wrong = LinkedHashSet<String>()
        Screen().use { s ->
            fun see(page: String, until: String, vararg then: String) {
                s.waitFor(until); Thread.sleep(400)
                wrong += s.broken().map { "$page：$it" }
                then.forEach { s.tap(it); Thread.sleep(400); wrong += s.broken().map { w -> "$page（$it）：$w" } }
            }
            fun open(page: String, f: Fragment, until: String, vararg then: String) { s.open(f); see(page, until, *then) }
            see("今天", "叫起床")
            s.tap("朋友"); see("朋友", "我的朋友")
            s.tap("準備驚喜包"); see("選朋友", "要放驚喜包給誰"); TestPhone.shell("input keyevent 4")
            s.tap("紀錄"); see("紀錄", "一共")
            s.tap("設定"); see("設定", "朋友叫我的範圍")
            s.tap("今天")
            open("叫起床", WakeStartFragment(), "接下來會響的")
            open("改鬧鐘", WakeEditorFragment.edit(WakeStore(c).use { it.get("long-next")!! }, false), "要做什麼才能關掉", "更多設定")
            open("準備驚喜包", WakeEditorFragment.pack(listOf("f0", "f1", "f2")), "要做什麼才能關掉")
            open("鬧鐘內容", WakeDetailFragment.newInstance(coming.id, WakeStore.SELF), "你自己選的", "詳細資料")
            open("起床結果", WakeDetailFragment.newInstance(past.id, WakeStore.SELF), "詳細資料", "詳細資料")
            open("起床紀錄", WakeHistoryFragment(), "起床成功")
            open("起床統計", StatsFragment(), "好友的起床統計")
            open("我要睡了", SleepFragment(), "有誰參加")
            open("拆禮物", GiftFragment.newInstance(past.id), "留言", "全部拆開")
            open("算時間", PlanFragment(), "要去哪裡？", "下一步", "下一步", "下一步", "算起床時間")
            open("行程", TripFragment(), "出門前確認")
            friends.indices.forEach { open("朋友 $it", FriendFragment.newInstance("f$it"), "我允許他做什麼") }
            open("換桌布", WallpaperFragment(), "要用哪一張")
            open("我的習慣", HabitFragment(), "平常怎麼去")
            open("朋友叫我的範圍", BoundaryFragment(), "勿擾時段")
            open("鬧鐘會不會響", RingCheckFragment(), "現在就試一次")
            open("資料與隱私", DataFragment(), "資料放在哪裡")
            open("隱私權政策", PolicyFragment(), "OnTime")
            open("自動記錄出門", AutoCheckInFragment(), "位置會傳到哪裡")
            open("改名字", PetIntroFragment(), "幫我改名字")
        }
        return wrong.toList()
    }
}
