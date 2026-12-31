package com.example.myapplicationproject

import android.Manifest
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry

/** 全新安裝的手機還沒按過「允許通知」，系統的問題會蓋住畫面。每個會打開畫面的測試先呼叫這裡，等於使用者按了允許。 */
internal object TestPhone {
    private val allowed by lazy {
        val i = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= 33) i.uiAutomation.grantRuntimePermission(i.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        true
    }
    fun allow() = check(allowed)

    /** 系統跳出「要不要允許錄音」時按允許。沒跳出來就算失敗 */
    fun allowMicrophone() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
        val end = android.os.SystemClock.elapsedRealtime() + 8_000
        while (android.os.SystemClock.elapsedRealtime() < end) {
            val yes = listOf("permission_allow_foreground_only_button", "permission_allow_button")
                .firstNotNullOfOrNull { ui.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("com.android.permissioncontroller:id/$it")?.firstOrNull() }
            if (yes != null) { yes.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK); return }
            Thread.sleep(100)
        }
        org.junit.Assert.fail("系統沒有問要不要允許麥克風")
    }

    /** 像用電腦接著手機下指令，回傳印出來的字 */
    fun shell(command: String): String = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { out -> out.readBytes().decodeToString() } }

    /** 模擬器接著電腦的鍵盤，平常不會跳出螢幕鍵盤；要看「打字時的畫面」時才打開 */
    fun keyboard(on: Boolean) { shell("settings put secure show_ime_with_hard_keyboard ${if (on) 1 else 0}") }

    /** 拉下通知欄，在寫著 words 的那一則上面做 what（給中間點的 x、y）。收成一疊時，字在哪裡就碰哪裡，和人一樣 */
    private fun inShade(words: String, what: (x: Int, y: Int) -> Unit) {
        shell("cmd statusbar expand-notifications"); Thread.sleep(1_200)   // 等它滑下來、停好
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val end = android.os.SystemClock.elapsedRealtime() + 8_000
        while (android.os.SystemClock.elapsedRealtime() < end) {
            val at = ui.rootInActiveWindow?.let { saying(it, words) }?.let { node -> android.graphics.Rect().also(node::getBoundsInScreen) }
            if (at != null) { what(at.centerX(), at.centerY()); return }
            Thread.sleep(200)
        }
        shell("cmd statusbar collapse"); org.junit.Assert.fail("通知欄裡沒有「$words」")
    }
    /** 通知的內容要自己一層一層找：系統的「照字找」會跳過它 */
    private fun saying(node: android.view.accessibility.AccessibilityNodeInfo, words: String): android.view.accessibility.AccessibilityNodeInfo? =
        if (node.isVisibleToUser && node.text?.contains(words) == true) node else (0 until node.childCount).firstNotNullOfOrNull { k -> node.getChild(k)?.let { saying(it, words) } }
    fun tapInShade(words: String) = inShade(words) { x, y -> shell("input tap $x $y") }
    /** 往旁邊滑掉，再把通知欄收起來。手機忙的時候，滑一下它不一定當作滑掉：gone 還沒成立就再滑一次，和人一樣 */
    fun swipeAway(words: String, gone: () -> Boolean) {
        for (n in 1..3) {
            inShade(words) { x, y -> shell("input swipe $x $y ${x + 900} $y 120"); Thread.sleep(1_200); shell("cmd statusbar collapse") }
            if (gone()) return
        }
    }

    /** Android 15 起，一分鐘內連發好幾則通知，手機會自己越放越小聲，最後不出聲。要看的是別的事時先關掉，試完放回去 */
    fun everyNoticeLoud(what: () -> Unit) {
        val key = "notification_cooldown_enabled"; val before = shell("settings get system $key").trim()
        shell("settings put system $key 0")
        try { what() } finally { shell(if (before == "null") "settings delete system $key" else "settings put system $key $before") }
    }

    /** 設了密碼、螢幕關掉鎖起來時要試的事；呼叫 unlock 就輸入密碼解鎖。試完（不管成不成功）都把密碼拿掉、手機開好。
     *  一定要有密碼：只用滑的鎖，Android 12 在鬧鐘亮起螢幕時就直接解開了，那時本來就不算鎖著 */
    fun locked(what: (unlock: () -> Unit) -> Unit) {
        org.junit.Assume.assumeTrue("只在模擬器上設密碼，不動真的手機", Build.HARDWARE in setOf("ranchu", "goldfish"))
        val none = shell("locksettings get-disabled").trim()
        val lock = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.app.KeyguardManager::class.java)
        fun becomes(locked: Boolean, within: Long): Boolean {
            val end = android.os.SystemClock.elapsedRealtime() + within
            while (lock.isKeyguardLocked != locked) { if (android.os.SystemClock.elapsedRealtime() > end) return false; Thread.sleep(100) }
            return true
        }
        fun unlock() {
            shell("input keyevent 224")
            // 鎖著時跳出整頁提醒，會蓋住剛叫出來的密碼畫面，字就打到別的地方去：沒開就再打一次
            for (n in 1..4) {
                if (!lock.isKeyguardLocked) return
                shell("wm dismiss-keyguard"); Thread.sleep(1_000)
                shell("input text 1234"); shell("input keyevent 66")
                if (becomes(locked = false, within = 4_000)) return
            }
            error("手機沒有解鎖")
        }
        shell("locksettings set-disabled false"); shell("locksettings set-pin 1234")
        try {
            shell("input keyevent 223")
            check(becomes(locked = true, within = 10_000)) { "手機沒有鎖起來" }
            what(::unlock)
        } finally {
            try { unlock() } finally {
                shell("locksettings clear --old 1234")
                if (lock.isKeyguardLocked) {   // 真的打不開時，關螢幕再開一次就會好；不然後面的測試全部打不開 App
                    shell("input keyevent 223"); Thread.sleep(1_000); shell("input keyevent 224"); shell("wm dismiss-keyguard")
                    becomes(locked = false, within = 5_000)
                }
                shell("locksettings set-disabled $none")
            }
        }
    }

    /** 系統回報：現在是不是這個 App 在震動 */
    fun vibrating(): Boolean = shell("dumpsys vibrator_manager").substringAfter("CurrentVibration:", "").substringBefore("NextVibration:")
        .let { "running" in it.lowercase() && InstrumentationRegistry.getInstrumentation().targetContext.packageName in it }

    /** 系統的動畫開著（或關掉）時要試的事；試完改回原本的設定 */
    fun animations(on: Boolean, what: () -> Unit) {
        val before = shell("settings get global animator_duration_scale").trim()
        fun set(scale: String) = shell(if (scale.isEmpty() || scale == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $scale")
        set(if (on) "1" else "0")
        try {
            val end = android.os.SystemClock.elapsedRealtime() + 5_000
            while (com.example.myapplicationproject.utils.Motion.on(InstrumentationRegistry.getInstrumentation().targetContext) != on && android.os.SystemClock.elapsedRealtime() < end) Thread.sleep(50)
            what()
        } finally { set(before) }
    }

    /** 換成別的螢幕大小和字級時要試的事（size 和 density 寫 null 就不換）；試完改回原本的設定 */
    fun display(size: String?, density: Int?, font: Float, what: () -> Unit) {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val before = shell("settings get system font_scale").trim().toFloatOrNull() ?: 1f
        fun font(scale: Float) = shell("settings put system font_scale $scale")
        try {
            if (size != null) shell("wm size $size"); if (density != null) shell("wm density $density"); font(font)
            val end = android.os.SystemClock.elapsedRealtime() + 10_000
            fun ready() = c.resources.configuration.let { it.fontScale == font && (density == null || it.densityDpi == density) }
            while (!ready()) { check(android.os.SystemClock.elapsedRealtime() < end) { "螢幕沒有換成功" }; Thread.sleep(100) }
            Thread.sleep(1_000)
            what()
        } finally { if (size != null) shell("wm size reset"); if (density != null) shell("wm density reset"); font(before); Thread.sleep(1_000) }
    }

    /** 手機橫過來時要試的事（開著自動旋轉的人，側躺著看手機就會這樣）；試完轉回直的。[what] 裡面自己打開畫面 */
    fun <T> sideways(what: () -> T): T {
        val auto = shell("settings get system accelerometer_rotation").trim()
        fun turn(to: Int) { shell("settings put system user_rotation $to"); Thread.sleep(1_500) }
        shell("settings put system accelerometer_rotation 0")
        turn(1)
        try { return what() } finally { turn(0); shell("settings put system accelerometer_rotation $auto") }
    }

    /**
     * 手機空間全滿、什麼都存不進去時要試的事。真的把模擬器塞滿過（2026-12-30）：SQLite 寫到一半整個退回去，
     * 接著 endTransaction 也丟出錯誤。這裡用同樣的錯誤代替，不用真的塞滿手機。
     */
    fun full(database: String = "ontime.db", what: () -> Unit) {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        fun each(sql: (name: String, how: String) -> String) = com.example.myapplicationproject.db.DatabaseHelper(c, database).use { db ->
            for (table in listOf("WakeAlarm", "WakePermission", "Trip", "TripLog")) for (how in listOf("INSERT", "UPDATE", "DELETE")) db.writableDatabase.execSQL(sql("full_${table}_$how", "$how ON $table")) }
        each { name, how -> "CREATE TRIGGER $name BEFORE $how BEGIN SELECT RAISE(ROLLBACK, 'database or disk is full'); END" }
        try { what() } finally { each { name, _ -> "DROP TRIGGER $name" } }
    }

    /** 真的打開飛航模式時要試的事；試完關掉，等網路回來 */
    fun offline(what: () -> Unit) {
        fun wait(online: Boolean) {
            val end = android.os.SystemClock.elapsedRealtime() + 30_000
            while (("Active default network: none" !in shell("dumpsys connectivity")) != online) { check(android.os.SystemClock.elapsedRealtime() < end) { "飛航模式沒有切換成功" }; Thread.sleep(200) }
        }
        shell("cmd connectivity airplane-mode enable")
        try { wait(false); what() } finally { shell("cmd connectivity airplane-mode disable"); wait(true) }
    }

    /** 像 App 整個被關掉再打開：只記在記憶體裡的都忘了 */
    fun killed() = com.example.myapplicationproject.wake.KeptAlarms.open.clear()

    /** 整支手機的時間往後（負的往前）調幾分鐘 */
    fun moveClock(minutes: Int) { shell("cmd alarm set-time ${System.currentTimeMillis() + minutes * 60_000L}") }
}
