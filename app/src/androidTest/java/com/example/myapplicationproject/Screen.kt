package com.example.myapplicationproject

import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.test.espresso.matcher.BoundedMatcher
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.ui.InkFrame
import com.example.myapplicationproject.ui.Paper
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.junit.Assert.fail
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** Espresso 找字用：和 withText 一樣要整句相同，但字裡夾的隱形不換行記號不算 */
internal fun says(words: String): Matcher<View> = object : BoundedMatcher<View, TextView>(TextView::class.java) {
    override fun describeTo(d: Description) { d.appendText("寫著「$words」") }
    override fun matchesSafely(v: TextView) = v.text.toString().replace("\u2060", "") == words
}

/** 測試用的眼睛和手：照畫面上寫的字找東西、按下去（包含跳出來的視窗）。字裡夾的隱形不換行記號不算。 */
internal class Screen(start: Intent = plain()) : AutoCloseable {
    companion object {
        private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
        private fun plain() = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    private val i = InstrumentationRegistry.getInstrumentation()
    val activity: MainActivity
    /** 跳出來一下就不見的短句子（Toast）不在 App 的畫面裡，要跟系統要 */
    private val toasts = CopyOnWriteArrayList<String>()

    init {
        TestPhone.allow()
        i.uiAutomation.setOnAccessibilityEventListener { e -> if (e.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) toasts += clean(e.text.joinToString("")) }
        // 每次都從頭開：上一個測試打開的手機設定頁可能還蓋在上面，不清掉的話系統只會把那一頁叫出來，等 45 秒也等不到 App
        activity = i.startActivitySync(start.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        i.waitForIdleSync()
    }

    private fun clean(s: CharSequence?) = s?.toString().orEmpty().replace("\u2060", "").replace('\u00A0', ' ')
    private fun walk(v: View, seen: (View) -> Boolean): View? {
        if (!v.isShown) return null
        if (v is ViewGroup) for (k in 0 until v.childCount) walk(v.getChildAt(k), seen)?.let { return it }
        return if (seen(v)) v else null
    }
    /** 最上面的視窗先看 */
    private fun find(seen: (View) -> Boolean): View? = WindowInspector.getGlobalWindowViews().asReversed().firstNotNullOfOrNull { walk(it, seen) }
    fun <T> onMain(block: () -> T): T { if (Looper.myLooper() == Looper.getMainLooper()) return block(); var r: Result<T>? = null; i.runOnMainSync { r = runCatching(block) }; return r!!.getOrThrow() }

    fun open(f: Fragment) { onMain { activity.openDetailFragment(f) }; i.waitForIdleSync() }

    /** 名字第一個字的那顆頭像塗什麼顏色 */
    fun face(letter: String) = onMain { ((find { it is TextView && clean(it.text) == letter && it.background is InkFrame } ?: error("沒有「$letter」的頭像")).background as InkFrame).fill }

    fun shows(words: String) = onMain { find { it is TextView && words in clean(it.text) } != null }
    fun until(what: String, timeout: Long = 10_000, done: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < end) { if (done()) return; Thread.sleep(80) }
        fail("等不到：$what。畫面上有：" + onMain { val all = ArrayList<String>(); find { v -> if (v is TextView && v.text.isNotEmpty()) all.add(clean(v.text)); false }; all }.joinToString("｜").take(900))
    }
    /** 一閃而過的畫面：從現在起每一格都看一次，看到過就算。模擬器忙的時候，按下去要等整段動畫播完才輪到測試看，會錯過 */
    fun glimpse(seen: () -> Boolean) = AtomicBoolean().also { hit ->
        val each = Handler(Looper.getMainLooper())
        each.post(object : Runnable { override fun run() { if (seen()) hit.set(true) else if (!activity.isDestroyed) each.postDelayed(this, 16) } })
    }
    fun waitFor(words: String) = until("「$words」") { shows(words) }
    /** 等它跳出這句短訊息；講過的就忘掉，下一次要重新講 */
    fun told(words: String) { until("跳出「$words」，只有 $toasts") { toasts.any { words in it } }; toasts.clear() }

    private fun target(words: String): View? = find { it is TextView && it !is EditText && clean(it.text) == words } ?: find { clean(it.contentDescription).startsWith(words) }
        ?: find { it is TextView && it !is EditText && clean(it.text).startsWith(words) }
    /** 按下寫著這些字的東西（字本身不能按，就按包著它的那一塊） */
    fun tap(words: String) {
        until("可以按的「$words」") { onMain { target(words) != null } }
        onMain { press(words) }
        i.waitForIdleSync(); Thread.sleep(150)
    }
    private fun press(words: String) {
        var v: View? = target(words)
        while (v != null && !v.isClickable) v = v.parent as? View
        requireNotNull(v) { "「$words」不能按" }.also { check(it.isEnabled) { "「$words」現在不能按" } }.performClick()
    }
    /** 按下去馬上又按另一個，中間完全不等 */
    fun tapBoth(first: String, then: String) { onMain { press(first); press(then) }; i.waitForIdleSync() }
    /** 按住不放 */
    fun hold(words: String) { onMain { check(requireNotNull(target(words)) { "看不到「$words」" }.performLongClick()) { "「$words」按住沒有反應" } }; i.waitForIdleSync() }
    /** 不用自己往下捲就整個看得到 */
    fun inView(words: String) = onMain { target(words)?.let { v -> Rect().let { v.getGlobalVisibleRect(it) && it.height() == v.height && it.width() == v.width } } == true }
    fun enabled(words: String) = onMain { target(words)?.isEnabled == true }
    /** 在這個東西的正中間點一下（地圖這種自己認手勢的要這樣點） */
    fun touch(id: Int) {
        val at = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN to at, MotionEvent.ACTION_UP to at + 40).forEach { (action, time) ->
            onMain { val v = activity.findViewById<View>(id); MotionEvent.obtain(at, time, action, v.width / 2f, v.height / 2f, 0).let { v.dispatchTouchEvent(it); it.recycle() } }
        }
    }

    /** 用手指點一下輸入框，再用鍵盤打字：點了沒有游標就打不進去，和真的在用一樣 */
    fun type(hint: String, words: String) {
        fun field() = find { it is EditText && clean(it.hint).startsWith(hint) } as EditText?
        until("輸入框「$hint」") { onMain { field() != null } }
        // 還在畫面外就先捲過去，和真的在用一樣（多捲一點，不要剛好壓在邊上）
        onMain { field()!!.let { it.requestRectangleOnScreen(Rect(0, 0, it.width, it.height * 2), true) } }; i.waitForIdleSync()
        val (x, y) = onMain { val v = field()!!; v.setText(""); IntArray(2).also(v::getLocationOnScreen).let { it[0] + v.width / 2f to it[1] + v.height / 2f } }
        fun finger() {
            val at = SystemClock.uptimeMillis()
            for ((action, time) in listOf(MotionEvent.ACTION_DOWN to at, MotionEvent.ACTION_UP to at + 60)) MotionEvent.obtain(at, time, action, x, y, 0).let { i.sendPointerSync(it); it.recycle() }
        }
        // 響鈴的通知橫幅還蓋著、或正在收起來的那一瞬間，點擊歸它（系統會丟出例外，每一版 Android 丟的不一樣）：和真的在用一樣，再點一次
        for (n in 1..8) try { finger(); break } catch (e: RuntimeException) { if (n == 8 || e !is IllegalArgumentException && e !is SecurityException) throw e; Thread.sleep(500) }
        until("「$hint」裡出現游標", 3_000) { onMain { field()?.isFocused == true } }
        i.sendStringSync(words)
        until("打出「$words」", 3_000) { onMain { clean(field()?.text) == words } }
    }

    /** 畫面上（連同還沒捲到的地方）看不完整的句子：變成「…」、被切掉，或一個詞硬是拆成兩行 */
    fun broken(): List<String> = onMain { val all = ArrayList<String>(); find { v ->
        if (v is TextView) flaw(v)?.let { all += "$it：${clean(v.text).ifEmpty { clean(v.hint) }.take(40)}" }
        if ('\u2060' in (v.contentDescription ?: "")) all += "讀螢幕的說明夾了看不見的字：${clean(v.contentDescription).take(40)}"
        false
    }; all }
    private fun flaw(v: TextView): String? {
        val lines = v.layout ?: return null
        val wide = v.width - v.compoundPaddingLeft - v.compoundPaddingRight + 1
        val s = v.text
        if ('\u2060' in (v.createAccessibilityNodeInfo().text ?: "")) return "讀螢幕會拿到看不見的字"
        if (s.isEmpty()) return if (v.hint != null && v.maxLines == 1 && v.paint.measureText(v.hint.toString()) > wide) "提示被切掉" else null
        val plain = Paper.spoken(s)
        // held[i]：第 i 個字和前一個字是同一個詞
        val held = BooleanArray(plain.length).also { h -> var i = 0; Paper.phrase(plain).forEach { if (it != '\u2060') i++ else h[i] = true } }
        var wrapped = false
        for (n in 0 until lines.lineCount) {
            if (lines.getEllipsisCount(n) > 0) return "變成「…」"
            if (lines.getLineMax(n) > wide) return "超出右邊"
            val at = lines.getLineStart(n)
            if (n == 0 || s[at - 1] == '\n' || v is EditText) continue
            wrapped = true
            val here = Paper.spoken(s.subSequence(0, at)).length
            var from = here; while (held[from]) from--
            var to = here; while (to < held.size && held[to]) to++
            // 一個詞比一行還長就沒辦法，其他的都不能拆開
            if (s[at - 1] == '\u2060' || s[at] == '\u2060' || from < here && v.paint.measureText(plain, from, to) <= wide) return "「${plain.substring(maxOf(0, here - 5), here)}／${plain.substring(here, minOf(plain.length, here + 5))}」被拆開"
        }
        val last = lines.lineCount - 1
        val ink = Rect().also { v.paint.getTextBounds(s.toString(), lines.getLineStart(last), lines.getLineEnd(last), it) }
        if (v.extendedPaddingTop + lines.getLineBaseline(last) + ink.bottom > v.height + 1) return "下面被切掉"
        return if (wrapped && '\u2060' !in s && '\u2060' in Paper.flow(plain)) "沒有照詞換行" else null
    }

    override fun close() { i.uiAutomation.setOnAccessibilityEventListener(null); onMain { activity.closeDetailFragment(); activity.finish() }; i.waitForIdleSync() }
}
