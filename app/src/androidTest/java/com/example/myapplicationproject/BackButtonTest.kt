package com.example.myapplicationproject

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDetailFragment
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeRingFragment
import com.example.myapplicationproject.wake.WakeStartFragment
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone
import java.util.UUID

/** 返回鍵、從桌面或「最近使用」再打開 App：都要看到該看的那一頁。 */
@RunWith(AndroidJUnit4::class)
class BackButtonTest {
    private val i = InstrumentationRegistry.getInstrumentation()
    private val c get() = i.targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun borrow() { borrowed = Borrowed(c) }
    @After fun close() { screen.close(); borrowed.giveBack() }

    private fun back() { TestPhone.shell("input keyevent 4") }
    private fun front(yes: Boolean) = screen.until(if (yes) "App 在最前面" else "離開 App") { screen.onMain { screen.activity.hasWindowFocus() } == yes }
    private fun home() = screen.onMain { screen.activity.findViewById<View>(R.id.homeWake)?.isShown == true }
    private fun pages() = screen.onMain { screen.activity.supportFragmentManager.backStackEntryCount }

    /** 剛剛玩完小遊戲起床的鬧鐘 */
    private fun finished(): String {
        val now = System.currentTimeMillis()
        val a = WakeAlarm("back:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, now - 60_000, TimeZone.getDefault().id, "測試", "", "gentle", false, WakeKind.MATH, WakeDifficulty.EASY, 2, false, 7,
            status = WakeStatus.COMPLETED, startedAt = now - 60_000, finishedAt = now - 5_000, round = 2, correct = 2)
        WakeStore(c).use { it.insert(a) }
        return a.id
    }

    /** 在首頁按返回要交給系統離開 App，不能自己攔下來再放手：從桌面回來以後就不會再攔，內頁按返回會剩一片空白 */
    @Test fun backIsOnlyOursInsideAPage() {
        screen = Screen()
        fun ours() = screen.onMain { screen.activity.onBackPressedDispatcher.hasEnabledCallbacks() }
        repeat(2) {
            assertFalse("首頁的返回要交給系統", ours())
            screen.tap("叫起床")
            screen.waitFor("叫誰起床？")
            assertTrue("內頁的返回要自己處理", ours())
            back()
            screen.until("回到首頁") { home() }
        }
        assertFalse("回到首頁就放手", ours())
    }

    /** 算時間做到一半切去別的 App，回來按返回：還是回上一步，不會整個離開 */
    @Test fun backStillGoesOneStepBackAfterVisitingAnotherApp() {
        screen = Screen()
        screen.open(PlanFragment())
        screen.type("去哪裡", "School")
        screen.tap("下一步")
        screen.waitFor("怎麼去？")
        TestPhone.shell("input keyevent 3"); front(false)
        TestPhone.shell("am start -n ${c.packageName}/${MainActivity::class.java.name}"); front(true)
        screen.waitFor("怎麼去？")
        back()
        screen.waitFor("幾點要到？")
    }

    /** 鬧鐘頁本來就開著，響完又跳到同一個鬧鐘的結果：只留一張，按一次返回就離開 */
    @Test fun theSameResultIsNotStackedTwice() {
        val id = finished()
        screen = Screen()
        screen.open(WakeDetailFragment.newInstance(id, WakeStore.SELF))
        screen.waitFor("好，出發")
        screen.open(WakeRingFragment.newInstance(id)) // 響鈴頁看到已經結束，會自己換成結果頁
        Thread.sleep(1_000)
        screen.waitFor("好，出發")
        assertEquals("疊了幾張", 1, pages())
        back()
        screen.until("回到首頁") { home() }
    }

    /** 一打開就知道自己該走了的頁面。真的例子：響鈴頁發現鬧鐘已經響完、行程頁發現行程已經沒了，而資料又剛好瞬間就讀到 */
    class LeavingFragment : Fragment() {
        var leave: (MainActivity) -> Unit = {}
        var problem: Throwable? = null
        override fun onCreateView(i: LayoutInflater, p: ViewGroup?, s: Bundle?): View = TextView(requireContext()).apply { text = "正在打開" }
        override fun onStart() { super.onStart(); problem = runCatching { leave(requireActivity() as MainActivity) }.exceptionOrNull() }
    }
    /** 先開「叫起床」，再開一個還在打開的途中就要換頁的頁面。系統不准同時換兩頁，以前會閃退，響鈴頁則是卡住不動 */
    private fun leavesWhileOpening(how: (MainActivity) -> Unit) {
        screen = Screen()
        screen.open(WakeStartFragment()); screen.waitFor("叫誰起床？")
        val page = LeavingFragment().apply { leave = how }
        screen.open(page)
        Thread.sleep(500)
        assertNull("換頁時出錯：${page.problem}", page.problem)
    }
    @Test fun aPageCanGiveWayToAnotherWhileItIsStillOpening() {
        leavesWhileOpening { it.openDetailFragment(RingCheckFragment(), instead = true) }
        screen.waitFor("鬧鐘會不會響")
        assertEquals("疊了幾張", 2, pages())
    }
    @Test fun aPageCanGoBackWhileItIsStillOpening() {
        leavesWhileOpening { it.goBack() }
        screen.waitFor("叫誰起床？")
        assertEquals("疊了幾張", 1, pages())
    }
    @Test fun aPageCanCloseEverythingWhileItIsStillOpening() {
        leavesWhileOpening { it.closeDetailFragment() }
        screen.until("回到首頁") { home() }
        assertEquals("疊了幾張", 0, pages())
    }
    /** 還沒輪到它換頁，別的頁面（例如鬧鐘響了）先打開：不能把人家收掉 */
    @Test fun aPageThatWaitedTooLongLeavesTheNewPageAlone() {
        leavesWhileOpening { it.closeDetailFragment(); it.openDetailFragment(RingCheckFragment()) }
        screen.waitFor("鬧鐘會不會響")
        assertEquals("疊了幾張", 3, pages())
    }

    /** 睡前把 App 滑掉、早上從通知打開：之後從「最近使用」再打開是首頁，不會又跳出早上的結果 */
    @Test fun openingFromRecentsDoesNotReplayThisMorning() {
        val id = finished()
        screen = Screen(Intent(c, MainActivity::class.java).putExtra("wake_id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        Thread.sleep(1_500)
        assertEquals("打開了幾頁", 0, pages())
        screen.until("首頁") { home() }
    }
}
