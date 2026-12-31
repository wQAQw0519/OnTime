package com.example.myapplicationproject.remote

import android.content.Context
import android.os.PowerManager
import android.util.Base64
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.wake.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.TimeZone
import kotlin.random.Random

/** 好友公布的起床時間，以及我在他那邊的狀態。朋友這一側只拿得到這些，沒有別人的驚喜包內容。 */
data class FriendTarget(
    val owner: String, val at: Long, val wall: String, val tz: String, val closed: Boolean, val people: Int,
    /** 我的驚喜包：""＝沒放、open＝這一次、waiting＝留到下一次、in＝已參加抽籤 */
    val mine: String, val ready: Boolean, val winnerNick: String, val iWon: Boolean, val snoozed: Int, val result: String,
    val maxLevel: WakeDifficulty, val voice: Boolean,
    /** 這個時間在他的勿擾時段：這次不收驚喜包 */
    val quiet: Boolean = false,
    /** 他起床後回給大家的一句話 */
    val reply: String = ""
) {
    /** 抽完之後到他起床之前都能留言，沒趕上抽籤的人也可以 */
    val canNote: Boolean get() = closed && result.isEmpty()
    val stateLabel: String get() = when {
        quiet -> if (mine.isEmpty()) "他這個時間設了勿擾，這次不收驚喜包" else "他這個時間設了勿擾，你的驚喜包留到下一次"
        mine.isEmpty() -> if (closed) "他已經收單了，這次只能留言；驚喜包會留到下一次" else "還沒放驚喜包"
        mine == "waiting" -> "他已經收單了，你的驚喜包留到下一次"
        result == "done" -> "他起床了！"
        result.isNotEmpty() -> "這次沒有順利起床"
        closed && iWon -> "抽中你了！你是今日鬧鐘主人"
        closed -> "抽完了，今日鬧鐘主人是 $winnerNick"
        ready -> "對方手機已準備好"
        else -> "等待對方手機收到"
    }
}

/** 好友上一次的結果（他已經換成下一個起床時間了）。只有我有參加抽籤才拿得到 */
data class FriendDone(val owner: String, val at: Long, val winnerNick: String, val iWon: Boolean, val snoozed: Int, val result: String, val reply: String = "") {
    val label: String get() = (when (result) { "done" -> "他起床了"; "" -> "還不知道結果"; else -> "沒有順利起床" }) +
        (if (iWon) "，主人是你" else if (winnerNick.isNotEmpty()) "，主人是 $winnerNick" else "") + (if (snoozed > 0) "，貪睡 $snoozed 次" else "")
}

/**
 * 驚喜包在這支手機上的資料與同步。
 * 朋友的鈴聲、遊戲、留言存在 App 私有空間，響鈴那一刻才套到鬧鐘上；在那之前鬧鐘資料裡沒有這些內容，
 * 所以清單、明細、通知、試聽都看不到。畫面只能用 preview()。
 */
object Surprises {
    private const val PREFS = "surprise"
    private const val MAX_NOTE_AUDIO = 400_000
    // 通知的號碼：有新的驚喜包、起床後才收到的留言、朋友請我設定時間。朋友的消息一位一個號碼，新的蓋掉舊的，通知欄裡每位朋友只有一則
    private const val PACKS = 4101
    private const val LATE = 4102
    private const val REMIND = 4103
    private fun news(friend: String) = 4300 + (friend.hashCode() and 0xfff)

    /** 打開他的頁面了，他的消息不用再留在通知欄 */
    fun seen(c: Context, friend: String) = Remote.forget(c, news(friend))
    /** 在拆禮物了 */
    fun unwrapping(c: Context) { Remote.forget(c, PACKS); Remote.forget(c, LATE) }
    private val ID = Regex("[A-Za-z0-9-]{1,32}")
    /** 改「這一晚」的地方都要先拿這把鎖：轉盤、背景同步、響鈴可能同時發生，不能互相蓋掉（例如把剛抽好的結果蓋回去） */
    private val gate = Any()
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- 我的底線與開關 ----
    fun limits(c: Context) = Limits(runCatching { WakeDifficulty.valueOf(prefs(c).getString("maxLevel", "HARD")!!) }.getOrDefault(WakeDifficulty.HARD), Remote.allowRecordings(c))
    fun setMaxLevel(c: Context, level: WakeDifficulty) = prefs(c).edit().putString("maxLevel", level.name).apply()
    /** 貪睡時要不要告訴參加的朋友（預設會） */
    fun shareSnooze(c: Context) = prefs(c).getBoolean("shareSnooze", true)
    fun setShareSnooze(c: Context, on: Boolean) = prefs(c).edit().putBoolean("shareSnooze", on).apply()
    /** 貪睡後要不要用手機語音念出朋友的留言（預設會） */
    fun readAloud(c: Context) = prefs(c).getBoolean("readAloud", true)
    fun setReadAloud(c: Context, on: Boolean) = prefs(c).edit().putBoolean("readAloud", on).apply()

    // ---- 勿擾時段：這段時間響的鬧鐘不用朋友的驚喜包，朋友的通知也不出聲 ----
    fun quietOn(c: Context) = prefs(c).getBoolean("quietOn", false)
    /** 開始與結束（一天裡的第幾分鐘），預設 23:00 到 07:00 */
    fun quietFrom(c: Context) = prefs(c).getInt("quietFrom", 23 * 60)
    fun quietTo(c: Context) = prefs(c).getInt("quietTo", 7 * 60)
    fun setQuiet(c: Context, on: Boolean, from: Int = quietFrom(c), to: Int = quietTo(c)) {
        prefs(c).edit().putBoolean("quietOn", on).putInt("quietFrom", from.coerceIn(0, 1439)).putInt("quietTo", to.coerceIn(0, 1439)).apply()
        Remote.syncSoon(c)
    }
    /** 這個時刻（用手機現在的時區看）在不在勿擾時段 */
    fun isQuiet(c: Context, at: Long): Boolean = quietOn(c) && java.util.Calendar.getInstance().apply { timeInMillis = at }
        .let { SurpriseRules.inQuiet(it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE), quietFrom(c), quietTo(c)) }

    /** 記下這次要叫的鬧鐘原定幾點、實際幾點響，背景同步才知道哪些時刻一定要醒來一次 */
    fun mark(c: Context, target: WakeAlarm?) =
        prefs(c).edit().putLong("firstAt", target?.firstAt ?: 0).putLong("ringAt", target?.triggerAt ?: 0).apply()
    fun moments(c: Context): List<Long> = prefs(c).let { p ->
        listOfNotNull(p.getLong("firstAt", 0).takeIf { it > 0 && night(c)?.closed != true }?.let { it - SurpriseRules.AUTO_DRAW_MS + 5_000 },
            p.getLong("ringAt", 0).takeIf { it > 0 }?.let { it - 75_000 })
    }
    /** 半天內就要響、還沒抽籤、也有朋友可以叫我：這時候放進來的驚喜包都算數，背景同步要準時 */
    fun collecting(c: Context, now: Long): Boolean =
        prefs(c).getLong("firstAt", 0).let { it > now && it - now < 12 * 3_600_000L } && night(c)?.closed != true && callers(c).isNotEmpty()

    /** 我放了驚喜包的朋友快響了、正在響：下一次要準時看他貪睡了沒的時刻。平常一刻鐘看一次，看到時他早就響第二次了，來不及留言（R-168） */
    fun watching(c: Context, now: Long): Long? =
        targets(c).filter { (it.mine == "open" || it.mine == "in") && it.result.isEmpty() }.mapNotNull { SnoozeRules.nextLook(it.at, it.snoozed, now) }.minOrNull()

    /** 鬧鐘 9 小時內就要響、螢幕又關著：多半在睡了。朋友的消息照樣留在通知列，但不能把人吵醒 */
    fun asleep(c: Context, now: Long): Boolean =
        prefs(c).getLong("firstAt", 0).let { it > now && it - now < 9 * 3_600_000L } && !c.getSystemService(PowerManager::class.java).isInteractive

    // ---- 存取 ----
    private fun packJson(p: Pack) = JSONObject().put("id", p.id).put("from", p.from).put("fromName", p.fromName).put("nick", p.nick)
        .put("tone", p.tone).put("vibrate", p.vibrate).put("kind", p.kind.name).put("difficulty", p.difficulty.name).put("count", p.count)
        .put("customMax", p.custom.max).put("customStyle", p.custom.style.name).put("customPairs", p.custom.pairs)
        .put("quiz", JSONArray(p.quiz.map { JSONObject().put("q", it.q).put("a", it.a) })).put("message", p.message).put("at", p.at)
    private fun pack(j: JSONObject) = Pack(j.getString("id"), j.getString("from"), Paper.whole(j.optString("fromName")), Paper.whole(j.optString("nick")), j.getString("tone"),
        j.optBoolean("vibrate", true), WakeKind.valueOf(j.optString("kind", "MATH")), WakeDifficulty.valueOf(j.optString("difficulty", "EASY")),
        j.optInt("count", 3).coerceIn(1, WakeRules.MAX_COUNT),
        WakeCustom(j.optInt("customMax", 20).coerceIn(5, 99), WakeDifficulty.valueOf(j.optString("customStyle", "EASY")), j.optInt("customPairs", 4).coerceIn(2, 6)),
        WakeStore.quiz(j.optJSONArray("quiz")), j.optString("message").take(SurpriseRules.MESSAGE_MAX), j.optLong("at"))
    private fun noteJson(n: Note) = JSONObject().put("from", n.from).put("nick", n.nick).put("text", n.text).put("sticker", n.sticker)
        .put("voice", n.voice).put("at", n.at).put("id", n.id).put("heard", n.heard)
    private fun note(j: JSONObject) = Note(j.getString("from"), Paper.whole(j.optString("nick")), j.optString("text"), j.optString("sticker"), j.optBoolean("voice"), j.optLong("at"), j.optLong("id"), j.optBoolean("heard"))
    private fun <T> list(a: JSONArray?, f: (JSONObject) -> T): List<T> = (0 until (a?.length() ?: 0)).mapNotNull { runCatching { f(a!!.getJSONObject(it)) }.getOrNull() }
    fun encode(n: Night): String = JSONObject().put("wakeAt", n.wakeAt).put("packs", JSONArray(n.packs.map { packJson(it) })).put("closed", n.closed)
        .put("winner", n.winner).put("drawnAt", n.drawnAt).put("auto", n.auto).put("notes", JSONArray(n.notes.map { noteJson(it) }))
        .put("waiting", JSONArray(n.waiting.map { packJson(it) })).put("alarm", n.alarm).toString()
    fun decode(raw: String): Night? = runCatching { JSONObject(raw).let { j -> Night(j.getLong("wakeAt"), list(j.optJSONArray("packs"), ::pack), j.optBoolean("closed"),
        j.optString("winner"), j.optLong("drawnAt"), j.optBoolean("auto"), list(j.optJSONArray("notes"), ::note), list(j.optJSONArray("waiting"), ::pack), j.optString("alarm")) } }.getOrNull()

    fun night(c: Context): Night? = prefs(c).getString("night", null)?.let { decode(it) }
    private fun last(c: Context): Night? = prefs(c).getString("last", null)?.let { decode(it) }
    private fun save(c: Context, n: Night) = prefs(c).edit().putString("night", encode(n)).apply()

    /** 現在要被叫的那個鬧鐘：自己設的、還沒結束、原定時間最早的一個（貪睡中、響鈴中的也算） */
    fun target(c: Context, alarms: List<WakeAlarm>, now: Long): WakeAlarm? {
        val active = alarms.filter {
            it.sender == it.receiver && it.status in setOf(WakeStatus.ACCEPTED, WakeStatus.SCHEDULED, WakeStatus.RINGING) && it.triggerAt > now - WakeRules.MAX_RING_MS
        }
        // 已經抽過的那一個鬧鐘還沒響完之前不換對象：之後才多設一個更早的鬧鐘，也不會把抽籤結果弄丟
        val bound = night(c)?.takeIf { it.closed }?.let { n -> active.firstOrNull { it.id == n.alarm } ?: active.firstOrNull { it.firstAt == n.wakeAt } }
        return bound ?: active.minByOrNull { it.firstAt }
    }

    /** 現在還能叫我的朋友。撤回同意或封鎖後，手機裡他給過的東西也不能再用 */
    private fun callers(c: Context): Set<String> = Remote.friends(c).filter { it.iAllow && !it.iBlock }.map { it.id }.toSet()

    /** 這一晚的鬧鐘已經響過了。還沒響就取消的不算 */
    private fun rang(n: Night, alarms: List<WakeAlarm>, now: Long) = n.wakeAt in 1..now || alarms.any { SurpriseRules.isFor(n, it) && SurpriseRules.canReveal(it) }

    /** 「這一晚」照目前的鬧鐘、好友和勿擾時段該是什麼樣子（只算不存） */
    private fun next(c: Context, alarms: List<WakeAlarm>, now: Long): Night {
        val target = target(c, alarms, now)
        val old = night(c)
        val n = SurpriseRules.roll(old, target?.firstAt ?: 0L, now, target?.id.orEmpty(), old != null && rang(old, alarms, now))
        val friends = callers(c)
        // 已經響過的是紀錄，只把留到下一次的拿掉
        val left = if (n.closed && rang(n, alarms, now)) n.copy(waiting = n.waiting.filter { it.from in friends }) else SurpriseRules.allowed(n, friends)
        return if (target == null) left else SurpriseRules.quiet(left, isQuiet(c, target.firstAt))
    }

    /** 依目前的鬧鐘把「這一晚」接下去；響過的上一晚留一份，起床後拆禮物用（還沒響就取消的不算，不能蓋掉今天早上的） */
    private fun roll(c: Context, alarms: List<WakeAlarm>, now: Long): Night {
        val old = night(c)
        val next = next(c, alarms, now)
        if (old != null && old.wakeAt != next.wakeAt && rang(old, alarms, now) && (old.closed || old.notes.isNotEmpty()))
            prefs(c).edit().putString("last", encode(old)).apply()
        if (next != old) save(c, next)
        return next
    }

    /** 響鈴前可以給「被叫的人」看的全部內容 */
    fun preview(c: Context): Preview? = WakeStore(c).use { preview(c, it.list()) }
    /** 只看不存：畫面手上的鬧鐘清單可能是舊的，不能拿它來改資料 */
    fun preview(c: Context, alarms: List<WakeAlarm>): Preview? {
        val now = System.currentTimeMillis()
        return target(c, alarms, now)?.let { SurpriseRules.preview(next(c, alarms, now)) }
    }

    /** 我自己轉轉盤。回傳抽完的結果；沒有驚喜包或已經抽過就回傳現況 */
    fun spin(c: Context, random: Random = Random.Default): Night? {
        val drawn = synchronized(gate) {
            val now = System.currentTimeMillis()
            val alarms = WakeStore(c).use { it.list() }
            if (target(c, alarms, now) == null) return null
            SurpriseRules.draw(roll(c, alarms, now), random, now).also { save(c, it) }
        }
        Remote.syncSoon(c)
        return drawn
    }

    /** 刪除紀錄時：已經響過的那幾晚，朋友的驚喜包、留言和錄音也一起刪。還沒響的這一晚留著 */
    fun forgetPast(c: Context): Unit = synchronized(gate) {
        roll(c, WakeStore(c).use { it.list() }, System.currentTimeMillis())
        prefs(c).edit().remove("last").apply()
        sweepAudio(c)
    }

    /**
     * 響鈴那一刻才把抽中的鈴聲和遊戲套上去。還沒抽就當場抽（手機自己抽，不用網路）。只處理自己設的鬧鐘。
     * find：查另一個鬧鐘。正在改鬧鐘資料的人要用自己那一條連線查，另開一條會被自己鎖在外面。
     */
    fun dressForRing(c: Context, a: WakeAlarm, find: (String) -> WakeAlarm? = { id -> WakeStore(c).use { it.get(id) } }): WakeAlarm = synchronized(gate) {
        if (a.sender != a.receiver) return a
        var night = night(c) ?: return a
        if (night.alarm != a.id) {
            if (night.wakeAt != a.firstAt) return a
            // 原本那個鬧鐘取消了、又在同一個時間重設（還沒同步到）：改算在這一個頭上。原本的還在就不重複用，同一個時間只響一次驚喜
            val first = night.alarm.takeIf { it.isNotEmpty() }?.let(find)
            if (first != null && first.status != WakeStatus.CANCELLED && first.status != WakeStatus.DECLINED) return a
            night = night.copy(alarm = a.id); save(c, night)
        }
        val (rang, kept) = SurpriseRules.ring(a, night, callers(c), isQuiet(c, a.firstAt), limits(c), Random.Default, System.currentTimeMillis())
        if (kept != night) save(c, kept)
        runCatching { Remote.forget(c, PACKS) } // 「響鈴時才知道是什麼」：現在知道了
        rang
    }

    /** 響鈴前 30 分鐘還沒抽：手機自己抽。同步失敗（沒網路）時也要做，並記下接下來哪些時刻要醒來 */
    fun autoDraw(c: Context): Unit = synchronized(gate) {
        val now = System.currentTimeMillis()
        val alarms = WakeStore(c).use { it.list() }
        val night = roll(c, alarms, now)
        if (SurpriseRules.shouldAutoDraw(night, now)) save(c, SurpriseRules.draw(night, Random.Default, now, auto = true))
        mark(c, target(c, alarms, now))
        // 朋友收回了、不是好友了：一包都不剩，「有新的驚喜包」就過時了
        if (night.packs.isEmpty()) runCatching { Remote.forget(c, PACKS) }
    }

    /** 貪睡後這一次響鈴要先播或先念的留言；拿走就算聽過 */
    fun takeNotes(c: Context, a: WakeAlarm): List<Note> = synchronized(gate) {
        val night = night(c)?.takeIf { SurpriseRules.isFor(it, a) } ?: return emptyList()
        val friends = callers(c)
        val notes = SurpriseRules.unheard(night.copy(notes = night.notes.filter { it.from in friends }), limits(c))
        if (notes.isNotEmpty()) save(c, SurpriseRules.heard(night))
        notes
    }
    fun noteTone(note: Note) = "rec:note-${note.id}"

    /** 起床後拆禮物：這個鬧鐘那一晚的全部驚喜包和留言。還沒結束回傳 null */
    fun reveal(c: Context, a: WakeAlarm): Night? = if (!SurpriseRules.canReveal(a)) null else
        listOfNotNull(night(c), last(c)).firstOrNull { SurpriseRules.isFor(it, a) && (it.packs.isNotEmpty() || it.notes.isNotEmpty()) }

    // ---- 我是朋友 ----
    fun targets(c: Context): List<FriendTarget> = list(JSONArray(prefs(c).getString("targets", "[]"))) { j ->
        FriendTarget(j.getString("owner"), j.getLong("at"), j.optString("wall"), j.optString("tz"), j.optBoolean("closed"), j.optInt("people"),
            j.optString("mine"), j.optBoolean("ready"), j.optString("winnerNick"), j.optBoolean("iWon"), j.optInt("snoozed"), j.optString("result"),
            runCatching { WakeDifficulty.valueOf(j.optString("maxLevel", "HARD")) }.getOrDefault(WakeDifficulty.HARD), j.optBoolean("voice", true), j.optBoolean("quiet"),
            j.optString("reply").take(WakeRules.MAX_REPLY))
    }
    /** 好友上一次的結果（以好友代號查） */
    fun finished(c: Context): Map<String, FriendDone> = list(JSONArray(prefs(c).getString("finished", "[]"))) { j ->
        FriendDone(j.getString("owner"), j.getLong("at"), j.optString("winnerNick"), j.optBoolean("iWon"), j.optInt("snoozed"), j.optString("result"), j.optString("reply").take(WakeRules.MAX_REPLY))
    }.associateBy { it.owner }
    /** 還沒公布時間、但我已經先放了驚喜包的好友 */
    fun early(c: Context): Set<String> = list(JSONArray(prefs(c).getString("early", "[]"))) { it.getString("owner") }.toSet()
    /** 我放給這位好友的驚喜包（自己看得到自己的內容） */
    fun myPack(c: Context, friend: String): Pack? = prefs(c).getString("mine:$friend", null)?.let { runCatching { pack(JSONObject(it)) }.getOrNull() }

    /** 放驚喜包給好友。回傳 open（這一次）、late（對方已收單，留到下一次）、quiet（對方那個時間設了勿擾，留到下一次）、no_time（對方還沒設定時間） */
    fun sendPack(c: Context, friend: Friend, pack: Pack, remind: Boolean): String {
        val payload = JSONObject().put("nick", SurpriseRules.cleanNick(pack.nick, Remote.myName(c))).put("tone", pack.tone).put("vibrate", pack.vibrate)
            .put("kind", pack.kind.name).put("difficulty", pack.difficulty.name).put("count", pack.count)
            .put("customMax", pack.custom.max).put("customStyle", pack.custom.style.name).put("customPairs", pack.custom.pairs)
            .put("quiz", JSONArray(pack.quiz.map { JSONObject().put("q", it.q).put("a", it.a) })).put("message", pack.message.take(SurpriseRules.MESSAGE_MAX))
        if (pack.tone.startsWith("rec:")) {
            val file = WakeAudio.recording(c, pack.tone)
            if (file.length() !in 1..2_000_000L) throw IOException("這個鈴聲超過 2 MB，傳不了給朋友。請改用錄音、內建鈴聲，或匯入較短的音樂")
            payload.put("audio", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
        }
        val state = Remote.call(c, "POST", "/pack", JSONObject().put("peer", friend.id).put("payload", payload).put("remind", remind)).getString("state")
        prefs(c).edit().putString("mine:${friend.id}", packJson(pack.copy(from = "me", fromName = Remote.myName(c))).toString()).apply()
        placed(c, friend.id, when (state) { "open" -> "open"; "no_time" -> null; else -> "waiting" })
        Remote.syncSoon(c)
        return state
    }

    /** 伺服器已經收下（或還給我）了：先記在手機裡，名單馬上就寫對，不用等下一次同步。mine 是 null：他還沒設定時間 */
    private fun placed(c: Context, friend: String, mine: String?): Unit = synchronized(gate) {
        val p = prefs(c)
        val targets = list(JSONArray(p.getString("targets", "[]"))) { if (it.getString("owner") == friend) it.put("mine", mine.orEmpty()).put("ready", false) else it }
        val early = early(c) - friend + setOfNotNull(friend.takeIf { mine == null })
        p.edit().putString("targets", JSONArray(targets).toString()).putString("early", JSONArray(early.map { JSONObject().put("owner", it) }).toString()).apply()
    }

    fun withdrawPack(c: Context, friend: String) {
        Remote.call(c, "POST", "/unpack", JSONObject().put("peer", friend))
        prefs(c).edit().remove("mine:$friend").apply()
        placed(c, friend, "")
        Remote.syncSoon(c)
    }

    /** 留言給好友：文字、貼圖代號，或一段短錄音（tone 是本機錄音代號） */
    fun sendNote(c: Context, friend: String, nick: String, text: String, sticker: String = "", voiceTone: String? = null) {
        val body = JSONObject().put("peer", friend).put("nick", SurpriseRules.cleanNick(nick, Remote.myName(c))).put("text", text.take(200)).put("sticker", sticker.take(32))
        voiceTone?.let { tone ->
            val file = WakeAudio.recording(c, tone)
            if (file.length() !in 1..(MAX_NOTE_AUDIO * 3 / 4).toLong()) throw IOException("語音太長了，請錄短一點（大約 20 秒內）")
            body.put("audio", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
        }
        Remote.call(c, "POST", "/note", body)
    }

    // ---- 同步 ----
    /** 由 Remote.sync 拿到伺服器回應後呼叫（背景執行緒）。names：好友代號 → 配對名稱 */
    internal fun afterSync(c: Context, res: JSONObject, names: Map<String, String>) {
        val p = prefs(c)
        val now = System.currentTimeMillis()
        val limits = limits(c)
        val packs = res.getJSONArray("packs")
        val ackPacks = JSONArray(); val ackNotes = JSONArray()
        var fresh = 0
        val late = ArrayList<Note>()
        val reminders = ArrayList<String>()
        val done = WakeStore(c).use { it.list() }
        lateinit var night: Night
        var found: WakeAlarm? = null
        synchronized(gate) {
        val target = target(c, done, now)
        found = target
        night = roll(c, done, now)
        val versions = runCatching { JSONObject(p.getString("versions", "{}")!!) }.getOrDefault(JSONObject())
        val present = HashSet<String>()

        for (i in 0 until packs.length()) {
            val item = packs.getJSONObject(i)
            val from = item.getString("from"); val ver = item.getLong("ver")
            if (!ID.matches(from)) continue
            present += from
            val payload = item.optJSONObject("payload")
            if (payload != null && versions.optLong(from) != ver) {
                val name = names[from] ?: "朋友"
                val pack = runCatching { receive(c, from, ver, name, payload, limits) }.getOrNull() ?: continue
                // 還沒設定時間、或這次的時間在勿擾時段：先留著，不算這一次
                night = if (night.wakeAt == 0L || (!night.closed && target != null && isQuiet(c, target.firstAt))) SurpriseRules.hold(night, pack, limits)
                    else SurpriseRules.offer(night, pack, limits, now).first
                versions.put(from, ver); fresh++
                if (item.optBoolean("remind") && target == null) reminders += name
            }
            // 真的存進手機了才回報「收到」；這次沒附內容（太大，下次才傳）的不能回報，不然伺服器不會再給
            if (versions.optLong(from) == ver) ackPacks.put(JSONObject().put("from", from).put("ver", ver))
        }
        // 朋友收回了（收單前才有影響）
        night.packs.filter { it.from !in present }.forEach { night = SurpriseRules.withdraw(night, it.from) }
        night = night.copy(waiting = night.waiting.filter { it.from in present })

        val notes = res.optJSONArray("notes") ?: JSONArray()
        val before = last(c); var last = before
        for (i in 0 until notes.length()) {
            val n = notes.getJSONObject(i)
            val id = n.getLong("id"); val from = n.optString("from")
            if (!ID.matches(from)) continue
            val audio = n.optString("audio")
            val voice = audio.isNotEmpty() && audio.length <= MAX_NOTE_AUDIO && limits.allowVoice &&
                runCatching { WakeAudio.recording(c, "rec:note-$id").writeBytes(Base64.decode(audio, Base64.DEFAULT)) }.isSuccess
            val note = Note(from, SurpriseRules.cleanNick(n.optString("nick"), names[from] ?: "朋友"),
                n.optString("text").take(200), n.optString("sticker").take(32), voice, n.optLong("at", now), id)
            SurpriseRules.file(note, n.optLong("wake"), night, last, now).let { if (it.second != last) late += note; night = it.first; last = it.second }
            ackNotes.put(id)
        }
        if (last != before) p.edit().putString("last", encode(last!!)).apply()
        if (SurpriseRules.shouldAutoDraw(night, now)) night = SurpriseRules.draw(night, Random.Default, now, auto = true)
        save(c, night)
        p.edit().putString("versions", versions.toString()).apply()
        runCatching { sweepAudio(c) }
        }
        val target = found
        if (ackPacks.length() + ackNotes.length() > 0) runCatching { Remote.call(c, "POST", "/ack", JSONObject().put("packs", ackPacks).put("notes", ackNotes)) }

        // 先回報上一次的結果，再公布新的時間（伺服器換新時間時會把上一次清掉）
        fun ended(n: Night) = done.firstOrNull { SurpriseRules.isFor(n, it) && it.sender == it.receiver && it.status in WakeRules.terminals }
        fun once(n: Night) = "${n.wakeAt}|${n.winner}|${n.drawnAt}"   // 每次抽籤的代號都不同，同一個時間重抽過也分得出來
        /** 告訴伺服器抽中誰、用了哪幾包。沒有網路時抽的，連上了才補。回傳：伺服器知道了，或說了不收（再送也一樣） */
        fun report(n: Night): Boolean {
            val win = SurpriseRules.winner(n) ?: return true
            if (p.getString("drawnSent", "") == once(n)) return true
            val sent = runCatching { Remote.call(c, "POST", "/draw", JSONObject().put("at", n.wakeAt).put("winner", win.from).put("nick", win.nick)
                .put("packs", JSONArray(n.packs.map { JSONObject().put("from", it.from).put("ver", it.at) }))) }
            if (sent.isFailure && (sent.exceptionOrNull() as? Refused)?.final != true) return false
            // 補報的是已經響過的：伺服器上的起床時間換成那一次了，接下來的要再公布一次
            p.edit().putString("drawnSent", once(n)).apply { if (ended(n) != null) remove("targetSent") }.apply()
            return true
        }
        var inOrder = true
        listOfNotNull(night, last(c)).firstOrNull { it.closed && p.getString("wokenSent", "") != once(it) && ended(it) != null }?.let { n ->
            val state = RemoteRules.report(ended(n)!!.status).takeIf { it in setOf("done", "stopped", "timeout", "missed") } ?: "missed"
            // 整晚沒有網路時，連抽籤都還沒報過。這一步沒送到就先停，下次同步再從這裡接下去
            inOrder = report(n)
            if (inOrder && runCatching { Remote.call(c, "POST", "/woke", JSONObject().put("state", state).put("at", n.wakeAt)) }.isSuccess) p.edit().putString("wokenSent", once(n)).apply()
        }
        // 起床後回給朋友的一句話：可能比結果晚很多才寫，所以分開送；送不出去就留著，下次同步再試
        listOfNotNull(night, last(c)).filter { it.closed && p.getString("wokenSent", "") == once(it) }.forEach { n ->
            ended(n)?.takeIf { it.status == WakeStatus.COMPLETED && it.reply.isNotEmpty() && !it.replySent }?.let { a ->
                if (runCatching { Remote.call(c, "POST", "/woke", JSONObject().put("state", "done").put("at", n.wakeAt).put("reply", a.reply)) }.isSuccess)
                    WakeStore(c).use { it.change(a.id) { old -> old.copy(replySent = true) } }
            }
        }
        val ready = target?.status == WakeStatus.SCHEDULED || target?.status == WakeStatus.RINGING
        val quiet = target != null && !night.closed && isQuiet(c, target.firstAt)
        val key = if (target == null) "0" else "${target.firstAt}|$ready|${limits.maxDifficulty}|${limits.allowVoice}|${TimeZone.getDefault().id}|$quiet"
        // 伺服器以為抽完了（in），手機卻還沒抽：抽完又取消、還沒響過。告訴它這幾包還在，朋友才看得到「先留著」
        val held = (night.packs + night.waiting).map { it.from }.toSet()
        val keep = if (night.closed) emptyList() else (0 until packs.length()).map { packs.getJSONObject(it) }
            .filter { it.optString("state") == "in" && it.getString("from") in held }.map { it.getString("from") }
        var published = p.getString("targetSent", "") == key && keep.isEmpty()
        if (!published && inOrder) {
            // same：同一個鬧鐘只是改了時間，已經抽好的結果要留著
            val body = (if (target == null) JSONObject().put("at", 0) else JSONObject().put("at", target.firstAt).put("wall", target.wall)
                .put("tz", TimeZone.getDefault().id).put("ready", ready).put("maxLevel", limits.maxDifficulty.name).put("voice", limits.allowVoice)
                .put("same", night.closed && night.alarm == target.id).put("quiet", quiet)).put("keep", JSONArray(keep))
            published = runCatching { Remote.call(c, "POST", "/target", body) }.isSuccess
            if (published) p.edit().putString("targetSent", key).apply()
        }
        if (published) report(night)
        if (target != null && target.snoozed > 0 && shareSnooze(c) && p.getString("snoozeSent", "") != "${target.firstAt}:${target.snoozed}" &&
            runCatching { Remote.call(c, "POST", "/snooze", JSONObject().put("n", target.snoozed).put("at", target.firstAt)) }.isSuccess)
            p.edit().putString("snoozeSent", "${target.firstAt}:${target.snoozed}").apply()

        // 通知只說「有驚喜包」和是誰，不說內容
        if (fresh > 0 && target != null && night.packs.isNotEmpty()) Remote.notify(c, PACKS, "有新的驚喜包", "${night.packs.size} 位朋友幫你準備了驚喜，響鈴時才知道是什麼")
        // 起床後才收到的留言：那一頁可能早就關掉了，不講就不會知道要再去看
        if (late.isNotEmpty()) Remote.notify(c, LATE, if (late.size == 1) "${late[0].nick} 留言給你" else "朋友留了 ${late.size} 則話給你", "你起床後才收到的，點這裡看", gifts = last(c)?.let(::ended)?.id)
        shareStats(c, done)
        if (reminders.isNotEmpty()) Remote.notify(c, REMIND, "${reminders.distinct().joinToString("、")} 幫你準備了驚喜包", "設定起床時間就能收到")
        else if (target != null) Remote.forget(c, REMIND)

        // ---- 我是朋友：只會拿到時間、狀態和抽籤結果 ----
        val before = synchronized(gate) { targets(c).associateBy { it.owner }.also { p.edit().putString("targets", (res.optJSONArray("targets") ?: JSONArray()).toString())
            .putString("early", (res.optJSONArray("early") ?: JSONArray()).toString())
            .putString("finished", (res.optJSONArray("finished") ?: JSONArray()).toString()).apply() } }
        val told = runCatching { JSONObject(p.getString("told", "{}")!!) }.getOrDefault(JSONObject())
        fun name(owner: String) = names[owner] ?: "朋友"
        /** 起床的結果、他回的一句話（通常比結果晚到），各說一次。伺服器會同時留著「這一次」和「上一次」，說過新的就不再回頭說舊的 */
        fun result(owner: String, at: Long, result: String, reply: String): Pair<String, String>? {
            val says = reply.isNotEmpty() && at > told.optLong("reply:$owner")
            val (toldAt, toldResult) = told.optString(owner).let { (it.substringBefore(':').toLongOrNull() ?: 0L) to it.substringAfter(':', "") }
            if (!says && (result.isEmpty() || at < toldAt || (at == toldAt && result == toldResult))) return null
            if (at >= toldAt) told.put(owner, "$at:$result")
            if (says) told.put("reply:$owner", at)
            return if (says) "${name(owner)} 起床後回你們一句話" to "「$reply」" else (if (result == "done") "${name(owner)} 起床了！" else "${name(owner)} 這次沒有順利起床") to "點這裡看看"
        }
        // 一位朋友一次只說最新的一件：先看上一次的，這一次有消息就蓋過去
        val news = LinkedHashMap<String, Pair<String, String>?>()
        finished(c).values.forEach { news[it.owner] = result(it.owner, it.at, it.result, it.reply) }
        targets(c).filter { it.mine == "in" }.forEach { t ->
            val old = before[t.owner]?.takeIf { it.at == t.at }
            // 對方只是改時間（結果沒變）就不再通知一次
            val same = before[t.owner]?.let { it.closed && it.winnerNick == t.winnerNick && it.mine == t.mine } == true
            val now = result(t.owner, t.at, t.result, t.reply) ?: when {
                t.snoozed > (old?.snoozed ?: 0) && t.result.isEmpty() -> SnoozeRules.news(name(t.owner), t.snoozed) to "點這裡，趁他再響之前留言叫他"
                t.closed && old?.closed != true && !same -> if (t.iWon) "抽中你了！" to "你是 ${name(t.owner)} 的今日鬧鐘主人" else "${name(t.owner)} 抽完了" to "今日鬧鐘主人是 ${t.winnerNick}"
                else -> null
            }
            if (now != null) news[t.owner] = now
        }
        p.edit().putString("told", told.toString()).apply()
        news.forEach { (friend, words) -> if (words != null) Remote.notify(c, news(friend), words.first, words.second, friend) }
    }

    /** 我同意給好友看的統計摘要：只有準時率、平均起床、貪睡次數、連續天數和次數，沒有每一天的紀錄。沒有人看得到時從伺服器刪掉 */
    private fun shareStats(c: Context, alarms: List<WakeAlarm>) {
        val p = prefs(c)
        val body = if (Remote.friends(c).none { it.iShare && !it.iBlock }) "" else WakeStats.of(alarms.mapNotNull { WakeStats.record(it) }).let { s ->
            JSONObject().put("rate", s.all.rate ?: -1).put("avg", s.all.avgMinute ?: -1).put("snoozes", s.all.snoozes.coerceAtMost(9999))
                .put("streak", s.streak.coerceAtMost(9999)).put("total", s.all.total.coerceAtMost(99999))
                .put("selfRate", s.self.rate ?: -1).put("selfTotal", s.self.total.coerceAtMost(99999))
                .put("friendRate", s.friend.rate ?: -1).put("friendTotal", s.friend.total.coerceAtMost(99999)).toString()
        }
        if (p.getString("statsSent", "") == body) return
        if (runCatching { Remote.call(c, "POST", "/stats", JSONObject().put("data", if (body.isEmpty()) JSONObject.NULL else JSONObject(body))) }.isSuccess)
            p.edit().putString("statsSent", body).apply()
    }

    // ---- 朋友傳來的錄音 ----
    /** 中斷連線時要留下的：都是我自己的設定，不是朋友的資料 */
    private val MY_SETTINGS = setOf("maxLevel", "shareSnooze", "readAloud", "quietOn", "quietFrom", "quietTo")
    /** 朋友傳來的檔案：驚喜包鈴聲（pack-）和語音留言（note-）；note-out 是我自己錄、準備送出的 */
    private fun friendFiles(c: Context) = WakeAudio.recording(c, "rec:x").parentFile
        ?.listFiles { f -> f.name.startsWith("pack-") || f.name.startsWith("note-") }.orEmpty()
    /** 正在用的（還沒結束的鬧鐘已經換上這個鈴聲）不能刪 */
    private fun inUse(c: Context) = WakeStore(c).use { s -> s.list().filter { it.status !in WakeRules.terminals }.map { WakeAudio.recording(c, it.tone).name }.toSet() }
    private fun mute(n: Night) = n.copy(notes = n.notes.map { it.copy(voice = false) }, packs = n.packs.map(::mute), waiting = n.waiting.map(::mute))
    private fun mute(p: Pack) = p.copy(tone = SurpriseRules.builtIn(p.tone))

    /** 刪掉朋友傳來的所有錄音。還沒響的驚喜包留著，鈴聲改成內建的，時間到照樣會響 */
    fun deleteFriendAudio(c: Context): Unit = synchronized(gate) {
        val busy = inUse(c)
        friendFiles(c).filter { it.name !in busy }.forEach { it.delete() }
        val e = prefs(c).edit()
        night(c)?.let { e.putString("night", encode(mute(it))) }
        last(c)?.let { e.putString("last", encode(mute(it))) }
        e.apply()
    }

    /** 中斷連線：朋友的驚喜包、留言、錄音和「送過什麼」的紀錄全部清掉，重新連線才會從頭公布一次。我的設定和我自己的鬧鐘不動 */
    fun forget(c: Context): Unit = synchronized(gate) {
        deleteFriendAudio(c)
        val p = prefs(c)
        p.edit().apply { p.all.keys.filter { it !in MY_SETTINGS }.forEach { remove(it) } }.apply()
    }

    /** 這些人已經不是好友了：他們放的、我放給他們的、他們的消息，手機裡都不留。已經響過的那次是我自己的起床紀錄，照舊留著 */
    fun leave(c: Context, gone: Set<String>) {
        synchronized(gate) {
            roll(c, WakeStore(c).use { it.list() }, System.currentTimeMillis())
            val p = prefs(c); val e = p.edit()
            for (key in listOf("targets", "finished", "early"))
                e.putString(key, JSONArray(list(JSONArray(p.getString(key, "[]"))) { it }.filter { it.optString("owner") !in gone }).toString())
            for (key in listOf("versions", "told"))
                e.putString(key, JSONObject(p.getString(key, "{}")!!).apply { gone.forEach { remove(it); remove("reply:$it") } }.toString())
            gone.forEach { e.remove("mine:$it") }
            e.apply()
            sweepAudio(c)
        }
        gone.forEach { Remote.forget(c, news(it)) }
    }

    /** 沒有任何一晚還用得到的錄音就刪掉，不讓朋友的聲音一直留在手機裡。要在 gate 裡呼叫 */
    private fun sweepAudio(c: Context) {
        val nights = listOfNotNull(night(c), last(c))
        val keep = inUse(c) + nights.flatMap { n -> (n.packs + n.waiting).map { it.tone } + n.notes.map { noteTone(it) } }.map { WakeAudio.recording(c, it).name } + "note-out.m4a"
        friendFiles(c).filter { it.name !in keep }.forEach { it.delete() }
    }

    /** 把伺服器來的驚喜包存成本機資料；錄音鈴聲存成檔案。檔名有版本：他又送新的來（留到下一次），不能蓋掉今晚要響的 */
    private fun receive(c: Context, from: String, ver: Long, name: String, p: JSONObject, limits: Limits): Pack {
        var tone = p.getString("tone")
        if (tone.startsWith("rec:")) {
            val audio = p.optString("audio")
            tone = if (limits.allowVoice && audio.isNotEmpty() && audio.length <= 2_700_000) "rec:pack-$from-$ver".also { WakeAudio.recording(c, it).writeBytes(Base64.decode(audio, Base64.DEFAULT)) } else SurpriseRules.builtIn(tone)
        }
        require(WakeAudio.valid(tone))
        // at 用伺服器給的版本（他放進來的時間）：回報抽籤時要說清楚用的是哪一包
        return pack(JSONObject(p.toString()).put("id", "pack-$from-$ver").put("from", from).put("fromName", name).put("tone", tone).put("at", ver)
            .put("nick", SurpriseRules.cleanNick(p.optString("nick"), name)))
    }
}
