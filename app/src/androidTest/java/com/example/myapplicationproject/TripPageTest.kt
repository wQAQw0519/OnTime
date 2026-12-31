package com.example.myapplicationproject

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.receiver.ReminderReceiver
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.wake.WakeTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/** 「出門」頁的打卡，和「紀錄」頁從打卡得到的建議 */
@RunWith(AndroidJUnit4::class)
class TripPageTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() { borrowed = Borrowed(c, "plan_prefs"); screen = Screen() }
    @After fun close() {
        screen.close()
        DatabaseHelper(c).use { it.writableDatabase.delete(DatabaseHelper.TABLE_TRIP_LOG, "${DatabaseHelper.COLUMN_LOG_TRIP_ID} = ?", arrayOf(ID)) }
        borrowed.giveBack()
    }

    /** 一小時後要到 */
    private fun trip(place: String, ways: String) = (System.currentTimeMillis() + 3_600_000L).let { at ->
        Trip(id = ID, destinationName = place, transportMode = ways, arrivalDeadline = at, wall = WakeTime.wall(at, TimeZone.getDefault()), prepMins = 10, travelMins = 20,
            lastMileMins = if (ways == "走路") 0 else 5, bufferMins = 0, mustBringItems = "", repeat = TripRepeat.ONCE)
    }
    private fun logs() = DatabaseHelper(c).use { it.getTripLogsByTripId(ID) }

    @Test fun theRecordRemembersHowIWent() {
        borrowed.only(trip("公司", "機車＋走路"))
        screen.open(TripFragment())
        listOf("開始準備", "我出門了", "停好車、下車了", "到了").forEach { screen.tap(it) }
        screen.waitFor("・下車後走路 1 分鐘")
        assertEquals(true to "機車＋走路", logs().single().let { it.isComplete to it.transportMode })
    }

    @Test fun onFootThereIsNothingToGetOff() {
        borrowed.only(trip("公司", "走路"))
        screen.open(TripFragment())
        screen.waitFor("・路上 20 分鐘")
        assertFalse(screen.shows("停好車、下車了"))
        listOf("開始準備", "我出門了", "到了").forEach { screen.tap(it) }
        screen.waitFor("到了！這次花了")
        assertFalse(screen.shows("下車後"))
        assertEquals(Triple(true, 0, "走路"), logs().single().let { Triple(it.isComplete, it.actualLastMileMins, it.transportMode) })
    }

    /** 這五天都去了這裡，路上都花這麼久 */
    private fun record(place: String, travel: Int) = DatabaseHelper(c).use { db -> for (n in 1..5) (System.currentTimeMillis() - n * 86_400_000L).let { end ->
        db.insertTripLog(TripLog(id = "$place$n", tripId = ID, tripTitle = place, dateText = WakeTime.wall(end, TimeZone.getDefault()).take(10).replace('-', '/'), startPrepTime = end - (travel + 33) * 60_000L,
            leftHomeTime = end - (travel + 8) * 60_000L, parkedTime = end - 8 * 60_000L, arrivedTime = end, actualPrepMins = 25, actualTravelMins = travel, actualLastMileMins = 8,
            actualTotalMins = travel + 33, isComplete = true, transportMode = "機車＋走路")) } }

    /** 五次都是去學校。改成去公司之後，不能拿去學校花的時間來建議 */
    @Test fun adviceIsOnlyForWhereIAmGoingNow() {
        record("學校", 50)
        borrowed.only(trip("學校", "機車＋走路"))
        screen.open(RecordsFragment())
        screen.waitFor("依你最近 5 次去學校的紀錄")
        screen.waitFor("路上 50 分鐘")

        borrowed.only(trip("公司", "機車＋走路"))
        screen.open(TripFragment())
        screen.waitFor("・路上 20 分鐘")
        assertFalse(screen.shows("上次實際花了") || screen.shows("差了一些"))
        screen.open(RecordsFragment())
        screen.waitFor("去公司再打卡 5 次")
        assertFalse(screen.shows("照這個建議調整行程"))
        assertTrue("以前的紀錄還看得到", screen.shows("已經記了 5 次出門"))

        record("公司", 30)
        screen.open(TripFragment())
        screen.waitFor("上次實際花了 63 分鐘"); screen.waitFor("差了一些")
        screen.open(RecordsFragment())
        screen.waitFor("依你最近 5 次去公司的紀錄")
        screen.waitFor("路上 30 分鐘")
    }

    /** 手機空間滿了：要說存不進去，不能當掉，也不能說存好了；打過的卡都還在，清出空間再按一次就好 */
    @Test fun whatCannotBeSavedIsSaidAndNothingIsLost() {
        borrowed.only(trip("公司", "機車"))
        screen.open(TripFragment())
        listOf("開始準備", "我出門了", "停好車、下車了").forEach { screen.tap(it) }
        TestPhone.full {
            screen.tap("到了"); screen.told("存不進手機")
            assertTrue(screen.shows("✓ 已停車或下車"))
            screen.tap("出門時間提醒"); screen.told("存不進手機")
            screen.tap("不用這個行程了"); screen.tap("不用了"); screen.told("存不進手機")
            assertTrue("還在這一頁", screen.shows("去公司"))
        }
        screen.tap("到了"); screen.waitFor("到了！這次花了")
        assertEquals(1, logs().size)
        TestPhone.full { screen.tap("按錯了"); screen.told("存不進手機") }
        assertEquals("沒有刪掉，就不能把打卡也放回去", 1 to false, logs().size to CheckInStore.load(c).gone)
    }

    @Test fun adviceThatCannotBeSavedChangesNothing() {
        record("公司", 50)
        borrowed.only(trip("公司", "機車＋走路"))
        screen.open(RecordsFragment())
        TestPhone.full { screen.tap("照這個建議調整行程"); screen.told("存不進手機") }
        assertEquals(20, DatabaseHelper(c).use { it.getTrips().single().travelMins })
    }

    /** 首頁時間線下面的「今天去公司」看起來是同一塊，點了也要打開 */
    @Test fun theWordsUnderTheTimesOpenTheTripToo() {
        val trip = trip("公司", "機車")
        borrowed.only(trip)
        screen.open(TripFragment()); screen.waitFor("去公司"); screen.onMain { screen.activity.closeDetailFragment() } // 首頁重讀
        screen.tap("${DayWords.day(trip.arrivalDeadline, System.currentTimeMillis())}去公司")
        screen.waitFor("出門打卡")
    }

    /** 「該出門了」有沒有排在系統裡 */
    private fun waiting() = PendingIntent.getBroadcast(c, TripScheduler.REQUEST_CODE_DEPARTURE, Intent(c, ReminderReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null

    /** 出門打卡之後就不會再提醒出門，所以按錯了一定要改得回來 */
    @Test fun aStepTappedByMistakeCanBeTakenBack() {
        borrowed.only(trip("公司", "機車"))
        screen.open(TripFragment())
        listOf("開始準備", "我出門了", "停好車、下車了").forEach { screen.tap(it) }
        screen.tap("✓ 已出門")
        screen.waitFor("這一步和後面按過的都會取消")
        screen.tap("取消這一步")
        screen.waitFor("我出門了"); screen.waitFor("停好車、下車了")
        CheckInStore.load(c).let { assertTrue("前面的還在", it.startPrep != null); assertFalse(it.gone) }
    }

    @Test fun arrivedTappedByMistakeCanBeTakenBack() {
        borrowed.only(trip("公司", "機車"))
        TripScheduler.rescheduleCurrentTrip(c)
        screen.open(TripFragment())
        screen.tap("開始準備"); screen.tap("到了")
        screen.tap("按錯了")
        screen.until("這一趟還在") { logs().isEmpty() && screen.shows("去公司") && screen.shows("✓ 已開始準備") }
        screen.until("出門照樣提醒") { waiting() }
    }

    /** 「到了」的視窗開著時剛好換了一分鐘，底下那一頁會重讀，看到行程結束了。不能就這樣把頁面關掉：按「按錯了」會沒有反應，紀錄也留著 */
    @Test fun theMinuteChangingWhileItAsksDoesNotLoseTheUndo() {
        borrowed.only(trip("公司", "機車"))
        TripScheduler.rescheduleCurrentTrip(c)
        screen.open(TripFragment())
        screen.tap("開始準備"); screen.tap("到了")
        screen.waitFor("按錯了")
        // 和每分鐘那一次走同一條路，不用等到真的換分鐘
        screen.onMain { screen.activity.supportFragmentManager.setFragmentResult("plan_saved", Bundle()) }
        Thread.sleep(1_000)
        screen.tap("按錯了")
        screen.until("這一趟還在") { logs().isEmpty() && screen.shows("去公司") && screen.shows("✓ 已開始準備") }
        screen.until("出門照樣提醒") { waiting() }
    }

    /** 問「不用這個行程了？」的時候行程剛好過期，這一頁會自己關掉。視窗要一起收掉，留著的話一回答就閃退 */
    @Test fun theTripEndingWhileItAsksIsNoTrouble() {
        borrowed.only(trip("公司", "機車"))
        screen.open(TripFragment())
        screen.tap("不用這個行程了")
        screen.waitFor("先不要")
        borrowed.only(trip("公司", "機車").let { it.copy(arrivalDeadline = it.arrivalDeadline - 2 * 86_400_000L, wall = WakeTime.wall(it.arrivalDeadline - 2 * 86_400_000L, TimeZone.getDefault())) })
        screen.onMain { screen.activity.supportFragmentManager.setFragmentResult("plan_saved", Bundle()) }
        screen.until("回到首頁，視窗也收掉了") { screen.shows("要去哪裡？") && !screen.shows("先不要") }
    }

    /** 提早到了：原本排好的「該出門了」不能再響 */
    @Test fun arrivingEarlyCancelsTheLeaveReminder() {
        borrowed.only(trip("公司", "機車"))
        TripScheduler.rescheduleCurrentTrip(c)
        assertTrue(waiting())
        screen.open(TripFragment())
        screen.tap("到了")
        screen.waitFor("有幾步沒按到")
        screen.until("出門提醒取消") { !waiting() }
    }

    private companion object { const val ID = "trip-page-test" }
}
