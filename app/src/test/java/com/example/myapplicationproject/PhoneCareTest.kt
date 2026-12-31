package com.example.myapplicationproject

import com.example.myapplicationproject.wake.WakeRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 有些牌子的手機會自己關掉沒在用的 App，鬧鐘可能跟著不響。App 查不到開了沒，只能寫清楚去哪裡開（步驟照各牌子官方的說明） */
class PhoneCareTest {
    private fun says(maker: String, vararg words: String) = WakeRules.phoneCare(maker)!!.let { care ->
        for (w in words) assertTrue("$maker 要寫「$w」：$care", w in care.title + care.steps)
    }

    @Test fun phonesThatCloseAppsSayWhereToAllowMe() {
        for (maker in listOf("Xiaomi", "Redmi", "POCO")) says(maker, "背景自動啟動", "無限制")
        for (maker in listOf("OPPO", "realme", "OnePlus")) says(maker, "允許背景活動", "自動啟動")
        says("samsung", "背景用量上限", "永不自動進入休眠的應用程式")
        for (maker in listOf("Xiaomi", "OPPO", "samsung")) says(maker, "名稱可能差一點")   // 同一個牌子，每一版系統寫的都不太一樣
    }

    /** 小米剛裝好的 App，橫幅、鎖定螢幕、聲音和震動可能是關的，App 自己開不了；別的牌子沒有查到，不亂寫 */
    @Test fun onlyXiaomiNamesTheNotificationSwitchesThatMayBeOff() {
        for (maker in listOf("Xiaomi", "Redmi", "POCO")) for (word in listOf("懸浮通知", "鎖定螢幕通知", "聲音", "震動"))
            assertTrue("$maker 要寫「$word」", word in WakeRules.phoneCare(maker)!!.notices)
        for (maker in listOf("samsung", "OPPO", "OnePlus")) assertEquals("", WakeRules.phoneCare(maker)!!.notices)
    }

    @Test fun everyBrandIsNamedTheWayItsOwnersKnowIt() {
        assertEquals(listOf("小米", "三星", "OPPO"), listOf("Xiaomi", "samsung", "OPPO").map { WakeRules.phoneCare(it)!!.steps.takeWhile { c -> c != '手' } })
    }

    @Test fun otherPhonesAreNotAskedToLookForSomethingTheyDoNotHave() {
        for (maker in listOf("Google", "unknown", "", "HMD Global")) assertNull(maker, WakeRules.phoneCare(maker))
    }
}
