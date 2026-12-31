package com.example.myapplicationproject

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.pet.PetIntroFragment
import com.example.myapplicationproject.pet.PetRules
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.receiver.ReminderReceiver
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanChoice
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.utils.WakePlan
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDetailFragment
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeEditorFragment
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 像使用者一樣一頁一頁按：選日期或每週固定、換鈴聲、選地圖、改鬧鐘、關提醒。 */
@RunWith(AndroidJUnit4::class)
class PlanPageTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone get() = TimeZone.getDefault()
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen
    private val routine = Routine("公司", listOf(Leg(Mode.SCOOTER, 20)), listOf(PrepItem("換衣服", 10)), 10, arrive = 9 * 60)
    private val style = WakeOwn("早安", "duck", true, WakeKind.COLOR, WakeDifficulty.NORMAL, 4, WakeCustom(), emptyList())

    @Before fun open() {
        borrowed = Borrowed(c, "plan_prefs", "geofence_prefs", "pet")
        PlanStore(c).last = routine
        screen = Screen()
    }
    @After fun close() { screen.close(); borrowed.giveBack() }

    private fun day(days: Int) = WakeTime.wall(System.currentTimeMillis() + days * 86_400_000L, zone).take(10)
    private fun plan(days: Int = 0, wall: String = day(2) + "T09:00") = PlanSync.confirm(c, PlanChoice(routine, WakeTime.instant(wall, zone)!!, days, style = style))
    private fun trip() = DatabaseHelper(c).use { it.getTrips().single() }
    /** 從第一步按到最後一步 */
    private fun toResult(says: String = "起床剛剛好") { repeat(3) { screen.tap("下一步") }; screen.tap("算起床時間"); screen.waitFor(says) }
    private fun save() { screen.tap("確認，設成鬧鐘"); screen.until("存好") { borrowed.mine().any { it.status == WakeStatus.SCHEDULED } }; screen.until("回到首頁") { !screen.shows("怎麼叫你") } }

    @Test fun iCanTypeWhereToGo() {
        PlanStore(c).last = routine.copy(destination = "")
        screen.open(PlanFragment())
        screen.type("去哪裡", "Office")
        screen.tap("後天")
        screen.tap("下一步")
        screen.waitFor("怎麼去？")
    }

    @Test fun theCatTakesTheNameIType() {
        PetStore(c).met = true
        screen.open(PetIntroFragment())
        screen.type(PetRules.NAME, "Mimi")
        screen.tap("就叫這個")
        screen.until("換成新名字") { PetStore(c).name == "Mimi" }
    }

    @Test fun choosingTheDayAfterTomorrowSetsThatDayOnly() {
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        screen.waitFor("鬧鐘只響這一次")
        save()
        assertEquals(TripRepeat.ONCE to day(2) + "T09:00", trip().let { it.repeat to it.wall })
        assertEquals(WakeRepeat.NONE, borrowed.mine().single().repeat)
    }

    @Test fun everyWeekRepeatsTheAlarmAndTheTrip() {
        screen.open(PlanFragment())
        screen.tap("每週固定")   // 一開始先勾週一到週五
        toResult()
        screen.waitFor("鬧鐘週一到週五都會響")
        save()
        assertEquals(TripRepeat.WEEKLY to 0b0111110, trip().let { it.repeat to it.weekdays })
        assertEquals(WakeRepeat.WEEKDAYS, borrowed.mine().single().repeat)
        // 再打開：記得上次是每週固定
        screen.open(PlanFragment())
        screen.waitFor("每週哪幾天")
    }

    /** 關掉再打開「算時間」 */
    private fun openAgain() { screen.onMain { screen.activity.closeDetailFragment() }; screen.open(PlanFragment()) }

    /** 自己加的準備項目：算進起床時間，下次打開也記得要多久 */
    @Test fun whatIAddMyselfCountsAndIsRemembered() {
        val at = WakeTime.instant(day(2) + "T09:00", zone)!!
        screen.open(PlanFragment())
        screen.tap("後天")
        repeat(2) { screen.tap("下一步") }
        screen.tap("自己加")
        screen.type("例如：遛狗", "Dog")
        screen.tap("加入")
        screen.waitFor("每件要多久")
        screen.tap("Dog增加")   // 先當成 10 分，按一下加 5 分
        screen.tap("下一步"); screen.tap("算起床時間"); screen.waitFor("起床剛剛好")
        save()
        val mine = routine.copy(prep = routine.prep + PrepItem("Dog", 15))
        assertEquals(PlanChoice(mine, at, 0, style = style).plan(System.currentTimeMillis()).wakeAt, borrowed.mine().single().triggerAt)
        assertEquals(mine.prep, PlanStore(c).last.prep)
        // 下次換一份流程再加同一件事，直接就是 15 分
        PlanStore(c).last = routine
        openAgain()
        repeat(2) { screen.tap("下一步") }
        screen.tap("自己加")
        screen.type("例如：遛狗", "Dog")
        screen.tap("加入")
        screen.waitFor("15 分")
    }

    /** 常用流程：存起來，之後點一下全部填好，按住可以刪除 */
    @Test fun aSavedRoutineFillsEverythingInAndCanBeDeleted() {
        val at = WakeTime.instant(day(2) + "T09:00", zone)!!
        screen.open(PlanFragment())
        toResult()
        screen.tap("存成常用流程")
        screen.type("例如：上課日", "Class")
        screen.tap("儲存")
        screen.told("已存成「Class」")
        // 後來算過別的地方，再打開時填的是那一次
        PlanStore(c).last = Routine("超市", listOf(Leg(Mode.WALK, 5)), arrive = 18 * 60)
        openAgain()
        screen.waitFor("18:00")
        screen.tap("Class")
        screen.waitFor("09:00")
        screen.tap("後天")
        toResult()
        save()
        assertEquals(PlanChoice(routine, at, 0, style = style).plan(System.currentTimeMillis()).wakeAt, borrowed.mine().single().triggerAt)
        assertEquals(routine, PlanStore(c).last)
        openAgain()
        screen.hold("Class")
        screen.waitFor("刪除「Class」？")
        screen.tap("刪除")
        screen.until("常用流程不見了") { !screen.shows("Class") && !screen.shows("常用流程") }
        assertEquals(emptyMap<String, Routine>(), PlanStore(c).named())
    }

    /** 「早 5 分」「晚 5 分」改的只有起床，出門和幾點要到都不變；按中間那顆就回到建議 */
    @Test fun earlierOrLaterMovesTheAlarmButNotTheArrival() {
        val at = WakeTime.instant(day(2) + "T09:00", zone)!!
        fun clock(adjust: Int) = DayWords.clock(PlanChoice(routine, at, 0, adjust, style = style).plan(System.currentTimeMillis()).wakeAt)
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        screen.waitFor(clock(0))
        screen.tap("早 5 分"); screen.waitFor("已提早 5 分"); screen.waitFor(clock(-5))
        screen.tap("晚 5 分"); screen.waitFor("照建議"); screen.waitFor(clock(0))
        screen.tap("晚 5 分"); screen.waitFor("已延後 5 分"); screen.waitFor(clock(5))
        screen.tap("已延後 5 分"); screen.waitFor("照建議"); screen.waitFor(clock(0))
        screen.tap("早 5 分"); screen.waitFor("已提早 5 分")
        save()
        assertEquals(PlanChoice(routine, at, 0, -5, style = style).plan(System.currentTimeMillis()).wakeAt, borrowed.mine().single().triggerAt)
        assertEquals(-5, PlanStore(c).adjust)
        assertEquals(day(2) + "T09:00", trip().wall)
    }

    /** 晚 5 分起床是從賴床扣的：還是同一個時間出門，之後只能再賴 5 分。不然照樣貪睡兩次就來不及 */
    @Test fun gettingUpLaterLeavesLessToSnooze() {
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        screen.tap("晚 5 分"); screen.waitFor("還能賴床 5 分")
        assertFalse("還在賴床的時間裡，不會遲到", screen.shows("可能會遲到"))
        save()
        assertEquals(5, borrowed.mine().single().buffer)
    }

    /** 硬要比「開始準備」還晚起床：畫面上會同時有兩個對不上的時間，要直接講太趕了。09:00 到、走路 25 分、準備 10 分，是另外手算的 */
    @Test fun gettingUpAfterItIsTimeToPrepareSaysSo() {
        PlanStore(c).last = routine.copy(legs = listOf(Leg(Mode.WALK, 20)))
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        repeat(3) { screen.tap("晚 5 分") }
        screen.waitFor("08:30")
        screen.waitFor("08:25 就要開始準備，這樣可能會遲到")
        screen.waitFor("起床會太趕")
        assertFalse(screen.shows("起床剛剛好"))
    }

    /** 七種交通方式在畫面上都走一遍：09:00 到、路上 20 分、準備 10 分、賴床 10 分。數字是另外手算的，不拿 App 自己算的來比 */
    @Test fun everyWayOfTravellingShowsItsOwnEstimates() {
        class Way(val mode: Mode, val rush: Int, val weekend: Int, val park: Int, val wait: Int, val road: Int = 20)
        val ways = listOf(Way(Mode.WALK, 0, 0, 0, 0, road = 25), Way(Mode.BIKE, 0, 0, 2, 0), Way(Mode.SCOOTER, 4, 1, 4, 0), Way(Mode.CAR, 7, 1, 8, 0),
            Way(Mode.BUS, 5, 1, 0, 10), Way(Mode.TRAIN, 0, 0, 0, 10), Way(Mode.METRO, 0, 0, 0, 5))
        assertEquals(Mode.entries, ways.map { it.mode })   // 多一種交通方式就要跟著補
        val weekend = java.time.LocalDate.parse(day(2)).dayOfWeek.value > 5
        for (w in ways) {
            PlanStore(c).last = routine.copy(legs = listOf(Leg(w.mode, 20)))
            openAgain()
            screen.tap("後天")
            toResult()
            val jam = if (weekend) w.weekend else w.rush
            val wake = 9 * 60 - (w.road + jam + w.park + w.wait) - 10 - 10
            screen.waitFor("%02d:%02d".format(wake / 60, wake % 60))
            mapOf("塞車放寬" to jam, "停車" to w.park, "等車轉乘" to w.wait).forEach { (name, mins) -> assertEquals("${w.mode.label}：$name", mins > 0, screen.shows(name)) }
        }
    }

    /** 走路加公車這種好幾段的路不會查：一開始就講清楚要自己填，每一段各有一格，不放按了也沒用的按鈕。只剩一段就可以查 */
    @Test fun withSeveralPartsItAsksMeToFillInEachOne() {
        PlanStore(c).last = routine.copy(legs = listOf(Leg(Mode.WALK, 10), Leg(Mode.BIKE, 25)))
        openAgain()
        screen.tap("下一步")
        screen.waitFor("平常要多久")
        assertTrue("要講清楚", screen.shows("有好幾段路時我不會查，請自己填每一段平常要多久，我會記住。"))
        assertFalse("按了也查不到", screen.shows("幫我查路上要多久"))
        assertEquals("每一段各有一格", listOf(true, true), listOf("10 分", "25 分").map { screen.shows(it) })
        screen.onMain { screen.activity.closeDetailFragment() }
        PlanStore(c).last = routine.copy(legs = listOf(Leg(Mode.BIKE, 25)))
        screen.open(PlanFragment())
        screen.tap("下一步")
        screen.waitFor("幫我查路上要多久")
        assertFalse(screen.shows("有好幾段路時我不會查"))
    }

    /** 腳踏車、走路也查得到路上要多久。真的連到免費的路線伺服器，查的是公開地標（嘉義火車站到嘉義大學蘭潭校區）；連不到就不算測過 */
    @Test fun bikeAndWalkingTimesCanBeLookedUp() {
        fun look(mode: Mode): Int {
            PlanStore(c).last = routine.copy(legs = listOf(Leg(mode, 1)))
            openAgain()
            screen.tap("後天"); screen.tap("下一步")
            screen.tap("幫我查路上要多久")
            screen.until("查完", 25_000) { screen.shows("已填入估計值") || screen.shows("查不到路線") }
            assumeTrue("連不到路線伺服器", screen.shows("已填入估計值"))
            screen.waitFor("OpenStreetMap")   // 資料來源要寫出來
            repeat(2) { screen.tap("下一步") }; screen.tap("算起床時間"); screen.waitFor("起床剛剛好")
            save()
            return PlanStore(c).last.legs.single { it.mode == mode }.mins
        }
        GeofenceHelper.setHome(c, 23.4791, 120.4411)
        PlanStore(c).apply { setPlace("公司", 23.4690, 120.4860); routeOk = true }
        val bike = look(Mode.BIKE); val walk = look(Mode.WALK)
        assertTrue("五公里多，腳踏車 $bike 分、走路 $walk 分", bike in 10..60 && walk in 50..150 && walk > bike)
    }

    /** 上次去公司的 20 分是查來的 */
    private fun lookedUpBefore() { PlanStore(c).last = routine.copy(legs = routine.legs.map { it.copy(looked = true) }) }

    /** 查來的時間，下次打開還是標「估計值」，睡前才知道要重查。自己改過一分鐘，就是自己填的 */
    @Test fun aLookedUpTimeIsStillMarkedNextTime() {
        lookedUpBefore()
        screen.open(PlanFragment())
        screen.tap("下一步")
        screen.waitFor("機車（估計值）")
        screen.tap("機車（估計值）增加")
        screen.until("自己改的不再標估計") { !screen.shows("機車（估計值）") }
    }

    /** 查來的是去公司要多久。改成去別的地方，就不算查到的，也提醒他分鐘數還是舊的 */
    @Test fun aLookedUpTimeBelongsToThatPlace() {
        lookedUpBefore()
        screen.open(PlanFragment())
        screen.type("去哪裡", "Office")
        screen.tap("下一步")
        screen.waitFor("這是去「公司」的時間")
        assertFalse(screen.shows("（估計值）"))
        screen.tap("機車增加")
        screen.until("改過就不用再提醒") { !screen.shows("這是去「公司」的時間") }
    }

    /** 按下「幫我查」，伺服器還沒回答。住處和公司是公開地標 */
    private fun lookUp(routes: SlowRoutes): (Int) -> Unit {
        GeofenceHelper.setHome(c, 23.4791, 120.4411)
        PlanStore(c).apply { setPlace("公司", 23.4690, 120.4860); routeOk = true }
        screen.open(PlanFragment())
        screen.tap("後天"); screen.tap("下一步")
        screen.tap("幫我查路上要多久")
        screen.waitFor("查詢中…")
        return routes.asked()
    }

    /** 還在查的時候去換鈴聲再回來：按鈕不能一直停在「查詢中…」，要能再查一次 */
    @Test fun leavingWhileItLooksUpDoesNotLockTheButton() = SlowRoutes().use { routes ->
        val first = lookUp(routes)
        repeat(2) { screen.tap("下一步") }; screen.tap("算起床時間"); screen.tap("換鈴聲和小遊戲")
        screen.tap("‹ 返回")
        screen.waitFor("怎麼叫你")
        first(33)
        repeat(3) { screen.tap("‹ 上一步") }
        screen.tap("幫我查路上要多久")
        routes.asked()(40)
        screen.waitFor("已填入估計值")
        assertTrue(screen.shows("40 分"))
    }

    /** 翻到最後一頁才查到：畫面上的時間跟著改，按確認設的就是看到的那個時間 */
    @Test fun anAnswerThatComesOnTheLastPageChangesTheTimeShown() = SlowRoutes().use { routes ->
        val answer = lookUp(routes)
        repeat(2) { screen.tap("下一步") }; screen.tap("算起床時間"); screen.waitFor("起床剛剛好")
        answer(40)
        // 09:00 到、機車 40、停車 4、塞車平日 8 假日 1、準備 10、賴床 10
        val wake = if (java.time.LocalDate.parse(day(2)).dayOfWeek.value > 5) "07:55" else "07:48"
        screen.waitFor(wake)
        save()
        assertEquals(wake, DayWords.clock(borrowed.mine().single().triggerAt))
    }

    /** 查到一半改成去別的地方：查到的是舊地方的時間，不能填進來 */
    @Test fun anAnswerForTheOldPlaceIsNotUsed() = SlowRoutes().use { routes ->
        val answer = lookUp(routes)
        screen.tap("‹ 上一步")
        screen.type("去哪裡", "Office")
        answer(40)
        Thread.sleep(1500)
        screen.tap("下一步")
        screen.waitFor("20 分")
        assertFalse(screen.shows("40 分"))
    }

    /** 等的時候自己先填了：照自己填的，查到的只說給他聽 */
    @Test fun whatITypeWhileWaitingIsKept() = SlowRoutes().use { routes ->
        val answer = lookUp(routes)
        screen.tap("機車增加")
        answer(40)
        screen.waitFor("查到大約 40 分，先照你填的")
        assertTrue(screen.shows("21 分"))
    }

    /** 找一個要到的時間：照建議該起床的時間已經過了，但還來得及出門 */
    private fun tooLateToWake(): Long = generateSequence(System.currentTimeMillis() / 60_000 * 60_000 + 20 * 60_000L) { it + 60_000 }
        .first { WakePlan.plan(it, routine.legs, routine.prep, routine.snoozeMins, routine.walk).leaveAt >= System.currentTimeMillis() + 8 * 60_000L }
    private fun askFor(at: Long) {
        PlanStore(c).last = routine.copy(arrive = WakeTime.wall(at, zone).takeLast(5).let { it.take(2).toInt() * 60 + it.takeLast(2).toInt() })
        screen.open(PlanFragment())
    }

    /** 早上 8 點多才設「每週 9 點要到」：今天來不及叫了，從下一次開始響 */
    @Test fun aWeeklyPlanStartsNextTimeWhenTodayIsTooLate() {
        PlanStore(c).days = 0b1111111
        val at = tooLateToWake()
        askFor(at)
        screen.tap("每週固定")
        val now = System.currentTimeMillis()
        screen.waitFor("${DayWords.day(at, now)}來不及叫了，下一次是${DayWords.day(at + 86_400_000L, now)}")   // 平常是今天、明天；快半夜 12 點時是明天、後天
        toResult()
        screen.waitFor("明天")
        screen.waitFor("鬧鐘每天都會響")
        save()
        val alarm = borrowed.mine().single()
        assertEquals(WakeRepeat.DAILY, alarm.repeat)
        assertTrue("今天的時間過了，要排明天", alarm.triggerAt > System.currentTimeMillis() + 20 * 3_600_000L)
    }

    /** 比建議的時間早起，或起床後才想到要設：不用鬧鐘，只要提醒出門 */
    @Test fun whenIAmAlreadyUpItOnlyRemindsMeToLeave() {
        val old = plan()
        val at = tooLateToWake()
        askFor(at)
        screen.tap(DayWords.day(at, System.currentTimeMillis()))
        toResult("出門剛剛好")
        screen.waitFor("已經過了")
        assertFalse("過去的時間不能設鬧鐘", screen.shows("確認，設成鬧鐘"))
        screen.tap("我起床了，提醒我出門就好")
        screen.waitFor("上次設的鬧鐘要換掉嗎")   // 後天的還沒響，不能默默取消
        assertEquals("還沒答應之前不能動", old, WakeStore(c).use { it.get(old.id) })
        screen.tap("換掉舊的")
        screen.until("回到首頁") { !screen.shows("我幫你估的") }
        assertEquals("換掉的那個行程，鬧鐘也要停", WakeStatus.CANCELLED, WakeStore(c).use { it.get(old.id) }!!.status)
        assertTrue("不設新的鬧鐘", borrowed.mine().none { it.status in WakeRules.pending })
        assertEquals(TripRepeat.ONCE to at, trip().let { it.repeat to it.arrivalDeadline })
        assertNotNull("出門提醒要排好", PendingIntent.getBroadcast(c, TripScheduler.REQUEST_CODE_DEPARTURE, Intent(c, ReminderReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE))
    }

    /** 後天的鬧鐘還沒響，又算了明天的：後天那個不能默默不見 */
    @Test fun anAlarmOnAnotherDayIsNotReplacedWithoutAsking() {
        val old = plan()
        screen.open(PlanFragment())
        screen.tap("明天")
        toResult()
        screen.tap("確認，設成鬧鐘")
        screen.waitFor("上次設的鬧鐘要換掉嗎")
        assertEquals("還沒答應之前不能動", old, WakeStore(c).use { it.get(old.id) })
        screen.tap("兩個都留著")
        screen.until("兩天都會叫") { borrowed.mine().count { it.status == WakeStatus.SCHEDULED } == 2 }
        assertEquals(old, WakeStore(c).use { it.get(old.id) })
    }

    @Test fun theSameDayIsJustReplaced() {
        val old = plan()
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        screen.tap("晚 5 分")
        save()
        assertEquals("同一天重算就是改時間", old.triggerAt + 5 * 60_000L, borrowed.mine().single { it.status == WakeStatus.SCHEDULED }.triggerAt)
        assertEquals(old.id, borrowed.mine().single().id)
    }

    /** 起床了、離出門還很久：首頁的貓說幾點出門，不說「還沒設鬧鐘」 */
    @Test fun afterGettingUpTheCatTalksAboutLeaving() {
        val slow = routine.copy(prep = listOf(PrepItem("換衣服", 110)))
        // 起床時間剛過 2 分鐘，離出門還有 118 分鐘
        val at = generateSequence(System.currentTimeMillis() / 60_000 * 60_000 + 130 * 60_000L) { it + 60_000 }
            .first { WakePlan.plan(it, slow.legs, slow.prep, slow.snoozeMins, slow.walk).leaveAt >= System.currentTimeMillis() + 117 * 60_000L }
        val leaves = PlanSync.leaveOnly(c, PlanChoice(slow, at, 0, style = style)).leaveAt
        screen.close(); screen = Screen()   // 重新打開 App，看首頁
        screen.waitFor("出門就好")
        assertTrue(screen.shows(DayWords.clock(leaves)))
        assertFalse(screen.shows("還沒設鬧鐘"))
    }

    /** 小睡一下：鬧鐘還沒響、離出門不到 90 分鐘，首頁先說幾點叫起床；響完才倒數出門 */
    @Test fun theAlarmIsToldBeforeTheCountdownToLeaving() {
        val now = System.currentTimeMillis()
        val at = generateSequence(now / 60_000 * 60_000 + 45 * 60_000L) { it + 60_000 }
            .first { WakePlan.plan(it, routine.legs, routine.prep, routine.snoozeMins, routine.walk).wakeAt >= now + 8 * 60_000L }
        val a = PlanSync.confirm(c, PlanChoice(routine, at, 0, style = style))
        screen.close(); screen = Screen()   // 重新打開 App，看首頁
        screen.waitFor("叫你起床")
        assertTrue(screen.shows(DayWords.clock(a.triggerAt)))
        WakeStore(c).use { s -> s.change(a.id) { it.copy(status = WakeStatus.COMPLETED, finishedAt = System.currentTimeMillis()) } }
        screen.onMain { screen.activity.supportFragmentManager.setFragmentResult("plan_saved", Bundle()) }
        screen.waitFor("要出門了")
        assertTrue(screen.shows(DayWords.clock(PlanSync.plan(PlanStore(c), alarm = a)!!.leaveAt)))
    }

    /** 很長的地名在首頁也寫得完，不會寫到一半變成「…」 */
    @Test fun aLongPlaceNameIsNotCutOnHome() {
        val far = routine.copy(destination = "中央圖書館總館自然科學書庫西側閱覽室三樓討論室")
        val a = PlanSync.confirm(c, PlanChoice(far, WakeTime.instant(day(1) + "T09:10", zone)!!, 0, style = style))
        screen.close(); screen = Screen()   // 重新打開 App，看首頁
        screen.waitFor(DayWords.clock(a.triggerAt))
        assertEquals("鬧鐘上寫的也是全名", "去" + far.destination, a.name)
        assertTrue(screen.shows("去" + far.destination))
        assertFalse(screen.shows("…"))
    }

    @Test fun aTimeThatHasPassedCanMoveToTheNextDay() {
        askFor(tooLateToWake())
        toResult("出門剛剛好")
        screen.tap("改成")
        screen.waitFor("確認，設成鬧鐘")
        save()
        assertTrue(borrowed.mine().single().triggerAt > System.currentTimeMillis() + 20 * 3_600_000L)
    }

    @Test fun aWeeklyPlanIsNotReplacedWithoutAsking() {
        val weekly = plan(0b0111110)
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        screen.tap("確認，設成鬧鐘")
        screen.waitFor("每週固定的鬧鐘要換掉嗎")
        assertEquals("還沒答應之前不能動", weekly, WakeStore(c).use { it.get(weekly.id) })
        screen.tap("兩個都留著")
        screen.until("多一個只響一次的") { borrowed.mine().count { it.status == WakeStatus.SCHEDULED } == 2 }
        assertEquals(weekly, WakeStore(c).use { it.get(weekly.id) })
    }

    @Test fun theRingtoneAndGameAreMyChoice() {
        screen.open(PlanFragment())
        screen.tap("後天")   // 選「今天」的話，早上 8 點多跑這個測試時起床時間已經過了
        toResult()
        screen.tap("換鈴聲和小遊戲")
        screen.waitFor("就用這個")
        assertFalse("換鈴聲的頁面不能改時間", screen.shows("改日期"))
        screen.tap(WakeKind.COLOR.label)
        screen.tap("就用這個")
        // 回到剛才算到的地方，不是從頭開始
        screen.waitFor("起床剛剛好")
        screen.waitFor(WakeKind.COLOR.label)
        save()
        val a = borrowed.mine().single()
        assertEquals(WakeKind.COLOR to "gentle", a.kind to a.tone)
        // 再算一次：沿用上次選的，而且是改同一個鬧鐘
        screen.open(PlanFragment())
        toResult()
        screen.waitFor(WakeKind.COLOR.label)
        save()
        assertEquals(a.id, borrowed.mine().single().id)
    }

    /** 公司有固定車位，停車不用 4 分鐘 */
    @Test fun anEstimateIsChangedRightWhereItIsListed() {
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        screen.tap("停車")
        screen.waitFor("停車要留幾分鐘")
        repeat(4) { screen.tap("停車減少") }
        screen.tap("好")
        screen.waitFor("停車（你改的）")
        save()
        val with = trip(); val alarm = borrowed.mine().single()
        assertEquals("記住的內容也跟著改", mapOf("停車" to 0), PlanStore(c).last.fixed)
        // 再打開還記得；換回估的就早 4 分鐘起床
        screen.open(PlanFragment())
        toResult()
        screen.tap("停車")
        screen.tap("用估的 4 分")
        screen.until("不再寫是你改的") { !screen.shows("你改的") }
        save()
        assertEquals("首頁的行程跟著改", 4, trip().travelMins - with.travelMins)
        assertEquals(4 * 60_000L, alarm.triggerAt - borrowed.mine().single().triggerAt)
        // 換了要去的地方，就重新估
        PlanStore(c).last = PlanStore(c).last.copy(fixed = mapOf("停車" to 0))
        screen.open(PlanFragment())
        screen.type("去哪裡", "Office")
        toResult()
        assertFalse(screen.shows("你改的"))
    }

    @Test fun theMapRemembersEachPlaceByName() {
        screen.open(MapPickFragment.newInstance(MapPickFragment.MODE_DESTINATION, "公司"))
        screen.waitFor("「公司」在哪裡")
        assertFalse("還沒點地圖就不能存", screen.enabled("就選這裡"))
        screen.touch(R.id.mapPick)
        screen.until("點過地圖") { screen.enabled("就選這裡") }
        screen.tap("就選這裡")
        screen.until("記住公司的位置") { PlanStore(c).place("公司") != null }
        assertNull(PlanStore(c).place("牙醫"))
    }

    @Test fun myOwnAlarmCanBeEdited() {
        val a = plan().copy(id = "edit-test", name = "開會", repeat = WakeRepeat.DAILY)
        WakeStore(c).use { it.insert(a) }
        PlanStore(c).alarmId = ""
        screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
        screen.tap("修改這個鬧鐘")
        screen.waitFor("改日期")
        screen.tap(WakeKind.MEMORY.label)
        screen.tap("改好了"); screen.waitFor("改成這樣？"); screen.tap("改好了")
        screen.until("改好") { WakeStore(c).use { it.get(a.id) }!!.kind == WakeKind.MEMORY }
        val b = WakeStore(c).use { it.get(a.id) }!!
        assertEquals(listOf(a.triggerAt, a.name, WakeRepeat.DAILY, a.seed), listOf(b.triggerAt, b.name, b.repeat, b.seed))
    }

    /** 日光節約開始那天沒有 02:30：順延到 03:30 響，畫面講清楚。記得的還是 02:30，打開來改別的東西，隔天也不會變成 03:30 */
    @Test fun theClockThatIsSkippedThatDayStaysMyChoice() = inZone("America/New_York") {
        val wall = (1..400).map { day(it) + "T02:30" }.first { WakeTime.wall(WakeTime.instant(it, zone)!!, zone) != it }
        val at = WakeTime.instant(wall, zone)!!
        val a = plan().copy(id = "edit-test", name = "開會", repeat = WakeRepeat.DAILY, triggerAt = at, origin = at, wall = wall)
        WakeStore(c).use { it.insert(a) }
        PlanStore(c).alarmId = ""
        screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
        screen.tap("修改這個鬧鐘")
        screen.waitFor("沒有 02:30")
        screen.waitFor("03:30")
        screen.tap(WakeKind.MEMORY.label)
        screen.tap("改好了"); screen.waitFor("改成這樣？"); screen.tap("改好了")
        screen.until("改好") { WakeStore(c).use { it.get(a.id) }!!.kind == WakeKind.MEMORY }
        assertEquals(at to wall, WakeStore(c).use { it.get(a.id) }!!.let { it.triggerAt to it.wall })
    }

    /** 設鬧鐘那一頁開著時換了時區（剛下飛機）：選的還是當地的 07:00，第一天和之後都是 */
    @Test fun theTimeIPickedIsStillThatTimeAfterTheZoneChanges() = inZone("Asia/Tokyo") {
        val taipei = TimeZone.getTimeZone("Asia/Taipei")
        screen.open(WakeEditorFragment.newInstance())
        screen.waitFor("07:00")
        TimeZone.setDefault(taipei)
        screen.tap(WakeKind.MEMORY.label)
        assertFalse("換時區不是日光節約", screen.shows("沒有 07:00"))
        setMine()
        val a = borrowed.mine().single()
        assertEquals("07:00" to a.wall, WakeTime.clock(a.triggerAt, taipei) to WakeTime.wall(a.triggerAt, taipei))
    }

    /** 06:50 打開、慢慢選到 07:10 才按「設好了」：預設的 07:00 已經過了，就是明天的 07:00，不用自己回去改 */
    @Test fun aTimeThatPassesWhileIChooseMeansTomorrow() = inZone(localTime(6, 50)) {
        screen.open(WakeEditorFragment.newInstance())
        screen.waitFor("今天早上")
        TimeZone.setDefault(TimeZone.getTimeZone(localTime(7, 10)))
        setMine()
        val a = borrowed.mine().single()
        assertEquals(WakeTime.wall(System.currentTimeMillis() + 86_400_000L, zone).take(10) + "T07:00", a.wall)
        assertEquals(WakeTime.instant(a.wall, zone), a.triggerAt)
    }

    /** 換鈴聲的頁面不能改時間，也就不能因為「時間已經過了」而按不下去 */
    @Test fun choosingASoundNeverComplainsAboutTheTime() = inZone(localTime(6, 50)) {
        screen.open(PlanFragment())
        screen.tap("後天")
        toResult()
        screen.tap("換鈴聲和小遊戲")
        screen.waitFor("就用這個")
        TimeZone.setDefault(TimeZone.getTimeZone(localTime(7, 10)))
        screen.tap(WakeKind.COLOR.label)
        screen.tap("就用這個")
        screen.waitFor("起床剛剛好")
        screen.waitFor(WakeKind.COLOR.label)
    }

    private fun setMine() { screen.tap("設好了"); screen.waitFor("設這個鬧鐘？"); screen.tap("設好了"); screen.until("存好") { borrowed.mine().any { it.status == WakeStatus.SCHEDULED } } }
    /** 現在剛好是 h:m 的時區。不用真的去調手機的時鐘 */
    private fun localTime(h: Int, m: Int): String {
        val now = (System.currentTimeMillis() / 60_000 % 1440).toInt()
        val gap = (h * 60 + m - now + 1440 + 720) % 1440 - 720
        return "GMT%s%02d:%02d".format(if (gap < 0) "-" else "+", Math.abs(gap) / 60, Math.abs(gap) % 60)
    }
    private fun inZone(id: String, run: () -> Unit) {
        val home = TimeZone.getDefault()
        try { TimeZone.setDefault(TimeZone.getTimeZone(id)); run() } finally { TimeZone.setDefault(home) }
    }

    @Test fun thePlansAlarmOnlyChangesItsSound() {
        val a = plan()
        screen.open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF))
        screen.tap("修改這個鬧鐘")
        screen.waitFor("改好了")
        assertFalse("算時間設的鬧鐘，幾點響要回「算時間」改", screen.shows("改日期"))
        screen.waitFor("去「算時間」改")
    }

    @Test fun remindersCanBeTurnedOffAndTheTripCanStop() {
        plan(0b0111110)
        screen.open(TripFragment())
        screen.tap("出門時間提醒")
        screen.until("關掉出門提醒") { !trip().remindDeparture }
        assertTrue(trip().remindEveningBefore)
        screen.tap("不用這個行程了"); screen.tap("鬧鐘也取消")
        screen.until("停掉行程") { trip().repeat == TripRepeat.OFF }
        screen.until("鬧鐘取消") { borrowed.mine().all { it.status == WakeStatus.CANCELLED } }
        assertNotNull("行程還留著，紀錄才對得上", DatabaseHelper(c).use { it.getTrips().firstOrNull() })
    }

    @Test fun findingTheWayAsksForMissingPlacesRightThere() {
        screen.open(PlanFragment())
        screen.tap("下一步")
        screen.tap("幫我查路上要多久")
        screen.until("不用往下捲就看得到要選哪些位置") { screen.inView("在地圖上選住處") && screen.inView("在地圖上選「公司」") }; screen.waitFor("在地圖上選「公司」")
        GeofenceHelper.setHome(c, 23.47, 120.44); PlanStore(c).setPlace("公司", 23.48, 120.45)
        screen.tap("幫我查路上要多久")
        // 兩個位置都有了：送出去之前先問過
        screen.waitFor("好，幫我查")
        screen.tap("我自己填")
        assertFalse(PlanStore(c).routeOk)
    }
}
