package com.example.myapplicationproject

import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

/** 把手機時間往後調、又調回來（很多人玩遊戲會這樣）：明天早上的鬧鐘還是要響。 */
class ClockChangeTest {
    private val zone = TimeZone.getTimeZone("Asia/Taipei")
    private fun at(wall: String) = WakeTime.instant(wall, zone)!!
    private fun alarm(wall: String, status: WakeStatus, repeat: WakeRepeat = WakeRepeat.NONE, id: String = "a", ended: String = "") =
        WakeAlarm(id, "self", "self", at(wall), zone.id, "起床", "", "energy", true, WakeKind.MATH, WakeDifficulty.EASY, 3, false, 1, status = status,
            finishedAt = if (ended.isEmpty()) 0 else at(ended), repeat = repeat, renewed = status in WakeRules.terminals, wall = wall, origin = at(wall))
    private fun back(now: String, vararg all: WakeAlarm) = WakeRules.clockWentBack(all.toList(), at(now), zone)
    private fun shown(r: Pair<List<WakeAlarm>, List<String>>) = r.first.map { "${it.id} ${it.status} ${WakeTime.wall(it.triggerAt, zone)} ${it.wall}" } to r.second

    @Test fun anAlarmMissedWhileTheClockWasAheadRingsAfterAll() {
        val r = back("2027-01-04T22:00", alarm("2027-01-05T07:00", WakeStatus.MISSED, ended = "2027-01-05T10:00"))
        assertEquals(listOf("a ACCEPTED 2027-01-05T07:00 2027-01-05T07:00") to emptyList<String>(), shown(r))
        assertEquals(0L, r.first.single().finishedAt)
    }

    @Test fun aRepeatingAlarmComesBackToTomorrow() {
        // 調到三天後：明天那次被當成錯過，下一次排到第四天；調回來要改回明天，假的「錯過」也不留
        val r = back("2027-01-04T22:00", alarm("2027-01-05T07:00", WakeStatus.MISSED, WakeRepeat.DAILY, "a", ended = "2027-01-07T10:00"),
            alarm("2027-01-08T07:00", WakeStatus.SCHEDULED, WakeRepeat.DAILY, "a_r9"))
        assertEquals(listOf("a_r9 SCHEDULED 2027-01-05T07:00 2027-01-05T07:00") to listOf("a"), shown(r))
        val weekly = back("2027-01-04T22:00", alarm("2027-01-06T07:00", WakeStatus.MISSED, WakeRepeat.WEEKLY, "a", ended = "2027-01-07T10:00"),
            alarm("2027-01-13T07:00", WakeStatus.SCHEDULED, WakeRepeat.WEEKLY, "a_r9"))
        assertEquals(listOf("a_r9 SCHEDULED 2027-01-06T07:00 2027-01-06T07:00") to listOf("a"), shown(weekly))
    }

    @Test fun itRingsOnTheRealMorningEvenIfItRangWhileTheClockWasAhead() {
        val r = back("2027-01-04T22:00", alarm("2027-01-05T07:00", WakeStatus.EMERGENCY, WakeRepeat.DAILY, "a", ended = "2027-01-05T07:01"),
            alarm("2027-01-06T07:00", WakeStatus.SCHEDULED, WakeRepeat.DAILY, "a_r9"))
        assertEquals(listOf("a_r9 SCHEDULED 2027-01-05T07:00 2027-01-05T07:00") to emptyList<String>(), shown(r))
    }

    @Test fun theMorningThatJustRangDoesNotRingTwice() {
        // 對時只差一點點：07:05 關掉之後時間被調回 06:50，同一個早上不能再響一次
        assertEquals(emptyList<String>() to emptyList<String>(), shown(back("2027-01-05T06:50",
            alarm("2027-01-05T07:00", WakeStatus.COMPLETED, WakeRepeat.DAILY, "a", ended = "2027-01-05T07:05"),
            alarm("2027-01-06T07:00", WakeStatus.SCHEDULED, WakeRepeat.DAILY, "a_r9"))))
    }

    @Test fun nothingMovesWhenTheClockWasNeverChanged() {
        // 昨天響過、今天真的錯過、下週一才開始的每週鬧鐘、自己取消的：都不動
        assertEquals(emptyList<String>() to emptyList<String>(), shown(back("2027-01-05T12:00",
            alarm("2027-01-05T07:00", WakeStatus.MISSED, WakeRepeat.DAILY, "a", ended = "2027-01-05T11:00"),
            alarm("2027-01-06T07:00", WakeStatus.SCHEDULED, WakeRepeat.DAILY, "a_r9"),
            alarm("2027-01-18T07:00", WakeStatus.SCHEDULED, WakeRepeat.WEEKLY, "b"),
            alarm("2027-01-06T08:00", WakeStatus.CANCELLED, id = "c", ended = "2027-01-05T11:30"))))
    }
}
