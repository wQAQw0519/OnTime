package com.example.myapplicationproject

import com.example.myapplicationproject.wake.RingWords
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeQuiz
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 響鈴頁寫的字：剛睡醒的人一看就知道還要做幾個、鬧鐘才會停。 */
class RingWordsTest {
    private fun alarm(kind: WakeKind, count: Int = 3, quiz: List<WakeQuiz> = emptyList()) =
        WakeAlarm("t", "a", "b", 2000, "Asia/Taipei", "", "", "energy", true, kind, WakeDifficulty.EASY, count, false, 42, status = WakeStatus.RINGING, startedAt = 2000, quiz = quiz)

    @Test fun everyGameSaysWhatStopsTheAlarm() {
        assertEquals("答對 3 題，鬧鐘就會停", RingWords.goal(alarm(WakeKind.MATH)))
        assertEquals("答對 5 題，鬧鐘就會停", RingWords.goal(alarm(WakeKind.COLOR, 5)))
        assertEquals("答對 2 題，鬧鐘就會停", RingWords.goal(alarm(WakeKind.QUIZ, 9, List(2) { WakeQuiz("題目$it", "答") })))
        assertEquals("全部配對，鬧鐘就會停", RingWords.goal(alarm(WakeKind.MEMORY)))
        assertEquals("玩完 4 個小遊戲，鬧鐘就會停", RingWords.goal(alarm(WakeKind.MIXED, 4)))
    }

    @Test fun everyGameSaysHowFarIAm() {
        assertEquals("第 2 題，共 3 題", RingWords.step(alarm(WakeKind.MATH).copy(round = 1)))
        assertEquals("配對 1/3", RingWords.step(alarm(WakeKind.MEMORY).copy(matched = setOf(0, 4))))
        // 混搭每一次玩的不一樣，叫「個」不叫「題」；輪到翻牌時也看得到配對幾組
        val mixed = alarm(WakeKind.MIXED, 3)
        (0..2).map { mixed.copy(round = it) }.forEachIndexed { i, a ->
            val words = RingWords.step(a)
            assertTrue(words, words.startsWith("第 ${i + 1} 個，共 3 個"))
            assertEquals(WakeRules.kind(a) == WakeKind.MEMORY, "配對 0/3" in words)
        }
        assertEquals("做完了也不會寫超過", "第 3 題，共 3 題", RingWords.step(alarm(WakeKind.MATH).copy(round = 3)))
    }

    /** 紀錄寫原本設的時間。貪睡過的，另外寫最後一次幾點響；說「不用再叫」的那一次沒有響，不能寫 */
    @Test fun theRecordKeepsTheTimeISet() {
        val a = alarm(WakeKind.MATH).copy(origin = 1000, triggerAt = 7000)
        assertNull("沒有貪睡", RingWords.lastRing(a.copy(status = WakeStatus.COMPLETED, finishedAt = 8000)))
        assertEquals(7000L, RingWords.lastRing(a.copy(snoozed = 2, status = WakeStatus.COMPLETED, finishedAt = 8000)))
        assertEquals("正在貪睡：下一次", 7000L, RingWords.lastRing(a.copy(snoozed = 2, status = WakeStatus.SCHEDULED)))
        assertNull("還沒響就說不用了", RingWords.lastRing(a.copy(snoozed = 2, status = WakeStatus.EMERGENCY, finishedAt = 5000)))
    }

    /** 響鈴頁會蓋在鎖定畫面上：「算時間」取的名字寫著要去哪裡，解鎖才寫。自己取的名字（吃藥）要一直看得到 */
    @Test fun onlyThePlaceIsHiddenOnALockedPhone() {
        val mine = alarm(WakeKind.MATH).copy(sender = "local:self")
        fun both(a: WakeAlarm) = RingWords.title(a, locked = false) to RingWords.title(a, locked = true)
        assertEquals("去公司" to "起床時間到了", both(mine.copy(name = "去公司")))
        assertEquals("吃藥" to "吃藥", both(mine.copy(name = "吃藥")))
        assertEquals("今日鬧鐘主人：Cy" to "今日鬧鐘主人：Cy", both(mine.copy(name = "去公司", owner = "Cy")))
        assertEquals("Aki 叫你起床" to "Aki 叫你起床", both(mine.copy(name = "起床啦", sender = "remote:Aki")))
    }

    /** 沒做完就停掉的：寫做到哪裡，用的字和響鈴時一樣 */
    @Test fun anUnfinishedOneSaysHowFarIGot() {
        assertEquals("答對 0 題，一共 3 題", RingWords.reached(alarm(WakeKind.MATH)))
        assertEquals("玩完 1 個小遊戲，一共 3 個", RingWords.reached(alarm(WakeKind.MIXED).copy(round = 1)))
        assertEquals("配對 1 組，一共 3 組", RingWords.reached(alarm(WakeKind.MEMORY).copy(matched = setOf(0, 4))))
    }

    @Test fun theLastOneIsAnnouncedInTheSameWords() {
        assertEquals("答對了！剩最後一題", RingWords.cheer(alarm(WakeKind.MATH).copy(round = 2)))
        assertEquals("過了！剩最後一個", RingWords.cheer(alarm(WakeKind.MIXED).copy(round = 2)))
        assertFalse("剩" in RingWords.cheer(alarm(WakeKind.MATH, 5).copy(round = 1)))
    }
}
