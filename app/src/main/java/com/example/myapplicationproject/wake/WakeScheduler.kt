package com.example.myapplicationproject.wake

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.notice
import com.example.myapplicationproject.utils.openApp
import com.example.myapplicationproject.utils.TripScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object WakeScheduler {
    internal const val WAKE = "ontime.WAKE"
    internal const val STILL = "ontime.STILL"
    private const val LOOK_MS = 30_000L
    private const val SILENT_NOTICE = 28002
    private fun manager(c: Context) = c.getSystemService(AlarmManager::class.java)
    /** 手機准不准排精確鬧鐘。不准就完全不會響；只有 Android 12 能在系統設定裡關掉，13 起是鬧鐘 App 裝好就有 */
    fun exact(c: Context) = Build.VERSION.SDK_INT < 31 || manager(c).canScheduleExactAlarms()
    private fun pending(c: Context, id: String, flags: Int, action: String = WAKE): PendingIntent? = PendingIntent.getBroadcast(c,0,
        Intent(c,WakeReceiver::class.java).setAction(action).setData(Uri.parse("ontime://wake/$id")).putExtra("id",id),
        flags or PendingIntent.FLAG_IMMUTABLE)
    /**
     * 排進系統。通知沒開也照排：到時候一樣會響、會震動，只是題目的畫面不會自己跳出來，要打開 App 才看得到
     * （畫面上會先提醒，見 RingCheckFragment.blocked）。總比安靜地睡過頭好。
     */
    fun schedule(c: Context, a: WakeAlarm, at: Long = a.triggerAt): Boolean = book(c,a.id,at,WAKE)
    private fun book(c: Context, id: String, at: Long, action: String): Boolean {
        if(!exact(c) || at <= System.currentTimeMillis()) return false
        val show = PendingIntent.getActivity(c,0,openApp(c),PendingIntent.FLAG_IMMUTABLE)
        return try {
            manager(c).setAlarmClock(AlarmManager.AlarmClockInfo(at,show),
                requireNotNull(pending(c,id,PendingIntent.FLAG_UPDATE_CURRENT,action)))
            true
        } catch(_: SecurityException) { false }
    }
    fun cancel(c: Context, id: String) = drop(c,id,WAKE)
    private fun drop(c: Context, id: String, action: String) { pending(c,id,PendingIntent.FLAG_NO_CREATE,action)?.let { manager(c).cancel(it);it.cancel() } }
    /**
     * 響鈴時每 30 秒醒來看一眼。有些手機的省電功能會把正在響的 App 關掉，鈴聲就停在一半；
     * 看到還在響就再約下一次，被關掉了就接著響（WakeReceiver）。玩完或停掉時由 WakeService 取消。
     */
    fun watch(c: Context, id: String, at: Long = System.currentTimeMillis() + LOOK_MS) { book(c,id,at,STILL) }
    fun unwatch(c: Context, id: String) = drop(c,id,STILL)
    /** 每 30 秒看的那一眼 */
    fun look(c: Context, id: String) {
        val a = WakeStore(c).use { it.get(id) } ?: return
        if(WakeRules.canStart(a,System.currentTimeMillis())) return ring(c,id) // 沒存到「正在響」就被關掉
        if(!WakeRules.carriesOn(a,System.currentTimeMillis())) return
        watch(c,id) // 這次叫不起來，30 秒後再試
        if(!WakeService.running) runCatching { WakeService.start(c,a) }
    }
    /** 時間到了：開始響，再排重複鬧鐘的下一次 */
    fun ring(c: Context, id: String) = WakeStore(c).use { store ->
        var claimed = false
        val alarm = store.change(id,keep=true) { a ->
            if(WakeRules.canStart(a,System.currentTimeMillis())) {
                // 抽中的鈴聲和遊戲到這一刻才套上；出錯就用自己原本選的，照樣響
                claimed=true; a.copy(status=WakeStatus.RINGING).let { ringing -> runCatching { com.example.myapplicationproject.remote.Surprises.dressForRing(c,ringing,store::get) }.getOrDefault(ringing) }
            } else a
        }
        // 先約好 30 秒後看一眼再叫服務：系統一時不讓鈴聲開始（剛開好機、手機很慢的時候會這樣），或還沒出聲就被關掉，都會再試一次
        if(claimed && alarm != null) { watch(c,id);runCatching { WakeService.start(c,alarm) } }
        // 鈴聲先響，再排重複鬧鐘的下一次；排的時候出錯不能影響正在響的這一次
        if(claimed) runCatching { renew(c,store) }
    }
    /**
     * 重複鬧鐘：一開始響就排下一次，響到一半手機沒電、App 被關掉也不會漏掉明天的。取消就不再重複。
     * 響鈴、服務結束、打開 App 可能同時呼叫，所以一次只讓一個進來。
     */
    @Synchronized fun renew(c: Context, store: WakeStore) {
        val now = System.currentTimeMillis()
        val plan = com.example.myapplicationproject.utils.PlanStore(c)
        store.list().filter { WakeRules.needsNext(it) }.forEach { old ->
            var next = WakeRules.next(old, now, java.util.TimeZone.getDefault(), java.util.UUID.randomUUID().hashCode(), com.example.myapplicationproject.utils.PlanSync.arriveMinute(plan, old)) ?: return@forEach
            // 換時區又換回來時，同一個時刻可能已經響過一次：另外給編號，不能當成「已經排好了」
            var same = store.get(next.id)
            while (same != null && (same.id == old.id || (same.status in WakeRules.terminals && same.status != WakeStatus.CANCELLED))) {
                next = next.copy(id = next.id + "b"); same = store.get(next.id)
            }
            if (same != null) { store.change(old.id, keep = true) { it.copy(renewed = true) };return@forEach }
            store.insert(next, keep = true)
            store.change(old.id, keep = true) { it.copy(renewed = true) }
            if (schedule(c, next)) store.change(next.id, keep = true) { it.copy(status = WakeStatus.SCHEDULED) }
        }
    }
    /** 有鬧鐘沒響：講出來，不能只留在紀錄裡等人自己發現 */
    private fun tellSilent(c: Context, times: List<Long>, now: Long) {
        WakeService.channels(c)
        val why = "可能是手機那時候關機、App 被系統停掉，或手機時間被調過。"
        val open = PendingIntent.getActivity(c,0,openApp(c),PendingIntent.FLAG_IMMUTABLE)
        c.getSystemService(NotificationManager::class.java).notify(SILENT_NOTICE, notice(c,WakeService.CHANNEL,SILENT_NOTICE)
            .setContentTitle(times.sorted().joinToString("、") { DayWords.short(it,now) } + " 的鬧鐘沒有響").setContentText(why).setStyle(NotificationCompat.BigTextStyle().bigText(why))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(open).setAutoCancel(true).build())
    }
    fun restore(c: Context) {
        if (LockedAlarms.locked(c)) return // 還沒解鎖，資料打不開；由 LockedAlarms 代班
        WakeStore(c).use { store ->
            store.saveKept()
            val now = System.currentTimeMillis()
            // 解鎖前代班的鬧鐘交回來。正在響的先不停，等真正的那一個出聲（WakeService）才停，中間不會安靜一段
            val (stopped, rang) = LockedAlarms.handOver(c)
            (stopped + rang).forEach { id -> store.change(id, keep = true) { LockedList.unlocked(it, stopped, now, rang) } }
            // 手機換了時區：還沒響的鬧鐘改到新時區的同一個牆上時間
            val zone = java.util.TimeZone.getDefault()
            store.list().filter { it.status in WakeRules.pending && WakeTime.rezone(it, zone, now) != null }.forEach { a ->
                cancel(c, a.id)
                store.change(a.id, keep = true) { if (it.status in WakeRules.pending) WakeTime.rezone(it, zone, now) ?: it else it }
            }
            // 手機時間調走又調回來：那時記成「錯過」的放回去，重複鬧鐘改回最近的一次
            WakeRules.clockWentBack(store.list(), now, zone).let { (back, fake) ->
                back.forEach { a -> cancel(c, a.id); store.change(a.id, keep = true) { if (it.status == WakeStatus.MISSED || it.status in WakeRules.pending) a else it } }
                fake.forEach { id -> runCatching { store.forget(id) } }
                if (back.isNotEmpty() || fake.isNotEmpty()) c.getSystemService(NotificationManager::class.java).cancel(SILENT_NOTICE)
            }
            val silent = !WakeService.running
            val missed = ArrayList<Long>()
            store.list().forEach { a ->
                if(silent && a.status == WakeStatus.RINGING) {
                    if(WakeRules.carriesOn(a,now)) watch(c,a.id,now+1000) // 響到一半被關掉：一秒後接著響
                    else store.change(a.id,keep=true) { if(it.status==WakeStatus.RINGING) it.copy(status=WakeStatus.INTERRUPTED,finishedAt=now) else it }
                }
                if(a.status in WakeRules.pending) {
                    if(now-a.triggerAt >= WakeRules.MAX_RING_MS) store.change(a.id,keep=true) { if(it.status in WakeRules.pending) it.copy(status=WakeStatus.MISSED,finishedAt=now) else it }
                        ?.let { if(it.status == WakeStatus.MISSED) missed += it.triggerAt }
                    else {
                        val ok = schedule(c,a,if(a.triggerAt<=now)now+1000 else a.triggerAt)
                        store.change(a.id,keep=true) { if(it.status in WakeRules.pending) it.copy(status=if(ok)WakeStatus.SCHEDULED else WakeStatus.ACCEPTED) else it }
                    }
                }
            }
            if (missed.isNotEmpty()) runCatching { tellSilent(c, missed, now) }
            if (store.list().none { it.status == WakeStatus.RINGING || (it.status in WakeRules.pending && it.triggerAt <= now) }) LockedRingService.end(c)
            renew(c, store)
            LockedAlarms.remember(c, store.list()) // 更新 App 之前就設好的鬧鐘也要記一份
        }
    }
}

/**
 * 【靜態註冊】WakeReceiver（在 AndroidManifest.xml 註冊）
 * 接收廣播：
 * 1. ontime.WAKE：AlarmManager 到時間發出的好友叫醒鬧鐘 → 啟動前景響鈴服務 WakeService
 *    ontime.STILL：響鈴時每 30 秒看一眼，App 被手機的省電功能關掉就接著響
 * 2. BOOT_COMPLETED、MY_PACKAGE_REPLACED：開機或 App 更新後，重新排程鬧鐘
 * 3. TIME_SET、TIMEZONE_CHANGED：使用者改了手機時間或時區，重新計算並排程
 * 4. SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED：「鬧鐘與提醒」權限被開啟，改用精確時間重排
 * 第 2～4 類同時重排好友鬧鐘與行程的前一晚／出門提醒，使用者不必再回 App 按儲存。（期末報告用）
 */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob()+Dispatchers.IO).launch {
            try {
                val id = intent.getStringExtra("id").orEmpty()
                // 連鬧鐘的內容都讀不到，也一定要有聲音：交給解鎖前代班的那一個，用內建鈴聲響
                fun atLeastSound(ring: () -> Unit) = runCatching(ring).onFailure { LockedRingService.start(context,id) }
                if(intent.action == WakeScheduler.STILL) atLeastSound { WakeScheduler.look(context,id) }
                else if(intent.action == WakeScheduler.WAKE) atLeastSound { WakeScheduler.ring(context,id) }
                else if(intent.action in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) {
                    // 這裡只重新排，不直接響：已經到時間、或響到一半的，排在一秒後，由 WAKE／STILL 去響
                    WakeScheduler.restore(context)
                    // 行程的前一晚／出門提醒也要依新的時間、時區或權限重新排程；開機、更新 App 時錯過的先補
                    val restarted = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
                    try { if(restarted) TripScheduler.afterBoot(context) else TripScheduler.rescheduleCurrentTrip(context) } catch(_: Exception) { }
                    // M3：開機、更新 App 後重新註冊定位圍欄
                    try { com.example.myapplicationproject.utils.GeofenceHelper.syncFromDb(context) } catch(_: Exception) { }
                    // 好友鬧鐘的定期同步
                    com.example.myapplicationproject.remote.Remote.scheduleSync(context)
                }
            } finally { pending.finish() }
        }
    }
}
