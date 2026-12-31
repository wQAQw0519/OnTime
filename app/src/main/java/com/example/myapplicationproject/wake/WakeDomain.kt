package com.example.myapplicationproject.wake

import kotlin.random.Random

enum class WakeStatus(val label: String) {
    INVITED("等待接受"), ACCEPTED("已接受・待排程"), SCHEDULED("等待響鈴"),
    RINGING("響鈴中"), COMPLETED("已完成"), DECLINED("已拒絕"), CANCELLED("已取消"),
    EMERGENCY("緊急停止"), TIMED_OUT("逾時停止"), MISSED("錯過響鈴"), INTERRUPTED("響鈴中斷")
}
enum class WakeKind(val label: String) { MATH("數學暖身"), MEMORY("記憶翻牌"), COLOR("顏色辨識"), MIXED("隨機混搭"), QUIZ("自己出題") }
enum class WakeDifficulty(val label: String, val pairs: Int) { EASY("簡單",3), NORMAL("中等",4), HARD("困難",6), CUSTOM("自訂",4) }
enum class WakeRepeat(val label: String) { NONE("只響一次"), DAILY("每天"), WEEKDAYS("週一到週五"), WEEKLY("每週這一天") }
/** 自己出的題目；答案比對不分大小寫、忽略空白。 */
data class WakeQuiz(val q: String, val a: String)
/** 「自訂」難度的參數。style 決定算式／題型比照簡單、普通或困難。 */
data class WakeCustom(val max: Int = 20, val style: WakeDifficulty = WakeDifficulty.EASY, val pairs: Int = 4)
/**
 * 自己原本選的叫法。朋友的驚喜包和留言只換掉響鈴的那一次；
 * 重複鬧鐘的下一次要從這一份接下去，不能一直用朋友的錄音和題目。
 */
data class WakeOwn(val message: String, val tone: String, val vibrate: Boolean, val kind: WakeKind,
    val difficulty: WakeDifficulty, val count: Int, val custom: WakeCustom, val quiz: List<WakeQuiz>)

data class WakeAlarm(
    val id: String, val sender: String, val receiver: String, val triggerAt: Long,
    val zone: String, val name: String, val message: String, val tone: String,
    val vibrate: Boolean, val kind: WakeKind, val difficulty: WakeDifficulty,
    val count: Int, val share: Boolean, val seed: Int,
    val status: WakeStatus = WakeStatus.INVITED, val round: Int = 0, val wrong: Int = 0,
    val matched: Set<Int> = emptySet(), val first: Int = -1, val second: Int = -1,
    val flipUntil: Long = 0, val startedAt: Long = 0, val finishedAt: Long = 0,
    val correct: Int = 0, val allowColor: Boolean = true,
    val custom: WakeCustom = WakeCustom(), val quiz: List<WakeQuiz> = emptyList(), val fadeIn: Boolean = false,
    /** 目前這一題答錯幾次（換題歸零），只用來決定要不要給提示 */
    val quizWrong: Int = 0,
    /** 重複鬧鐘：這一次開始響就由 WakeScheduler.renew 排下一次，renewed 記錄已排過 */
    val repeat: WakeRepeat = WakeRepeat.NONE, val renewed: Boolean = false,
    /** 起床後回給叫醒人的一句話；replySent 表示已送到伺服器 */
    val reply: String = "", val replySent: Boolean = false,
    /** 接收者當地的牆上時間（yyyy-MM-ddTHH:mm）；zone 是算出 triggerAt 時用的時區。空字串代表舊資料，只認 triggerAt */
    val wall: String = "",
    /** 賴床緩衝（分鐘）：貪睡只能用這段時間。0＝不能貪睡 */
    val buffer: Int = 0,
    /** 已經貪睡幾次 */
    val snoozed: Int = 0,
    /** 原定的起床時間；貪睡後 triggerAt 會往後，這個不變。0 代表舊資料，等同 triggerAt */
    val origin: Long = 0,
    /** 今日鬧鐘主人的暱稱（驚喜轉盤抽中的朋友）；空字串＝用自己選的 */
    val owner: String = "",
    /** 被朋友換掉之前自己的設定；null＝沒有被換過 */
    val own: WakeOwn? = null,
    /** 貪睡時朋友傳來的留言。只寫在下一次響鈴的頁面，再貪睡一次就拿掉 */
    val told: String = ""
) {
    /** 響鈴頁上寫的那句話：貪睡時有朋友留言就寫他的，沒有就寫原本的 */
    val said: String get() = told.ifBlank { message }
    /** 自己選的叫法，不管現在是不是朋友在叫 */
    val mine: WakeOwn get() = own ?: WakeOwn(message, tone, vibrate, kind, difficulty, count, custom, quiz)
    val firstAt: Long get() = if (origin > 0) origin else triggerAt
    val pairs: Int get() = if (difficulty == WakeDifficulty.CUSTOM) custom.pairs else difficulty.pairs
    val style: WakeDifficulty get() = if (difficulty == WakeDifficulty.CUSTOM) custom.style else difficulty
    val target: Int get() = when {
        kind == WakeKind.MEMORY -> 1
        kind == WakeKind.QUIZ && quiz.isNotEmpty() -> quiz.size
        else -> count
    }
    val done: Boolean get() = round >= target
}
data class WakePermission(val owner: String, val peer: String, val allowed: Boolean = false,
    val share: Boolean = false, val color: Boolean = true)
data class MathQuestion(val text: String, val answer: Int)
data class ColorQuestion(val word: Int, val ink: Int, val askWord: Boolean) {
    val answer get() = if (askWord) word else ink
}

/** 會自己關掉沒在用的 App 的手機，要使用者自己去開的那一項：手機上叫什麼名字、怎麼走。battery：從手機的電池頁進去，不是從 App 資訊。notices：剛裝好的 App，通知的哪幾個開關可能是關的（App 開不了也查不到） */
data class PhoneCare(val title: String, val steps: String, val battery: Boolean = false, val notices: String = "")

object WakeRules {
    const val MAX_RING_MS = 10 * 60 * 1000L
    /** 貪睡後再響之前，朋友的留言最多說這麼久 */
    const val TELL_MS = 30_000L
    const val MAX_COUNT = 30
    const val MAX_QUIZ = 10
    const val MAX_REPLY = 60
    /** 重複鬧鐘每一次的編號：第一次的編號 + "_r" + 那一次的時刻 */
    private const val AGAIN = "_r"
    /** 同一個重複鬧鐘的每一次都有同樣的開頭 */
    fun series(id: String) = id.substringBefore(AGAIN)
    /** 這是不是排出來的下一次（不是使用者親手設的那一次） */
    fun renewed(id: String) = AGAIN in id
    /** 該排下一次了：一開始響就排，響到一半手機沒電也不會漏掉明天的。自己取消的不再重複 */
    fun needsNext(a: WakeAlarm) = a.repeat != WakeRepeat.NONE && !a.renewed && (a.status == WakeStatus.RINGING || a.status in terminals) &&
        a.status != WakeStatus.CANCELLED && a.status != WakeStatus.DECLINED
    /** 取消一個鬧鐘要一起取消的：同一個重複鬧鐘已經排好的下一次。今天正在貪睡的不算，停掉會睡過頭 */
    fun toCancel(all: List<WakeAlarm>, id: String) = all.filter { it.id == id || (series(it.id) == series(id) && it.status in pending && it.snoozed == 0) }
    /**
     * 停掉一個還在等的鬧鐘。沒響過的是取消；貪睡中的已經響過，記成「緊急停止」：紀錄要留、朋友的禮物拆得開，重複鬧鐘明天照常。
     * 正在響的由響鈴頁的「緊急停止」去停，這裡不動。
     */
    fun stopped(a: WakeAlarm, now: Long) = if (a.status == WakeStatus.RINGING || a.status in terminals) a else
        a.copy(status = if (a.snoozed > 0) WakeStatus.EMERGENCY else WakeStatus.CANCELLED, finishedAt = now)
    /** 朋友準備的鈴聲不超過我設定的音量上限（cap：0 到 1）；自己設的照手機的鬧鐘音量 */
    fun volume(a: WakeAlarm, cap: Float) = if (a.sender.startsWith("remote:") || a.owner.isNotEmpty()) cap else 1f
    /** 接下來最先響的那一個，首頁寫的就是它：正在響的最先；過了時間還沒收拾的不算 */
    fun soonest(all: List<WakeAlarm>, now: Long): WakeAlarm? = all.firstOrNull { it.status == WakeStatus.RINGING }
        ?: all.filter { it.status in pending && now - it.triggerAt < MAX_RING_MS }.minByOrNull { it.triggerAt }
    /** 「算時間」設的鬧鐘（id 是重複的其中任何一次）接下來要響、而且還能改的那一次。貪睡中的改不了，等它響完 */
    fun upcoming(all: List<WakeAlarm>, id: String, now: Long): WakeAlarm? = if (id.isEmpty()) null else
        all.filter { series(it.id) == series(id) && it.status in pending && it.snoozed == 0 && it.triggerAt > now }.minByOrNull { it.triggerAt }
    /** 重算時間要停掉的舊鬧鐘（keep 是接下來要用的那一個）。別天早上正在貪睡的要留著，停掉就會睡過頭 */
    fun replaced(all: List<WakeAlarm>, previous: String, keep: String, wakeAt: Long, zone: java.util.TimeZone): List<WakeAlarm> = if (previous.isEmpty()) emptyList() else
        all.filter { it.id != keep && series(it.id) == series(previous) && it.status in pending &&
            (it.snoozed == 0 || WakeTime.wall(it.firstAt, zone).take(10) == WakeTime.wall(wakeAt, zone).take(10)) }
    /** 改一個還沒響的鬧鐘。編號不變：朋友準備的驚喜包和抽籤結果都認編號，取消再設一個新的就會不見 */
    fun moved(a: WakeAlarm, at: Long, zone: java.util.TimeZone, repeat: WakeRepeat = a.repeat, buffer: Int = a.buffer, name: String = a.name, wall: String = WakeTime.wall(at, zone)) =
        a.copy(triggerAt = at, origin = at, wall = wall, zone = zone.id, repeat = repeat, buffer = buffer, name = name, status = WakeStatus.ACCEPTED)
    /** 換掉自己選的叫法（鈴聲、遊戲、留言）；正由朋友叫的那一次照樣用朋友的 */
    fun styled(a: WakeAlarm, own: WakeOwn) = if (a.own != null) a.copy(own = own) else a.copy(message = own.message, tone = own.tone, vibrate = own.vibrate,
        kind = own.kind, difficulty = own.difficulty, count = own.count, custom = own.custom, quiz = own.quiz)
    /** 修改已經設好的鬧鐘（draft 是修改頁填的內容）。正在響、貪睡中、已經結束的不能改，回傳 null */
    fun edited(a: WakeAlarm, draft: WakeAlarm, zone: java.util.TimeZone): WakeAlarm? = if (a.status !in pending || a.snoozed > 0) null else
        styled(moved(a, draft.triggerAt, zone, draft.repeat, draft.buffer, draft.name, draft.wall), draft.mine).copy(fadeIn = draft.fadeIn)
    /**
     * 重複鬧鐘的下一次；不重複就回傳 null。編號由那一次的時刻決定，重複呼叫也只會得到同一個。
     * arrive：「算時間」設的鬧鐘是為了一天中的第幾分鐘要到（見 [WakeTime.inTime]）。
     */
    fun next(old: WakeAlarm, now: Long, zone: java.util.TimeZone, seed: Int, arrive: Int? = null): WakeAlarm? {
        // 舊資料沒有牆上時間，用原定時刻換算。貪睡會把 triggerAt 往後推，所以認原定的
        val wall = old.wall.ifEmpty { WakeTime.wall(old.firstAt, java.util.TimeZone.getTimeZone(old.zone)) }
        // 一定在這一次之後：手機時間被往回調、或這一次提早叫的時候，同一個早上才不會響兩遍
        val done = maxOf(now, old.firstAt, if (old.zone == zone.id) WakeTime.instant(wall, zone) ?: 0L else 0L)
        val (day, on) = WakeTime.nextWall(wall, old.repeat, done, zone) ?: return null
        val at = if (arrive == null) on else WakeTime.inTime(day, on, arrive, zone)
        val mine = old.mine
        return WakeAlarm(series(old.id) + AGAIN + at, old.sender, old.receiver, at, zone.id, old.name, mine.message,
            mine.tone, mine.vibrate, mine.kind, mine.difficulty, mine.count, old.share, seed, status = WakeStatus.ACCEPTED,
            allowColor = old.allowColor, custom = mine.custom, quiz = mine.quiz, fadeIn = old.fadeIn, repeat = old.repeat,
            wall = day, buffer = old.buffer, origin = at)
    }
    /** 時間只往回調一點點（對時、日光節約結束）時，剛響過的那個早上不響第二遍；差超過這麼多，就是時間調走時響的 */
    private const val JUST_RANG_MS = 3 * 60 * 60_000L
    /**
     * 手機時間往後調、又調回來（例如玩遊戲調時間）：那時記成「錯過」的其實還沒到，要放回去照常響；
     * 重複鬧鐘趁那時排的下一次也太晚了，改回最近的一次。回傳（要改的, 要拿掉的假紀錄）。
     * 認的是「紀錄上結束的時間比現在還晚」，時間沒被調過就什麼都不動。
     */
    fun clockWentBack(all: List<WakeAlarm>, now: Long, zone: java.util.TimeZone): Pair<List<WakeAlarm>, List<String>> {
        val future = all.filter { it.status in terminals && it.status != WakeStatus.CANCELLED && it.status != WakeStatus.DECLINED && it.finishedAt > now }
        val missed = future.filter { it.status == WakeStatus.MISSED && it.triggerAt > now }
        val once = missed.filter { it.repeat == WakeRepeat.NONE }.map { it.copy(status = WakeStatus.ACCEPTED, finishedAt = 0) }
        val again = all.filter { it.status in pending && it.repeat != WakeRepeat.NONE && it.snoozed == 0 }.mapNotNull { a ->
            val ended = future.filter { series(it.id) == series(a.id) }.ifEmpty { return@mapNotNull null }
            val rang = (ended - missed.toSet()).filter { it.firstAt - now < JUST_RANG_MS }.maxOfOrNull { it.firstAt } ?: 0L
            val (day, at) = WakeTime.nextWall(a.wall, a.repeat, maxOf(now, rang), zone) ?: return@mapNotNull null
            if (at < a.triggerAt) a.copy(triggerAt = at, origin = at, wall = day, zone = zone.id) else null
        }
        return (once + again) to missed.filter { it.repeat != WakeRepeat.NONE }.map { it.id }
    }
    fun norm(text: String) = text.lowercase().filterNot { it.isWhitespace() }
    /** 一行一題「題目=答案」；空行略過，格式不對的行會讓整份無效（回傳 null）。 */
    fun parseQuiz(text: String): List<WakeQuiz>? = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
        val at = line.indexOfLast { it == '=' || it == '＝' }  // 用最後一個等號切，題目裡可以有等號
        if (at <= 0) return null
        WakeQuiz(line.substring(0, at).trim(), line.substring(at + 1).trim())
    }
    /** 答得出來的題目：題目和答案都有字，也沒有長到放不下 */
    fun askable(it: WakeQuiz) = it.q.isNotBlank() && it.q.length <= 80 && norm(it.a).isNotEmpty() && it.a.length <= 20
    /** 答錯 3 次後給提示，避免對方永遠關不掉 */
    fun hint(a: WakeAlarm): String? = a.quiz.getOrNull(a.round)?.takeIf { a.quizWrong >= 3 }
        ?.let { "提示：答案 ${it.a.trim().length} 個字，開頭是「${it.a.trim().take(1)}」" }
    fun answerText(a: WakeAlarm, text: String): WakeAlarm {
        if (a.status != WakeStatus.RINGING || a.done) return a
        if (kind(a) != WakeKind.QUIZ) return text.trim().toIntOrNull()?.let { answer(a, it) } ?: a
        return if (norm(text) == norm(a.quiz[a.round].a)) advance(a).copy(quizWrong = 0) else a.copy(wrong = a.wrong + 1, quizWrong = a.quizWrong + 1)
    }
    /** 還沒響、會響的 */
    val pending = setOf(WakeStatus.ACCEPTED, WakeStatus.SCHEDULED)
    val terminals = setOf(WakeStatus.COMPLETED, WakeStatus.DECLINED, WakeStatus.CANCELLED,
        WakeStatus.EMERGENCY, WakeStatus.TIMED_OUT, WakeStatus.MISSED, WakeStatus.INTERRUPTED)
    fun validate(a: WakeAlarm, now: Long): String? = when {
        a.triggerAt <= now -> "請選擇未來的日期與時間"
        a.name.isBlank() || a.name.length > 60 -> "鬧鐘名稱請填寫 1 至 60 字"
        a.message.length > 200 -> "起床留言最多 200 字"
        a.count !in 1..MAX_COUNT -> "題數請填 1 到 $MAX_COUNT"
        a.custom.max !in 5..99 -> "最大數字請填 5 到 99"
        a.custom.pairs !in 2..6 -> "翻牌對數請填 2 到 6"
        a.custom.style == WakeDifficulty.CUSTOM -> "請選擇題型"
        a.kind == WakeKind.QUIZ && (a.quiz.size !in 1..MAX_QUIZ || !a.quiz.all(::askable)) ->
            "請出 1 到 $MAX_QUIZ 題，每行寫成「題目=答案」（題目 80 字、答案 20 字以內）"
        !WakeAudio.valid(a.tone) -> "請選擇鈴聲"
        else -> null
    }
    fun canStart(a: WakeAlarm, now: Long) = a.status in pending &&
        now >= a.triggerAt && now - a.triggerAt < MAX_RING_MS
    /** 響滿 10 分鐘。正在響的那一個（active）由服務用實際經過的時間算，不看手機時間，把時間往後調也關不掉 */
    fun expired(a: WakeAlarm, now: Long, active: String?) =
        a.id != active && a.status == WakeStatus.RINGING && a.startedAt > 0 && now - a.startedAt >= MAX_RING_MS
    /** 響到一半 App 被手機關掉（省電功能、重新開機）：還沒響滿 10 分鐘就要接著響，不能就這樣安靜下來 */
    fun carriesOn(a: WakeAlarm, now: Long) = a.status == WakeStatus.RINGING && now - maxOf(a.startedAt, a.triggerAt) < MAX_RING_MS
    const val LOUDER_MS = 60_000L
    /** 朋友的錄音可能很小聲、甚至沒錄到，又關掉震動：一分鐘都沒有動作，就換回自己的鈴聲並且震動 */
    fun needsLouder(a: WakeAlarm, rungMs: Long) = a.owner.isNotEmpty() && rungMs >= LOUDER_MS && a.round == 0 && a.wrong == 0 && a.first < 0
    /** 手機現在的設定會讓鬧鐘沒有聲音：說清楚是哪一個；沒問題就是空字串 */
    fun silentPhone(volume: Int, totalSilence: Boolean) = when {
        totalSilence -> "手機開著「完全靜音」，鬧鐘也不會有聲音。"
        volume <= 0 -> "手機的鬧鐘音量是 0，時間到了不會有聲音。"
        else -> ""
    }
    /** 這個牌子的手機會不會自己關掉 App。App 查不到使用者開了沒，只能寫清楚去哪裡開（步驟照各牌子官方的說明，出處在 docs/系統文件.md） */
    fun phoneCare(maker: String): PhoneCare? {
        fun closes(who: String, how: String) = "${who}手機會關掉沒在用的 App，鬧鐘可能不會響。點進去，${how}名稱可能差一點。"
        return when (maker.lowercase()) {
            "xiaomi", "redmi", "poco" -> PhoneCare("背景自動啟動", closes("小米", "在「權限」打開「背景自動啟動」，「省電策略」選「無限制」。"),
                notices = "小米手機剛裝好的 App，「懸浮通知」「鎖定螢幕通知」「聲音」和「震動」可能是關的，點進去都打開。")
            "samsung" -> PhoneCare("背景用量上限", closes("三星", "在「背景用量上限」把 OnTime 加進「永不自動進入休眠的應用程式」。"), battery = true)
            "oppo", "realme", "oneplus" -> PhoneCare("允許背景活動", closes(if (maker.equals("oneplus", true)) "一加" else maker, "在電池那一項打開「允許背景活動」和「自動啟動」。"))
            else -> null
        }
    }
    fun canFinish(a: WakeAlarm) = a.status == WakeStatus.RINGING && a.done
    fun kind(a: WakeAlarm): WakeKind {
        if (a.kind == WakeKind.QUIZ) return if (a.quiz.isEmpty()) WakeKind.MATH else WakeKind.QUIZ
        if (a.kind == WakeKind.COLOR && !a.allowColor) return WakeKind.MATH
        if (a.kind != WakeKind.MIXED) return a.kind
        val kinds = if (a.allowColor) listOf(WakeKind.MATH,WakeKind.MEMORY,WakeKind.COLOR)
            else listOf(WakeKind.MATH,WakeKind.MEMORY)
        // Cycle a seeded shuffled set so short mixed sessions include every enabled game.
        return kinds.shuffled(Random(a.seed))[a.round % kinds.size]
    }
    fun math(a: WakeAlarm) = math(a.seed,a.round,a.style,
        if(a.difficulty == WakeDifficulty.CUSTOM) a.custom.max else 0)
    /** max>0 時兩個數字都在 2..max（自訂難度） */
    fun math(seed: Int, round: Int, difficulty: WakeDifficulty, max: Int = 0): MathQuestion {
        val r = Random(seed + round * 7919)
        val x = r.nextInt(2, if (max > 0) max + 1 else if (difficulty == WakeDifficulty.HARD) 100 else 20)
        val y = r.nextInt(2, if (max > 0) max + 1 else 13)
        return when(difficulty) {
            WakeDifficulty.EASY -> if(r.nextBoolean()) MathQuestion("$x + $y = ?",x+y)
                else MathQuestion("${x+y} − $y = ?",x)
            WakeDifficulty.NORMAL -> when(r.nextInt(3)) {
                0 -> MathQuestion("$x × $y = ?",x*y)
                1 -> MathQuestion("${x*y} ÷ $y = ?",x)
                else -> MathQuestion("$x + $y × 2 = ?",x+y*2)
            }
            WakeDifficulty.HARD, WakeDifficulty.CUSTOM -> MathQuestion("($x + $y) × 3 − $y = ?",(x+y)*3-y)
        }
    }
    fun color(seed: Int, round: Int, difficulty: WakeDifficulty): ColorQuestion {
        val r = Random(seed + round * 3571)
        val ink = r.nextInt(4)
        val word = (ink + r.nextInt(1,4)) % 4
        return ColorQuestion(word,ink,difficulty == WakeDifficulty.HARD && r.nextBoolean())
    }
    fun board(a: WakeAlarm) = (0 until a.pairs).flatMap { listOf(it,it) }
        .shuffled(Random(a.seed + a.round * 101))
    fun advance(a: WakeAlarm) = a.copy(round=a.round+1,correct=a.correct+1,
        matched=emptySet(),first=-1,second=-1,flipUntil=0)
    fun answer(a: WakeAlarm, answer: Int): WakeAlarm {
        if (a.status != WakeStatus.RINGING || a.done) return a
        val expected = when(kind(a)) {
            WakeKind.MATH -> math(a).answer
            WakeKind.COLOR -> color(a.seed,a.round,a.style).answer
            else -> return a
        }
        return if(answer == expected) advance(a) else a.copy(wrong=a.wrong+1)
    }
    fun flip(a: WakeAlarm, index: Int, now: Long): WakeAlarm {
        if(a.status != WakeStatus.RINGING || a.done || kind(a) != WakeKind.MEMORY) return a
        val cards = board(a)
        var s = a
        if(s.second >= 0) {
            if(now < s.flipUntil) return s
            s = s.copy(first=-1,second=-1,flipUntil=0)
        }
        if(index !in cards.indices || index in s.matched || index == s.first) return s
        if(s.first < 0) return s.copy(first=index)
        if(cards[s.first] != cards[index]) return s.copy(second=index,flipUntil=now+900,wrong=s.wrong+1)
        val matched = s.matched + s.first + index
        return if(matched.size == cards.size) advance(s).copy(correct=s.correct+1)
            else s.copy(matched=matched,first=-1,correct=s.correct+1)
    }
}
