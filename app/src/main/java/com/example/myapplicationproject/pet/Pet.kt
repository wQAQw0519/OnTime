package com.example.myapplicationproject.pet

import android.content.Context
import com.example.myapplicationproject.ui.Paper

/**
 * 原創的線條貓，在 tools/draw/pet.py 設計，線條存在 CatArt.kt。
 * 現在只有「麵包」；以後要多放幾隻，就在這裡加，並在 pet.py 給牠自己的十個動作。
 */
enum class PetKind(val label: String) { LOAF("麵包") }

/** 十個動作，和唸給讀螢幕的人聽的說法。順序要和 attrs.xml 的 catPose 一樣。 */
enum class PetPose(val word: String) {
    IDLE("懶懶地看著你"), WAVE("在跟你揮手"), THINK("歪著頭算時間"), YAWN("在打哈欠"), SLEEP("捲成一團睡覺"),
    WAKE("在拍你起床"), HAPPY("很開心"), COMFORT("在幫你打氣"), WHEEL("推了轉盤過來"), GIFT("抱著禮物")
}

/** 小寵物說話前要知道的狀況。時間都已經是寫好的文字（例如 06:00），台詞裡一定會把時間寫出來。 */
data class PetScene(
    val hour: Int,
    /** 下一次起床是哪一天的什麼時候，例如「明天早上」；沒有鬧鐘就是空字串 */
    val wakeDay: String = "",
    /** 幾點起床，例如「06:00」 */
    val wake: String = "",
    /** 最晚幾點出門，例如「07:10」；沒有行程就是空字串 */
    val leave: String = "",
    /** 離出門還有幾分鐘；沒有行程或已經過了就是 null */
    val minutesToLeave: Int? = null,
    /** 這個鬧鐘會在出門之前響：先說幾點叫起床，還不用說要出門了 */
    val wakeFirst: Boolean = false,
    /** 正在貪睡，等一下會再叫一次 */
    val again: Boolean = false,
    /** 有朋友準備了驚喜包（只知道有，不知道內容） */
    val surprise: Boolean = false,
    val ringing: Boolean = false,
    /** 今天有準時出門的打卡 */
    val onTime: Boolean = false,
    /** 今天比最晚出門時間晚出門 */
    val late: Boolean = false,
    /** 已經過了最晚出門時間，但還沒出門 */
    val overdue: Boolean = false,
    /** 這一趟該起床的時間已經過了，也沒有鬧鐘要響：人已經醒了 */
    val up: Boolean = false,
    /** 鬧鐘設了，可是手機還差一個設定：到時候會怎樣的一句話；都好了就是空字串 */
    val blocked: String = "",
    /** 鬧鐘和行程對不上時要照實說，不能說「幫你算好了」 */
    val clash: com.example.myapplicationproject.utils.Clash = com.example.myapplicationproject.utils.Clash.NONE,
    /** 幾點開始準備（只在對不上時用到） */
    val prep: String = "",
    /** 這次起床要去哪裡、幾點要到；和鬧鐘不是同一趟就是空字串。地名太長放不下時，只有幾點要到 */
    val place: String = "",
    val arrive: String = ""
)

/** 首頁對話框裡的四行：小字、大大的時間、手寫的一句、補充說明。時間只出現在 time 這一行。 */
data class PetSpeech(val top: String = "", val time: String = "", val big: String = "", val note: String = "") {
    /** 給讀螢幕的人聽的一整句，不分行 */
    val all: String get() {
        val head = listOf(top, time, big).filter { it.isNotEmpty() }.joinToString(" ")
        return (head + (if (head.isEmpty() || head.last() in "。！？") "" else "。") + note).replace("\n", "")
    }
}

/** 台詞都預先寫在這裡，不連任何 AI 服務。驚喜的內容這裡拿不到，所以也說不出來。 */
object PetRules {
    const val NAME_MAX = 8
    /** 沒取名字時就叫這個 */
    const val NAME = "一隻貓"
    private val ideas = listOf("饅頭", "麻糬", "湯圓", "呆呆", "懶懶")

    /** 名字：中文、英文、emoji 都可以；去掉換行和多餘空白，最多 8 個字（emoji 算一個字） */
    fun cleanName(raw: String, fallback: String): String {
        val text = raw.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return fallback
        val end = text.offsetByCodePoints(0, minOf(NAME_MAX, text.codePointCount(0, text.length)))
        // 不把 emoji 的連接符號或膚色切在一半
        var cut = end
        while (cut < text.length && (text[cut] == '\u200D' || text[cut] == '\uFE0F' || (cut > 0 && text[cut - 1] == '\u200D'))) cut = text.offsetByCodePoints(cut, 1)
        return text.substring(0, cut).trim().ifEmpty { fallback }
    }

    /** 「幫我取」：每按一次換一個 */
    fun suggest(turn: Int): String = ideas[Math.floorMod(turn, ideas.size)]

    fun pose(s: PetScene): PetPose = when {
        s.ringing -> PetPose.WAKE
        s.onTime -> PetPose.HAPPY
        s.late || s.overdue -> PetPose.COMFORT
        s.hour >= 23 || s.hour < 5 -> PetPose.SLEEP
        s.hour >= 21 -> PetPose.YAWN
        else -> PetPose.IDLE
    }

    /** 首頁對話框。沒準時只鼓勵，不責備；驚喜只說「有」，不說是什麼。 */
    fun speak(name: String, s: PetScene): PetSpeech {
        val hasWake = s.wake.isNotEmpty()
        // 名字超過四個字寬，後面的「叫你起床」就換一行寫，不會拆成「愛睡覺的一隻貓／貓叫你起床」
        val me = if (name.sumOf { if (it.code > 0x2E80) 2L else 1L } > 8) "$name\n" else name
        val near = !s.wakeFirst && s.minutesToLeave != null && s.minutesToLeave in 0..90 && s.leave.isNotEmpty()
        return when {
            s.ringing -> PetSpeech(big = "起床囉！", note = "玩完小遊戲，${name}就安靜。")
            s.onTime -> PetSpeech(big = "準時出門！", note = "${name}幫你記下來了。")
            s.overdue && s.leave.isNotEmpty() -> PetSpeech("最晚出門是", s.leave, "先出門吧", "晚一點點也沒關係，${name}陪你。")
            s.late -> PetSpeech(big = "沒關係！", note = "${name}陪你。" + (if (s.leave.isNotEmpty()) "原本要 ${s.leave} 出門，" else "") + "下次早 5 分鐘試試。")
            near -> PetSpeech(if (s.minutesToLeave == 0) "時間到了" else "再 ${s.minutesToLeave} 分鐘", s.leave, "要出門了", "${name}幫你看著時間。")
            hasWake && s.blocked.isNotEmpty() -> PetSpeech(s.wakeDay, s.wake, "還差一個設定", "${s.blocked}點這裡去改。")
            hasWake && s.again -> PetSpeech(s.wakeDay, s.wake, "${me}再叫你一次", "已經起來了的話，點這裡。")
            hasWake && s.clash == com.example.myapplicationproject.utils.Clash.OTHER_TRIP ->
                PetSpeech(s.wakeDay, s.wake, "叫你起床", "去${s.place.ifEmpty { "目的地" }}要 ${s.leave} 出門，和鬧鐘是分開設的。點這裡重算。")
            hasWake && s.clash == com.example.myapplicationproject.utils.Clash.TOO_LATE ->
                PetSpeech(s.wakeDay, s.wake, "起床會太趕", "${s.prep} 就要開始準備了。點這裡重算。")
            hasWake -> PetSpeech(s.wakeDay, s.wake, "${me}叫你起床", when {
                s.surprise -> "有人準備了好玩的東西，響的時候才知道是什麼。"
                s.arrive.isNotEmpty() -> if (s.place.isEmpty()) "${s.arrive} 要到" else "要去${s.place}，${s.arrive} 到"
                s.hour >= 21 || s.hour < 5 -> "${name}也睏了，晚安。"
                else -> ""
            })
            s.surprise -> PetSpeech(big = "有人準備了\n好玩的東西", note = "設好起床時間就收得到。")
            s.up && s.leave.isNotEmpty() && s.minutesToLeave != null -> PetSpeech("最晚", s.leave, "出門就好", "${s.prep} 開始準備，${name}幫你看著時間。")
            // 行程還在，鬧鐘卻取消了：不能說「要去哪裡」，要講清楚現在不會響
            s.prep.isNotEmpty() && s.minutesToLeave != null -> PetSpeech(big = "還沒設鬧鐘", note = "${s.prep} 要開始準備。點這裡設定，${name}就會叫你。")
            else -> PetSpeech(big = "要去哪裡？", note = "點這裡，${name}幫你算幾點該起床。")
        }
    }

    /** 「我要睡了」那一頁。只知道有幾位朋友參加，不知道他們放了什麼。幾點響寫在牠的對話框裡，這裡不重複。 */
    fun sleepLine(name: String, friends: Int, closed: Boolean) = when {
        friends == 0 -> "${name}也要睡了，晚安。"
        closed -> "抽好了！響的時候才知道是什麼。${name}幫你顧著，晚安。"
        friends == 1 -> "有人準備了好玩的東西，響的時候就知道。晚安。"
        else -> "${name}把轉盤推來了！轉一下，看今晚誰當鬧鐘主人。"
    }

    /** 「拆禮物」那一頁 */
    fun giftLine(name: String, friends: Int, notes: Int = 0) = if (friends > 0) "${name}陪你拆！這次有 $friends 位朋友準備了驚喜。"
        else if (notes > 0) "有朋友留言給你，${name}陪你看。"
        else "現在沒有可以拆的。朋友幫你準備、你起床之後，${name}再陪你拆。"

    /** 起床成功那一頁。貪睡過也只鼓勵。 */
    fun doneLine(name: String, snoozed: Int) = if (snoozed > 0) "起來了就好！${name}陪你慢慢醒。" else "起床成功！${name}幫你記下來了。"
}

/** 寵物的選擇只存在手機裡。 */
class PetStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pet", Context.MODE_PRIVATE)
    private val old by lazy { context.applicationContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val kind: PetKind get() = PetKind.LOAF
    /** 牠的名字。以前沒取名字的人，手機裡存的是舊寵物的名字，現在換成貓就不沿用 */
    var name: String
        get() = Paper.whole(prefs.getString("name", null)?.takeIf { it.isNotBlank() && it !in OLD_NAMES } ?: PetRules.NAME)
        set(value) { prefs.edit().putString("name", PetRules.cleanName(value, PetRules.NAME)).apply() }
    /** 使用者想被怎麼稱呼；沒填就是空字串。以前的版本把暱稱存在別的地方，這裡還沒填過時就沿用那一個 */
    var owner: String
        get() = prefs.getString("owner", null) ?: tidy(old.getString("pref_nickname", "").orEmpty().takeIf { it !in OLD_DEFAULTS }.orEmpty())
        set(value) { prefs.edit().putString("owner", tidy(value)).apply() }
    private fun tidy(name: String) = name.replace(Regex("\\s+"), " ").trim().take(12)
    /** 第一次見面的引導走完（或跳過）了沒 */
    var met: Boolean
        get() = prefs.getBoolean("met", false)
        set(value) { prefs.edit().putBoolean("met", value).apply() }

    companion object {
        /** 舊版沒改過暱稱時的預設文字，不能當成名字 */
        private val OLD_DEFAULTS = setOf("你的習慣都放這裡", "使用者暱稱")
        /** 換成貓以前，三種舊寵物的預設名字 */
        private val OLD_NAMES = setOf("泡泡燈", "滴答蝸", "雲團")
    }
}
