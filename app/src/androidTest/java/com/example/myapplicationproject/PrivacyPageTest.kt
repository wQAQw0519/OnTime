package com.example.myapplicationproject

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.wake.Note
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeKind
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
import java.io.File
import java.util.TimeZone
import java.util.UUID

/** 位置會去哪裡要寫實話；答應過的可以收回；刪掉就真的都不見；隱私權政策在 App 裡看得到。 */
@RunWith(AndroidJUnit4::class)
class PrivacyPageTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen

    @Before fun open() {
        borrowed = Borrowed(c, "plan_prefs", "geofence_prefs", "surprise", "remote")
        PlanStore(c).last = Routine("公司", listOf(Leg(Mode.SCOOTER, 20)), emptyList(), 10, arrive = 9 * 60)
        GeofenceHelper.setHome(c, 23.4791, 120.4411)
        PlanStore(c).setPlace("公司", 23.4827, 120.4672)
        screen = Screen()
    }
    @After fun close() { screen.close(); borrowed.giveBack() }

    @Test fun thePagesSayWhereMyLocationReallyGoes() {
        screen.open(AutoCheckInFragment())
        screen.waitFor("位置會傳到哪裡")
        assertFalse(screen.shows("哪裡都不會"))
        assertTrue(screen.shows("把住處和目的地的座標傳出去"))
        assertTrue(screen.shows("OpenStreetMap"))
        screen.open(DataFragment())
        screen.waitFor("會連到外面的時候")
        assertTrue(screen.shows("FOSSGIS"))
        assertTrue(screen.shows("地圖圖片"))
    }

    /** 別的 App 只能打開首頁，不能直接叫醒、排提醒或打開裡面的頁面（要系統才有的權限才叫得動的不算） */
    @Suppress("DEPRECATION")
    @Test fun otherAppsCanOnlyOpenTheFrontPage() {
        val parts = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS)
        val open = parts.activities.orEmpty().filter { it.exported && it.permission == null }.map { it.name } +
            parts.services.orEmpty().filter { it.exported && it.permission == null }.map { it.name } +
            parts.receivers.orEmpty().filter { it.exported && it.permission == null }.map { it.name } +
            parts.providers.orEmpty().filter { it.exported }.map { it.name }
        assertEquals(listOf(MainActivity::class.java.name), open.filter { it.startsWith("com.example.") || it.startsWith("tw.ontimeteam.") })
    }

    @Test fun thePageListsEverythingTheFriendServerGets() {
        screen.open(DataFragment())
        screen.waitFor("交給朋友伺服器")
        listOf("暱稱", "好友關係", "幾點起床", "時區", "驚喜包", "留言", "錄音", "起床了沒", "貪睡幾次", "回朋友的那句話").forEach { assertTrue("沒寫到「$it」", screen.shows(it)) }
    }

    /** 我自己設的鬧鐘，和那一晚朋友給的東西 */
    private fun night(at: Long, status: WakeStatus): WakeAlarm {
        val alarm = WakeAlarm("privacy:" + UUID.randomUUID(), WakeStore.SELF, WakeStore.SELF, at, TimeZone.getDefault().id, "起床", "", "gentle", true, WakeKind.MATH, WakeDifficulty.EASY, 3,
            false, 1, status = status, origin = at)
        WakeStore(c).use { it.insert(alarm) }
        WakeAudio.recording(c, "rec:pack-u-1").apply { parentFile!!.mkdirs(); writeText("x") }
        giftFor(c, alarm, "rec:pack-u-1", message = "起來吃早餐", notes = listOf(Note("u", "小橙", "快起來")))
        return alarm
    }
    private fun kept() = c.getSharedPreferences("surprise", 0).all.values.joinToString().let { all -> listOf("起來吃早餐", "快起來").filter { it in all } } + listOf("rec:pack-u-1").filter { WakeAudio.recording(c, it).exists() }
    private fun deleteMyRecords() {
        screen.open(DataFragment())
        screen.tap("刪除所有出門與鬧鐘紀錄")
        screen.tap("刪除")
        screen.waitFor("刪除所有出門與鬧鐘紀錄")
    }

    @Test fun deletingMyRecordsAlsoForgetsWhatFriendsLeft() {
        val alarm = night(System.currentTimeMillis() - 3_600_000, WakeStatus.COMPLETED)
        assertEquals(3, kept().size)
        deleteMyRecords()
        screen.until("紀錄刪掉") { WakeStore(c).use { it.get(alarm.id) } == null }
        screen.until("朋友留下的字和錄音也刪掉") { kept().isEmpty() }
    }

    @Test fun deletingMyRecordsKeepsTonightsGift() {
        val old = night(System.currentTimeMillis() - 3_600_000, WakeStatus.COMPLETED)
        val tonight = night(System.currentTimeMillis() + 3 * 3_600_000, WakeStatus.SCHEDULED)
        deleteMyRecords()
        screen.until("紀錄刪掉") { WakeStore(c).use { it.get(old.id) } == null }
        Thread.sleep(500)
        assertEquals(3, kept().size)
        assertEquals("p", Surprises.night(c)!!.winner)
        assertEquals(WakeStatus.SCHEDULED, WakeStore(c).use { it.get(tonight.id) }!!.status)
    }

    /** 手機空間滿了，沒有刪掉就不能說刪掉了 */
    @Test fun whatWasNotDeletedIsNotCalledDeleted() {
        val alarm = night(System.currentTimeMillis() - 3_600_000, WakeStatus.COMPLETED)
        TestPhone.full { deleteMyRecords(); screen.told("存不進手機") }
        assertEquals(WakeStatus.COMPLETED, WakeStore(c).use { it.get(alarm.id) }!!.status)
        deleteMyRecords(); screen.told("刪掉了")
    }

    @Test fun iCanTakeBackTheRouteLookup() {
        PlanStore(c).routeOk = true
        screen.open(DataFragment())
        screen.tap("幫我查路上要多久")
        assertFalse(PlanStore(c).routeOk)
        // 下次要查，會重新說明、重新問
        screen.open(PlanFragment())
        screen.tap("下一步")
        screen.tap("幫我查路上要多久")
        screen.waitFor("幫你查路上要多久？")
        screen.tap("我自己填")
        assertFalse(PlanStore(c).routeOk)
    }

    @Test fun deletingMyPlacesForgetsEveryOneOfThem() {
        PlanStore(c).setPlace("健身房", 23.4700, 120.4500)
        GeofenceHelper.setEnabled(c, true)
        // 看過的地圖也會透露住在哪一帶
        val tiles = File(c.cacheDir, "osmdroid/tiles/Mapnik/16/1/1.tile").apply { parentFile!!.mkdirs(); writeText("x") }
        screen.open(DataFragment())
        screen.tap("刪除住處和所有地點的位置")
        screen.tap("刪除")
        screen.until("住處刪掉") { GeofenceHelper.getHome(c) == null }
        screen.waitFor("刪除住處和所有地點的位置")
        assertEquals(listOf(null, null), listOf("公司", "健身房").map { PlanStore(c).place(it) })
        assertFalse(GeofenceHelper.isEnabled(c))
        screen.until("地圖暫存清掉") { !tiles.exists() }
        assertEquals("其他設定不動", "公司", PlanStore(c).last.destination)
    }

    @Test fun thePrivacyPolicyIsInsideTheApp() {
        screen.open(DataFragment())
        screen.tap("看隱私權政策")
        listOf("OnTime 隱私權政策", "只留在你手機的資料", "會用到你的位置的時候", "聯絡我們").forEach { screen.waitFor(it) }
        assertNull("沒有沒填完的空格", listOf("【", "##", "**").firstOrNull { screen.shows(it) })
    }
}
