package com.example.myapplicationproject.remote

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.myapplicationproject.BuildConfig
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.FRIENDS
import com.example.myapplicationproject.utils.leader
import com.example.myapplicationproject.utils.notice
import com.example.myapplicationproject.utils.openApp
import com.example.myapplicationproject.wake.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.TimeZone
import kotlin.concurrent.thread

/** tz：好友手機回報的時區（IANA 名稱）；對方還沒同意讓我叫醒、或伺服器是舊版時為空字串 */
data class Friend(val id: String, val name: String, val iAllow: Boolean, val iBlock: Boolean, val allowsMe: Boolean, val tz: String = "",
    /** 我同意讓他看我的起床統計 */ val iShare: Boolean = false, /** 他同意給我看的統計摘要；沒同意就是 null */ val stats: FriendStats? = null)
/** 好友同意分享的統計摘要。-1＝還沒有資料 */
data class FriendStats(val rate: Int, val avg: Int, val snoozes: Int, val streak: Int, val total: Int)
/** 中繼伺服器回傳的規則（純 Kotlin，可單元測試） */
object RemoteRules {
    /** 本機鬧鐘狀態 → 要回報給參加的朋友的狀態 */
    fun report(status: WakeStatus): String = when (status) {
        WakeStatus.INVITED, WakeStatus.ACCEPTED -> "delivered"
        WakeStatus.SCHEDULED -> "scheduled"
        WakeStatus.RINGING -> "ringing"
        WakeStatus.COMPLETED -> "done"
        WakeStatus.EMERGENCY -> "stopped"
        WakeStatus.TIMED_OUT -> "timeout"
        WakeStatus.MISSED, WakeStatus.INTERRUPTED -> "missed"
        WakeStatus.CANCELLED, WakeStatus.DECLINED -> "declined"
    }

    /** 只接受 https；測試版另外允許 http（連自己電腦的中繼伺服器）。前面有 firebase+ 的是正式伺服器（Cloud.kt） */
    fun cleanUrl(raw: String, debug: Boolean): String? {
        val url = raw.trim().trimEnd('/')
        val place = url.removePrefix(Cloud.PREFIX)
        val ok = Regex("https://[^\\s?#]+").matches(place) || (debug && Regex("http://[^\\s?#]+").matches(place))
        return url.takeIf { ok }
    }

    fun safeName(name: String) = name.replace(':', '：').trim().take(20).ifEmpty { "朋友" }
}

/** 伺服器回答「不行」。和連不上不同：同樣的東西再送一次也不會變 */
class Refused(val code: Int, message: String) : IOException(message) {
    /** 再送幾次都一樣，不是太頻繁或伺服器忙 */
    val final get() = code != 429 && code < 500
}

/** 伺服器的回答。tag：它給這份內容的記號（只有 Firebase 會用到） */
internal class Reply(val code: Int, val text: String, val tag: String?)

/** 好友連線。所有網路方法都會阻塞，請在背景執行緒呼叫。 */
object Remote {
    private const val PREFS = "remote"
    private const val SYNC_REQUEST = 3101
    private const val MOMENT_REQUEST = 3102
    private const val CHANNEL = "ontime_friend"
    private const val QUIET_CHANNEL = "ontime_friend_quiet"
    const val DEFAULT_CAP = 70
    private const val OFFLINE = "現在連不上，請看一下網路"
    private val lock = Any()
    /** 改好友名單和「還沒告訴伺服器的事」時用。不會等網路，所以按下去馬上就記好 */
    private val books = Any()

    fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun url(c: Context) = prefs(c).getString("url", "").orEmpty()
    fun myName(c: Context) = prefs(c).getString("name", "").orEmpty()
    fun connected(c: Context) = prefs(c).getString("token", null) != null
    /** 朋友服務開通了沒：App 有內建網址，或測試的人自己填過 */
    fun open(c: Context) = BuildConfig.RELAY_URL.isNotEmpty() || url(c).isNotEmpty()

    fun capPercent(c: Context) = prefs(c).getInt("cap", DEFAULT_CAP).coerceIn(20, 100)
    fun volumeCap(c: Context) = capPercent(c) / 100f
    fun allowRecordings(c: Context) = prefs(c).getBoolean("allowRec", true)

    /** 問伺服器一次。連不上會丟出看得懂的例外 */
    internal fun http(url: String, method: String, headers: Map<String, String>, body: ByteArray?): Reply {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 7000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = false
            headers.forEach { (name, value) -> conn.setRequestProperty(name, value) }
            // 連不上時手機給的是英文的技術訊息，換成看得懂的話
            try {
                if (body != null) { conn.doOutput = true; conn.outputStream.use { it.write(body) } }
                val code = conn.responseCode
                return Reply(code, (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty(), conn.getHeaderField("ETag"))
            } catch (e: IOException) { throw IOException(OFFLINE, e) }
        } finally {
            conn.disconnect()
        }
    }

    private fun request(c: Context, base: String, token: String?, method: String, path: String, body: JSONObject?, who: String = "cloud"): JSONObject {
        if (Cloud.speaks(base)) return Cloud(c, base, who).call(path, body ?: JSONObject())
        val headers = HashMap<String, String>()
        if (token != null) headers["Authorization"] = "Bearer $token"
        if (body != null) headers["Content-Type"] = "application/json; charset=utf-8"
        val r = http(base + path, method, headers, body?.toString()?.toByteArray())
        val json = runCatching { JSONObject(r.text) }.getOrDefault(JSONObject())
        if (r.code !in 200..299) throw Refused(r.code, json.optString("error").ifEmpty { "伺服器回應 ${r.code}" })
        return json
    }

    internal fun call(c: Context, method: String, path: String, body: JSONObject? = null): JSONObject {
        val token = prefs(c).getString("token", null) ?: throw IOException("尚未連線")
        return request(c, url(c), token, method, path, body)
    }

    fun connect(c: Context, rawUrl: String, name: String) {
        val base = RemoteRules.cleanUrl(rawUrl, BuildConfig.DEBUG)
            ?: throw IOException("請輸入 https:// 開頭的伺服器網址")
        val nickname = RemoteRules.safeName(name)
        val res = request(c, base, null, "POST", "/register", JSONObject().put("name", nickname))
        prefs(c).edit().putString("url", base).putString("name", nickname)
            .putString("id", res.getString("id")).putString("token", res.getString("token")).apply()
        scheduleSync(c)
    }

    /**
     * 清除本機連線並刪除伺服器資料。伺服器連不上也一定會中斷，舊的身分先收在旁邊，有網路時再刪（finishLeaving）。
     * 回傳伺服器資料是否已刪除。
     */
    fun disconnect(c: Context): Boolean = synchronized(lock) {
        val deleted = !connected(c) || runCatching { call(c, "POST", "/delete") }.isSuccess
        if (!deleted) leaveLater(c)
        dropAlarmsSetByFriends(c)
        deleteFriendRecordings(c)
        Surprises.forget(c)
        synchronized(shade) { news(c).forEach { NotificationManagerCompat.from(c).cancel(it.id) } }   // 朋友的消息都過時了
        val cap = capPercent(c)
        val rec = allowRecordings(c)
        prefs(c).edit().clear().putInt("cap", cap).putBoolean("allowRec", rec).apply()  // tzSent 一併清掉，重新連線會再回報
        scheduleSync(c)
        deleted
    }

    /** 中斷連線了、伺服器上還沒刪掉的身分：「left-時間」→ 網址和通行證。正式伺服器的身分抄在同名的設定檔 */
    private fun left(c: Context) = c.applicationContext.getSharedPreferences("left", Context.MODE_PRIVATE)

    private fun leaveLater(c: Context) {
        val who = "left-${System.currentTimeMillis()}"
        val firebase = Cloud.speaks(url(c))
        if (firebase) Cloud(c, url(c)).copyTo(who)
        left(c).edit().putString(who, JSONObject().put("url", url(c)).put("token", prefs(c).getString("token", "")).toString()).commit()
        if (firebase) Cloud(c, url(c)).forget()
    }

    /** 上次沒刪成的，現在刪。還是連不上就下次再來；伺服器說沒有這個人了，就是已經刪掉 */
    private fun finishLeaving(c: Context) {
        for ((who, old) in left(c).all) {
            val at = JSONObject(old as String)
            try { request(c, at.getString("url"), at.getString("token"), "POST", "/delete", null, who) }
            catch (e: IOException) { if ((e as? Refused)?.code != 401) continue }
            left(c).edit().remove(who).commit()
            c.deleteSharedPreferences(who)
        }
    }

    /** 刪除好友傳來的錄音：驚喜包鈴聲、語音留言，以及很舊的測試版留下的（響鈴中正在用的除外）。 */
    fun deleteFriendRecordings(c: Context) {
        Surprises.deleteFriendAudio(c)
        WakeStore(c).use { store ->
            store.list().filter { it.id.startsWith("remote-") && it.tone.startsWith("rec:") && it.status != WakeStatus.RINGING }
                .forEach { WakeAudio.recording(c, it.tone).delete() }
        }
    }

    fun pairingCode(c: Context): String = call(c, "POST", "/code").getString("code")

    fun pair(c: Context, code: String): Unit = synchronized(lock) {
        settle(c)   // 沒有網路時移除的，可能就是現在要加回來的這一位：先送出去，不然等一下會把剛加好的又移除
        call(c, "POST", "/pair", JSONObject().put("code", code.trim()))
        sync(c)
    }

    /** 要不要讓這位好友叫我；封鎖。沒有網路也馬上算數，他的驚喜包不會再響。回傳伺服器知道了沒 */
    fun permission(c: Context, friend: String, allowed: Boolean, blocked: Boolean): Boolean =
        decide(c, "/permission $friend", JSONObject().put("peer", friend).put("allowed", allowed && !blocked).put("blocked", blocked))

    /** 要不要讓這位好友看我的起床統計（只有摘要）。隨時可以關，關掉後伺服器上的也會刪掉。回傳伺服器知道了沒 */
    fun shareStats(c: Context, friend: String, on: Boolean): Boolean =
        decide(c, "/share $friend", JSONObject().put("peer", friend).put("stats", on))

    /** 移除好友：兩邊的名單都不再有對方，誰也看不到、叫不了誰。沒有網路也馬上算數，他的驚喜包不會再響。回傳伺服器知道了沒 */
    fun unfriend(c: Context, friend: String): Boolean = decide(c, "/unfriend $friend", JSONObject().put("peer", friend))

    /** 我決定了、伺服器還不知道的事：「路徑 朋友代號」→ 要送的內容。連上網的第一件事就是補送 */
    private fun owed(c: Context) = JSONObject(prefs(c).getString("owed", "{}")!!)

    private fun decide(c: Context, key: String, body: JSONObject): Boolean {
        synchronized(books) {
            val owed = owed(c)
            // 都要移除他了，之前還沒送出去的同意和分享就不用再送
            if (key.startsWith("/unfriend ")) owed.keys().asSequence().toList().filter { it.substringAfter(' ') == key.substringAfter(' ') }.forEach(owed::remove)
            prefs(c).edit().putString("owed", owed.put(key, body).toString()).apply()
            keep(c, JSONArray(prefs(c).getString("friends", "[]")))
        }
        // 伺服器說不行才算不行；連不上或它正在忙，就先記著
        return try { sync(c); true } catch (e: Exception) { if (e is Refused && e.final) throw e; !owed(c).has(key) }
    }

    /** 存好友名單。伺服器還不知道的決定以手機上的為準，不會被舊的蓋回去。不在名單上了的人，他的東西一起清掉 */
    private fun keep(c: Context, list: JSONArray): Unit = synchronized(books) {
        val owed = owed(c)
        val now = (0 until list.length()).map { list.getJSONObject(it) }.filter { !owed.has("/unfriend ${it.getString("id")}") }
        for (f in now) {
            owed.optJSONObject("/share ${f.getString("id")}")?.let { f.put("iShare", it.getBoolean("stats")) }
            owed.optJSONObject("/permission ${f.getString("id")}")?.let {
                f.put("iAllow", it.getBoolean("allowed")).put("iBlock", it.getBoolean("blocked"))
                if (it.getBoolean("blocked")) f.put("iShare", false) // 封鎖就不再讓他看統計，和伺服器一樣
            }
        }
        val gone = friends(c).map { it.id } - now.map { it.getString("id") }.toSet()
        prefs(c).edit().putString("friends", JSONArray(now).toString()).apply()
        if (gone.isNotEmpty()) Surprises.leave(c, gone.toSet())
    }

    /** 把還沒告訴伺服器的決定補送出去。伺服器說不行的（例如已經不是好友）不再重送，照它說的。回傳它為什麼說不行 */
    private fun settle(c: Context): Refused? {
        val all = owed(c)
        var no: Refused? = null
        for (key in all.keys().asSequence().toList()) {
            val body = all.getJSONObject(key)
            try { if (!call(c, "POST", key.substringBefore(' '), body).optBoolean("ok")) throw IOException(OFFLINE) }
            catch (e: Refused) { if (!e.final) throw e; no = no ?: e }
            // 送的途中又改了主意：新的那個留著，下次再送
            synchronized(books) { owed(c).let { now -> if (now.optString(key) == body.toString()) { now.remove(key); prefs(c).edit().putString("owed", now.toString()).apply() } } }
        }
        return no
    }

    /**
     * 朋友不能決定我幾點響：現在 App 裡沒有任何地方會照伺服器給的時間排鬧鐘。
     * 只有很舊的測試版才會留下朋友設的鬧鐘，看到還沒響的就取消（響鈴中的由本人自己停）。
     */
    private fun dropAlarmsSetByFriends(c: Context) {
        WakeStore(c).use { store ->
            store.list().filter { it.id.startsWith("remote-") && it.status !in WakeRules.terminals && it.status != WakeStatus.RINGING }.forEach { a ->
                store.change(a.id) { WakeRules.stopped(it, System.currentTimeMillis()) }
                WakeScheduler.cancel(c, a.id)
            }
        }
    }

    /** 這位好友在名單裡排第幾：頭像的顏色照這個，同一位在每一頁都同色 */
    fun place(c: Context, id: String) = friends(c).indexOfFirst { it.id == id }.coerceAtLeast(0)

    fun friends(c: Context): List<Friend> {
        val array = JSONArray(prefs(c).getString("friends", "[]"))
        return (0 until array.length()).map { array.getJSONObject(it) }.map {
            Friend(it.getString("id"), Paper.whole(it.getString("name")), it.getBoolean("iAllow"), it.getBoolean("iBlock"), it.getBoolean("allowsMe"), it.optString("tz"),
                it.optBoolean("iShare"), it.optJSONObject("stats")?.let { s -> FriendStats(s.optInt("rate", -1), s.optInt("avg", -1), s.optInt("snoozes"), s.optInt("streak"), s.optInt("total")) })
        }
    }

    /** 和伺服器同步一次；連不上會丟出例外。不管連不連得上，該抽籤的時間到了手機都會自己抽。可重複呼叫 */
    fun sync(c: Context): Unit = synchronized(lock) {
        if (connected(c)) try {
            // 有一個決定伺服器說不行（例如他剛好移除我了）：這次同步照樣做完，名單才會對，最後再說原因
            val no = settle(c)
            try { exchange(c) } finally { no?.let { throw it } }
        } finally { runCatching { Surprises.autoDraw(c); scheduleSync(c) } }
        finishLeaving(c)
    }

    /** 更新好友名單、收驚喜包和留言，並回報我的起床時間與結果。伺服器回應裡的舊邀請（incoming）一律不理會。 */
    private fun exchange(c: Context) {
        // 回報這支手機的時區，好友才能用我當地的時間設鬧鐘；出國換時區後會再報一次
        val zone = TimeZone.getDefault().id
        if (prefs(c).getString("tzSent", "") != zone) try {
            call(c, "POST", "/tz", JSONObject().put("tz", zone)); prefs(c).edit().putString("tzSent", zone).apply()
        } catch (_: Refused) { } // 伺服器不收就算了，照樣往下。連不上的話下一句也一樣，不用再等半分鐘
        val res = call(c, "GET", "/sync")
        val friendsJson = res.getJSONArray("friends")
        val names = (0 until friendsJson.length()).map { friendsJson.getJSONObject(it) }
            .associate { it.getString("id") to RemoteRules.safeName(it.getString("name")) }
        keep(c, friendsJson)

        dropAlarmsSetByFriends(c)
        // 驚喜包（新版）：伺服器是舊版時回應裡沒有這些欄位，就跳過
        if (res.has("packs")) runCatching { Surprises.afterSync(c, res, names) }
    }

    /** friend：說的是哪一位朋友；gifts：是哪一次起床的禮物。點了直接到那一頁，兩個都沒有就到首頁 */
    internal fun notify(c: Context, id: Int, title: String, text: String, friend: String? = null, gifts: String? = null) {
        val manager = NotificationManagerCompat.from(c)
        if (!manager.areNotificationsEnabled()) return
        // 勿擾時段和睡覺的時候：通知照樣留著，但不出聲也不震動
        val now = System.currentTimeMillis()
        val quiet = Surprises.isQuiet(c, now) || Surprises.asleep(c, now)
        if (Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            if (quiet) NotificationChannel(QUIET_CHANNEL, "好友叫醒通知（睡覺和勿擾時，不出聲）", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null); enableVibration(false) }
            else NotificationChannel(CHANNEL, "好友叫醒通知", NotificationManager.IMPORTANCE_DEFAULT))
        // 每則用自己的編號，兩位朋友的通知才不會開到同一頁
        val page = openApp(c).putExtra("news", id).putExtra("friend", friend).putExtra("gifts", gifts)
        val open = PendingIntent.getActivity(c, id, page, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val news = notice(c, if (quiet) QUIET_CHANNEL else CHANNEL, FRIENDS).setSilent(quiet)
            .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build()
        synchronized(shade) { try { manager.notify(FRIENDS, leader(c, news)); manager.notify(id, news) } catch (_: SecurityException) { } }
    }

    private val shade = Any()
    private fun news(c: Context) = NotificationManagerCompat.from(c).activeNotifications.filter { it.notification.group == "ontime-$FRIENDS" }

    /** 看過了、或是過時了的那一則收掉。那一疊改由剩下最新的一則帶頭；沒有剩，就整疊收掉 */
    internal fun forget(c: Context, id: Int): Unit = synchronized(shade) {
        val manager = NotificationManagerCompat.from(c)
        val all = news(c)
        if (all.any { it.id == id }) manager.cancel(id)
        val newest = all.filter { it.id != id && it.id != FRIENDS }.maxByOrNull { it.postTime }?.notification ?: return manager.cancel(FRIENDS)
        // 已經是它帶頭就不重貼。不能只看這次有沒有收掉東西：直接點的那一則，系統可能先收走了
        if (all.firstOrNull { it.id == FRIENDS }?.notification?.contentIntent != newest.contentIntent)
            try { manager.notify(FRIENDS, leader(c, newest)) } catch (_: SecurityException) { }
    }

    /**
     * 排好接下來什麼時候醒來同步。未連線時取消。
     * 手機放著不動睡著後，系統只在「準時的鬧鐘」響的那幾秒給 App 網路；不準時的照樣叫醒手機，卻連不上（A-016）。
     * 所以朋友還放得進驚喜包的那幾個小時、一定要連上的那兩個時刻、還有我放了驚喜包的朋友正在響的時候，都用準時的；其他時候用不準時的，比較省電。
     */
    fun scheduleSync(c: Context) {
        val manager = c.getSystemService(AlarmManager::class.java)
        fun look(request: Int) = PendingIntent.getBroadcast(c, request, Intent(c, SyncReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val regular = look(SYNC_REQUEST); val moment = look(MOMENT_REQUEST)
        if (!connected(c)) { manager.cancel(regular); manager.cancel(moment); return }
        val exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
        fun wake(at: Long, sharp: Boolean, what: PendingIntent) {
            if (sharp && exact && runCatching { manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, what) }.isSuccess) return
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, what)
        }
        val now = System.currentTimeMillis()
        wake(now + 15 * 60_000L, Surprises.collecting(c, now), regular)
        // 「響鈴前 30 分鐘（手機要抽籤）」、「響鈴前一分多鐘（收最後的留言）」、「朋友正在響」：自己一個鬧鐘，不用等平常那一次來排
        val next = (Surprises.moments(c) + listOfNotNull(Surprises.watching(c, now + 20_000))).filter { it > now + 20_000 }.minOrNull()
        if (next != null) wake(next, true, moment) else manager.cancel(moment)
    }

    fun syncSoon(c: Context) {
        val app = c.applicationContext
        if (connected(app) || left(app).all.isNotEmpty()) thread { runCatching { sync(app) } }
    }
}

class SyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        Remote.scheduleSync(app)
        val pending = goAsync()
        val work = thread {
            val start = SystemClock.elapsedRealtime()
            var wrong = runCatching { Remote.sync(app) }.exceptionOrNull()
            // 剛被叫醒時網路可能晚一兩秒才通，系統又只給約 10 秒：馬上就連不上的，隔一下再試一次，不要白等下一個 15 分鐘
            if (wrong != null && wrong !is Refused && SystemClock.elapsedRealtime() - start < 3_000) {
                Thread.sleep(2_000)
                wrong = runCatching { Remote.sync(app) }.exceptionOrNull()
            }
            // 只寫在手機自己的紀錄裡，測試時才看得到半夜哪一次有連上（tools/phone 的「抓紀錄」）
            Log.i("OnTime", "背景同步${if (wrong == null) "好了" else "沒成功：${(wrong.cause ?: wrong).javaClass.simpleName}"}，${SystemClock.elapsedRealtime() - start} 毫秒")
        }
        // 系統只給背景廣播一分鐘，超過就把整個 App 關掉，正在響的鬧鐘也會停。伺服器一直不回答時先交差，該抽的籤照抽，那條連線自己慢慢等
        thread {
            work.join(40_000)
            if (work.isAlive) runCatching { Surprises.autoDraw(app) }
            pending.finish()
        }
    }
}
