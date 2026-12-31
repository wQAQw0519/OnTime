package com.example.myapplicationproject

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.wake.WakeTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

/** 行程和「算時間」記住的東西存得進去、讀得回來。用自己的檔案，不動 App 裡的資料。 */
@RunWith(AndroidJUnit4::class)
class PlanStorageTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val filename = "plan_storage_test"
    private lateinit var zone: TimeZone
    private val store get() = PlanStore(context, filename)

    @Before fun fresh() { zone = TimeZone.getDefault(); clean() }
    @After fun clean() {
        TimeZone.setDefault(zone)
        context.getSharedPreferences(filename, Context.MODE_PRIVATE).edit().clear().commit()
        context.deleteDatabase("$filename.db")
    }

    @Test fun tripRemembersItsDayAndHowOften() {
        val base = Trip(id = "t", destinationName = "公司", wall = "2026-12-31T09:00", weekdays = 0b0101010, createdAt = 1)
        DatabaseHelper(context, "$filename.db").use { db ->
            TripRepeat.entries.forEach { kind ->
                val trip = base.copy(repeat = kind, remindDeparture = kind == TripRepeat.ONCE, remindEveningBefore = kind != TripRepeat.ONCE)
                db.insertTrip(trip)
                assertEquals(trip, db.getTrips().single())
            }
        }
    }

    @Test fun everyPlaceKeepsItsOwnPosition() {
        store.setPlace("學校", 23.5, 120.4)
        store.setPlace("公司", 23.6, 120.5)
        assertEquals(23.5 to 120.4, store.place("學校"))
        assertEquals(23.6 to 120.5, store.place(" 公司 "))
        assertNull(store.place("牙醫"))
    }

    @Test fun arrivalStaysOnTheLocalClockAfterFlying() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Taipei"))
        store.arriveAt = WakeTime.instant("2026-12-31T09:00", TimeZone.getDefault())!!
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertEquals(WakeTime.instant("2026-12-31T09:00", TimeZone.getDefault()), store.arriveAt)
    }

    /** 舊版只存了時刻。更新後第一次打開就補記當地幾點，之後換時區才不會跑掉（首頁會以為鬧鐘和出門是分開設的） */
    @Test fun anOldArrivalAlsoStaysOnTheLocalClock() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Taipei"))
        val nine = WakeTime.instant("2026-12-31T09:00", TimeZone.getDefault())!!
        context.getSharedPreferences(filename, Context.MODE_PRIVATE).edit().putLong("arriveAt", nine).commit()
        assertEquals("更新後第一次打開，時間不能變", nine, store.arriveAt)
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
        assertEquals("2026-12-31T09:00", WakeTime.wall(store.arriveAt, TimeZone.getDefault()))
    }

    @Test fun routineRemembersTheArrivalClock() {
        val r = Routine("學校", listOf(Leg(Mode.SCOOTER, 20)), listOf(PrepItem("換衣服", 5)), 10, arrive = 8 * 60 + 10, fixed = mapOf("停車" to 0))
        store.last = r
        store.saveNamed("上課日", r)
        assertEquals(r, store.last)
        assertEquals(r, store.named()["上課日"])
        // 舊版存的流程沒有這一項：-1 代表不知道，畫面就用原本的時間
        assertEquals(-1, Routine().arrive)
    }

    /** 路上的分鐘數是查來的還是自己填的，跟著那段路一起記 */
    @Test fun aLookedUpTimeIsRememberedWithItsLeg() {
        val r = Routine("公司", listOf(Leg(Mode.SCOOTER, 20, looked = true), Leg(Mode.WALK, 5)))
        store.last = r
        assertEquals(r, store.last)
    }

    /** 舊版把「查到 20 分」另外記在一邊。更新後第一次打開，機車的 20 分還是查來的；自己改成 25 分的就不是 */
    @Test fun anOlderVersionsLookedUpTimeIsStillKnown() {
        fun before(mins: Int) = context.getSharedPreferences(filename, Context.MODE_PRIVATE).edit().clear().putInt("looked_SCOOTER", 20)
            .putString("last", """{"destination":"公司","legs":[{"mode":"SCOOTER","mins":$mins},{"mode":"WALK","mins":5}],"prep":[],"snooze":0,"walk":"SLOW"}""").commit()
        before(20)
        assertEquals(listOf(true, false), store.last.legs.map { it.looked })
        before(25)
        assertEquals(listOf(false, false), store.last.legs.map { it.looked })
    }

    /** 改過的停車是那種交通工具的：在「我的習慣」換了交通工具就重新估，只改分鐘數就留著 */
    @Test fun myOwnMinutesBelongToThatWayOfTravelling() {
        store.last = Routine("學校", listOf(Leg(Mode.SCOOTER, 20)), fixed = mapOf("停車" to 0))
        store.habit { it.copy(legs = listOf(Leg(Mode.SCOOTER, 25)), snoozeMins = 5) }
        assertEquals(mapOf("停車" to 0), store.start.fixed)
        store.habit { it.copy(legs = listOf(Leg(Mode.CAR, 25))) }
        assertEquals(emptyMap<String, Int>(), store.start.fixed)
    }

    @Test fun routeLookupNeedsConsentAndItCanBeTakenBack() {
        assertFalse(store.routeOk)
        store.routeOk = true
        assertTrue(store.routeOk)
        store.routeOk = false
        assertFalse(store.routeOk)
    }

    @Test fun weeklyDaysAreRemembered() {
        assertEquals(0, store.days)
        store.days = 0b0111110
        assertEquals(0b0111110, store.days)
    }
}
