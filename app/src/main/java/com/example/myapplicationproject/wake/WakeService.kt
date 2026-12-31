package com.example.myapplicationproject.wake

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.*
import androidx.core.app.NotificationCompat
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.utils.openApp
import com.example.myapplicationproject.utils.ringNotice
import com.example.myapplicationproject.utils.onLockScreen
import kotlinx.coroutines.*

/**
 * 響鈴用的前景服務。Android 14 起要寫用途：有精確鬧鐘權限的鬧鐘 App 用 systemExempted。
 * 不能用播音樂的 mediaPlayback：Android 15 起剛開好機的那一小段時間不准用，那時到時間的鬧鐘會讓 App 當掉、不響。
 */
internal fun Service.ringInFront(id: Int, n: Notification) =
    if(Build.VERSION.SDK_INT >= 34) startForeground(id,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED) else startForeground(id,n)

/** One audible alarm at a time. Additional alarms remain durably queued as RINGING. */
class WakeService : Service() {
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var active: String? = null
    private var activeAlarm: WakeAlarm? = null
    private var activeDeadline = Long.MAX_VALUE
    /** 約好每 30 秒看一眼的是哪一個。只有玩完或停掉才取消；服務被手機關掉（onDestroy）時要留著，才能接著響 */
    private var watched: String? = null
    /** 系統最後一次叫起這個服務的編號。收工時用它問系統：這中間又有鬧鐘到時間的話就不能停 */
    private var called = 0
    /** 這一次開始出聲的時間（elapsedRealtime），和是不是已經換成自己的鈴聲了 */
    private var soundingSince = 0L
    private var louder = false
    private lateinit var audio: WakeAudio
    private var lock: PowerManager.WakeLock? = null
    private var job: Job? = null
    private var focus: AudioFocusRequest? = null
    private var fade: Job? = null
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    companion object {
        @Volatile var running = false
            private set
        @Suppress("DEPRECATION")
        private fun vibrator(c: android.content.Context)=c.getSystemService(android.content.Context.VIBRATOR_SERVICE) as Vibrator
        fun still(c: android.content.Context) = vibrator(c).cancel()
        /** 一直震動，直到 still() */
        fun shake(c: android.content.Context) {
            val pattern=longArrayOf(0,350,650)
            if(Build.VERSION.SDK_INT>=33) vibrator(c).vibrate(VibrationEffect.createWaveform(pattern,0),
                VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build())
            else if(Build.VERSION.SDK_INT>=26) {
                @Suppress("DEPRECATION")
                vibrator(c).vibrate(VibrationEffect.createWaveform(pattern,0),AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            } else {
                @Suppress("DEPRECATION")
                vibrator(c).vibrate(pattern,0,AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
        }
        fun start(c: android.content.Context, a: WakeAlarm) =
            androidx.core.content.ContextCompat.startForegroundService(c,Intent(c,WakeService::class.java).putExtra("alarm",WakeStore.encode(a)))
        const val CHANNEL = "ontime_wake_v1"
        const val QUIET_CHANNEL = "ontime_wake_quiet_v1"
        const val NOTIFICATION = 28001
        fun channels(c: android.content.Context) {
            if(Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL,"起床鬧鐘",NotificationManager.IMPORTANCE_HIGH).apply {
                    description="起床鬧鐘響的時候";setSound(null,null);enableVibration(false)
                    lockscreenVisibility=Notification.VISIBILITY_PRIVATE
                })
        }
    }
    override fun onCreate() {
        super.onCreate();running=true;channels(this);audio=WakeAudio(this)
    }
    override fun onBind(intent: Intent?) = null
    /** 響鈴畫面已經在使用者眼前的那個鬧鐘：通知改成安靜版，不再用浮動通知蓋住畫面 */
    private var seen: String?=null
    private fun notification(a: WakeAlarm?): Notification {
        val open = PendingIntent.getActivity(this,0,openApp(this)
            .setAction("ontime.OPEN_WAKE").setData(Uri.parse("ontime://ring/${a?.id.orEmpty()}")).putExtra("wake_id",a?.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this,0,Intent(this,WakeService::class.java).setAction("EMERGENCY")
            .putExtra("id",a?.id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // 響鈴畫面已經開著時改用安靜的頻道，浮動通知才會收起來；鈴聲由服務自己播放，不受影響
        val quiet=a!=null && a.id==seen
        if(quiet && Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(QUIET_CHANNEL,"起床鬧鐘（畫面已經打開）",NotificationManager.IMPORTANCE_LOW).apply { setSound(null,null);enableVibration(false) })
        val builder=ringNotice(this,if(quiet) QUIET_CHANNEL else CHANNEL,if(quiet) NOTIFICATION+1 else NOTIFICATION)
            .setContentTitle(a?.let { RingWords.title(it,onLockScreen(this)) } ?: "起床鬧鐘")
            .setContentText("點一下玩小遊戲，玩完就會停").setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOngoing(true).setContentIntent(open)
            .addAction(0,"緊急停止",stop)
        if(a!=null && a.id!=seen)builder.setFullScreenIntent(open,true)
        return builder.build()
    }
    /** 安靜版用另一個通知編號：前景服務改掛到它身上，再把原本釘在畫面上方的那一則拿掉 */
    private fun post(a: WakeAlarm?) {
        val quiet=a!=null && a.id==seen
        val id=if(quiet) NOTIFICATION+1 else NOTIFICATION
        ringInFront(id,notification(a))
        getSystemService(NotificationManager::class.java).cancel(if(quiet) NOTIFICATION else NOTIFICATION+1)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        called=startId
        // The first foreground notification must already point to the real alarm. A placeholder
        // full-screen notification can otherwise open the home page on a locked device.
        val incoming=intent?.getStringExtra("alarm")?.let { runCatching { WakeStore.decode(it) }.getOrNull() }
        val initial=activeAlarm ?: incoming
        if(intent?.action=="SEEN") seen=intent.getStringExtra("id")
        post(initial)
        if(intent?.action=="EMERGENCY") {
            val id=intent.getStringExtra("id")
            // Release audible effects immediately; database update follows on IO.
            if(id==active || id==null) releaseEffects()
            scope.launch {
                withContext(Dispatchers.IO) { WakeStore(this@WakeService).use { store ->
                    store.list().filter { it.status==WakeStatus.RINGING && (id==null || it.id==id) }.forEach { a ->
                        store.change(a.id,keep=true) { if(it.status==WakeStatus.RINGING) it.copy(status=WakeStatus.EMERGENCY,finishedAt=System.currentTimeMillis()) else it }
                    }
                } }
                active=null
            }
        }
        if(intent?.action=="SNOOZE") intent.getStringExtra("id")?.let { id ->
            scope.launch {
                // 排不了下一次（手機不准排鬧鐘）就不給貪睡，免得安靜掉之後再也不響
                val snoozed=if(!WakeScheduler.exact(this@WakeService)) null else withContext(Dispatchers.IO) { WakeStore(this@WakeService).use { store ->
                    var before: WakeAlarm?=null
                    val after=store.change(id,keep=true) { old -> SnoozeRules.snooze(old,System.currentTimeMillis()).also { if(it!==old) before=old } }
                    val old=before
                    when {
                        old==null || after==null -> null                              // 不能再貪睡：繼續響
                        WakeScheduler.schedule(this@WakeService,after) -> after
                        else -> {                                                     // 還是排不了：改回響鈴中，並確保服務還在
                            store.change(id,keep=true) { old }
                            runCatching { start(this@WakeService,old) }
                            null
                        }
                    }
                } }
                if(snoozed!=null) { Surprises.mark(this@WakeService,snoozed);Remote.scheduleSync(this@WakeService) }
                if(snoozed!=null && snoozed.id==active) { releaseEffects();active=null }
            }
        }
        if(job?.isActive!=true) job=scope.launch {
            while(isActive) {
                val upTo=called
                val next=withContext(Dispatchers.IO) { WakeStore(this@WakeService).use { store ->
                    val now=System.currentTimeMillis()
                    active?.takeIf { SystemClock.elapsedRealtime()>=activeDeadline }?.let { id ->
                        store.change(id,keep=true) { if(it.status==WakeStatus.RINGING)it.copy(status=WakeStatus.TIMED_OUT,finishedAt=now) else it }
                    }
                    store.list().filter { WakeRules.expired(it,now,active) }.forEach { a ->
                        store.change(a.id,keep=true) { if(it.status==WakeStatus.RINGING)it.copy(status=WakeStatus.TIMED_OUT,finishedAt=now) else it }
                    }
                    store.list().filter { it.status==WakeStatus.RINGING }.minByOrNull { it.triggerAt }?.let { a ->
                        if(a.startedAt==0L) store.change(a.id,keep=true) { it.copy(startedAt=now) } else a
                    }
                } }
                if(watched!=next?.id) { watched?.let { WakeScheduler.unwatch(this@WakeService,it) };next?.let { WakeScheduler.watch(this@WakeService,it.id) };watched=next?.id }
                if(next==null) {
                    releaseEffects()
                    withContext(Dispatchers.IO) { runCatching { WakeStore(this@WakeService).use { WakeScheduler.renew(this@WakeService,it) } } }
                    // 收工的這一下剛好又有鬧鐘到時間：不能停，回頭再看一次清單
                    if(!stopSelfResult(upTo)) { delay(50);continue }
                    stopForeground(STOP_FOREGROUND_REMOVE);Remote.syncSoon(this@WakeService);break
                }
                if(active!=next.id) {
                    releaseEffects();active=next.id;activeAlarm=next
                    activeDeadline=SystemClock.elapsedRealtime()+(WakeRules.MAX_RING_MS-(System.currentTimeMillis()-next.startedAt).coerceAtLeast(0)).coerceIn(0,WakeRules.MAX_RING_MS)
                    lock=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"OnTime:Wake").apply { acquire(WakeRules.MAX_RING_MS+5000) }
                    if(Build.VERSION.SDK_INT >= 26) {
                        focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                            // 其他 App 搶走音訊焦點不停鈴，否則不玩小遊戲也能關掉
                            .setOnAudioFocusChangeListener { }
                            .build()
                        audioManager.requestAudioFocus(requireNotNull(focus))
                    }
                    val volume=WakeRules.volume(next,Remote.volumeCap(this@WakeService))
                    // 貪睡後再響：先說朋友傳來的留言，再開始響鈴。說到一半就關掉的話，後面都不用做了
                    if(next.snoozed>0 && !tell(next)) continue
                    val sounding=audio.play(next.tone,true,if(next.fadeIn) volume*0.15f else volume)
                    LockedRingService.end(this@WakeService) // 解鎖前代班的那一個可以停了
                    soundingSince=SystemClock.elapsedRealtime();louder=false
                    // 由小漸大：30 秒內升到設定音量
                    if(next.fadeIn) fade=scope.launch { for(step in 1..30) { delay(1000);audio.volume(volume*(0.15f+0.85f*step/30)) } }
                    // 真的什麼聲音都放不出來時，就算選了不震動也要震，不能安靜地過去
                    if(next.vibrate || !sounding) shake(this@WakeService)
                    post(next)
                } else if(!louder && WakeRules.needsLouder(next,SystemClock.elapsedRealtime()-soundingSince)) {
                    louder=true;fade?.cancel();fade=null
                    audio.play(next.mine.tone,true);shake(this@WakeService)
                }
                delay(250)
            }
        }
        return START_NOT_STICKY
    }
    /** 把貪睡時朋友傳來的留言寫在響鈴頁，並照順序播他的錄音，或用手機內建語音念出他打的字。最多半分鐘。回傳說完時是不是還在響 */
    private suspend fun tell(a: WakeAlarm): Boolean {
        val notes=withContext(Dispatchers.IO) { runCatching { Surprises.takeNotes(this@WakeService,a) }.getOrDefault(emptyList()) }
        if(notes.isEmpty()) return true
        withContext(Dispatchers.IO) { WakeStore(this@WakeService).use { it.change(a.id,keep=true) { old -> SurpriseRules.tell(old,SurpriseRules.words(notes)) } } }
        post(a)
        val cap=Remote.volumeCap(this);val aloud=Surprises.readAloud(this)
        val saying=scope.launch {
            for(note in SurpriseRules.shown(notes)) {
                if(note.voice && audio.play(Surprises.noteTone(note),false,cap,fallback=false)) { delay(audio.duration().coerceIn(800,20_000)+300L);audio.stop() }
                else if(note.text.isNotBlank() && aloud) speak("${note.nick}說，${note.text}",cap)
            }
        }
        suspend fun ringing()=active==a.id && withContext(Dispatchers.IO) { WakeStore(this@WakeService).use { it.get(a.id)?.status==WakeStatus.RINGING } }
        val end=SystemClock.elapsedRealtime()+WakeRules.TELL_MS
        while(saying.isActive && SystemClock.elapsedRealtime()<end && ringing()) delay(250)
        saying.cancelAndJoin();audio.stop()
        return ringing()
    }
    private var speech: android.speech.tts.TextToSpeech?=null
    /** 用手機內建的語音念一句話（不連網、不用付費服務）。沒有語音引擎或 12 秒內念不完就跳過。 */
    private suspend fun speak(text: String,volume: Float) {
        try { withTimeoutOrNull(12_000) { suspendCancellableCoroutine<Unit> { cont ->
            fun done() { if(cont.isActive) cont.resumeWith(Result.success(Unit)) }
            var engine: android.speech.tts.TextToSpeech?=null
            engine=android.speech.tts.TextToSpeech(applicationContext) { status ->
                val tts=engine
                if(status!=android.speech.tts.TextToSpeech.SUCCESS || tts==null) { done();return@TextToSpeech }
                runCatching {
                    tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    if(tts.setLanguage(java.util.Locale.TAIWAN)<android.speech.tts.TextToSpeech.LANG_AVAILABLE) tts.setLanguage(java.util.Locale.getDefault())
                    tts.setOnUtteranceProgressListener(object: android.speech.tts.UtteranceProgressListener() {
                        override fun onStart(id: String?)=Unit
                        override fun onDone(id: String?)=done()
                        @Deprecated("Deprecated in Java") override fun onError(id: String?)=done()
                    })
                    val params=android.os.Bundle().apply { putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME,volume) }
                    if(tts.speak(text.take(220),android.speech.tts.TextToSpeech.QUEUE_FLUSH,params,"note")!=android.speech.tts.TextToSpeech.SUCCESS) done()
                }.onFailure { done() }
            }
            speech=engine
        } } } finally { runCatching { speech?.stop();speech?.shutdown() };speech=null }
    }
    private fun releaseEffects() {
        runCatching { speech?.stop();speech?.shutdown() };speech=null
        fade?.cancel();fade=null
        audio.stop();still(this);lock?.let { if(it.isHeld)it.release() };lock=null
        if(Build.VERSION.SDK_INT>=26) focus?.let { audioManager.abandonAudioFocusRequest(it) }
        focus=null
        activeAlarm=null
    }
    override fun onDestroy() { running=false;releaseEffects();scope.cancel();super.onDestroy() }
    override fun onTaskRemoved(rootIntent: Intent?) { /* Notification retains challenge and emergency actions. */ }
}
