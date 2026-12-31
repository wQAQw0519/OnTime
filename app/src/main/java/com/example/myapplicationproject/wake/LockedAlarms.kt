package com.example.myapplicationproject.wake

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.UserManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.myapplicationproject.utils.openApp
import com.example.myapplicationproject.utils.ringNotice
import kotlin.concurrent.thread

/** 還沒解鎖也讀得到的那一份：只有鬧鐘編號和時刻，沒有名稱、留言、朋友 */
object LockedList {
    private const val MAX = 10
    /** 還沒響的，和響到一半手機就重新開機的 */
    private val kept = WakeRules.pending + WakeStatus.RINGING
    fun write(alarms: List<WakeAlarm>): String = alarms.filter { it.status in kept }.sortedBy { it.triggerAt }.take(MAX)
        .joinToString("\n") { "${it.triggerAt} ${it.id}" }
    /** 讀回（編號, 時刻）。剛好在重新開機時錯過、還不到 10 分鐘的也算，開機後要補響 */
    fun read(raw: String, now: Long): List<Pair<String, Long>> = raw.lines().mapNotNull { line ->
        val at = line.substringBefore(' ').toLongOrNull()
        val id = line.substringAfter(' ', "")
        if (at == null || id.isEmpty() || now - at >= WakeRules.MAX_RING_MS) null else id to at
    }
    /** 按下緊急停止的這時候，已經到時間的都在響，不只最後響的那一個 */
    fun due(alarms: List<Pair<String, Long>>, now: Long): Set<String> = alarms.filter { it.second <= now }.map { it.first }.toSet()
    /** 解鎖後：鎖著時已經按過緊急停止的，就不要再響一次；代班的響滿 10 分鐘也沒有人來的是「逾時停止」，不是沒有響 */
    fun unlocked(a: WakeAlarm, stopped: Set<String>, now: Long, rang: Set<String> = emptySet()): WakeAlarm = when {
        a.status !in kept -> a
        a.id in stopped -> a.copy(status = WakeStatus.EMERGENCY, finishedAt = now)
        a.id in rang && now - a.triggerAt >= WakeRules.MAX_RING_MS -> a.copy(status = WakeStatus.TIMED_OUT, finishedAt = now)
        else -> a
    }
}

/**
 * 手機半夜自動更新、重新開機之後，要等人解鎖一次，App 的資料才打得開，這時讀不到鬧鐘。
 * 所以平常就把接下來幾個鬧鐘的時刻另外記一份在「還沒解鎖也讀得到」的地方：
 * 開機後先照這一份排，時間到用內建鈴聲響；一解鎖就交回給真正的鬧鐘（小遊戲、自己選的鈴聲）。
 */
object LockedAlarms {
    const val WAKE = "ontime.LOCKED_WAKE"
    private fun prefs(c: Context) = c.createDeviceProtectedStorageContext().getSharedPreferences("locked_alarms", Context.MODE_PRIVATE)
    fun locked(c: Context) = !c.getSystemService(UserManager::class.java).isUserUnlocked
    private fun next(c: Context) = LockedList.read(prefs(c).getString("next", "").orEmpty(), System.currentTimeMillis())

    /** 鬧鐘有增減或改時間時由 WakeStore 呼叫 */
    fun remember(c: Context, alarms: List<WakeAlarm>) {
        val text = LockedList.write(alarms)
        if (prefs(c).getString("next", "") != text) prefs(c).edit().putString("next", text).apply()
    }

    private fun pending(c: Context, id: String, flags: Int): PendingIntent? = PendingIntent.getBroadcast(c, 0,
        Intent(c, LockedReceiver::class.java).setAction(WAKE).setData(Uri.parse("ontime://locked/$id")).putExtra("id", id), flags or PendingIntent.FLAG_IMMUTABLE)

    fun schedule(c: Context) {
        if (!WakeScheduler.exact(c)) return
        val show = PendingIntent.getActivity(c, 0, openApp(c), PendingIntent.FLAG_IMMUTABLE)
        val now = System.currentTimeMillis()
        next(c).forEach { (id, at) ->
            runCatching { c.getSystemService(AlarmManager::class.java).setAlarmClock(AlarmManager.AlarmClockInfo(at.coerceAtLeast(now + 1000), show), requireNotNull(pending(c, id, PendingIntent.FLAG_UPDATE_CURRENT))) }
        }
    }

    fun stop(c: Context, id: String) {
        val rang = if (locked(c)) LockedList.due(next(c), System.currentTimeMillis()) else emptySet()
        prefs(c).edit().putStringSet("stopped", prefs(c).getStringSet("stopped", emptySet()).orEmpty() + rang + id).apply()
    }

    /** 代班的響了這一個 */
    fun rang(c: Context, id: String) = prefs(c).edit().putStringSet("rang", prefs(c).getStringSet("rang", emptySet()).orEmpty() + id).apply()

    /** 解鎖了：拿掉代班的鬧鐘，回傳鎖著時（已經按過緊急停止的, 響過的） */
    fun handOver(c: Context): Pair<Set<String>, Set<String>> {
        if (locked(c)) return emptySet<String>() to emptySet()
        next(c).forEach { (id, _) -> pending(c, id, PendingIntent.FLAG_NO_CREATE)?.let { c.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() } }
        fun ids(key: String) = prefs(c).getStringSet(key, emptySet()).orEmpty().toSet()
        return (ids("stopped") to ids("rang")).also { prefs(c).edit().remove("stopped").remove("rang").apply() }
    }
}

/** 【靜態註冊】還沒解鎖就會收到的廣播：重新開機後排代班的鬧鐘；時間到就響。已經解鎖時什麼都不做，由 WakeReceiver 負責 */
class LockedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!LockedAlarms.locked(context)) return
        when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> LockedAlarms.schedule(context)
            LockedAlarms.WAKE -> LockedRingService.start(context, intent.getStringExtra("id").orEmpty())
        }
    }
}

/** 讀不到鬧鐘內容時的響鈴（還沒解鎖，或資料打不開）：內建鈴聲加震動，最多 10 分鐘。讀不到設定就不出題目，可以直接緊急停止 */
class LockedRingService : Service() {
    companion object {
        private const val STOP = "STOP"
        const val NOTIFICATION = 28003
        fun start(c: Context, id: String) { runCatching { ContextCompat.startForegroundService(c, Intent(c, LockedRingService::class.java).putExtra("id", id)) } }
        fun end(c: Context) { runCatching { c.stopService(Intent(c, LockedRingService::class.java)) } }
    }
    private val audio by lazy { WakeAudio(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var lock: PowerManager.WakeLock? = null
    private var ringing = false
    /** 一解鎖就馬上換成真正的鬧鐘，不等系統的「開機完成」（有時會晚一兩分鐘） */
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = context.applicationContext
            thread { runCatching { WakeScheduler.restore(app) } }
        }
    }

    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        WakeService.channels(this)
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra("id").orEmpty()
        ringInFront(NOTIFICATION, notification(id))
        if (intent?.action == STOP) { if (id.isNotEmpty()) LockedAlarms.stop(this, id); stopSelf(); return START_NOT_STICKY }
        if (id.isNotEmpty()) LockedAlarms.rang(this, id)
        if (!ringing) {
            ringing = true
            lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OnTime:Locked").apply { acquire(WakeRules.MAX_RING_MS + 5000) }
            audio.play("classic", true)
            WakeService.shake(this)
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopSelf() }, WakeRules.MAX_RING_MS)
        return START_NOT_STICKY
    }

    private fun notification(id: String): Notification {
        val open = PendingIntent.getActivity(this, 0, openApp(this), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 0, Intent(this, LockedRingService::class.java).setAction(STOP).setData(Uri.parse("ontime://locked/$id")).putExtra("id", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // 鎖定畫面只看得到一行，要做的事寫在前面
        val text = if (LockedAlarms.locked(this)) "先解鎖，再點通知玩小遊戲。手機重新開機過，現在是內建鈴聲。" else "鬧鐘的資料打不開，先用內建鈴聲叫你"
        return ringNotice(this, WakeService.CHANNEL, NOTIFICATION)
            .setContentTitle("起床時間到了").setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true).setContentIntent(open)
            .addAction(0, "緊急停止", stop).build()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlocked) }
        handler.removeCallbacksAndMessages(null)
        audio.stop(); WakeService.still(this)
        lock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
