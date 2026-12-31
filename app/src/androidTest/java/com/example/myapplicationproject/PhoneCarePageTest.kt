package com.example.myapplicationproject

import android.content.Context
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.utils.PlanStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 小米、三星、OPPO 會自己關掉沒在用的 App。去看過之前先提醒，看過就不再吵；App 查不到開了沒，所以不能說「都設定好了」 */
@RunWith(AndroidJUnit4::class)
class PhoneCarePageTest {
    private val c: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun notLookedYet() { TestPhone.allow(); PlanStore(c).careSeen = false }
    @After fun forget() = notLookedYet()

    @Test fun aPhoneThatClosesAppsRemindsMeUntilIHaveLooked() {
        assertEquals("別的牌子不提醒", "", RingCheckFragment.blocked(c, "Google"))
        assertTrue(RingCheckFragment.blocked(c, "Xiaomi"), "可能不會響" in RingCheckFragment.blocked(c, "Xiaomi"))
        assertEquals(RingCheckFragment.missing(c, "Google") + 1, RingCheckFragment.missing(c, "Xiaomi"))
        Screen().use { s ->
            s.open(RingCheckFragment().apply { maker = "Xiaomi" })
            s.waitFor("背景自動啟動")
            assertTrue(s.broken().toString(), s.broken().isEmpty())
            s.tap("背景自動啟動")
            s.until("手機的設定頁蓋上來") { s.onMain { !s.activity.hasWindowFocus() } }
            TestPhone.shell("input keyevent 4")
            s.waitFor("去看過了")
            assertFalse("查不到的事不能保證", s.shows("都設定好了，鬧鐘會準時響"))
        }
        assertEquals("看過就不再提醒", "", RingCheckFragment.blocked(c, "Xiaomi"))
        assertEquals(RingCheckFragment.missing(c, "Google"), RingCheckFragment.missing(c, "Xiaomi"))
    }

    @Test fun otherPhonesDoNotSeeIt() = Screen().use { s ->
        s.open(RingCheckFragment().apply { maker = "Google" })
        s.waitFor("鬧鐘音量")
        assertFalse(s.shows("背景"))
        assertFalse("沒有設成「受限制」就不用提", s.shows("電池用量"))
    }

    /** 試了通知卻沒看到：要知道接下來去哪裡開。小米還要說清楚是哪幾個開關 */
    @Test fun whenTheTestNoticeDoesNotShowItSaysWhereToLook() {
        for (brand in listOf("Xiaomi", "Google")) Screen().use { s ->
            s.open(RingCheckFragment().apply { maker = brand })
            s.waitFor("檢查 OnTime 的通知設定")
            assertEquals(brand, brand == "Xiaomi", s.shows("懸浮通知"))
            assertTrue(s.broken().toString(), s.broken().isEmpty())
            s.tap("檢查 OnTime 的通知設定")
            s.until("手機的設定頁蓋上來") { s.onMain { !s.activity.hasWindowFocus() } }
            TestPhone.shell("input keyevent 4")
        }
    }

    /** 「電池用量」設成「受限制」（有人會為了省電這樣設）：鬧鐘照樣響，別的提醒和朋友的驚喜包卻要等打開 App 才會來（A-018） */
    @Test fun whenBatteryUseIsRestrictedItSaysWhatWillNotCome() {
        assumeTrue("Android 9 起才有這個設定", Build.VERSION.SDK_INT >= 28)
        fun restrict(on: Boolean) = TestPhone.shell("cmd appops set ${c.packageName} RUN_ANY_IN_BACKGROUND ${if (on) "ignore" else "allow"}")
        val before = RingCheckFragment.missing(c, "Google")
        restrict(true)
        try {
            assertEquals(before + 1, RingCheckFragment.missing(c, "Google"))
            assertTrue(RingCheckFragment.blocked(c, "Google"), "該出門了" in RingCheckFragment.blocked(c, "Google"))
            Screen().use { s ->
                s.open(RingCheckFragment().apply { maker = "Google" })
                s.waitFor("電池用量")
                assertTrue("鬧鐘會響，不要嚇人", s.shows("鬧鐘會響"))
                assertTrue(s.broken().toString(), s.broken().isEmpty())
                s.tap("電池用量")
                s.until("手機的設定頁蓋上來") { s.onMain { !s.activity.hasWindowFocus() } }
                restrict(false)
                TestPhone.shell("input keyevent 4")
                s.until("改好回來就不用再提") { !s.shows("電池用量") }
            }
        } finally { restrict(false) }
        assertEquals(before, RingCheckFragment.missing(c, "Google"))
    }
}
