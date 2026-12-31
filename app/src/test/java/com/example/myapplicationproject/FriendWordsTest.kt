package com.example.myapplicationproject

import com.example.myapplicationproject.wake.FriendWords
import com.example.myapplicationproject.wake.WakeTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** 同意和封鎖的說明要和 App 真正做的事一樣。 */
class FriendWordsTest {
    @Test fun consentListsEverythingHeWillSee() {
        val all = FriendWords.consent(snooze = true)
        listOf("幾點起床", "起床了沒", "貪睡幾次", "哪個時區", "幾點響還是我自己決定").forEach { assertTrue("少了「$it」：$all", it in all) }
        assertFalse("關掉「貪睡時告訴朋友」就看不到貪睡", "貪睡" in FriendWords.consent(snooze = false))
    }

    /** 同一個時區就說「明天早上」；不同時區寫他那邊幾月幾號、我這邊幾點，跨日要講明 */
    @Test fun aFriendsWakeTimeSaysWhichDay() {
        val taipei = TimeZone.getTimeZone("Asia/Taipei")
        val now = WakeTime.instant("2026-12-30T22:00", taipei)!!
        fun words(wall: String, zone: TimeZone = taipei) = FriendWords.wakes(WakeTime.instant(wall, zone)!!, zone, now, taipei)
        assertEquals("他明天早上 07:00 起床", words("2026-12-31T07:00"))
        assertEquals("他 1 月 3 日（週日）早上 07:00 起床", words("2027-01-03T07:00"))
        assertEquals("他 12/31 07:00 起床（你這邊 06:00）", words("2026-12-31T07:00", TimeZone.getTimeZone("Asia/Tokyo")))
        assertEquals("他 12/30 23:00 起床（你這邊 07:00，對方是昨天）", words("2026-12-30T23:00", TimeZone.getTimeZone("Europe/London")))
    }

    @Test fun blockingSaysTheAlarmStillRings() {
        val words = FriendWords.block()
        assertTrue(words, "驚喜" in words && "鬧鐘照樣會響" in words && "解除" in words)
        assertFalse("封鎖不會取消鬧鐘，不能這樣寫", "鬧鐘會取消" in words)
    }
}
