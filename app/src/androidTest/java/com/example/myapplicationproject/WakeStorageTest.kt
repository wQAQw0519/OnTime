package com.example.myapplicationproject

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.wake.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WakeStorageTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    /** 測試用的資料庫旁邊各有一個「空間滿了先記著」的小檔案，一起刪掉 */
    @After fun leaveNothingBehind() {
        KeptAlarms.open.keys.removeAll { it.endsWith("_test.db") }
        context.noBackupFilesDir.listFiles { f -> f.name.endsWith("_test.db.kept") }?.forEach { it.delete() }
    }
    @Test fun concurrentDuplicateDeliveryOnlyClaimsOneAlarm() {
        val filename="wake_claim_test.db"
        context.deleteDatabase(filename)
        try {
            val a=WakeAlarm("claim","a","b",2000,"UTC","測試","","classic",false,WakeKind.MATH,
                WakeDifficulty.EASY,3,false,1,status=WakeStatus.SCHEDULED)
            WakeStore(context,filename).use { it.insert(a) }
            val claims=java.util.concurrent.atomic.AtomicInteger(0)
            val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
            try {
                val jobs=(1..2).map { pool.submit {
                    WakeStore(context,filename).use { store -> store.change(a.id) {
                        if(WakeRules.canStart(it,2000)) { claims.incrementAndGet();it.copy(status=WakeStatus.RINGING) } else it
                    } }
                } }
                jobs.forEach { it.get(10,java.util.concurrent.TimeUnit.SECONDS) }
                assertEquals(1,claims.get())
                WakeStore(context,filename).use { store ->
                    store.change(a.id) { it.copy(status=WakeStatus.CANCELLED) }
                    assertFalse(WakeRules.canStart(requireNotNull(store.get(a.id)),2000))
                }
            } finally { pool.shutdownNow() }
        } finally { context.deleteDatabase(filename) }
    }
    /** 借一個空的資料庫放一個鬧鐘，試完刪掉 */
    private fun withAlarm(what: (file: String,read: () -> WakeAlarm?) -> Unit) {
        val filename="wake_full_test.db"
        context.deleteDatabase(filename)
        try {
            WakeStore(context,filename).use { it.insert(WakeAlarm("one","a","a",2000,"UTC","測試","","classic",false,WakeKind.MATH,WakeDifficulty.EASY,3,false,1,status=WakeStatus.SCHEDULED)) }
            what(filename) { WakeStore(context,filename).use { it.get("one") } }
        } finally { context.deleteDatabase(filename) }
    }
    /** 清出空間、正在把記著的鬧鐘存回資料庫時，別的地方剛好在讀名單：不能閃退 */
    @Test fun readingWhileTheLastKeptAlarmIsSavedBackDoesNotCrash() {
        val kept=KeptAlarms.of(context,"wake_kept_test.db")
        val a=WakeAlarm("one","a","a",2000,"UTC","測試","","classic",false,WakeKind.MATH,WakeDifficulty.EASY,3,false,1,status=WakeStatus.SCHEDULED)
        val saving=kotlin.concurrent.thread { repeat(400) { kept[a.id]=a;kept.remove(a.id) } }
        while(saving.isAlive) assertTrue(kept.values().size<=1)
    }
    @Test fun aChangeThatCannotBeSavedIsRefusedInPlainWords() = withAlarm { file,read ->
        TestPhone.full(file) {
            val told=runCatching { WakeStore(context,file).use { s -> s.change("one") { it.copy(triggerAt=9000) } } }.exceptionOrNull()
            assertTrue("$told",told is IllegalStateException && "空間" in told.message.orEmpty())
            val added=runCatching { WakeStore(context,file).use { s -> s.insert(read()!!.copy(id="two")) } }.exceptionOrNull()
            assertTrue("$added",added is IllegalStateException && "空間" in added.message.orEmpty())
            assertEquals("沒存進去的就不能算改好了",2000L,read()!!.triggerAt)
        }
    }
    /** 只記在記憶體裡不夠：App 被關掉就忘了，已經關掉的鬧鐘會再響一次 */
    @Test fun whatCouldNotBeSavedSurvivesTheAppBeingKilled() = withAlarm { file,read ->
        TestPhone.full(file) {
            WakeStore(context,file).use { s -> s.change("one",keep=true) { it.copy(status=WakeStatus.EMERGENCY) } }
            TestPhone.killed()
            assertEquals(WakeStatus.EMERGENCY,read()!!.status)
        }
        WakeStore(context,file).use { it.saveKept();it.change("one") { a -> a.copy(status=WakeStatus.MISSED) } }
        TestPhone.killed()
        assertEquals("存好之後就不能再翻出舊的",WakeStatus.MISSED,read()!!.status)
    }
    /** 響鈴中的事一定要做成：存不進去先記在 App 裡，每一頁都看得到；存得進去時再補存 */
    @Test fun whatHappensWhileRingingIsKeptUntilItCanBeSaved() = withAlarm { file,read ->
        fun saved()=DatabaseHelper(context,file).use { db -> db.readableDatabase.rawQuery("SELECT status FROM WakeAlarm",null).use { it.moveToFirst();it.getString(0) } }
        TestPhone.full(file) {
            WakeStore(context,file).use { s -> s.change("one",keep=true) { it.copy(status=WakeStatus.RINGING) } }
            assertEquals(WakeStatus.RINGING,read()!!.status)
            assertEquals(listOf(WakeStatus.RINGING),WakeStore(context,file).use { s -> s.list().map { it.status } })
            WakeStore(context,file).use { s -> s.change("one",keep=true) { check(it.status==WakeStatus.RINGING);it.copy(status=WakeStatus.EMERGENCY) } }
            assertEquals("SCHEDULED",saved())
        }
        WakeStore(context,file).use { it.saveKept() }
        assertEquals("EMERGENCY",saved())
        assertEquals(WakeStatus.EMERGENCY,read()!!.status)
    }
    @Test fun permissionsDefaultToNoRemoteControlAndRoundTrip() {
        val filename="wake_permission_test.db"
        context.deleteDatabase(filename)
        try { WakeStore(context,filename).use { store ->
            assertFalse(store.permission("receiver","sender").allowed)
            val p=WakePermission("receiver","sender",true,true,false)
            store.permission(p);assertEquals(p,store.permission("receiver","sender"))
            assertFalse(store.permission("sender","receiver").allowed)
        } } finally { context.deleteDatabase(filename) }
    }
    @Test fun allNewXmlScreensInflateWithTheAppTheme() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val themed=android.view.ContextThemeWrapper(context,R.style.Theme_MyApplicationproject)
            listOf(R.layout.activity_departure,R.layout.fragment_home,R.layout.fragment_friends,R.layout.fragment_records,R.layout.fragment_profile,R.layout.fragment_trip,
                R.layout.fragment_wake_start,R.layout.fragment_wake_history,R.layout.fragment_wake_ring,R.layout.item_record).forEach {
                val view=android.view.LayoutInflater.from(themed).inflate(it,null,false)
                assertNotNull(view)
            }
        }
    }
    @Test fun migrationFromVersionFourPreservesEveryExistingTable() {
        val filename="wake_migration_test.db"
        val nineOClock=requireNotNull(WakeTime.instant("2026-12-30T09:00",java.util.TimeZone.getDefault()))
        context.deleteDatabase(filename)
        val path=context.getDatabasePath(filename)
        path.parentFile?.mkdirs()
        try {
            SQLiteDatabase.openOrCreateDatabase(path,null).use { db ->
                listOf("User","Event","Trip","TripLog").forEach { table ->
                    db.execSQL("CREATE TABLE $table (id TEXT PRIMARY KEY, sentinel TEXT)")
                    db.execSQL("INSERT INTO $table VALUES ('keep','資料保留')")
                }
                db.execSQL("ALTER TABLE Trip ADD COLUMN arrivalDeadline INTEGER")
                db.execSQL("UPDATE Trip SET arrivalDeadline=?",arrayOf<Any>(nineOClock))
                db.version=4
            }
            DatabaseHelper(context,filename).use { helper ->
                val db=helper.writableDatabase
                assertEquals(9,db.version)
                listOf("User","Event","Trip","TripLog").forEach { table ->
                    db.rawQuery("SELECT sentinel FROM $table WHERE id='keep'",null).use { c ->
                        assertTrue(c.moveToFirst());assertEquals("資料保留",c.getString(0))
                    }
                }
                // v6 新增的自動記錄欄位：舊紀錄預設為手動（0）
                db.rawQuery("SELECT leftHomeAuto, parkedAuto FROM TripLog WHERE id='keep'",null).use { c ->
                    assertTrue(c.moveToFirst());assertEquals(0,c.getInt(0));assertEquals(0,c.getInt(1))
                }
                // v9 新增的欄位：舊紀錄不知道是怎麼去的，就留空
                db.rawQuery("SELECT transportMode FROM TripLog WHERE id='keep'",null).use { c -> assertTrue(c.moveToFirst());assertEquals("",c.getString(0)) }
                // v8 新增的欄位：舊行程還是每週固定去；幾點要到改記當地的時鐘，之後換時區才不會和鬧鐘差幾個小時
                db.rawQuery("SELECT arriveWall, repeatMode, arrivalDeadline FROM Trip WHERE id='keep'",null).use { c ->
                    assertTrue(c.moveToFirst());assertEquals("2026-12-30T09:00",c.getString(0));assertEquals(0,c.getInt(1));assertEquals(nineOClock,c.getLong(2))
                }
                db.rawQuery("SELECT count(*) FROM WakeAlarm",null).use { c -> assertTrue(c.moveToFirst());assertEquals(0,c.getInt(0)) }
                WakeStore.schema(db) // Idempotent schema creation.
            }
        } finally { context.deleteDatabase(filename) }
    }
    @Test fun snoozeFieldsRoundTripAndOldPayloadStillLoads() {
        val at=System.currentTimeMillis()+3_600_000
        val a=WakeAlarm("snz","local:self","local:self",at,"Asia/Taipei","起床","","gentle",true,WakeKind.MATH,WakeDifficulty.EASY,3,false,7,
            buffer=15,snoozed=2,origin=at-600_000,owner="小葵🌻")
        assertEquals(a,WakeStore.decode(WakeStore.encode(a)))
        // 舊版存的資料沒有這四個欄位：要讀得回來，而且等同「不能貪睡、沒貪睡過」
        val old=org.json.JSONObject(WakeStore.encode(a))
        listOf("buffer","snoozed","origin","owner").forEach { old.remove(it) }
        val loaded=WakeStore.decode(old.toString())
        assertEquals(0,loaded.buffer);assertEquals(0,loaded.snoozed);assertEquals(at,loaded.firstAt);assertEquals("",loaded.owner)
    }
    @Test fun ownSettingsSurviveWhileAFriendsPackIsRinging() {
        // 朋友的驚喜包換掉的是這一次；自己原本選的要存得住，明天才換得回來
        val mine=WakeOwn("我自己的留言","rooster",false,WakeKind.QUIZ,WakeDifficulty.CUSTOM,4,WakeCustom(30,WakeDifficulty.HARD,5),listOf(WakeQuiz("最愛喝什麼","珍奶")))
        val a=WakeAlarm("own","local:self","local:self",3000,"Asia/Taipei","起床","朋友的留言","rec:pack-x",true,WakeKind.MATH,WakeDifficulty.EASY,3,false,7,
            status=WakeStatus.RINGING,owner="小葵🌻",own=mine)
        val loaded=WakeStore.decode(WakeStore.encode(a))
        assertEquals(a,loaded);assertEquals(mine,loaded.mine)
        assertNull(WakeStore.decode(WakeStore.encode(a.copy(own=null))).own)
    }
    @Test fun persistedPayloadRestoresRingtoneAndPartialMemoryProgressExactly() {
        val a=WakeAlarm("storage","demo:a","demo:b",3000,"Asia/Taipei","早餐","加油","gentle",true,
            WakeKind.MEMORY,WakeDifficulty.HARD,10,true,152,status=WakeStatus.RINGING,round=0,wrong=2,
            matched=setOf(1,4),first=3,second=5,flipUntil=7000,startedAt=5000,correct=1,allowColor=false)
        assertEquals(a,WakeStore.decode(WakeStore.encode(a)))
    }
    @Test fun payloadRoundTripsAllKindsDifficultiesTonesAndOutcomes() {
        WakeKind.entries.forEach { kind -> WakeDifficulty.entries.forEach { difficulty ->
            WakeAudio.ids.forEach { tone -> WakeStatus.entries.forEach { status ->
                val a=WakeAlarm("storage","a","b",3000,"UTC","測試","留言",tone,false,kind,difficulty,5,false,1,status=status,custom=WakeCustom(9,WakeDifficulty.HARD,6))
                assertEquals(a,WakeStore.decode(WakeStore.encode(a)))
            } }
        } }
    }
}
