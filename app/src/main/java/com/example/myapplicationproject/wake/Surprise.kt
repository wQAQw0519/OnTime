package com.example.myapplicationproject.wake

import java.util.Calendar
import java.util.TimeZone
import kotlin.random.Random

/**
 * 朋友替「對方已確認的起床時間」準備的驚喜包。
 * 裡面刻意沒有時間：幾點響只由被叫的人決定，朋友只能決定怎麼叫。
 * 欄位都是一般文字與代號，沒有 Android 專屬的東西，之後別的平台可以共用。
 */
data class Pack(
    val id: String,
    /** 配對好友的代號（伺服器發的） */
    val from: String,
    /** 配對時的名稱；點暱稱時顯示，所以不會完全匿名 */
    val fromName: String,
    /** 這次用的暱稱，可以有 emoji */
    val nick: String,
    val tone: String,
    val vibrate: Boolean = true,
    val kind: WakeKind = WakeKind.MATH,
    val difficulty: WakeDifficulty = WakeDifficulty.EASY,
    val count: Int = 3,
    val custom: WakeCustom = WakeCustom(),
    val quiz: List<WakeQuiz> = emptyList(),
    val message: String = "",
    /** 他放進來的時間，也是這一包的版本（同一位朋友換新的一包就不一樣） */
    val at: Long = 0
)

/** 被叫的人先設好的底線。只限制範圍，不會透露朋友選了什麼。 */
data class Limits(val maxDifficulty: WakeDifficulty = WakeDifficulty.HARD, val allowVoice: Boolean = true)

/** 收單後或貪睡時朋友傳來的留言 */
data class Note(val from: String, val nick: String, val text: String = "", val sticker: String = "", val voice: Boolean = false, val at: Long = 0,
    /** 伺服器給的編號（錄音檔名用）；heard：貪睡後已經播過或念過 */
    val id: Long = 0, val heard: Boolean = false)

/** 一個起床時間的一輪驚喜 */
data class Night(
    val wakeAt: Long,
    val packs: List<Pack> = emptyList(),
    /** 已收單：之後來的只能留言或放到下一次 */
    val closed: Boolean = false,
    /** 抽中的驚喜包代號；空字串＝還沒抽 */
    val winner: String = "",
    val drawnAt: Long = 0,
    /** 是不是手機在響鈴前 30 分鐘自動抽的 */
    val auto: Boolean = false,
    val notes: List<Note> = emptyList(),
    /** 收單後才來的驚喜包，留到下一次 */
    val waiting: List<Pack> = emptyList(),
    /** 這一輪是替哪一個鬧鐘準備的（鬧鐘代號）。同一個鬧鐘改了時間，抽籤結果要跟著走 */
    val alarm: String = ""
)

/** 響鈴前「被叫的人」可以看到的全部內容。沒有鈴聲、遊戲、留言的欄位，畫面和通知只能用這個。 */
/** names：每個暱稱是哪位配對好友（點暱稱時顯示）；winnerIndex：抽中的是 nicks 裡的第幾個，還沒抽是 -1 */
data class Preview(val wakeAt: Long, val nicks: List<String>, val winnerNick: String, val messages: Int,
    val names: List<String> = emptyList(), val winnerIndex: Int = -1)

enum class Offer { ADDED, REPLACED, LATE, PASSED }

object SurpriseRules {
    const val NICK_MAX = 12
    const val MESSAGE_MAX = 200
    /** 貪睡時朋友傳的留言，在響鈴頁最多寫幾行 */
    const val TELL_LINES = 4
    const val AUTO_DRAW_MS = 30 * 60_000L

    /** 暱稱：去掉換行和頭尾空白，最多 12 個字（emoji 算一個字，不會被切一半）；空的就用配對名稱 */
    fun cleanNick(raw: String, fallback: String): String {
        val text = raw.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return fallback.trim().ifEmpty { "朋友" }
        val count = text.codePointCount(0, text.length)
        return if (count <= NICK_MAX) text else text.substring(0, text.offsetByCodePoints(0, NICK_MAX))
    }

    private fun level(d: WakeDifficulty) = when (d) {
        WakeDifficulty.EASY -> 0; WakeDifficulty.NORMAL -> 1; WakeDifficulty.HARD -> 2; WakeDifficulty.CUSTOM -> 3
    }

    /** 朋友錄的、匯入的鈴聲換成內建的 */
    fun builtIn(tone: String) = if (tone.startsWith("rec:")) "duck" else tone
    private fun tone(id: String, limits: Limits) = if (limits.allowVoice) id else builtIn(id)

    /** 把驚喜包壓進對方設的範圍：太難就降到上限；不收錄音就換成內建鈴聲；答不出來的題目拿掉。自訂難度只有上限是「困難」時才保留。 */
    fun fit(pack: Pack, limits: Limits): Pack {
        val cap = if (limits.maxDifficulty == WakeDifficulty.CUSTOM) WakeDifficulty.HARD else limits.maxDifficulty
        val wanted = if (pack.difficulty == WakeDifficulty.CUSTOM && cap != WakeDifficulty.HARD) pack.custom.style else pack.difficulty
        val difficulty = if (wanted != WakeDifficulty.CUSTOM && level(wanted) > level(cap)) cap else wanted
        return pack.copy(difficulty = difficulty, tone = tone(pack.tone, limits),
            message = pack.message.take(MESSAGE_MAX), nick = cleanNick(pack.nick, pack.fromName), quiz = pack.quiz.filter(WakeRules::askable))
    }

    /** 收到一個驚喜包。同一位朋友只留最新的一個。 */
    fun offer(night: Night, pack: Pack, limits: Limits, now: Long): Pair<Night, Offer> {
        val p = fit(pack, limits)
        if (now >= night.wakeAt || night.closed) {
            // 來不及：留言起床後看得到；鈴聲和遊戲留到下一次（留言已經給過，不再重複）
            val waiting = night.waiting.filterNot { it.from == p.from } + p.copy(message = "")
            val notes = if (p.message.isBlank()) night.notes else night.notes + Note(p.from, p.nick, p.message, at = now)
            return night.copy(waiting = waiting, notes = notes) to (if (now >= night.wakeAt) Offer.PASSED else Offer.LATE)
        }
        val had = night.packs.any { it.from == p.from }
        return night.copy(packs = night.packs.filterNot { it.from == p.from } + p) to (if (had) Offer.REPLACED else Offer.ADDED)
    }

    /** 朋友收回自己的驚喜包（收單前才行） */
    fun withdraw(night: Night, from: String): Night =
        if (night.closed) night else night.copy(packs = night.packs.filterNot { it.from == from })

    /** 抽出今日鬧鐘主人並收單。每人機率相同；同一個起床時間只抽一次；沒有驚喜包就不收單。 */
    fun draw(night: Night, random: Random, now: Long, auto: Boolean = false): Night {
        if (night.closed || night.packs.isEmpty()) return night
        val pick = night.packs.sortedBy { it.from }[random.nextInt(night.packs.size)]
        return night.copy(closed = true, winner = pick.id, drawnAt = now, auto = auto)
    }

    /** 沒轉或沒收單時，響鈴前 30 分鐘由手機自動抽 */
    fun shouldAutoDraw(night: Night, now: Long) = !night.closed && night.packs.isNotEmpty() && now >= night.wakeAt - AUTO_DRAW_MS

    fun winner(night: Night): Pack? = night.packs.firstOrNull { it.id == night.winner && night.closed }

    fun preview(night: Night): Preview {
        val order = night.packs.sortedBy { it.at }
        return Preview(night.wakeAt, order.map { it.nick }, winner(night)?.nick.orEmpty(),
            night.packs.count { it.message.isNotBlank() } + night.notes.size,
            order.map { it.fromName }, if (night.closed) order.indexOfFirst { it.id == night.winner } else -1)
    }

    /**
     * 把抽中的鈴聲和遊戲套到鬧鐘上。時間、時區、賴床緩衝都不動：朋友改不了幾點響。
     * 沒有人參加（或還沒抽）就原樣回傳，用自己選的鈴聲和遊戲照樣響。
     */
    fun dress(alarm: WakeAlarm, night: Night, limits: Limits = Limits()): WakeAlarm {
        val p = winner(night)?.let { fit(it, limits) } ?: return alarm
        return alarm.copy(tone = p.tone, vibrate = p.vibrate, kind = p.kind, difficulty = p.difficulty,
            count = p.count.coerceIn(1, WakeRules.MAX_COUNT), custom = p.custom, quiz = p.quiz, message = p.message, owner = p.nick, own = alarm.mine)
    }

    /** 貪睡後把朋友的留言顯示在響鈴畫面上。只有這一次，原本那句話留著 */
    fun tell(alarm: WakeAlarm, line: String) = alarm.copy(told = line.take(MESSAGE_MAX))

    /** 起床後才拆禮物。取消的鬧鐘沒有響過，不能拿來偷看 */
    fun canReveal(alarm: WakeAlarm) = alarm.status in WakeRules.terminals && alarm.status != WakeStatus.CANCELLED && alarm.status != WakeStatus.DECLINED

    /**
     * 這一晚是不是替這個鬧鐘準備的。一定要認代號：同一個時間可能先設過一個、取消，再設一個，
     * 只比時間會把取消的那個當成今晚的，結果回報錯，驚喜也會提早被看到。沒有代號的是舊資料，才比時間。
     */
    fun isFor(night: Night, alarm: WakeAlarm) = if (night.alarm.isNotEmpty()) night.alarm == alarm.id else night.wakeAt == alarm.firstAt

    /** 下一次起床時間：把沒趕上的驚喜包帶過來 */
    fun carry(old: Night, nextWakeAt: Long) = Night(nextWakeAt, packs = old.waiting)

    /**
     * 起床時間變了（或還沒設定，at = 0）時，這一輪要怎麼接下去。
     * 還沒設定時間：朋友先放的驚喜包都留在 waiting，等設定後一起進來。
     * rang：那個鬧鐘已經響過了。通常看時間就知道，手機時間被往回調時才會不一樣。
     */
    fun roll(old: Night?, at: Long, now: Long, alarm: String = "", rang: Boolean = false): Night = when {
        old == null -> Night(at, alarm = alarm)
        old.wakeAt == at -> if (alarm.isNotEmpty() && old.alarm != alarm) old.copy(alarm = alarm) else old
        // 同一個鬧鐘改了時間（睡前重算、換時區）：驚喜包和抽籤結果都留著，不重抽
        at != 0L && alarm.isNotEmpty() && old.alarm == alarm -> old.copy(wakeAt = at)
        old.wakeAt == 0L -> old.copy(wakeAt = at, packs = old.waiting, waiting = emptyList(), alarm = alarm)   // 剛設定好時間：先放的都算這一次
        rang || old.wakeAt <= now -> carry(old, at).let { if (at == 0L) Night(0, waiting = it.packs) else it.copy(alarm = alarm) }   // 上一次響過了
        // 還沒響就取消，或換成另一個鬧鐘：驚喜和留言都留著，抽過的也重新抽
        else -> reopen(old).let { if (at == 0L) it.copy(wakeAt = 0, packs = emptyList(), waiting = it.packs, alarm = "") else it.copy(wakeAt = at, alarm = alarm) }
    }

    /** 同一位朋友只留最新的一包 */
    private fun newest(packs: List<Pack>) = packs.groupBy { it.from }.values.map { of -> of.maxBy { it.at } }

    /** 回到還沒抽的樣子：抽過的和留到下一次的都算這一次的 */
    private fun reopen(n: Night) = n.copy(packs = newest(n.packs + n.waiting), waiting = emptyList(), closed = false, winner = "", drawnAt = 0, auto = false)

    /**
     * 只留還能叫我的朋友（friends）給的東西：撤回同意或封鎖後，他準備的鈴聲、遊戲、留言一個都不能響。
     * 抽中的是他就重新開放，其他人可以重抽。已經響過的那一次是紀錄，不要拿來過濾。
     */
    fun allowed(night: Night, friends: Set<String>): Night {
        val n = night.copy(packs = night.packs.filter { it.from in friends }, waiting = night.waiting.filter { it.from in friends }, notes = night.notes.filter { it.from in friends })
        return if (n == night) night else if (n.closed && winner(n) == null) reopen(n) else n
    }

    /**
     * 響鈴那一刻的最後決定，只看手機裡有的，沒網路也一樣：先拿掉不能叫我的朋友，勿擾時段不抽，還沒抽就當場抽。
     * 回傳套好的鬧鐘，和之後要記住的這一晚。
     */
    fun ring(alarm: WakeAlarm, night: Night, friends: Set<String>, quiet: Boolean, limits: Limits, random: Random, now: Long): Pair<WakeAlarm, Night> {
        // 由誰叫在第一次響就決定了，貪睡後不再換；只有貪睡時把他封鎖了，才換回自己選的
        if (alarm.owner.isNotEmpty()) return (if (winner(night)?.from in friends) alarm.copy(tone = tone(alarm.tone, limits)) else alarm.own?.let { WakeRules.styled(alarm.copy(own = null, owner = ""), it) } ?: alarm) to night
        if (alarm.snoozed > 0) return alarm to night
        val n = draw(quiet(allowed(night, friends), quiet), random, now, auto = true)
        return dress(alarm, n, limits) to n
    }

    /** 還沒設定起床時間時收到的驚喜包：先留著 */
    fun hold(night: Night, pack: Pack, limits: Limits): Night =
        night.copy(waiting = night.waiting.filterNot { it.from == pack.from } + fit(pack, limits))

    /** 勿擾時段：一天裡第幾分鐘到第幾分鐘，可以跨過半夜；頭尾相同代表整天 */
    fun inQuiet(minute: Int, from: Int, to: Int) = if (from == to) true else if (from < to) minute in from until to else minute >= from || minute < to

    /** 起床時間落在勿擾時段：還沒抽的驚喜包留到下一次，這次用自己的鈴聲和遊戲；離開勿擾時段就放回來。已經抽好的不動 */
    fun quiet(n: Night, on: Boolean): Night = when {
        n.closed || n.wakeAt == 0L -> n
        on -> if (n.packs.isEmpty()) n else n.copy(packs = emptyList(), waiting = n.waiting.filterNot { w -> n.packs.any { it.from == w.from } } + n.packs)
        n.waiting.isEmpty() -> n
        else -> n.copy(packs = n.packs + n.waiting.filterNot { w -> n.packs.any { it.from == w.from } }, waiting = emptyList())
    }

    /**
     * 把一則留言放進它該在的那一晚（回傳：這一晚、上一晚）。wake：朋友寫的時候，看到的是我幾點起床。
     * 那個時間已經過了、又不是現在這一晚：是起床後才收到的，放進剛響過的那一晚，不會變成明天的。
     */
    fun file(note: Note, wake: Long, night: Night, last: Night?, now: Long): Pair<Night, Night?> = when {
        (night.notes + last?.notes.orEmpty()).any { it.id == note.id } -> night to last
        last != null && wake != night.wakeAt && (wake == last.wakeAt || wake in 1..now) -> night to last.copy(notes = last.notes + note)
        else -> night.copy(notes = night.notes + note) to last
    }

    /** 貪睡後下一次響鈴要先說的留言：還沒聽過的每一則，照先後。我不收錄音時，只傳了錄音的那則沒有東西可說 */
    fun unheard(night: Night, limits: Limits): List<Note> = night.notes.filter { !it.heard }.map { it.copy(voice = it.voice && limits.allowVoice) }
        .filter { it.voice || it.text.isNotBlank() || it.sticker.isNotBlank() }.sortedBy { it.at }
    /** 一次最多說這幾則：響鈴頁要留位置給小遊戲。說不完的起床後在「拆禮物」都看得到 */
    fun shown(notes: List<Note>): List<Note> = if (notes.size <= TELL_LINES) notes else notes.takeLast(TELL_LINES - 1)
    /** 響鈴頁寫的留言，一人一行；好幾則時太長的會截短，每一則才都看得到 */
    fun words(notes: List<Note>): String {
        val room = if (notes.size == 1) MESSAGE_MAX else MESSAGE_MAX / TELL_LINES - 1
        val lines = shown(notes).map { n ->
            val said = listOf(n.sticker, n.text).filter { it.isNotBlank() }.joinToString(" ")
            val line = if (said.isEmpty()) "${n.nick} 傳了一段語音" else "${n.nick}：$said"
            if (line.length <= room) line else line.take(room - 1).trimEnd { it.isHighSurrogate() } + "…"
        }
        val rest = notes.size - lines.size
        return (if (rest > 0) lines + "還有 $rest 則，起床後看得到" else lines).joinToString("\n")
    }
    fun heard(night: Night): Night = night.copy(notes = night.notes.map { it.copy(heard = true) })
}

object SnoozeRules {
    const val STEP_MS = 5 * 60_000L
    const val MAX = 3
    /** 每次按貪睡前響了一下子，這段不算在賴床緩衝裡，但總共只寬限 3 分鐘 */
    const val GRACE_MS = 3 * 60_000L
    const val NO_MORE = "再睡就會遲到囉"

    /**
     * 我放了驚喜包的朋友在 at 響：下一次要看他貪睡了沒的時刻。45 秒後看第一次，之後每 90 秒，才來得及在他下一次響之前留言。
     * 一次最多響 10 分鐘：沒貪睡就看 12 分鐘，貪睡了看 30 分鐘。不用看了回傳 null
     */
    fun nextLook(at: Long, snoozed: Int, now: Long): Long? {
        if (at <= 0) return null
        val first = at + 45_000
        val next = if (now < first) first else first + ((now - first) / 90_000 + 1) * 90_000
        return next.takeIf { it <= at + WakeRules.MAX_RING_MS + 2 * 60_000 + if (snoozed > 0) MAX * STEP_MS + GRACE_MS else 0 }
    }

    /** 還能貪睡幾次：每次 5 分鐘、最多 3 次，而且只能用賴床緩衝的時間 */
    fun left(a: WakeAlarm, now: Long): Int {
        val byCount = minOf(MAX, a.buffer / 5) - a.snoozed
        val deadline = a.firstAt + a.buffer * 60_000L + GRACE_MS
        val byTime = ((deadline - now) / STEP_MS).toInt()
        return minOf(byCount, byTime).coerceAtLeast(0)
    }

    fun canSnooze(a: WakeAlarm, now: Long) = a.status == WakeStatus.RINGING && left(a, now) > 0

    /** 貪睡：5 分鐘後再響，遊戲從頭來 */
    fun snooze(a: WakeAlarm, now: Long): WakeAlarm = if (!canSnooze(a, now)) a else a.copy(
        status = WakeStatus.SCHEDULED, triggerAt = now + STEP_MS, snoozed = a.snoozed + 1, origin = a.firstAt, told = "",
        round = 0, wrong = 0, matched = emptySet(), first = -1, second = -1, flipUntil = 0, startedAt = 0, correct = 0, quizWrong = 0)

    fun news(nick: String, times: Int) = "$nick 貪睡了第 $times 次"
}

/** 一次已經結束的鬧鐘 */
data class WakeRecord(val firstAt: Long, val finishedAt: Long, val status: WakeStatus, val snoozed: Int, val buffer: Int, val byFriend: Boolean,
    /** 響的時候手機在哪個時區：幾點起床、是哪一天，都看當時當地的，之後換了時區也不變 */
    val zone: TimeZone)

data class StatLine(val total: Int, val onTime: Int, val snoozes: Int, /** 平均起床時間（一天中的第幾分鐘）；沒有成功起床的紀錄時為 null */ val avgMinute: Int?) {
    /** 準時率（百分比，四捨五入）；沒有紀錄時為 null */
    val rate: Int? get() = if (total == 0) null else Math.round(onTime * 100f / total)
}

data class Stats(val all: StatLine, val self: StatLine, val friend: StatLine, val streak: Int, /** 最近幾天：日期（yyyyMMdd）與是否成功 */ val days: List<Pair<Int, Boolean>>)

object WakeStats {
    /** 響鈴最長 10 分鐘，在這之內關掉都算 */
    const val RING_MS = WakeRules.MAX_RING_MS
    private val counted = setOf(WakeStatus.COMPLETED, WakeStatus.EMERGENCY, WakeStatus.TIMED_OUT, WakeStatus.MISSED, WakeStatus.INTERRUPTED)

    fun record(a: WakeAlarm): WakeRecord? = if (a.status !in counted) null else
        WakeRecord(a.firstAt, a.finishedAt, a.status, a.snoozed, a.buffer, a.owner.isNotEmpty() || a.sender != a.receiver || a.id.startsWith("remote-"), TimeZone.getTimeZone(a.zone))

    /** 準時＝自己解完遊戲關掉，而且沒有超過賴床緩衝 */
    fun onTime(r: WakeRecord) = r.status == WakeStatus.COMPLETED && r.finishedAt <= r.firstAt + r.buffer * 60_000L + RING_MS

    private fun line(list: List<WakeRecord>): StatLine {
        val woke = list.filter { it.status == WakeStatus.COMPLETED && it.finishedAt > 0 }
        // 用圓形平均，23:50 和 00:10 的平均才會是 00:00 而不是中午
        val avg = if (woke.isEmpty()) null else {
            var x = 0.0; var y = 0.0
            woke.forEach { r ->
                val c = Calendar.getInstance(r.zone).apply { timeInMillis = r.finishedAt }
                val angle = (c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)) / 1440.0 * 2 * Math.PI
                x += Math.cos(angle); y += Math.sin(angle)
            }
            (((Math.atan2(y, x) / (2 * Math.PI) * 1440).let { Math.round(it).toInt() } % 1440) + 1440) % 1440
        }
        return StatLine(list.size, list.count { onTime(it) }, list.sumOf { it.snoozed }, avg)
    }

    private fun day(r: WakeRecord): Int = Calendar.getInstance(r.zone).apply { timeInMillis = r.firstAt }
        .let { it.get(Calendar.YEAR) * 10000 + (it.get(Calendar.MONTH) + 1) * 100 + it.get(Calendar.DAY_OF_MONTH) }

    fun of(records: List<WakeRecord>, recentDays: Int = 14): Stats {
        // 一天裡每個鬧鐘都準時，那天才算成功；沒有鬧鐘的日子不算也不中斷
        val days = records.groupBy(::day).toSortedMap().map { (d, list) -> d to list.all { onTime(it) } }
        val streak = days.reversed().takeWhile { it.second }.size
        return Stats(line(records), line(records.filter { !it.byFriend }), line(records.filter { it.byFriend }),
            streak, days.takeLast(recentDays))
    }

    fun clock(minute: Int) = String.format(java.util.Locale.US, "%02d:%02d", minute / 60, minute % 60)
}
