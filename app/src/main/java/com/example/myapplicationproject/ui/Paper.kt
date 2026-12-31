package com.example.myapplicationproject.ui

import android.content.Context
import android.icu.text.BreakIterator
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.text.InputFilter
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.style.LeadingMarginSpan
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import com.example.myapplicationproject.R
import com.example.myapplicationproject.utils.Motion
import com.google.android.material.chip.ChipGroup
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 用程式排版的頁面共用的小工具：一張紙、手寫標題、段落、圖標選項。
 * 內容都寫在同一張紙上，段落用不同圖案的長線分開，不是每段都包一個框。
 */
object Paper {
    fun dp(c: Context, v: Number) = (v.toFloat() * c.resources.displayMetrics.density).toInt()
    fun color(c: Context, id: Int) = ContextCompat.getColor(c, id)
    fun lp(c: Context, top: Number = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c, top) }
    /** 使用者把字放很大時，並排的東西改成上下排 */
    fun bigText(c: Context) = c.resources.configuration.fontScale > 1.3f

    /** 螢幕窄（小手機）和螢幕矮（或字放很大、實際放得下的內容變少） */
    fun narrow(c: Context) = c.resources.configuration.let { it.screenWidthDp / it.fontScale } < 390f
    fun short(c: Context) = c.resources.configuration.let { it.screenHeightDp / it.fontScale } < 700f
    /** 更窄：大大的時間和名稱並排的話，名稱一行只剩五六個字 */
    fun tight(c: Context) = c.resources.configuration.let { it.screenWidthDp / it.fontScale } < 330f

    /**
     * 一整頁：一張紙放在桌布上，寫到哪裡紙就到哪裡，上下都看得到桌布。
     * 回傳捲動的外框和紙，內容加在紙上。above 是放在紙上面、直接漂在桌布裡的東西（第一次見面的貓）。
     */
    fun page(c: Context, top: Int = 26, above: View? = null): Pair<ScrollView, LinearLayout> {
        val paper = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(c, 22), dp(c, 24), dp(c, 22), dp(c, 30))
            background = ContextCompat.getDrawable(c, R.drawable.paper_sheet)
            // 時間線的線要流到紙的左右邊緣
            clipToPadding = false
            clipChildren = false
        }
        val column = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            if (above != null) addView(above, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(paper, LinearLayout.LayoutParams(-1, -2))
        }
        val scroll = ScrollView(c).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(c, top), 0, dp(c, 30))
            addView(column, FrameLayout.LayoutParams(-1, -2))
        }
        return scroll to paper
    }

    /** 中文和英文、數字之間空一格；名字是使用者取的，「Momo幫你」要變成「Momo 幫你」 */
    fun air(s: String) = s.replace(AFTER, "$1 $2").replace(BEFORE, "$1 $2")
    private val AFTER = Regex("(\\p{IsHan})([A-Za-z0-9])")
    private val BEFORE = Regex("([A-Za-z0-9])(\\p{IsHan})")

    /** 看不見的不換行記號：夾在兩個字中間，那裡就不會換行。看起來和念出來都一樣 */
    private const val WJ = '\u2060'

    /** 一句話裡哪些地方不能換行。每一條規則只會多黏幾個地方，不會動到別條黏好的，所以誰先誰後、排過幾次都一樣 */
    private class Glue(s: String) {
        val plain = spoken(s)
        private val on = BooleanArray(plain.length)
        init { var n = 0; s.forEach { if (it != WJ) n++ else if (n < on.size) on[n] = true } }
        /** 從第 from 個字到第 to 個字之前都不換行 */
        fun hold(from: Int, to: Int) { for (i in from + 1 until to) on[i] = true }
        fun hold(rule: Regex, fits: (String) -> Boolean = { true }) = rule.findAll(plain).forEach { if (fits(it.value)) hold(it.range.first, it.range.last + 1) }
        /** 第 i 個字在哪一段黏好的字裡：從第幾個字開始、到第幾個字之前 */
        fun piece(i: Int): IntRange { var a = i; var b = i + 1; while (a > 0 && on[a]) a--; while (b < on.size && on[b]) b++; return a until b }
        /** 第 i 個字前面可不可以換行 */
        fun free(i: Int) = !on[i]
        /** 從第 from 個字到第 to 個字之前有幾個中文字寬；英文和數字算半個 */
        fun wide(from: Int, to: Int) = (from until to).sumOf { if (plain[it].code > 0x2E80) 2L else 1L } / 2f
        override fun toString() = buildString { plain.forEachIndexed { i, ch -> if (i > 0 && on[i] && sticks(plain[i - 1], ch)) append(WJ); append(ch) } }
    }

    /**
     * 每一段的最後幾個字黏在一起，不會只剩一兩個字掉到最後一行。中間很短的一小句（「會響，」）、引號裡的短名字（「紀錄」）、
     * 短的括號（「（可不設）」）、數字和單位（2 小時）也不拆開。
     * 一次最多黏六個字左右：小手機上貓的對話框一行只放得下六個字，黏太長放不下，手機反而會隨便切
     */
    fun tidy(s: String): String = Glue(s).run {
        listOf(SHORT, COUNT, DATE).forEach { hold(it) }
        hold(QUOTE) { it.length <= 8 }
        BRACKET.findAll(plain).forEach { if (wide(it.range.first, it.range.last + 1) <= 9) hold(it.range.first, it.range.last + 1) }
        var start = 0
        plain.split('\n').forEach { row ->
            val last = row.length - row.trimEnd('。', '！', '？', '…', '）').indexOfLast { it in "，、。！？：；" } - 1
            // 短句（6 到 11 個字）放不下一行時，最後一行也不會只剩「你？」
            val keep = when { row.length < 6 -> 0; row.length < 12 -> 4; last < 5 -> last + 3; last <= 6 -> last; else -> 4 }
            // 從一個完整的詞開始黏：剛好碰到「的」或引號的尾巴就往後讓，不然會和前面連成很長一串
            val end = start + row.length
            var from = end - keep
            // 碰到前面已經黏好的一長串（「1 月 2 日（週六）早上」）就不連過去，剩下的自己一行；只剩一個字時才連著
            if (from in start until end) piece(from).let { if (it.first < from && it.last + 2 < end && wide(it.first, end) > 8) from = it.last + 1 }
            while (from < end && plain[from] in " 」），、。！？：；$TRAILING") from++
            hold(from, end)
            start += row.length + 1
        }
        toString()
    }

    private val QUOTE = Regex("「[^」\\n]{1,14}」")
    private val BRACKET = Regex("（[^（）\\n]{1,16}）")
    private val COUNT = Regex("((連續|貪睡|[第共早晚約]) ?)?\\d+ *(小時|分鐘|個字|[分天題個次位段張年月日點秒步則項組碼包倍])|(凌晨|清晨|早上|上午|中午|下午|傍晚|晚上|平均) ?\\d+:\\d+")
    private val DATE = Regex("\\d+ *月 *\\d+ *日(（週.）)?")
    /** 「不」「沒」「最」自己留在一行的最後面會看錯意思；「那一張」「每一天」中間也不拆開 */
    private val SMALL = Regex("[不沒最很太更越]\\p{IsHan}|[這那哪每上下前][一兩幾]?[個張次天位則句段件首步晚區種頁隻趟]|第?[一二三四五六七八九十兩幾]+[個張次天位則句段件首步晚區種頁隻趟格層樓號堂節點分秒杯碗包]半?")
    private val SHORT = Regex("(?<=[，、。！？：；])[\\p{IsHan}]{2,4}[，、。！？：；]")

    /** 跟在別人後面的一個字：「時間的」「好了嗎」。不會自己跑到一行的開頭 */
    private const val TRAILING = "的了嗎呢吧喔啊囉地著"
    /** 接在一個詞後面的字：「響鈴前」「手機裡」「高鐵站」「悠遊卡」 */
    private const val SUFFIX = "時後前內中裡上站店線證卡杯袋碟乳服考課館室場樓家費票單表機器號"
    /** 一個字自己就有意思，前後都可以換行。不在這裡的兩個字連在一起，就當成字典不認得的詞 */
    private const val ALONE = "你我他她它誰會要和與或跟陪及已請到先就再才也都只能但從在是有沒不叫讓幫給把被用看去來想為對比因若而則並將還又很太最更每各共這那哪怎按點選改設填算放換加開關收傳寫錄說問找玩聽做打吃買帶記等照抓"
    private val HAN = Regex("\\p{IsHan}+")

    /** 整段不換行。只在中文字和標點旁邊放看不見的不換行記號，表情符號不拆開。 */
    fun hold(s: String) = buildString { s.forEachIndexed { i, ch -> append(ch); if (i < s.lastIndex && sticks(ch, s[i + 1])) append('\u2060') } }
    private fun sticks(a: Char, b: Char) = !a.isSurrogate() && !b.isSurrogate() && b != '\uFE0F' && b != '\u200D' && a != '\u2060' && b != '\u2060' && (a.code > 0x2E80 || b.code > 0x2E80 || a == ' ')

    /** 幾個短詞排成一句：要換行只能在詞和詞之間換，不會把「數學暖身」拆成兩行 */
    fun words(parts: List<String>, mark: String = "，") = parts.joinToString(mark) { if (it.length <= 10) hold(air(it)) else it }

    /** 手機內建的中文字典沒有、或看前後文會切錯的詞（「手機會自己抽」切成「手／機會」）。都是 App 裡真的會寫到的 */
    private val OWN = Regex("手機|出門|出現|錄音|驚喜包|配對碼|小遊戲|小算術|題數|題型|勿擾|等車|解鎖|貼圖|翻牌|暖身|混搭|拆禮物|算時間|換桌布|叫起床|收單|時區|記下|設好|重查|打勾|預覽|藍圈|兩指|社群|要不要|了沒|的話|" +
        "準時率|準時團|停好車|滑哨|填好|錄好|放好|抽完|玩完|存成|記成|由小漸大|電源鍵|時間線|聲音檔|快不快|必帶|全螢幕|停掉|入座|藍花|兩根|你這邊|上傳|" +
        "[看聽收查拆抓記睡跳放讀連傳叫][得不](到|開|上|了|清楚|出來)")

    /** 使用者取的名字，字典也不會有 */
    private val names = ConcurrentHashMap<String, Regex>()
    /** 這是一個名字：之後不管寫在哪一句，都不把它拆成兩行（「一隻／貓幫你算」）。原樣傳回 */
    fun whole(name: String): String { if (name.length in 2..8) names.getOrPut(name) { Regex(Regex.escape(name)) }; return name }

    /** 格子和小按鈕上的名稱：要換行就換在詞和詞中間（晨光／音樂盒），也不會剩一個字掉到下一行。詞怎麼切，用手機內建的中文字典。原本就黏好的照樣黏著 */
    fun phrase(s: String): String = Glue(s).run { terms(); toString() }

    private fun Glue.terms(whole: Boolean = true) {
        val cut = BreakIterator.getWordInstance(Locale.TAIWAN).apply { setText(plain) }
        val words = generateSequence(cut.first()) { cut.next().takeIf { it != BreakIterator.DONE } }.zipWithNext().toList()
        val letters = words.map { (from, to) -> plain.substring(from, to).filter { it.isLetterOrDigit() } }
        val last = letters.indexOfLast { it.isNotEmpty() }
        val edges = names.values.flatMap { n -> n.findAll(plain).flatMap { listOf(it.range.first, it.range.last + 1) } }.toSet()
        val free = words.filterIndexed { i, _ ->
            val now = letters[i]
            val before = letters.getOrElse(i - 1) { "" }
            when {
                i == 0 -> true
                now.isEmpty() -> i < words.lastIndex
                now.length > 1 -> true
                // 「的」「了」這種字、最後面只剩一個的字，都跟著前面的詞
                i == last || now[0] in TRAILING -> false
                SMALL.matchesAt(plain, words[i].first) -> true
                before.length > 1 && now[0] in SUFFIX -> false
                // 字典不認得的詞會散成一個一個字（暖／暖／包），接回去
                else -> before.length != 1 || !HAN.matches(before + now) || words[i].first in edges || before[0] in TRAILING || before[0] in SUFFIX || (before + now).any { it in ALONE }
            }
        }.map { it.first }
        (free + plain.length).zipWithNext { from, to -> hold(from, to) }
        hold(SMALL); hold(OWN); if (whole) names.values.forEach { hold(it) }
    }

    /** 畫面上的句子都是這樣排的：每一行都換在詞和詞中間，不會把「幾點」拆成兩行。排過的再排一次也不會變。看不見的記號不影響朗讀（試過，念出來的聲音一模一樣） */
    fun flow(s: String) = phrase(tidy(air(s)))
    /** 自己畫字的地方（轉盤）要分兩行時用：兩行差不多長，斷在詞和詞中間；words 填 false 或整個是一個詞，就從中間斷。wide 量一段字有多寬 */
    fun halves(s: String, words: Boolean, wide: (String) -> Float): List<String> {
        val whole = BreakIterator.getCharacterInstance().apply { setText(s) } // 表情符號不切成一半
        val spots = (1 until s.length).filter { whole.isBoundary(it) }
        val between = if (words) Glue(s).run { terms(whole = false); spots.filter { free(it) } } else emptyList()
        val at = between.ifEmpty { spots }.minByOrNull { maxOf(wide(s.take(it).trim()), wide(s.drop(it).trim())) } ?: return listOf(s)
        return listOf(s.take(at).trim(), s.drop(at).trim())
    }

    /** 放到畫面上的時候自動排（[Words]）。已經上色、放大過的不動 */
    fun arranged(s: CharSequence?) = if (s is String) flow(s) else s

    /** 畫面上的字（夾了看不見的記號）從頭數到寫完 words 為止是幾個字；前半段要放大、換顏色時用 */
    fun reach(shown: String, words: String): Int {
        var n = 0
        shown.forEachIndexed { i, ch -> if (n == words.length) return i; if (ch != '\u2060') n++ }
        return shown.length
    }

    /** 給朗讀用：拿掉看不見的不換行記號 */
    fun spoken(s: CharSequence) = s.toString().replace("\u2060", "")
    fun hear(n: AccessibilityNodeInfo?) { n?.text?.let { if (WJ in it) n.text = spoken(it) } }

    /**
     * 黏好的一段比一行還長時（字放到最大、格子很窄、名字很長），手機會隨便切一刀：「（週／三）」。
     * 發現被切開了，就改成只黏住一個一個的詞和「30 分鐘」這種數字；連名字都比一行長，名字也照詞拆開。回傳 true 表示要再排一次
     */
    fun loosen(v: TextView): Boolean {
        val lines = v.layout ?: return false
        val s = v.text
        if ((1 until lines.lineCount).none { n -> lines.getLineStart(n).let { s[it - 1] == WJ || s[it] == WJ } }) return false
        for (whole in listOf(true, false)) {
            val keep = Glue(spoken(s)).run { if (whole) hold(COUNT); terms(whole); toString() }
            val next = SpannableStringBuilder(s)
            var k = 0
            var i = 0
            while (i < next.length) when { k < keep.length && next[i] == keep[k] -> { i++; k++ }; next[i] == WJ -> next.delete(i, i + 1); else -> i++ }
            if (next.length < s.length) { v.text = next; return true }
        }
        return false
    }

    fun text(c: Context, value: CharSequence, size: Float, tint: Int = R.color.wake_ink, hand: Boolean = false, bold: Boolean = false): Words = Words(c).apply {
        text = value; textSize = size; setTextColor(color(c, tint))
        typeface = ResourcesCompat.getFont(c, if (hand) R.font.xinyin else R.font.iansui)
        paint.isFakeBoldText = bold
        if (!hand) setLineSpacing(dp(c, 3).toFloat(), 1f)
    }

    /** 條列的一項：前面一個小點，第二行和第一行的字對齊 */
    fun item(c: Context, value: String): TextView = text(c, "", 16f).apply {
        text = SpannableString("・" + flow(value)).apply { setSpan(LeadingMarginSpan.Standard(0, paint.measureText("・").toInt()), 0, length, 0) }
    }

    /** 頁面標題：手寫字 */
    fun title(c: Context, value: CharSequence) = text(c, value, 32f, hand = true, bold = true)

    fun button(c: Context, value: CharSequence, style: Int, click: () -> Unit): Button = WordsButton(ContextThemeWrapper(c, style)).apply {
        text = value; isAllCaps = false; typeface = ResourcesCompat.getFont(c, R.font.iansui); setOnClickListener { click() }
    }

    fun back(c: Context, click: () -> Unit): Button = button(c, "‹ 返回", R.style.WakeBack, click).apply { minHeight = dp(c, 48) }

    /** 一段：最上面一條分隔圖案，下面是內容。pattern 給不同段落用不同圖案。 */
    fun section(c: Context, pattern: Int = 0) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = ContextCompat.getDrawable(c, when (Math.floorMod(pattern, 4)) { 1 -> R.drawable.note_dots; 2 -> R.drawable.note_arcs; 3 -> R.drawable.note_rays; else -> R.drawable.wake_soft_card })
        setPadding(0, dp(c, 32), 0, dp(c, 10))
    }

    /** 一塊有顏色的便條：只給需要特別看到的內容 */
    fun note(c: Context, fill: Int, line: Int, line2: Int, seed: Int = 1) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = InkFrame.of(c, InkFrame.Kind.BOX, fill, line, line2) { radius = dp(c, 24).toFloat(); lineWidth = 1.5f * resources.displayMetrics.density; hatch = 0.45f; this.seed = seed }
        setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 18))
    }

    fun icon(c: Context, res: Int) = ImageView(c).apply { if (res != 0) setImageResource(res); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** 圖標在上、名稱在下的選項。selected 用 [View.setSelected] 控制，選到時名稱前面有勾 */
    fun tile(c: Context, res: Int, label: String, iconSize: Int = 78, textSize: Float = 16f, click: (View) -> Unit): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = ContextCompat.getDrawable(c, R.drawable.bg_tile)
        setPadding(dp(c, 4), dp(c, 8), dp(c, 6), dp(c, 12))
        isClickable = true; isFocusable = true
        contentDescription = label
        addView(icon(c, res), LinearLayout.LayoutParams(dp(c, iconSize), dp(c, iconSize)))
        addView(text(c, label, textSize).apply { gravity = Gravity.CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(c, 1))
        setOnClickListener { tap(it, label); click(it) }
        again(this, label)
    }

    /** 選到或取消：顏色、打勾、讀螢幕的說明一起換 */
    fun mark(tile: LinearLayout, label: String, on: Boolean) {
        tile.isSelected = on
        tile.foreground = if (on) InkCheck(tile.context) else null
        tile.contentDescription = if (on) "$label，已選" else label
    }

    /** 每一格的線換一組顏色，形狀也不一樣，看起來才像一格一格畫的 */
    private val tones = arrayOf(
        intArrayOf(R.color.ink_teal, R.color.ink_blue), intArrayOf(R.color.ink_blue, R.color.ink_violet), intArrayOf(R.color.ink_violet, R.color.ink_rose),
        intArrayOf(R.color.ink_mint, R.color.ink_teal), intArrayOf(R.color.ink_coral, R.color.ink_gold), intArrayOf(R.color.ink_rose, R.color.ink_coral), intArrayOf(R.color.ink_gold, R.color.ink_mint))

    fun tint(v: View, index: Int) {
        val frame = v.background as? InkFrame ?: return
        frame.seed = index + 3
        frame.lines = tones[Math.floorMod(index, tones.size)].let { t -> IntArray(t.size) { color(v.context, t[it]) } }
        frame.redo()
    }

    /** 圖標排成幾欄 */
    fun grid(c: Context, tiles: List<View>, columns: Int = if (bigText(c)) 2 else 3): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        tiles.forEachIndexed { i, t -> tint(t, i) }
        tiles.chunked(columns).forEachIndexed { r, row ->
            addView(LinearLayout(c).apply {
                isBaselineAligned = false
                row.forEachIndexed { i, t -> addView(t, LinearLayout.LayoutParams(0, -1, 1f).apply { if (i > 0) marginStart = dp(c, 10) }) }
                // 補滿的空格也要用 MATCH_PARENT：同一列只要有一個不是，整列就只剩那一個的高度
                repeat(columns - row.size) { addView(Space(c), LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(c, 10) }) }
            }, lp(c, if (r == 0) 0 else 10))
        }
    }

    /** 圖標＋名稱＋一行說明的一列，點了進下一頁 */
    fun row(c: Context, res: Int, title: CharSequence, detail: CharSequence, click: (() -> Unit)?): LinearLayout = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = ContextCompat.getDrawable(c, R.drawable.wake_row)
        setPadding(dp(c, 2), dp(c, 8), dp(c, 6), dp(c, 14))
        minimumHeight = dp(c, 76)
        addView(icon(c, res), LinearLayout.LayoutParams(dp(c, 58), dp(c, 58)))
        addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(c, title, 19f))
            if (detail.isNotEmpty()) addView(text(c, detail, 15f, R.color.wake_muted), lp(c, 1))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(c, 14) })
        contentDescription = spoken(if (detail.isEmpty()) title else "$title，$detail")
        if (click != null) {
            isClickable = true; isFocusable = true
            addView(text(c, "›", 24f, R.color.wake_muted).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 8) })
            setOnClickListener { click() }
        }
    }

    /** 明細的一行「停車　4 分 ›」：點了就改這一項。比 [row] 矮，沒有圖標 */
    fun line(c: Context, name: CharSequence, value: CharSequence, click: () -> Unit): LinearLayout = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = ContextCompat.getDrawable(c, R.drawable.wake_row)
        minimumHeight = dp(c, 50); setPadding(dp(c, 2), dp(c, 6), dp(c, 2), dp(c, 8))
        addView(text(c, name, 17f), LinearLayout.LayoutParams(0, -2, 1f))
        addView(text(c, value, 17f).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 10) })
        addView(text(c, "›", 22f, R.color.wake_muted), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 10) })
        contentDescription = spoken("$name，$value，點一下修改")
        isClickable = true; isFocusable = true
        setOnClickListener { click() }
    }

    /** 一排短選項，放不下就換行。picked 說明第幾個有選，選到的前面有勾 */
    fun chips(c: Context, values: List<String>, picked: (Int) -> Boolean, long: ((Int) -> Unit)? = null, click: (Int) -> Unit): ChipGroup = ChipGroup(c).apply {
        chipSpacingHorizontal = dp(c, 8); chipSpacingVertical = dp(c, 8)
        values.forEachIndexed { i, value ->
            val on = picked(i)
            addView(text(c, if (on) "✓ $value" else value, 17f).apply {
                gravity = Gravity.CENTER; minHeight = dp(c, 48); minWidth = dp(c, 72)
                setPadding(dp(c, 16), dp(c, 6), dp(c, 18), dp(c, 8))
                background = ContextCompat.getDrawable(c, R.drawable.bg_chip)
                isSelected = on; isClickable = true; isFocusable = true
                contentDescription = if (on) "$value，已選" else value
                setOnClickListener { tap(it, value); click(i) }
                again(this, value)
                if (long != null) setOnLongClickListener { long(i); true }
            }, ViewGroup.LayoutParams(-2, -2))
        }
    }

    /** 手畫圓圈裡的 ＋ 或 − */
    fun sign(c: Context, plus: Boolean, words: String, click: () -> Unit) = View(c).apply {
        background = ContextCompat.getDrawable(c, R.drawable.day_chip)
        foreground = InkSign(c, plus)
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(host, info); info.className = Button::class.java.name }
        }
        contentDescription = words; isClickable = true; isFocusable = true
        setOnClickListener { bounce(it); click() }
    }

    /** 「－ 15 分 ＋」：調分鐘、題數。點數字可以直接輸入 */
    fun stepper(c: Context, icon: Int, label: CharSequence, start: Int, by: Int, min: Int, max: Int, unit: String = "分", change: (Int) -> Unit): LinearLayout {
        var value = start
        fun words() = "$value $unit".trim()
        val shown = text(c, words(), 19f).apply { gravity = Gravity.CENTER; minWidth = dp(c, 72); minHeight = dp(c, 48) }
        fun told() { shown.text = words(); shown.contentDescription = "$label ${words()}，點一下直接輸入" }
        fun set(v: Int) { value = v.coerceIn(min, max); told(); change(value) }
        told()
        shown.setOnClickListener {
            val input = input(c, "$min 到 $max", value.toString(), 3) {}.apply { inputType = InputType.TYPE_CLASS_NUMBER }
            dialog(c, label, input) { input.text.toString().toIntOrNull()?.let { set(it) } }
        }
        fun knob(plus: Boolean, word: String, step: Int) = sign(c, plus, "$label$word") { set(value + step) }
        val knobs = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(knob(false, "減少", -by), LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)))
            addView(shown, LinearLayout.LayoutParams(-2, -2))
            addView(knob(true, "增加", by), LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)))
        }
        val name = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (icon != 0) addView(icon(c, icon), LinearLayout.LayoutParams(dp(c, 38), dp(c, 38)).apply { marginEnd = dp(c, 10) })
            addView(text(c, label, 17f))
        }
        return LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (bigText(c)) { orientation = LinearLayout.VERTICAL; addView(name, LinearLayout.LayoutParams(-1, -2)); addView(knobs, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }) }
            else { addView(name, LinearLayout.LayoutParams(0, -2, 1f)); addView(knobs) }
        }
    }

    /** 圖標、小標、內容的一行說明，不能點（鈴聲是哪一個、要過哪一關） */
    fun fact(c: Context, icon: Int, title: CharSequence, detail: CharSequence): LinearLayout = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(icon(c, icon), LinearLayout.LayoutParams(dp(c, 52), dp(c, 52)))
        addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(c, title, 15f, R.color.wake_muted)); addView(text(c, detail, 18f))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(c, 12) })
    }

    /** 左邊有圖標的次要按鈕 */
    fun iconButton(c: Context, icon: Int, label: CharSequence, click: () -> Unit): LinearLayout = LinearLayout(c).apply {
        gravity = Gravity.CENTER
        background = ContextCompat.getDrawable(c, R.drawable.btn_secondary)
        setPadding(dp(c, 10), dp(c, 4), dp(c, 14), dp(c, 8))
        minimumHeight = dp(c, 60); isClickable = true; isFocusable = true
        contentDescription = label
        addView(icon(c, icon), LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)))
        addView(text(c, label, 17f).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 6) })
        setOnClickListener { bounce(it); click() }
    }

    /** 兩個東西並排，一人一半；字很大時上下排 */
    fun pair(c: Context, left: View, right: View): LinearLayout = LinearLayout(c).apply {
        isBaselineAligned = false
        addView(left, LinearLayout.LayoutParams(0, -1, 1f))
        addView(right, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(c, 10) })
        stackIfBig(this, 10)
    }

    /** 可以寫好幾行的輸入框 */
    fun lines(c: Context, hint: String, value: String, max: Int, rows: Int, change: (String) -> Unit): EditText = input(c, hint, value, max, change).apply {
        isSingleLine = false; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minLines = rows; gravity = if (rows > 1) Gravity.TOP else Gravity.CENTER_VERTICAL
    }

    /** 固定在畫面最下面的那一條紙：主要按鈕放這裡，不用捲到最下面才找得到。MainActivity 會幫它避開手勢條 */
    fun bar(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        tag = BAR
        background = ContextCompat.getDrawable(c, R.drawable.nav_pill)
        setPadding(dp(c, 22), dp(c, 16), dp(c, 22), dp(c, 12))
        isClickable = true // 點到按鈕旁邊的空白，不要點到後面的東西
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO // 朗讀時只念裡面的按鈕，不停在這條底
    }
    const val BAR = "bottom-bar"

    fun input(c: Context, hint: String, value: String, max: Int, change: (String) -> Unit): EditText = EditText(ContextThemeWrapper(c, R.style.WakeInput), null, 0).apply {
        this.hint = hint; setText(value); setSingleLine(); grow(this); minHeight = dp(c, 58)
        // 沒有套系統的輸入框樣式，這兩個要自己打開，不然手指點了沒有游標、打不進字
        isFocusable = true; isFocusableInTouchMode = true
        filters = arrayOf(InputFilter.LengthFilter(max))
        typeface = ResourcesCompat.getFont(c, R.font.iansui)
        doAfterTextChanged { change(it.toString()) }
    }

    /** 一行寫不下就往下長，長地名、長名字才看得完；鍵盤上一樣是「完成」，不會打出換行 */
    fun grow(e: EditText) { e.setHorizontallyScrolling(false); e.maxLines = 8; e.setPadding(e.paddingLeft, dp(e.context, 14), e.paddingRight, dp(e.context, 14)) }

    /** 好幾行的輸入框（要傳給別人的訊息） */
    fun area(c: Context, value: String): EditText = input(c, "", value, 400) {}.apply {
        isSingleLine = false; minLines = 3; maxLines = 8; gravity = Gravity.TOP or Gravity.START
        setPadding(paddingLeft, dp(c, 14), paddingRight, dp(c, 16)); setText(value)
    }

    /** 開關：名稱和開關一列，下面一行說明 */
    fun switch(c: Context, label: CharSequence, detail: CharSequence, on: Boolean, change: (Boolean) -> Unit): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        addView(WordsSwitch(ContextThemeWrapper(c, R.style.WakeSwitch)).apply {
            text = label; textSize = 18f; minHeight = dp(c, 52); switchPadding = dp(c, 12); isChecked = on
            thumbDrawable = ContextCompat.getDrawable(c, R.drawable.switch_thumb); trackDrawable = ContextCompat.getDrawable(c, R.drawable.switch_track)
            setTextColor(color(c, R.color.wake_ink)); typeface = ResourcesCompat.getFont(c, R.font.iansui)
            setOnCheckedChangeListener { _, now -> change(now) }
        }, LinearLayout.LayoutParams(-1, -2))
        if (detail.isNotEmpty()) addView(text(c, detail, 15f, R.color.wake_muted), LinearLayout.LayoutParams(-1, -2).apply { marginEnd = dp(c, 56) })
    }

    /** 每週哪幾天：七個圓，選到的塗上顏色。bit0 是週日；至少留一天 */
    fun week(c: Context, days: Int, change: (Int) -> Unit): LinearLayout = LinearLayout(c).apply {
        listOf("日", "一", "二", "三", "四", "五", "六").forEachIndexed { i, name ->
            val on = days and (1 shl i) != 0
            addView(text(c, name, 17f, if (on) R.color.wake_on_primary else R.color.wake_ink).apply {
                gravity = Gravity.CENTER; includeFontPadding = false
                background = ContextCompat.getDrawable(c, R.drawable.day_chip)
                isSelected = on; isClickable = true; isFocusable = true
                contentDescription = "星期$name，" + if (on) "有勾" else "沒勾"
                setOnClickListener { bounce(it); (days xor (1 shl i)).let { next -> if (next != 0) change(next) } }
            }, LinearLayout.LayoutParams(0, dp(c, 48), 1f).apply { if (i > 0) marginStart = dp(c, 3) })
        }
    }

    /** 做到第幾步：幾個手畫的小圓，做到的塗上顏色 */
    fun steps(c: Context, now: Int, total: Int): LinearLayout = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        contentDescription = "第 ${now + 1} 步，共 $total 步"
        repeat(total) { i ->
            val done = i <= now
            addView(View(c).apply {
                background = InkFrame.of(c, InkFrame.Kind.ROUND, if (done) R.color.wake_primary else R.color.wake_button, if (done) R.color.ink_gold else R.color.ink_blue, if (done) R.color.ink_coral else R.color.ink_violet) {
                    lineWidth = 1.3f * resources.displayMetrics.density; hatch = if (done) 0.7f else 0f; seed = i + 2
                }
            }, LinearLayout.LayoutParams(dp(c, if (i == now) 20 else 14), dp(c, if (i == now) 20 else 14)).apply { marginStart = dp(c, 6) })
        }
    }

    /** 幾個時間（或數字）排成一條像水流的線，和首頁同一個樣子。每一站：圖標、名稱、時間 */
    fun flow(c: Context, stops: List<Triple<Int, String, String>>): FlowRow = FlowRow(c).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(c, 10), 0, 0)
        val dips = intArrayOf(6, 10, 0, 8)
        stops.forEachIndexed { i, (icon, label, time) ->
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(icon(c, icon).apply {
                    background = ContextCompat.getDrawable(c, if (i == stops.size - 1) R.drawable.stop_warm else R.drawable.stop_blue)
                    dp(c, 5).let { setPadding(it, it, it, it) }
                }, LinearLayout.LayoutParams(dp(c, 52), dp(c, 52)))
                addView(text(c, label, 15f, R.color.wake_muted).apply { gravity = Gravity.CENTER }, lp(c, 2))
                addView(text(c, com.example.myapplicationproject.wake.Nine.fix(time), 20f).apply { gravity = Gravity.CENTER; includeFontPadding = false }, lp(c, 1))
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(c, dips[i % dips.size]) })
        }
        contentDescription = stops.joinToString("，") { "${it.second} ${it.third}" }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    /** 大大的時間，點了可以改 */
    fun clock(c: Context, icon: Int, time: CharSequence, label: CharSequence, click: () -> Unit): LinearLayout = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = ContextCompat.getDrawable(c, R.drawable.btn_secondary)
        setPadding(dp(c, 14), dp(c, 8), dp(c, 18), dp(c, 12))
        minimumHeight = dp(c, 84); isClickable = true; isFocusable = true
        contentDescription = "$time $label，點一下修改"
        val tight = narrow(c)
        dp(c, if (tight) 48 else 58).let { addView(icon(c, icon), LinearLayout.LayoutParams(it, it)) }
        addView(text(c, com.example.myapplicationproject.wake.Nine.fix(time), if (tight) 36f else 38f).apply { includeFontPadding = false; oneLine = true }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, if (tight) 8 else 12) })
        // 時間旁邊上下兩行：哪一天、可以修改
        addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(c, label, 18f), lp(c))
            addView(text(c, "點一下修改", 15f, R.color.wake_muted).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, lp(c, 1))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(c, if (tight) 12 else 18) })
        setOnClickListener { bounce(it); click() }
    }

    /** 拉桿。change 的第二個值：手指放開了沒有 */
    fun seek(c: Context, label: CharSequence, value: Int, max: Int, change: (Int, Boolean) -> Unit): SeekBar = SeekBar(c, null, 0, R.style.WakeSeek).apply {
        this.max = max; progress = value; contentDescription = label
        setPadding(dp(c, 18), dp(c, 6), dp(c, 18), dp(c, 6))
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) { if (fromUser) change(progress, false) }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = change(bar.progress, true)
        })
    }

    /** 放一個輸入框的對話框 */
    fun dialog(c: Context, title: CharSequence, content: View, ok: String = "好", other: Pair<String, () -> Unit>? = null, done: () -> Unit) {
        Ask(c).setTitle(title).setView(room(c, content)).setNegativeButton("取消", null).setPositiveButton(ok) { _, _ -> done() }
            .apply { other?.let { (name, act) -> setNeutralButton(name) { _, _ -> act() } } }.show()
    }

    /** 視窗裡的內容：留邊，字放大放不下時可以捲 */
    private fun room(c: Context, content: View) = ScrollView(c).apply {
        addView(FrameLayout(c).apply { setPadding(dp(c, 22), dp(c, 12), dp(c, 22), dp(c, 4)); addView(content) })
    }

    /** 幾個選項挑一個：一個選項一顆按鈕，點了視窗就關 */
    fun choose(c: Context, title: CharSequence, options: List<String>, done: (Int) -> Unit) {
        var window: AlertDialog? = null
        val list = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            options.forEachIndexed { i, label -> addView(button(c, label, R.style.WakeSecondary) { window?.dismiss(); done(i) }, lp(c, if (i == 0) 0 else 10)) }
        }
        window = Ask(c).setTitle(title).setView(room(c, list)).setNegativeButton("取消", null).show()
    }

    /** 一位朋友一列，點了打勾，可以選好幾位 */
    fun person(c: Context, name: String, detail: String, index: Int, click: (Boolean) -> Unit): LinearLayout = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = ContextCompat.getDrawable(c, R.drawable.bg_tile)
        setPadding(dp(c, 14), dp(c, 10), dp(c, 34), dp(c, 14))
        isClickable = true; isFocusable = true
        addView(avatar(c, name, index), LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)))
        addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(c, name, 19f)); addView(text(c, detail, 15f, R.color.wake_muted))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(c, 12) })
        for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val label = "$name，$detail"
        mark(this, label, false); tint(this, index)
        setOnClickListener { val on = !isSelected; mark(this, label, on); bounce(it); click(on) }
    }

    /** 選時間：兩個上下滑的數字輪，點數字也能直接打。字大，剛睡醒也不容易選錯 */
    fun time(c: Context, title: CharSequence, hour: Int, minute: Int, done: (Int, Int) -> Unit) {
        fun wheel(max: Int, start: Int, name: String) = NumberPicker(ContextThemeWrapper(c, R.style.WakeWheel)).apply {
            minValue = 0; maxValue = max
            displayedValues = Array(max + 1) { "%02d".format(it) }
            value = start; wrapSelectorWheel = true; contentDescription = name
            for (i in 0 until childCount) (getChildAt(i) as? EditText)?.setRawInputType(InputType.TYPE_CLASS_NUMBER) // 直接打字時跳出數字鍵盤
            if (Build.VERSION.SDK_INT >= 29) { textSize = 36f * resources.displayMetrics.scaledDensity; textColor = color(c, R.color.wake_ink) }
        }
        val h = wheel(23, hour, "幾點")
        val m = wheel(59, minute, "幾分")
        val row = LinearLayout(c).apply {
            gravity = Gravity.CENTER
            addView(h, LinearLayout.LayoutParams(dp(c, 108), dp(c, 210)))
            addView(text(c, ":", 38f).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(c, 8); marginEnd = dp(c, 8) })
            addView(m, LinearLayout.LayoutParams(dp(c, 108), dp(c, 210)))
        }
        // 用鍵盤打到一半就按「好」：先讓輪子收下打的數字
        dialog(c, title, row) { h.clearFocus(); m.clearFocus(); done(h.value, m.value) }
    }

    /** 選日期：一個月一頁的月曆。過去的日子不能選，最遠一年後 */
    fun date(c: Context, title: CharSequence, at: Long, done: (Calendar) -> Unit) {
        fun day(x: Calendar) = x.get(Calendar.YEAR) * 400 + x.get(Calendar.DAY_OF_YEAR)
        fun month(x: Calendar) = x.get(Calendar.YEAR) * 12 + x.get(Calendar.MONTH)
        val today = Calendar.getInstance()
        val last = Calendar.getInstance().apply { add(Calendar.YEAR, 1) }
        val picked = Calendar.getInstance().apply { timeInMillis = at }
        val page = Calendar.getInstance().apply { timeInMillis = at; set(Calendar.DAY_OF_MONTH, 1) }
        val name = text(c, "", 20f).apply {
            gravity = Gravity.CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            // 字放很大時「2026 年 12 月」也要留在同一行
            maxLines = 1; setLineSpacing(0f, 1f)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 14, 20, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        val grid = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun turn(sign: String, word: String) = text(c, sign, 30f).apply { gravity = Gravity.CENTER; includeFontPadding = false; contentDescription = word; isFocusable = true }
        val before = turn("‹", "上個月")
        val after = turn("›", "下個月")
        fun draw() {
            name.text = "${page.get(Calendar.YEAR)} 年 ${page.get(Calendar.MONTH) + 1} 月"
            for ((v, can, by) in listOf(Triple(before, month(page) > month(today), -1), Triple(after, month(page) < month(last), 1))) {
                v.alpha = if (can) 1f else 0.25f
                v.setOnClickListener(if (can) View.OnClickListener { page.add(Calendar.MONTH, by); draw() } else null); v.isClickable = can
            }
            grid.removeAllViews()
            grid.addView(LinearLayout(c).apply { "日一二三四五六".forEach { addView(text(c, "$it", 14f, R.color.wake_muted).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, dp(c, 30), 1f)) } })
            val skip = page.get(Calendar.DAY_OF_WEEK) - 1
            val count = page.getActualMaximum(Calendar.DAY_OF_MONTH)
            repeat(6) { week -> // 固定六列，換月份時視窗才不會忽大忽小
                grid.addView(LinearLayout(c).apply {
                    repeat(7) { i ->
                        val n = week * 7 + i - skip + 1
                        val one = (page.clone() as Calendar).apply { if (n in 1..count) set(Calendar.DAY_OF_MONTH, n) }
                        val can = n in 1..count && day(one) >= day(today) && day(one) <= day(last)
                        addView(if (n !in 1..count) Space(c) else text(c, "$n", 18f, if (day(one) == day(picked)) R.color.wake_on_primary else if (can) R.color.wake_ink else R.color.wake_muted, bold = day(one) == day(today) || day(one) == day(picked)).apply {
                            gravity = Gravity.CENTER; alpha = if (can) 1f else 0.4f
                            isSelected = day(one) == day(picked)
                            if (isSelected) background = ContextCompat.getDrawable(c, R.drawable.day_chip)
                            contentDescription = "${page.get(Calendar.MONTH) + 1} 月 $n 日，週${"日一二三四五六"[i]}" + (if (day(one) == day(today)) "，今天" else "") + if (isSelected) "，已選" else ""
                            if (can) setOnClickListener { picked.set(one.get(Calendar.YEAR), one.get(Calendar.MONTH), n); draw() }
                        }, LinearLayout.LayoutParams(0, dp(c, 44), 1f))
                    }
                })
            }
        }
        draw()
        dialog(c, title, LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(before, LinearLayout.LayoutParams(dp(c, 48), dp(c, 48))); addView(name, LinearLayout.LayoutParams(0, dp(c, 48), 1f)); addView(after, LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)))
            }, lp(c))
            addView(grid, lp(c, 2))
        }) { done(picked) }
    }

    /** 朋友的頭像：手畫的圓裡放名字第一個字 */
    fun avatar(c: Context, name: String, index: Int, size: Int = 52): TextView = text(c, name.trim().let { if (it.isEmpty()) "?" else it.substring(0, it.offsetByCodePoints(0, 1)) }, size * 0.44f).apply {
        gravity = Gravity.CENTER; includeFontPadding = false
        background = ContextCompat.getDrawable(c, listOf(R.drawable.face_mint, R.drawable.face_peach, R.drawable.face_lilac, R.drawable.face_butter)[Math.floorMod(index, 4)])
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(c, size), dp(c, size))
    }

    /** 點了選項，整頁常常會重畫，原本那一格就不見了：記住剛剛點的是誰，重畫出來的同一格接著彈 */
    private var tapped = ""
    private var tappedAt = 0L
    private fun tap(v: View, name: String) { tapped = name; tappedAt = SystemClock.uptimeMillis(); bounce(v) }
    private fun again(v: View, name: String) { if (name == tapped && SystemClock.uptimeMillis() - tappedAt < 300) v.post { bounce(v) } }

    /** 點下去輕輕彈一下；系統動畫關閉時不彈 */
    fun bounce(v: View) {
        if (!Motion.on(v.context)) return
        v.animate().cancel(); v.scaleX = 0.94f; v.scaleY = 0.94f
        v.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(3f)).setDuration(260).start()
    }

    /** 字很大時把一排按鈕改成上下排 */
    fun stackIfBig(row: LinearLayout, gap: Int = 8) {
        if (!bigText(row.context) || row.orientation == LinearLayout.VERTICAL) return
        row.orientation = LinearLayout.VERTICAL
        for (i in 0 until row.childCount) row.getChildAt(i).let { child ->
            child.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i > 0) topMargin = dp(row.context, gap) }
        }
    }
}

/** App 裡每一個跳出來的視窗都用這個開。頁面一換（人點了通知、鬧鐘響了）就收掉，不能蓋住新的那一頁，像是鬧鐘的題目和緊急停止（人可能開著視窗就睡著了） */
class Ask(c: Context) : AlertDialog.Builder(c) {
    override fun create(): AlertDialog = super.create().also { opened.add(it) }
    companion object {
        private val opened: MutableSet<AlertDialog> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())
        /** 不能先 toList()：它先數有幾個、再去拿，中間剛好有一個被系統回收就會閃退，而且正好是鬧鐘要響的時候 */
        fun closeAll() { opened.filter { it.isShowing }.forEach { it.cancel() } }
    }
}

/** 提問視窗裡的說明：和貓說的話用同一套斷行 */
internal fun AlertDialog.Builder.say(words: String): AlertDialog.Builder = setMessage(Paper.flow(words))
