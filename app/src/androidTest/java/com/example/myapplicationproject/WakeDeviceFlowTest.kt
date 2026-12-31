package com.example.myapplicationproject

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.os.Looper
import android.view.View
import android.widget.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.RouteLookup
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.utils.TimeCalculator
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.utils.WakePlan
import com.example.myapplicationproject.utils.WalkSpeed
import com.example.myapplicationproject.wake.*
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.UUID

/** Real AlarmManager, actual UI callbacks, real audio service, no mock transport or clock. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class WakeDeviceFlowTest {
    init { TestPhone.allow() }

    companion object {
        @AfterClass @JvmStatic fun cancelOnlyGeneratedTestReminders() {
            val context=InstrumentationRegistry.getInstrumentation().targetContext
            WakeStore(context).use { store ->
                store.list().filter { it.id.startsWith("device-test:") || it.name=="實機鎖屏數學測試" }.forEach { alarm ->
                    WakeScheduler.cancel(context,alarm.id)
                    store.change(alarm.id) { if(it.status in setOf(WakeStatus.SCHEDULED,WakeStatus.ACCEPTED,WakeStatus.INVITED))it.copy(status=WakeStatus.CANCELLED,finishedAt=System.currentTimeMillis()) else it }
                }
            }
            com.example.myapplicationproject.utils.ReminderManager.cancelReminder(context,29999)
            com.example.myapplicationproject.utils.TripScheduler.cancelTripReminders(context)
            // 測試借用過的行程已經放回原樣，它原本的出門提醒也要排回去
            if(tripPutBack) DatabaseHelper(context).use { it.getTrips().firstOrNull() }?.let { TripScheduler.scheduleTripReminders(context,it) }
        }
        @Volatile var tripPutBack=false
    }
    private val i get()=InstrumentationRegistry.getInstrumentation()
    private val c get()=i.targetContext
    private val files get()=File(c.getExternalFilesDir(null),"ontime-device-evidence").apply { mkdirs() }
    private val owned=mutableListOf<String>()
    private fun note(message: String) {
        File(files,"device-checks.txt").appendText(message+"\n")
        i.sendStatus(0,Bundle().apply { putString("stream","\nOnTime: $message\n") })
    }
    private fun shell(command: String)=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText() }
    private fun until(label: String,timeout: Long=8000,condition: ()->Boolean) {
        val end=SystemClock.elapsedRealtime()+timeout
        while(SystemClock.elapsedRealtime()<end) { if(condition())return;Thread.sleep(100) }
        fail("Timed out: $label")
    }
    private fun activity(): MainActivity {
        var a: MainActivity?=null
        val find={ a=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull() }
        if(Looper.myLooper()==Looper.getMainLooper())find() else i.runOnMainSync { find() }
        return requireNotNull(a) { "MainActivity is not resumed" }
    }
    private fun launch(id: String?=null) {
        var alreadyShowing=false
        i.runOnMainSync {
            val current=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull()
            val fragment=current?.supportFragmentManager?.findFragmentById(R.id.detailContainer)
            alreadyShowing=current!=null && (id==null || (fragment is WakeRingFragment && fragment.arguments?.getString("id")==id))
        }
        if(alreadyShowing) { i.waitForIdleSync();Thread.sleep(350);return }
        val intent=Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if(id!=null)intent.putExtra("wake_id",id)
        i.runOnMainSync { c.startActivity(intent) }
        i.waitForIdleSync()
        until("MainActivity resumed") { runCatching { activity() }.isSuccess }
        Thread.sleep(450)
    }
    private fun click(id: Int) { i.runOnMainSync { assertTrue(requireNotNull(activityView<View>(id)).performClick()) };Thread.sleep(200) }
    private fun confirmDialog(expected: String?=null) {
        val button=onView(withId(android.R.id.button1)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog())
        if(expected!=null)button.check(androidx.test.espresso.assertion.ViewAssertions.matches(says(expected)))
        button.perform(click())
        Thread.sleep(500)
        // Some OEM floating-window configurations acknowledge injected input without dismissing
        // the dialog. If still present, exercise that same real button's click callback explicitly.
        var fallback=false
        i.runOnMainSync {
            val remaining=android.view.inspector.WindowInspector.getGlobalWindowViews().asReversed()
                .mapNotNull { it.findViewById<Button>(android.R.id.button1) }
                .firstOrNull { it.isShown && it.windowVisibility==View.VISIBLE && (expected==null || Paper.spoken(it.text)==expected) }
            if(remaining!=null) { fallback=true;remaining.performClick() }
        }
        if(fallback)note("INFO OEM injected dialog tap was not delivered; real dialog button callback used")
    }
    private fun <T: View> activityView(id: Int): T? = activity().findViewById(id)
    private fun capture(name: String) {
        i.waitForIdleSync();Thread.sleep(250)
        // A real screenshot of the app window excludes unrelated floating app windows and notifications.
        val bitmap=requireNotNull(i.uiAutomation.takeScreenshot(activity().window))
        File(files,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        bitmap.recycle()
    }
    private fun get(id: String)=WakeStore(c).use { requireNotNull(it.get(id)) }
    private fun playing(): Boolean {
        // Public playback configurations work across OEMs; dumpsys text is not a stable API.
        return c.getSystemService(android.media.AudioManager::class.java).activePlaybackConfigurations
            .any { it.audioAttributes.usage==android.media.AudioAttributes.USAGE_ALARM }
    }
    private fun scheduled(kind: WakeKind,name: String,delay: Long=2000): WakeAlarm {
        val a=WakeAlarm("device-test:"+UUID.randomUUID(),WakeStore.SELF,WakeStore.SELF,
            System.currentTimeMillis()+delay,"Asia/Taipei",name,"早餐等你，一起準時出發！","gentle",true,
            kind,WakeDifficulty.EASY,3,false,42,status=WakeStatus.SCHEDULED)
        WakeStore(c).use { it.insert(a) };owned.add(a.id)
        assertTrue("Exact scheduling unavailable",WakeScheduler.schedule(c,a))
        return a
    }
    private fun awaitRing(a: WakeAlarm) {
        until("alarm ${a.name} rings",80_000) { get(a.id).status==WakeStatus.RINGING && get(a.id).startedAt>0 }
        assertTrue(WakeService.running)
        until("actual MediaPlayer starts") { playing() }
        if(a.vibrate) until("phone really vibrates") { TestPhone.vibrating() }
        note("PASS ${a.name}: AlarmManager→receiver→foreground service; platform reports active USAGE_ALARM playback")
    }
    private fun solve(id: String,snapshot: String?=null,requireUnlockAfter: Boolean=true) {
        launch(id)
        until("challenge view") { runCatching { activityView<View>(R.id.wakePrompt)!=null }.getOrDefault(false) }
        if(snapshot!=null)capture(snapshot)
        while(get(id).status==WakeStatus.RINGING) {
            val a=get(id)
            when(WakeRules.kind(a)) {
                WakeKind.MATH -> {
                    val answer=WakeRules.math(a.seed,a.round,a.difficulty).answer
                    i.runOnMainSync { activityView<EditText>(R.id.wakeAnswer)?.setText(answer.toString()) }
                    click(R.id.wakeSubmit)
                }
                WakeKind.COLOR -> {
                    val q=WakeRules.color(a.seed,a.round,a.difficulty)
                    i.runOnMainSync { ((activityView<LinearLayout>(R.id.wakeGame)?.getChildAt(q.answer/2) as LinearLayout).getChildAt(q.answer%2) as Button).performClick() }
                }
                WakeKind.MEMORY -> {
                    val board=WakeRules.board(a)
                    val pair=board.indices.filter { it !in a.matched }.groupBy { board[it] }.values.first()
                    fun card(index: Int) {
                        i.runOnMainSync {
                            val row=activityView<LinearLayout>(R.id.wakeGame)?.getChildAt(index/3) as LinearLayout
                            (row.getChildAt(index%3) as Button).performClick()
                        }
                    }
                    card(pair[0]);until("first card") { get(id).first==pair[0] }
                    Thread.sleep(400);card(pair[1])
                }
                else -> error("Mixed should resolve")
            }
            until("progress persists") { get(id).round>a.round || get(id).matched.size>a.matched.size || get(id).status!=WakeStatus.RINGING }
            Thread.sleep(400)
        }
        assertEquals(WakeStatus.COMPLETED,get(id).status)
        until("service stops after completion") { !WakeService.running }
        until("actual alarm audio stops") { !playing() }
        note("PASS ${get(id).name}: actual challenge UI completed; COMPLETED persisted; service and audio stopped")
        val keyguard=c.getSystemService(android.app.KeyguardManager::class.java)
        if(requireUnlockAfter && keyguard.isKeyguardLocked) {
            note("ACTION_REQUIRED_UNLOCK: please unlock your phone to continue result/navigation checks")
            until("user unlock after lock-screen test",120_000) { !keyguard.isKeyguardLocked }
            launch()
        }
    }
    @After fun stopOnlyThisTestsAlarms() {
        owned.forEach { id ->
            WakeScheduler.cancel(c,id)
            if(get(id).status==WakeStatus.RINGING) c.startService(Intent(c,WakeService::class.java).setAction("EMERGENCY").putExtra("id",id))
            WakeStore(c).use { store -> store.change(id) { if(it.status in setOf(WakeStatus.INVITED,WakeStatus.ACCEPTED,WakeStatus.SCHEDULED))it.copy(status=WakeStatus.CANCELLED,finishedAt=System.currentTimeMillis()) else it } }
        }
        shell("input keyevent 224")
    }
    @Test fun z_settingsPreviewAndOneMinuteScreenOffMath() {
        launch()
        i.runOnMainSync { (activity() as MainActivity).closeDetailFragment();activityView<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId=R.id.nav_home }
        capture("01_新版首頁_深色")
        i.runOnMainSync { activityView<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId=R.id.nav_wake }
        Thread.sleep(600);capture("02_好友叫醒")
        assertTrue(WakeScheduler.exact(c))
        // 首頁一顆「叫起床」→ 叫自己
        i.runOnMainSync { activityView<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId=R.id.nav_home }
        Thread.sleep(600);click(R.id.homeWake)
        until("choose who to wake") { runCatching { activityView<View>(R.id.wakeCreateSelf)!=null }.getOrDefault(false) }
        click(R.id.wakeCreateSelf)
        capture("03_好友鬧鐘設定")
        onView(says("鴨子抗議")).perform(scrollTo(),click())
        until("preview sound plays") { playing() }
        capture("04_鈴聲選擇與試聽")
        until("preview stops by itself") { !playing() }
        note("PASS ringtone preview: own audio playback starts and stops by itself")
        onView(withId(R.id.wakeMore)).perform(scrollTo(),click())
        onView(withId(R.id.wakeName)).perform(scrollTo(),replaceText("實機鎖屏數學測試"),closeSoftKeyboard())
        onView(withId(R.id.wakeMessage)).perform(scrollTo(),replaceText("早餐等你，一起準時出發！"),closeSoftKeyboard())
        onView(withId(R.id.wakeSoon)).perform(scrollTo(),click())
        onView(withId(R.id.wakeSave)).perform(click())
        confirmDialog()
        var a: WakeAlarm?=null
        until("UI creates scheduled alarm") {
            a=WakeStore(c).use { it.list().firstOrNull { row -> row.name=="實機鎖屏數學測試" && row.status==WakeStatus.SCHEDULED } };a!=null
        }
        val alarm=requireNotNull(a);owned.add(alarm.id);capture("05_排程確認")
        shell("input keyevent 3");shell("input keyevent 223")
        note("START one-minute background/screen-off alarm; waiting for real scheduled trigger")
        awaitRing(alarm)
        Thread.sleep(1200)
        val automaticallyOpened=runCatching { activityView<View>(R.id.wakeSubmit)!=null }.getOrDefault(false)
        note("${if(automaticallyOpened)"PASS" else "LIMIT"} lock-screen full-screen challenge automatically opened: $automaticallyOpened")
        if(automaticallyOpened)capture("06_鎖屏數學響鈴")
        solve(alarm.id,"07_數學挑戰",requireUnlockAfter=false)
        if(!c.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) {
            Thread.sleep(600);capture("08_起床完成成果")
        } else note("PASS completed alarm returns to the secure system lock screen; no unlock bypass attempted")
    }
    @Test fun b_memoryColorAndMixedUseActualChallengeScreens() {
        listOf(WakeKind.MEMORY to "09_記憶翻牌",WakeKind.COLOR to "10_顏色辨識",WakeKind.MIXED to "11_混合挑戰").forEach { (kind,picture) ->
            launch();val a=scheduled(kind,"實機${kind.label}測試")
            awaitRing(a);solve(a.id,picture)
            if(kind==WakeKind.MEMORY) { Thread.sleep(600);capture("08_起床完成成果") }
        }
    }
    @Test fun c_emergencyCancelAndTwoSimultaneousAlarms() {
        launch();val cancelled=scheduled(WakeKind.MATH,"實機取消測試",4000)
        WakeStore(c).use { store -> store.change(cancelled.id) { it.copy(status=WakeStatus.CANCELLED,finishedAt=System.currentTimeMillis()) } }
        WakeScheduler.cancel(c,cancelled.id)
        val first=scheduled(WakeKind.MATH,"實機同時鬧鐘一",5000)
        val second=scheduled(WakeKind.COLOR,"實機同時鬧鐘二",5000)
        awaitRing(first)
        assertEquals(WakeStatus.CANCELLED,get(cancelled.id).status)
        assertEquals(WakeStatus.RINGING,get(second.id).status);assertEquals(0L,get(second.id).startedAt)
        note("PASS cancelled alarm did not ring; simultaneous second alarm durably queued")
        solveQueueFirst(first.id)
        until("second queued alarm starts") { get(second.id).startedAt>0 }
        launch(second.id);Thread.sleep(1200) // 等第二個鬧鐘的畫面換好再按
        onView(withId(R.id.wakeEmergency)).perform(click())
        confirmDialog()
        until("emergency result") { get(second.id).status==WakeStatus.EMERGENCY }
        until("emergency releases service") { !WakeService.running }
        until("emergency stops audio") { !playing() }
        until("emergency stops vibration") { !TestPhone.vibrating() }
        Thread.sleep(600);capture("12_緊急停止成果")
        assertEquals(WakeStatus.COMPLETED,get(first.id).status)
        note("PASS queued alarm starts after first completes; emergency distinct from COMPLETED; actual audio/service stopped")
    }
    private fun solveQueueFirst(id: String) {
        launch(id)
        repeat(3) {
            val a=get(id);val answer=WakeRules.math(a.seed,a.round,a.difficulty).answer
            i.runOnMainSync { activityView<EditText>(R.id.wakeAnswer)?.setText(answer.toString()) }
            click(R.id.wakeSubmit);until("first queue answer") { get(id).round>a.round };Thread.sleep(400)
        }
        assertEquals(WakeStatus.COMPLETED,get(id).status)
    }
    @Test fun e_originalTripAndReminderStillWork() {
        launch()
        i.runOnMainSync { activity().closeDetailFragment();activityView<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId=R.id.nav_home }
        Thread.sleep(400)
        // 行程現在只從「算起床時間」存（PlanTrip.from），首頁的舊表單已經不開給使用者，所以這裡走同一條存檔路徑
        val arriveAt=System.currentTimeMillis()+3*3600_000L
        val routine=com.example.myapplicationproject.utils.Routine("實機集合・嘉義大學",
            listOf(com.example.myapplicationproject.utils.Leg(com.example.myapplicationproject.utils.Mode.SCOOTER,15)),
            listOf(com.example.myapplicationproject.utils.PrepItem("早餐",15)),10)
        val planned=com.example.myapplicationproject.utils.WakePlan.plan(arriveAt,routine.legs,routine.prep,routine.snoozeMins,routine.walk)
        // 測完要把原本的行程放回去，不然首頁會變成「測試的行程」配「使用者自己的鬧鐘」，兩邊時間對不上
        var before: com.example.myapplicationproject.models.Trip?=null
        com.example.myapplicationproject.db.DatabaseHelper(c).use { db ->
            before=db.getTrips().firstOrNull()
            val base=before ?: com.example.myapplicationproject.models.Trip(id=UUID.randomUUID().toString(),mustBringItems="")
            db.insertTrip(com.example.myapplicationproject.utils.PlanTrip.from(base,routine,planned,arriveAt))
        }
        i.runOnMainSync { activity().supportFragmentManager.setFragmentResult("plan_saved",android.os.Bundle()) }
        until("original trip saved") { com.example.myapplicationproject.db.DatabaseHelper(c).use { it.getTrips().firstOrNull()?.destinationName=="實機集合・嘉義大學" } }
        val trip=com.example.myapplicationproject.db.DatabaseHelper(c).use { it.getTrips().first() }
        val result=com.example.myapplicationproject.utils.TimeCalculator.calculateTripTimes(trip.arrivalDeadline,trip.prepMins,trip.travelMins,trip.lastMileMins,trip.bufferMins)
        assertTrue(result.latestDepartureTime<trip.arrivalDeadline)
        // 首頁用的出門時間要和算起床時間那裡一樣，開始準備不能早於起床
        assertEquals(planned.leaveAt,result.latestDepartureTime)
        assertTrue(result.startPrepTime>planned.wakeAt)
        val notificationId="ontime-device-original-reminder".hashCode()
        com.example.myapplicationproject.utils.ReminderManager.scheduleReminder(c,"ontime-device-original-reminder","實機集合提醒測試","原有出門提醒接收器驗證",System.currentTimeMillis()+2000,29999)
        val manager=c.getSystemService(android.app.NotificationManager::class.java)
        until("original reminder posts actual notification") { manager.activeNotifications.any { it.id==notificationId } }
        manager.cancel(notificationId)
        com.example.myapplicationproject.utils.ReminderManager.cancelReminder(c,29999)
        com.example.myapplicationproject.utils.TripScheduler.cancelTripReminders(c)
        // 打卡在「出門」頁（從首頁的時間線點進去）；四步都按過才算完整
        i.runOnMainSync { activity().openDetailFragment(TripFragment()) }
        until("check-in page shows this trip") { runCatching { activityView<TextView>(R.id.tvMeetingName)?.text?.let { Paper.spoken(it) }=="去實機集合・嘉義大學" }.getOrDefault(false) }
        listOf(R.id.btnStep1Prep,R.id.btnStep2Leave,R.id.btnStep3Park,R.id.btnStep4Arrive).forEach { step ->
            i.runOnMainSync { assertTrue(requireNotNull(activityView<Button>(step)).performClick()) }
        }
        until("original check-in persisted") { com.example.myapplicationproject.db.DatabaseHelper(c).use { it.getTripLogsByTripId(trip.id).any { row -> row.isComplete } } }
        confirmDialog()
        capture("15_原有行程與打卡")
        i.runOnMainSync { activity().closeDetailFragment() }
        before?.let { old ->
            com.example.myapplicationproject.db.DatabaseHelper(c).use { it.insertTrip(old) };tripPutBack=true
            i.runOnMainSync { activity().supportFragmentManager.setFragmentResult("plan_saved",android.os.Bundle()) }
        }
        note("PASS original trip save, countdown calculation, AlarmManager reminder notification and four-stage check-in persistence; test reminders cancelled")
    }
    private fun prefsSnapshot(name: String): Map<String,Any?> = HashMap(c.getSharedPreferences(name,0).all)
    private fun prefsRestore(name: String,saved: Map<String,Any?>) {
        val e=c.getSharedPreferences(name,0).edit().clear()
        saved.forEach { (k,v) -> when(v) {
            is Boolean->e.putBoolean(k,v);is Int->e.putInt(k,v);is Long->e.putLong(k,v);is Float->e.putFloat(k,v);is String->e.putString(k,v)
            is Set<*>->e.putStringSet(k,v.map { it.toString() }.toSet())
        } }
        e.commit()
    }
    private fun dialogButton(): String? {
        var text: String?=null
        i.runOnMainSync {
            text=android.view.inspector.WindowInspector.getGlobalWindowViews().asReversed()
                .mapNotNull { it.findViewById<Button>(android.R.id.button1) }.firstOrNull { it.isShown }?.text?.let { Paper.spoken(it) }
        }
        return text
    }
    /** 畫面上看不看得到這句話。文字裡會夾看不見的「不要在這裡換行」記號，比對前先拿掉 */
    private fun shows(words: String): Boolean {
        fun look(v: View): Boolean = v.isShown && ((v is TextView && words in v.text.toString().replace("\u2060","")) ||
            (v is android.view.ViewGroup && (0 until v.childCount).any { look(v.getChildAt(it)) }))
        var found=false
        i.runOnMainSync { found=look(activity().window.decorView) }
        return found
    }
    /** 「我要睡了」重查路上時間：查到的和原本不一樣時要先問本人，同意後鬧鐘和首頁的出門時間一起改。會連到公開的路線伺服器，連不上就略過。 */
    @Test fun g_bedtimeRecheckAsksFirstThenMovesAlarmAndHomeTogether() {
        // 公開地標（嘉義火車站 → 嘉義大學蘭潭校區），不是任何人的住處
        val fromLat=23.4791;val fromLng=120.4411;val toLat=23.4690;val toLng=120.4860
        val looked=kotlinx.coroutines.runBlocking { RouteLookup.minutes(Mode.SCOOTER,fromLat,fromLng,toLat,toLng) }
        Assume.assumeTrue("route server unreachable; bedtime recheck not exercised",looked!=null)
        val found=looked!!;val old=found+8
        val planPrefs=prefsSnapshot("plan_prefs");val homePrefs=prefsSnapshot("geofence_prefs")
        var before: Trip?=null;var borrowed: String?=null
        try {
            val arriveAt=(System.currentTimeMillis()/60_000L+75)*60_000L
            val prep=listOf(PrepItem("早餐",5))
            fun planFor(mins: Int)=WakePlan.plan(arriveAt,listOf(Leg(Mode.SCOOTER,mins)),prep,0,WalkSpeed.SLOW,0)
            val was=planFor(old);val expected=planFor(found)
            assertTrue(expected.wakeAt>was.wakeAt)
            val alarm=scheduled(WakeKind.MATH,"睡前重查測試",was.wakeAt-System.currentTimeMillis())
            val setFor=get(alarm.id).triggerAt   // 和 was.wakeAt 只差建立時的幾毫秒
            val target=Surprises.target(c,WakeStore(c).use { it.list() },System.currentTimeMillis())
            Assume.assumeTrue("another alarm is tonight's target; bedtime recheck not exercised",target?.id==alarm.id)
            val routine=Routine("嘉義大學",listOf(Leg(Mode.SCOOTER,old,looked=true)),prep,0,WalkSpeed.SLOW)
            DatabaseHelper(c).use { db ->
                before=db.getTrips().firstOrNull()
                val base=(before ?: Trip(id=UUID.randomUUID().toString(),mustBringItems=""))
                borrowed=base.id
                db.insertTrip(PlanTrip.from(base,routine,was,arriveAt))
            }
            GeofenceHelper.setHome(c,fromLat,fromLng)
            PlanStore(c).apply { last=routine;this.arriveAt=arriveAt;days=0;adjust=0;rainMins=0;alarmId=alarm.id;setPlace(routine.destination,toLat,toLng);routeOk=true }
            launch()
            i.runOnMainSync { activity().openDetailFragment(SleepFragment()) }
            val want="改成 "+java.text.SimpleDateFormat("HH:mm",java.util.Locale.TAIWAN).format(java.util.Date(expected.wakeAt))
            until("bedtime recheck dialog",25000) { dialogButton()==want }
            // 還沒按之前，鬧鐘不能自己被改掉
            assertEquals(setFor,get(alarm.id).triggerAt)
            capture("16_睡前重查路上時間")
            // 選「維持」：鬧鐘、記住的路上時間、首頁都不能動
            val tripBefore=DatabaseHelper(c).use { db -> db.getTrips().first { it.id==borrowed } }
            onView(withId(android.R.id.button2)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click())
            until("says the time was kept") { shows("你選擇維持原本的時間") }
            assertEquals(setFor,get(alarm.id).triggerAt)
            assertEquals(WakeStatus.SCHEDULED,get(alarm.id).status)
            assertEquals(routine,PlanStore(c).last)
            assertEquals(tripBefore,DatabaseHelper(c).use { db -> db.getTrips().first { it.id==borrowed } })
            // 再開一次，這次同意
            i.runOnMainSync { activity().closeDetailFragment() };i.waitForIdleSync();Thread.sleep(500)
            i.runOnMainSync { activity().openDetailFragment(SleepFragment()) }
            until("bedtime recheck dialog again",25000) { dialogButton()==want }
            confirmDialog(want)
            until("alarm moved after consent") { get(alarm.id).triggerAt==expected.wakeAt }
            assertEquals(WakeStatus.SCHEDULED,get(alarm.id).status)
            until("plan remembered") { PlanStore(c).last.legs.single().mins==found }
            val trip=DatabaseHelper(c).use { db -> db.getTrips().first { it.id==borrowed } }
            val home=TimeCalculator.calculateTripTimes(trip.arrivalDeadline,trip.prepMins,trip.travelMins,trip.lastMileMins,trip.bufferMins,trip.rainBufferMins,trip.isRainyDay)
            assertEquals(expected.leaveAt,home.latestDepartureTime)
            assertEquals(expected.wakeAt,home.startPrepTime)   // 這筆沒有賴床時間，所以開始準備就是起床
            note("PASS bedtime recheck: live route lookup $found min vs remembered $old min asked first, alarm unchanged until consent, then alarm and home leave time moved together")
        } finally {
            runCatching { i.runOnMainSync { activity().closeDetailFragment() } }
            prefsRestore("plan_prefs",planPrefs);prefsRestore("geofence_prefs",homePrefs)
            DatabaseHelper(c).use { db ->
                val old=before
                if(old!=null) { db.insertTrip(old);tripPutBack=true }
                else borrowed?.let { db.writableDatabase.delete(DatabaseHelper.TABLE_TRIP,"${DatabaseHelper.COLUMN_ID}=?",arrayOf(it)) }
            }
        }
    }
    /** 「紀錄」頁套用建議：先問本人；選維持就什麼都不改，同意後鬧鐘、首頁時間、出門提醒一起改。 */
    @Test fun h_applyingRecordsAdviceMovesAlarmHomeAndReminderTogether() {
        val planPrefs=prefsSnapshot("plan_prefs")
        var before: Trip?=null;val tripId=UUID.randomUUID().toString()
        fun clock(at: Long)=java.text.SimpleDateFormat("HH:mm",java.util.Locale.TAIWAN).format(java.util.Date(at))
        fun trip()=DatabaseHelper(c).use { db -> db.getTrips().first { it.id==tripId } }
        fun leave()=trip().let { TimeCalculator.calculateTripTimes(it.arrivalDeadline,it.prepMins,it.travelMins,it.lastMileMins,it.bufferMins,it.rainBufferMins,it.isRainyDay) }
        fun reminderAt(at: Long)=shell("dumpsys alarm").lines().any { "origWhen $at" in it && "myapplicationproject" in it }
        try {
            val arriveAt=(System.currentTimeMillis()/60_000L+170)*60_000L
            val routine=Routine("嘉義大學",listOf(Leg(Mode.SCOOTER,15)),listOf(PrepItem("早餐",10)),5,WalkSpeed.SLOW)
            val was=WakePlan.plan(arriveAt,routine.legs,routine.prep,routine.snoozeMins,routine.walk,0)
            val alarm=scheduled(WakeKind.MATH,"套用建議測試",was.wakeAt-System.currentTimeMillis())
            val setFor=get(alarm.id).triggerAt
            DatabaseHelper(c).use { db ->
                before=db.getTrips().firstOrNull()
                before?.let { db.writableDatabase.delete(DatabaseHelper.TABLE_TRIP,"${DatabaseHelper.COLUMN_ID}=?",arrayOf(it.id)) }
                db.insertTrip(PlanTrip.from(Trip(id=tripId,mustBringItems=""),routine,was,arriveAt))
                // 五次紀錄都比設定久：準備 25 分、路上 38 分、停車後 4 分
                repeat(5) { n -> val end=System.currentTimeMillis()-(n+1)*86_400_000L
                    db.insertTripLog(com.example.myapplicationproject.models.TripLog(id="device-advice-$n",tripId=tripId,tripTitle="嘉義大學",dateText="測試",
                        startPrepTime=end-67*60_000L,leftHomeTime=end-42*60_000L,parkedTime=end-4*60_000L,arrivedTime=end,
                        actualPrepMins=25,actualTravelMins=38,actualLastMileMins=4,actualTotalMins=67,isComplete=true,transportMode="機車")) }
            }
            PlanStore(c).apply { last=routine;this.arriveAt=arriveAt;adjust=0;rainMins=0;alarmId=alarm.id }
            launch()
            i.runOnMainSync { activity().findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottomNavigation).selectedItemId=R.id.nav_records }
            until("advice shown") { var ok=false;i.runOnMainSync { ok=activityView<Button>(R.id.btnApplySuggestion)?.isShown==true };ok }
            click(R.id.btnApplySuggestion)
            until("asked before moving the alarm") { dialogButton()?.startsWith("改成 ")==true }
            capture("17_套用建議先問")
            onView(withId(android.R.id.button2)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click())
            Thread.sleep(600)
            // 選維持：三樣都沒動
            assertEquals(setFor,get(alarm.id).triggerAt)
            assertEquals(was.leaveAt,leave().latestDepartureTime)
            assertEquals(routine,PlanStore(c).last)

            click(R.id.btnApplySuggestion)
            until("asked again") { dialogButton()?.startsWith("改成 ")==true }
            val want=dialogButton()!!
            confirmDialog(want)
            until("alarm moved after consent") { get(alarm.id).triggerAt!=setFor }
            until("plan remembered") { PlanStore(c).last.prep.sumOf { it.mins }==25 }
            val now=get(alarm.id)
            assertEquals(WakeStatus.SCHEDULED,now.status)
            assertEquals(want,"改成 "+clock(now.triggerAt))
            val home=leave()
            // 路上合計 42 分（最多多抓 2 分）、準備 25 分、賴床 5 分，每樣只算一次
            assertTrue((arriveAt-home.latestDepartureTime)/60_000L in 42..44)
            assertEquals(25*60_000L,home.latestDepartureTime-home.startPrepTime)
            assertEquals(now.triggerAt+5*60_000L,home.startPrepTime)
            until("leave reminder moved too") { reminderAt(home.latestDepartureTime) }
            assertFalse("old leave reminder is gone",reminderAt(was.leaveAt))
            note("PASS records advice: asked first, keeping changed nothing, consent moved alarm, home times and leave reminder together")
        } finally {
            runCatching { i.runOnMainSync { activity().findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottomNavigation).selectedItemId=R.id.nav_home } }
            prefsRestore("plan_prefs",planPrefs)
            DatabaseHelper(c).use { db ->
                db.writableDatabase.delete(DatabaseHelper.TABLE_TRIP,"${DatabaseHelper.COLUMN_ID}=?",arrayOf(tripId))
                (0..4).forEach { n -> db.writableDatabase.delete(DatabaseHelper.TABLE_TRIP_LOG,"${DatabaseHelper.COLUMN_ID}=?",arrayOf("device-advice-$n")) }
                before?.let { db.insertTrip(it);tripPutBack=true }
            }
        }
    }
    @Test fun f_recreationAndEveryRingtone() {
        launch()
        val systemNight=c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        val audio=WakeAudio(c)
        try {
            WakeAudio.ids.forEach { tone ->
                var started=false
                i.runOnMainSync { started=audio.play(tone,false) }
                assertTrue("Unable to load ringtone $tone",started)
                until("ringtone $tone active") { playing() }
                i.runOnMainSync { audio.stop() }
                until("ringtone $tone stopped") { !playing() }
            }
        } finally { i.runOnMainSync { audio.stop() } }
        note("PASS all built-in ringtone IDs load/play and stop on this device")
        val a=scheduled(WakeKind.MEMORY,"實機重建記憶挑戰")
        awaitRing(a);launch(a.id)
        i.runOnMainSync {
            val row=activityView<LinearLayout>(R.id.wakeGame)?.getChildAt(0) as LinearLayout
            (row.getChildAt(0) as Button).performClick()
        }
        until("first card saved") { get(a.id).first==0 }
        capture("16_翻牌重建前")
        val previous=activity()
        i.runOnMainSync { previous.recreate() }
        until("new activity restores challenge") { runCatching { activity()!==previous && activityView<View>(R.id.wakeGame)!=null }.getOrDefault(false) }
        Thread.sleep(600)
        assertEquals(0,get(a.id).first)
        i.runOnMainSync {
            val row=activityView<LinearLayout>(R.id.wakeGame)?.getChildAt(0) as LinearLayout
            assertNotEquals("?",(row.getChildAt(0) as Button).text.toString())
        }
        capture("17_翻牌重建後保留進度")
        onView(withId(R.id.wakeEmergency)).perform(click());confirmDialog()
        until("recreation test emergency stops") { get(a.id).status==WakeStatus.EMERGENCY && !WakeService.running }
        note("PASS activity recreation preserves flipped card in persisted data and actual UI; emergency remains usable")
        i.runOnMainSync { activity().closeDetailFragment();activityView<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId=R.id.nav_home }
        i.runOnMainSync { androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO) }
        Thread.sleep(1000)
        until("light activity resumed") { runCatching { activity() }.isSuccess }
        // 晚上 8 點半以後 App 會馬上自己換回深色，這張就會是深色的
        capture("18_新版首頁_淺色")
        // 換回 App 自己決定的深淺色：晚上 8 點半到清晨 5 點一定是深色，其他時候跟著系統
        i.runOnMainSync { com.example.myapplicationproject.utils.DayNight.apply(c) }
        val wantNight=when(androidx.appcompat.app.AppCompatDelegate.getDefaultNightMode()) {
            androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES -> android.content.res.Configuration.UI_MODE_NIGHT_YES
            androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO -> android.content.res.Configuration.UI_MODE_NIGHT_NO
            else -> systemNight
        }
        until("the app goes back to its own light or dark choice") {
            runCatching { (activity().resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==wantNight }.getOrDefault(false)
        }
        Thread.sleep(600)
        note("PASS light window and the app's own light or dark choice rendered; no global phone theme setting changed")
    }
}
