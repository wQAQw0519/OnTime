package com.example.myapplicationproject

import com.example.myapplicationproject.wake.*
import org.junit.Assert.*
import org.junit.Test

/** 響鈴那一刻的保底：一定有聲音、不會因為手機時間被改就停掉 */
class RingingTest {
    private val start = 1_798_000_000_000L
    private val ringing = WakeAlarm("a", "local:self", "local:self", start, "Asia/Taipei", "起床", "", "rec:mine", false, WakeKind.MATH,
        WakeDifficulty.EASY, 3, true, 1, status = WakeStatus.RINGING, startedAt = start)

    @Test fun thereIsAlwaysABuiltInSoundToFallBackTo() {
        // 選的鈴聲放不出來：先換手機的預設鬧鐘聲；手機把預設鬧鐘聲設成「無」也還有 App 內建的
        assertEquals(listOf("rec:mine", "system", "classic"), WakeAudio.order("rec:mine"))
        assertEquals(listOf("system", "classic"), WakeAudio.order("system"))
        assertEquals(listOf("classic", "system"), WakeAudio.order("classic"))
        for (id in WakeAudio.ids + "以前有、現在沒有的鈴聲") assertTrue(id, "classic" in WakeAudio.order(id))
    }

    @Test fun aFriendsRingtoneIsNeverLouderThanIAllow() {
        val mine = ringing.copy(sender = "local:self")
        assertEquals("自己設的照手機的鬧鐘音量", 1f, WakeRules.volume(mine, 0.4f))
        assertEquals("抽中的朋友準備的", 0.4f, WakeRules.volume(mine.copy(owner = "小橙"), 0.4f))
        assertEquals("舊版由好友直接設的", 0.4f, WakeRules.volume(mine.copy(sender = "remote:u-1"), 0.4f))
    }

    @Test fun aSilentPhoneIsPointedOutBeforeBed() {
        assertEquals("手機的鬧鐘音量是 0，時間到了不會有聲音。", WakeRules.silentPhone(0, false))
        assertEquals("手機開著「完全靜音」，鬧鐘也不會有聲音。", WakeRules.silentPhone(5, true))
        assertEquals("手機開著「完全靜音」，鬧鐘也不會有聲音。", WakeRules.silentPhone(0, true)) // 先關完全靜音，音量才有用
        assertEquals("", WakeRules.silentPhone(1, false))
    }

    @Test fun movingTheClockForwardDoesNotSilenceTheRingingAlarm() {
        // 正在響的那一個看「實際響了多久」，不看手機時間：把時間往後調一小時也不能把鈴聲調掉
        assertFalse(WakeRules.expired(ringing, start + 3_600_000, active = "a"))
        // 排隊中的（服務重開過）沒有別的依據，才看手機時間
        assertFalse(WakeRules.expired(ringing, start + 9 * 60_000, active = null))
        assertTrue(WakeRules.expired(ringing, start + 10 * 60_000, active = null))
        assertFalse(WakeRules.expired(ringing.copy(startedAt = 0), start + 3_600_000, active = null))
        assertFalse(WakeRules.expired(ringing.copy(status = WakeStatus.COMPLETED), start + 3_600_000, active = null))
    }

    @Test fun anAlarmCutOffHalfwayCarriesOn() {
        // 響到一半 App 被手機的省電功能關掉：10 分鐘內都要接著響，不能就這樣安靜下來
        assertTrue(WakeRules.carriesOn(ringing, start + 60_000))
        assertTrue(WakeRules.carriesOn(ringing, start + 10 * 60_000 - 1))
        assertFalse(WakeRules.carriesOn(ringing, start + 10 * 60_000))
        // 服務還沒記下「開始響」就被關掉，照原定時刻算
        assertTrue(WakeRules.carriesOn(ringing.copy(startedAt = 0), start + 60_000))
        assertFalse(WakeRules.carriesOn(ringing.copy(startedAt = 0), start + 10 * 60_000))
        // 排在別的鬧鐘後面、晚幾分鐘才輪到的，從輪到的那一刻算
        assertTrue(WakeRules.carriesOn(ringing.copy(startedAt = start + 8 * 60_000), start + 15 * 60_000))
        // 玩完、緊急停止、貪睡中的都不是「響到一半」
        for (s in WakeStatus.entries - WakeStatus.RINGING) assertFalse(s.name, WakeRules.carriesOn(ringing.copy(status = s), start + 60_000))
    }

    @Test fun aFriendsSilentRecordingIsReplacedAfterAMinute() {
        val byFriend = ringing.copy(owner = "Aki", tone = "rec:pack-aki")
        assertFalse(WakeRules.needsLouder(byFriend, 59_000))
        assertTrue(WakeRules.needsLouder(byFriend, 60_000))
        // 已經在玩小遊戲就是醒了
        assertFalse(WakeRules.needsLouder(byFriend.copy(wrong = 1), 90_000))
        assertFalse(WakeRules.needsLouder(byFriend.copy(round = 1), 90_000))
        assertFalse(WakeRules.needsLouder(byFriend.copy(first = 2), 90_000))
        // 自己選的鈴聲照自己的意思
        assertFalse(WakeRules.needsLouder(ringing, 90_000))
    }
}
