package com.example.myapplicationproject

import com.example.myapplicationproject.wake.*
import org.junit.Assert.*
import org.junit.Test

/** 手機半夜自動更新重新開機、還沒有人解鎖：鬧鐘也要響 */
class LockedTest {
    private val now = 1_798_000_000_000L
    private val hour = 3_600_000L
    private fun alarm(id: String, at: Long, status: WakeStatus = WakeStatus.SCHEDULED) = WakeAlarm(id, "local:self", "local:self", at, "Asia/Taipei",
        "面試那天", "媽媽說要早起", "rec:mine", true, WakeKind.QUIZ, WakeDifficulty.EASY, 3, true, 1, status = status, owner = "Aki")

    @Test fun alarmsSurviveARebootBeforeUnlocking() {
        val saved = LockedList.write(listOf(alarm("late", now + 30 * hour), alarm("early", now + 7 * hour)))
        assertEquals(listOf("early" to now + 7 * hour, "late" to now + 30 * hour), LockedList.read(saved, now))
    }

    @Test fun nothingPersonalIsKeptWhereALockedPhoneCanReadIt() {
        val saved = LockedList.write(listOf(alarm("a", now + hour)))
        for (secret in listOf("面試", "媽媽", "Aki", "rec:", "QUIZ")) assertFalse(secret, secret in saved)
    }

    @Test fun onlyAlarmsThatWillRingAreKept() {
        val saved = LockedList.write(WakeStatus.entries.map { alarm(it.name, now + hour, it) })
        assertEquals(setOf("ACCEPTED", "SCHEDULED", "RINGING"), LockedList.read(saved, now).map { it.first }.toSet())
        // 很多個時只記最近的幾個
        assertEquals((1..10).map { "n$it" }, LockedList.read(LockedList.write((1..30).map { alarm("n$it", now + it * hour) }), now).map { it.first })
    }

    @Test fun alarmDueWhileThePhoneWasRestartingStillRings() {
        val saved = LockedList.write(listOf(alarm("justNow", now - 3 * 60_000), alarm("tooLate", now - 11 * 60_000)))
        assertEquals(listOf("justNow"), LockedList.read(saved, now).map { it.first })
    }

    @Test fun restartingThePhoneIsNotAWayToSilenceIt() {
        // 響到一半重新開機：開機後接著響；在鎖定畫面按過緊急停止，解鎖後就不再響
        val ringing = alarm("a", now - 2 * 60_000, WakeStatus.RINGING)
        assertEquals(listOf("a"), LockedList.read(LockedList.write(listOf(ringing)), now).map { it.first })
        assertEquals(WakeStatus.EMERGENCY, LockedList.unlocked(ringing, setOf("a"), now).status)
        assertEquals(ringing, LockedList.unlocked(ringing, emptySet(), now))
    }

    @Test fun brokenOrEmptyDataIsIgnored() {
        assertTrue(LockedList.read("", now).isEmpty())
        assertEquals(listOf("ok" to now + hour), LockedList.read("亂碼\n12x abc\n${now + hour} ok\n${now + hour}\n", now))
    }

    @Test fun stoppingBeforeUnlockingMeansItDoesNotRingAgainAfterwards() {
        val a = alarm("a", now - 60_000)
        val after = LockedList.unlocked(a, setOf("a"), now)
        assertEquals(WakeStatus.EMERGENCY, after.status)
        assertEquals(now, after.finishedAt)
        // 沒按停的：解鎖後照樣換成真正的鬧鐘（小遊戲、自己的鈴聲）
        assertEquals(a, LockedList.unlocked(a, setOf("other"), now))
        // 已經結束的不動
        val done = a.copy(status = WakeStatus.COMPLETED, finishedAt = 5)
        assertEquals(done, LockedList.unlocked(done, setOf("a"), now))
    }

    /** 代班的響滿 10 分鐘、沒有人來按，過了半小時才解鎖：它響過了，不能說成沒有響 */
    @Test fun aRingNobodyAnsweredIsNotASilentAlarm() {
        val after = LockedList.unlocked(alarm("a", now - 30 * 60_000), emptySet(), now, rang = setOf("a"))
        assertEquals(WakeStatus.TIMED_OUT, after.status)
        assertEquals(now, after.finishedAt)
        // 才響 3 分鐘就解鎖：換成真正的鬧鐘接著響
        val three = alarm("a", now - 3 * 60_000)
        assertEquals(three, LockedList.unlocked(three, emptySet(), now, rang = setOf("a")))
        // 代班的也沒響到（整晚沒電）：才是沒有響
        val off = alarm("b", now - 30 * 60_000)
        assertEquals(off, LockedList.unlocked(off, emptySet(), now, rang = setOf("a")))
        // 鎖著時按過停止的還是算緊急停止
        assertEquals(WakeStatus.EMERGENCY, LockedList.unlocked(alarm("a", now - 30 * 60_000), setOf("a"), now, rang = setOf("a")).status)
    }

    /** 還沒解鎖時 07:00 和 07:03 各響一個：按一次緊急停止，解鎖後兩個都不再響；還沒到時間的照樣留著 */
    @Test fun oneStopIsEnoughForEverythingThatAlreadyRang() {
        val alarms = listOf(alarm("first", now - 3 * 60_000), alarm("second", now), alarm("later", now + hour))
        val stopped = LockedList.due(LockedList.read(LockedList.write(alarms), now), now)
        assertEquals(listOf(WakeStatus.EMERGENCY, WakeStatus.EMERGENCY, WakeStatus.SCHEDULED), alarms.map { LockedList.unlocked(it, stopped, now).status })
    }
}
