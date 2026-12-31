package com.example.myapplicationproject

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDetailFragment
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeEditorFragment
import com.example.myapplicationproject.wake.WakeHistoryFragment
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeQuiz
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeRingFragment
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.stamp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone
import java.util.UUID

/** 真的響起來之後的那一頁：半睡半醒也找得到「緊急停止」，字看得清楚。 */
@RunWith(AndroidJUnit4::class)
class RingPageTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { TestPhone.keyboard(true); borrowed = Borrowed(c, "surprise", "remote"); screen = Screen() }
    @After fun close() {
        TestPhone.keyboard(false)
        borrowed.mine().filter { it.status == WakeStatus.RINGING }.forEach { a -> c.startService(android.content.Intent(c, com.example.myapplicationproject.wake.WakeService::class.java).setAction("EMERGENCY").putExtra("id", a.id)) }
        screen.until("鈴聲停了") { borrowed.mine().none { it.status == WakeStatus.RINGING } }
        screen.close(); borrowed.giveBack()
    }

    /** 排一個馬上就響的鬧鐘，等它真的響了再打開響鈴頁 */
    private fun ring(kind: WakeKind, quiz: List<WakeQuiz> = emptyList(), buffer: Int = 0, count: Int = 2, name: String = "測試", message: String = ""): String {
        val at = System.currentTimeMillis() + 1500
        val a = WakeAlarm("ringpage:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, name, message, "gentle", false, kind, WakeDifficulty.EASY, count, false, 7,
            status = WakeStatus.SCHEDULED, quiz = quiz, buffer = buffer)
        WakeStore(c).use { it.insert(a) }
        assertTrue("排不進系統鬧鐘", WakeScheduler.schedule(c, a))
        screen.until("響起來", 15_000) { now(a.id).startedAt > 0 }
        screen.open(WakeRingFragment.newInstance(a.id))
        return a.id
    }
    private fun now(id: String) = WakeStore(c).use { it.get(id)!! }

    @Test fun emergencyStopStaysInReachWhileTyping() {
        val id = ring(WakeKind.QUIZ, listOf(WakeQuiz("一加一等於多少？", "2"), WakeQuiz("二加二？", "4")))
        screen.waitFor("一加一等於多少？")
        screen.type("寫答案", "5")
        screen.until("鍵盤打開") { screen.onMain { ViewCompat.getRootWindowInsets(screen.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true } }
        Thread.sleep(500)
        listOf("緊急停止", "一加一等於多少？", "送出").forEach { assertTrue("打字時看不到「$it」", screen.inView(it)) }
        screen.tap("緊急停止")
        screen.tap("馬上停止")
        screen.until("停了") { now(id).status == WakeStatus.EMERGENCY }
    }

    /** 側躺著看手機，開著自動旋轉的話畫面會想轉成橫的：題目、按鍵和緊急停止一樣不用捲就看得到 */
    @Test fun lyingOnYourSideDoesNotHideTheQuestion() {
        screen.close()
        val hidden = TestPhone.sideways {
            screen = Screen()
            ring(WakeKind.MATH)
            screen.waitFor("鬧鐘就會停")
            listOf("緊急停止", "1", "9", "0", "送出").filterNot(screen::inView)
        }
        assertEquals("手機橫著時要捲才看得到的", emptyList<String>(), hidden)
    }

    /** 睡前開著選時間的視窗就睡著了：早上響鈴時，那個視窗不能蓋住題目和緊急停止 */
    @Test fun aWindowLeftOpenDoesNotCoverTheRing() {
        fun onTop() = screen.onMain { screen.activity.hasWindowFocus() }
        screen.open(WakeEditorFragment.newInstance())
        screen.tap("點一下修改")
        screen.until("視窗打開") { !onTop() }
        ring(WakeKind.MATH)
        screen.until("響鈴的畫面在最上面", 5_000) { onTop() }
        screen.tap("緊急停止")
        screen.tap("馬上停止")
    }

    /** 這一頁和通知都會出現在鎖定畫面上，別人拿起來就看得到：解鎖之後才寫要去哪裡 */
    @Test fun aLockedPhoneDoesNotSayWhereIAmGoing() {
        fun title() = screen.onMain { Paper.spoken(screen.activity.findViewById<TextView>(R.id.wakeRingTitle)?.text ?: "") }
        fun told() = c.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.id - com.example.myapplicationproject.wake.WakeService.NOTIFICATION in 0..1 }
            .map { it.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
        ring(WakeKind.MATH, name = "去公司")
        screen.until("平常照寫") { title() == "去公司" }
        borrowed.mine().filter { it.status == WakeStatus.RINGING }.forEach { a -> c.startService(android.content.Intent(c, com.example.myapplicationproject.wake.WakeService::class.java).setAction("EMERGENCY").putExtra("id", a.id)) }
        screen.until("停了") { borrowed.mine().none { it.status == WakeStatus.RINGING } }
        TestPhone.locked { unlock ->
            ring(WakeKind.MATH, name = "去公司")
            TestPhone.shell("input keyevent 224")
            screen.until("鎖著就不寫：${title()}") { title() == "起床時間到了" }
            assertEquals(listOf("起床時間到了"), told())
            unlock()
            screen.until("解鎖後寫出來：${title()}") { title() == "去公司" }
        }
    }

    /** 響到一半手機空間滿了：小遊戲照樣玩得完，鬧鐘會停 */
    @Test fun theGameCanBeFinishedOnAFullPhone() {
        val id = ring(WakeKind.MATH)
        TestPhone.full {
            repeat(2) { round ->
                screen.until("第 ${round + 1} 題") { now(id).round == round && screen.shows(WakeRules.math(now(id)).text) }
                screen.onMain { screen.activity.findViewById<TextView>(R.id.wakeAnswer).text = WakeRules.math(now(id)).answer.toString() }
                screen.tap("送出")
            }
            screen.until("停了") { now(id).status == WakeStatus.COMPLETED }
        }
    }

    /** 換成別的螢幕和字級再響一次；試完先停掉，再換回來 */
    private fun rings(size: String?, density: Int?, font: Float, question: String, buffer: Int = 0, look: () -> Unit) {
        screen.close()
        TestPhone.display(size, density, font) {
            screen = Screen()
            val id = ring(WakeKind.QUIZ, listOf(WakeQuiz(question, "嘉義")), buffer, count = 1, message = "早餐等你，一起準時出發！")
            screen.waitFor(question.take(6))
            try { look() } finally {
                c.startService(android.content.Intent(c, com.example.myapplicationproject.wake.WakeService::class.java).setAction("EMERGENCY").putExtra("id", id))
                screen.until("停了") { now(id).status == WakeStatus.EMERGENCY }
                screen.close()
            }
        }
        screen = Screen()
    }

    /** 小手機加大字，鍵盤打開後只剩一點點高度：要寫答案的那一格還是要整個看得到 */
    @Test fun theAnswerBoxIsWholeWhileTypingOnASmallPhone() = rings("720x1280", 320, 1.3f, "昨天晚上我跟你說「明天一定要早點起來，不要再賴床了」的時候，你回我的第一句話是什麼？") {
        screen.type("寫答案", "5")
        screen.until("鍵盤打開") { screen.onMain { ViewCompat.getRootWindowInsets(screen.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true } }
        Thread.sleep(800)
        val (seen, whole) = screen.onMain { screen.activity.findViewById<View>(R.id.wakeAnswer).let { v -> Rect().let { v.getGlobalVisibleRect(it); it.height() } to v.height } }
        assertEquals("寫答案的那一格只看得到一部分", whole, seen)
        assertTrue(screen.inView("緊急停止"))
    }

    /** 小手機加大字：「再睡 5 分鐘」折成兩行就會把按鈕撐高，被最下面的「緊急停止」蓋住 */
    @Test fun theSnoozeButtonIsOneLineOnASmallPhone() = rings("720x1280", 320, 1.3f, "我們第一次一起出去玩是去哪裡？", buffer = 15) {
        val button = screen.onMain { screen.activity.findViewById<TextView>(R.id.wakeSnooze) }
        assertTrue(screen.onMain { button.text.toString() }, screen.onMain { Paper.spoken(button.text) }.startsWith("再睡 5 分鐘"))
        assertEquals(screen.onMain { Paper.spoken(button.text) }, 1, screen.onMain { button.lineCount })
    }

    /** 字放大時標題也要跟著大，不能比下面的留言還小 */
    @Test fun theTitleIsNeverSmallerThanTheMessage() = rings(null, null, 2f, "我們第一次一起出去玩是去哪裡？") {
        val (title, message) = screen.onMain { listOf(R.id.wakeRingTitle, R.id.wakeRingMessage).map { screen.activity.findViewById<TextView>(it).textSize } }
        assertTrue("標題 $title，留言 $message", title >= message)
    }

    @Test fun aLongMessageDoesNotPushTheGameAway() {
        ring(WakeKind.MATH, name = "星期三早上跟大家約好一起去看展覽，八點半在車站北一門集合", message = "快點起床，今天真的不能遲到。".repeat(15).take(194) + "最後這一句。")
        screen.waitFor("快點起床")
        Thread.sleep(400)
        listOf("1", "0", "送出").forEach { assertTrue("要往下捲才看得到「$it」", screen.inView(it)) }
        val message = screen.onMain { screen.activity.findViewById<android.widget.TextView>(R.id.wakeRingMessage) }
        fun cut() = screen.onMain { message.layout.let { it.getEllipsisCount(it.lineCount - 1) > 0 } }
        assertTrue("看得出後面還有字", cut())
        // 點一下就看得到整句，再點一下收回去
        screen.tap("「快點起床")
        screen.until("整句都看得到") { !cut() }
        screen.tap("「快點起床")
        screen.until("收回去") { cut() }
        assertTrue(screen.inView("送出"))
    }

    /** 貪睡時朋友傳來好幾則留言，寫滿三行：題目、數字鍵、「送出」和「再睡 5 分鐘」一眼都看得到，按鈕也還夠大 */
    @Test fun threeNotesStillLeaveRoomForSnoozing() {
        ring(WakeKind.MATH, buffer = 15, count = 3, message = "小橙：快起來\n阿樂：要遲到了\nCy 傳了一段語音\n還有 3 則，起床後看得到")
        screen.waitFor("再睡 5 分鐘")
        Thread.sleep(600)
        val spare = screen.onMain {
            val paper = screen.activity.findViewById<View>(R.id.wakeRingPaper); val scroll = screen.activity.findViewById<View>(R.id.wakeRingScroll)
            (scroll.height - scroll.paddingTop - scroll.paddingBottom - paper.height) / c.resources.displayMetrics.density
        }
        listOf("1", "0", "送出", "再睡 5 分鐘").forEach { assertTrue("要往下捲才看得到「$it」，差 ${-spare} dp", screen.inView(it)) }
        assertTrue("整張紙差 ${-spare} dp", spare >= 0)
        assertTrue("數字鍵至少 48dp", screen.onMain { screen.activity.findViewById<View>(R.id.wakeKeyDelete).height } >= 48 * c.resources.displayMetrics.density)
    }

    /** 兩個鬧鐘接著響，回到底下那一張響鈴頁時畫面會重做一次：一樣放得下「再睡 5 分鐘」 */
    @Test fun snoozingStillFitsWhenThePageIsBuiltAgain() {
        val id = ring(WakeKind.MATH, buffer = 15, count = 3, message = "小橙：快起來\n阿樂：要遲到了\nCy 傳了一段語音\n還有 3 則，起床後看得到")
        screen.waitFor("再睡 5 分鐘")
        Thread.sleep(600)
        assertTrue(screen.inView("再睡 5 分鐘"))
        screen.onMain {
            val pages = screen.activity.supportFragmentManager
            val page = pages.fragments.first { it is WakeRingFragment && it.requireArguments().getString("id") == id }
            pages.beginTransaction().detach(page).commitNow()
            pages.beginTransaction().attach(page).commitNow()
        }
        screen.waitFor("再睡 5 分鐘")
        Thread.sleep(600)
        assertTrue("要往下捲才看得到「再睡 5 分鐘」", screen.inView("再睡 5 分鐘"))
    }

    /** 響鈴頁開著時又點了通知：還是同一張，不會疊第二張 */
    @Test fun tappingTheNotificationDoesNotStackASecondPage() {
        ring(WakeKind.MATH)
        screen.waitFor("緊急停止")
        val notices = c.getSystemService(NotificationManager::class.java)
        fun open() = notices.activeNotifications.firstOrNull { it.notification.category == Notification.CATEGORY_ALARM }?.notification?.contentIntent
        screen.until("響鈴的通知") { open() != null }
        repeat(2) { open()!!.send(); Thread.sleep(700) }
        assertEquals("疊了幾張", 1, screen.onMain { screen.activity.supportFragmentManager.backStackEntryCount })
    }

    /** 貪睡中說不用再叫了：鬧鐘已經響過，要留在紀錄裡、朋友的禮物拆得開；五分鐘後不再響，明天的照常 */
    @Test fun givingUpASnoozeKeepsTheGiftAndTomorrow() {
        val at = System.currentTimeMillis() + 5 * 60_000
        val a = WakeAlarm("ringpage:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "duck", false, WakeKind.COLOR, WakeDifficulty.EASY, 3, false, 7,
            status = WakeStatus.SCHEDULED, buffer = 10, snoozed = 1, origin = at - 6 * 60_000, owner = "小橙", repeat = WakeRepeat.DAILY, renewed = true,
            own = WakeOwn("", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, WakeCustom(), emptyList()))
        val tomorrow = a.copy(id = a.id + "_r9", triggerAt = at + 23 * 3_600_000, origin = at + 23 * 3_600_000, snoozed = 0, owner = "", own = null, renewed = false)
        WakeStore(c).use { s -> listOf(a, tomorrow).forEach { s.insert(it); assertTrue(WakeScheduler.schedule(c, it)) } }
        giftFor(c, a, kind = WakeKind.COLOR)
        screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
        screen.waitFor("再叫你一次")
        screen.tap("不用再叫我了")
        screen.waitFor("這次會記成「緊急停止」")
        screen.tap("不用再叫")
        screen.until("停了") { now(a.id).status == WakeStatus.EMERGENCY }
        screen.waitFor("拆禮物")
        assertEquals("明天的照常", WakeStatus.SCHEDULED, now(tomorrow.id).status)
        val next = c.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime ?: Long.MAX_VALUE
        assertTrue("五分鐘後不會再響", next > at)
        // 紀錄寫的是原本設的時間，不是那個沒有響的
        val set = stamp(a.firstAt).replace("\u2060", "")
        screen.tap("詳細資料")
        screen.waitFor("響鈴時間：$set")
        screen.open(WakeHistoryFragment())
        screen.waitFor(set)
    }

    /** 貪睡中回到首頁：貓說幾點再叫一次；人已經起來的，點對話框就到得了「不用再叫我了」 */
    @Test fun homeSaysItWillCallAgainAndLeadsToTheAlarm() {
        val at = System.currentTimeMillis() + 4 * 60_000
        val a = WakeAlarm("ringpage:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7,
            status = WakeStatus.SCHEDULED, buffer = 10, snoozed = 1, origin = at - 6 * 60_000)
        WakeStore(c).use { it.insert(a) }
        screen.onMain { screen.activity.supportFragmentManager.setFragmentResult("plan_saved", Bundle()) }
        screen.waitFor(DayWords.clock(at))
        screen.tap(Paper.air(PetStore(c).name + "再叫你一次"))
        screen.waitFor("不用再叫我了")
    }

    /** 平常也一樣：點貓說的那個時間，就看得到這個鬧鐘、可以修改 */
    @Test fun theTimeOnTheHomePageLeadsToThatAlarm() {
        val at = System.currentTimeMillis() + 8 * 60_000
        WakeStore(c).use { it.insert(WakeAlarm("ringpage:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7,
            status = WakeStatus.SCHEDULED, origin = at)) }
        screen.onMain { screen.activity.supportFragmentManager.setFragmentResult("plan_saved", Bundle()) }
        screen.waitFor(DayWords.clock(at))
        screen.tap(DayWords.clock(at))
        screen.waitFor("修改這個鬧鐘")
    }

    /** 響的時候按了「先離開」回到首頁：點貓說的「起床囉！」就回到小遊戲 */
    @Test fun getUpOnTheHomePageLeadsBackToTheGame() {
        ring(WakeKind.MATH)
        screen.waitFor("送出")
        screen.tap("先離開（還會響）")
        screen.waitFor("起床囉！")
        screen.tap("起床囉！")
        screen.waitFor("送出")
    }

    /** App 每 2 秒看一次有沒有鬧鐘在響。響鈴頁一開就按「先離開」，不能因為它還沒看過這一次，又被拉回去 */
    @Test fun leavingRightAfterItOpensIsNotPulledBack() {
        val pages = screen.activity.supportFragmentManager
        repeat(2) {
            val now = System.currentTimeMillis()
            val a = WakeAlarm("ringpage:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, now, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7,
                status = WakeStatus.RINGING, startedAt = now)
            WakeStore(c).use { it.insert(a) }
            screen.open(WakeRingFragment.newInstance(a.id))
            screen.waitFor("送出"); screen.waitFor("第 1 題")
            screen.tap("先離開（還會響）")
            repeat(26) { Thread.sleep(100); assertFalse("離開以後又被拉回響鈴頁", screen.onMain { pages.findFragmentById(R.id.detailContainer) is WakeRingFragment }) }
            WakeStore(c).use { s -> s.change(a.id) { it.copy(status = WakeStatus.EMERGENCY, finishedAt = System.currentTimeMillis()) } }
        }
    }

    /** 已經用朋友的鈴聲叫過我、正在貪睡：「你自己選的」下面要寫我選的，不是朋友的 */
    @Test fun whileISnoozeMyOwnChoiceIsStillWrittenAsMine() {
        val at = System.currentTimeMillis() + 5 * 60_000
        val a = WakeAlarm("ringpage:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "測試", "", "duck", false, WakeKind.COLOR, WakeDifficulty.EASY, 3, false, 7,
            status = WakeStatus.SCHEDULED, buffer = 10, snoozed = 1, origin = at - 6 * 60_000, owner = "小橙",
            own = WakeOwn("", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, WakeCustom(), emptyList()))
        WakeStore(c).use { it.insert(a) }
        giftFor(c, a, kind = WakeKind.COLOR)
        screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
        screen.waitFor("你自己選的")
        assertTrue("我選的鈴聲", screen.shows(WakeAudio.label("gentle")))
        assertFalse("朋友的鈴聲不是我選的", screen.shows(WakeAudio.label("duck")))
    }

    @Test fun whenSnoozingIsOverTheWordsStayDark() {
        val id = ring(WakeKind.MATH, buffer = 5)
        screen.waitFor("再睡 5 分鐘")
        // 賴床時間用完了
        WakeStore(c).use { s -> s.change(id) { it.copy(snoozed = 1) } }
        screen.waitFor("再睡就會遲到囉")
        assertEquals(1f, screen.onMain { screen.activity.findViewById<View>(R.id.wakeSnooze).alpha }, 0f)
        assertEquals(false, screen.enabled("再睡就會遲到囉"))
    }
}
