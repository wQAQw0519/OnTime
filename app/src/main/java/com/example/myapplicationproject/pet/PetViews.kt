package com.example.myapplicationproject.pet

import android.content.Context
import android.graphics.text.LineBreaker
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.myapplicationproject.R
import com.example.myapplicationproject.ui.InkFrame
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.Words
import com.example.myapplicationproject.wake.Nine

/** 其他頁面要讓小寵物說一句話時用：左邊是牠，右邊是對話框。 */
object PetViews {
    /** [tell] 最下面那行小字的記號：倒數要更新時用它找 */
    const val NOTE = "pet-note"

    /** 對話框：有尾巴、線條會變色 */
    fun bubble(c: Context, tail: InkFrame.Tail = InkFrame.Tail.LEFT) =
        InkFrame.of(c, InkFrame.Kind.SPEECH, R.color.wake_button, R.color.ink_rose, R.color.ink_gold, R.color.ink_blue) {
            this.tail = tail; radius = Paper.dp(c, 26).toFloat(); lineWidth = 1.5f * c.resources.displayMetrics.density; hatch = 0f
        }

    /** 牠自己。[head] 是頭有幾 dp 寬 */
    fun face(c: Context, pose: PetPose, head: Int) = CatView(c).apply {
        this.pose = pose; unit = Paper.dp(c, head) / CatView.HEAD; contentDescription = Paper.air(PetStore(c).name + pose.word)
    }

    /** 牠說一句話 */
    fun say(c: Context, pose: PetPose, words: String, head: Int = 52): LinearLayout =
        with(c, pose, head) { addView(Paper.text(c, words, 16f)) }

    /** 牠問一件事：問題大一點，下面一行小字說明 */
    fun ask(c: Context, pose: PetPose, question: String, hint: String = "", head: Int = 55): LinearLayout = with(c, pose, head) {
        addView(Paper.text(c, question, 21f, bold = true))
        if (hint.isNotEmpty()) addView(Paper.text(c, hint, 15f, R.color.wake_muted), Paper.lp(c, 3))
    }

    /** 牠說一個時間：對話框裡時間最大，和首頁同一個樣子 */
    fun tell(c: Context, pose: PetPose, top: String, time: String, below: String, note: String = "", head: Int = 58): LinearLayout = with(c, pose, head) {
        gravity = Gravity.CENTER_HORIZONTAL
        fun line(value: CharSequence, size: Float, tint: Int = R.color.wake_ink, bold: Boolean = false, top: Int = 0) =
            addView(Paper.text(c, value, size, tint, bold = bold).apply { gravity = Gravity.CENTER }, Paper.lp(c, top))
        line(top, 16f)
        line(Nine.fix(time), 50f)
        (getChildAt(childCount - 1) as Words).apply { includeFontPadding = false; oneLine = true }
        addView(android.view.View(c).apply { background = ContextCompat.getDrawable(c, R.drawable.underline) }, LinearLayout.LayoutParams(-1, Paper.dp(c, 9)).apply { topMargin = Paper.dp(c, 2); marginStart = Paper.dp(c, 8); marginEnd = Paper.dp(c, 8) })
        line(below, 20f, bold = true, top = 5)
        if (note.isNotEmpty()) { line(note, 14f, R.color.wake_muted, top = 3); getChildAt(childCount - 1).tag = NOTE }
    }.apply { contentDescription = listOf(top, time, below, note).filter { it.isNotEmpty() }.joinToString("，") }

    /** 左邊是牠，右邊是對話框；字放很大時上下排 */
    private fun with(c: Context, pose: PetPose, head: Int, fill: LinearLayout.() -> Unit): LinearLayout = LinearLayout(c).apply {
        val big = Paper.bigText(c)
        orientation = if (big) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = if (big) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
        addView(face(c, pose, head), LinearLayout.LayoutParams(-2, -2))
        addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = bubble(c, if (big) InkFrame.Tail.UP else InkFrame.Tail.LEFT)
            if (big) setPadding(Paper.dp(c, 18), Paper.dp(c, 28), Paper.dp(c, 18), Paper.dp(c, 16)) else setPadding(Paper.dp(c, 30), Paper.dp(c, 16), Paper.dp(c, 18), Paper.dp(c, 16))
            fill()
            // 對話框很窄：讓每一行差不多長，不會中間一行只有「例如」兩個字
            for (i in 0 until childCount) (getChildAt(i) as? TextView)?.breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED
        }, if (big) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Paper.dp(c, -4) })
    }

    /** 依現在幾點決定平常的樣子 */
    fun poseNow(): PetPose = PetRules.pose(PetScene(hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)))
}
