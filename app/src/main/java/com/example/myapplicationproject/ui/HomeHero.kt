package com.example.myapplicationproject.ui

import android.content.Context
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.example.myapplicationproject.R
import com.example.myapplicationproject.pet.CatView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 首頁的主角：左邊是坐在小木筏上的貓，右邊是牠說的話。第一個子元件是貓，第二個是對話框。
 * 牠的尾巴捲一圈以後從木筏左邊往下，交給下面的時間線（[FlowRow]）接著畫，看起來是牠牽著時間走。
 * 字放很大或螢幕很窄時，對話框移到貓下面，尾巴改從左邊的空白往下走。
 */
class HomeHero @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : ViewGroup(c, a) {
    private val d = resources.displayMetrics.density
    private var stacked = false
    /** 貓的原點在哪裡：身體中間、木筏上面 */
    private var catX = 0f
    private var catY = 0f
    /** 對話框的上緣 */
    private var sayY = 0

    /** 對話框移到貓下面了：尾巴是貼著左邊直直走下來的 */
    val upright get() = stacked

    /** 接著尾巴往下畫的那一列；位置變了要通知它 */
    var follower: View? = null

    private val cat get() = getChildAt(0) as CatView

    /** 樣張是 360 寬畫的：跟著螢幕寬度放大，平板或橫放時不無限放大 */
    private fun unit(w: Int) = min(w / 360f, 1.35f * d)
    /** 螢幕矮：貓縮小一點、對話框變扁，「叫起床」才不用捲就看得到 */
    private val short = Paper.short(c)
    private val sayLeft = if (short) 158f else 173f
    private val sayWide = if (short) 192f else 175f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val say = getChildAt(1)
        val unit = unit(w)
        val left = (w - 360 * unit) / 2
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        stacked = resources.configuration.fontScale > 1.3f || w < 300 * d
        if (stacked) {
            // 小螢幕又放大字：貓和對話框都收一點，下面的時間和「叫起床」才近
            val tight = resources.configuration.screenHeightDp < 700
            cat.unit = unit / 3 * (if (tight) 0.8f else 0.96f)
            say.setPadding((20 * d).toInt(), ((if (tight) 20 else 30) * d).toInt(), (20 * d).toInt(), ((if (tight) 12 else 18) * d).toInt())
            say.measure(MeasureSpec.makeMeasureSpec(min(w - (36 * d).toInt(), (460 * d).toInt()), MeasureSpec.EXACTLY), free)
            catX = (w - say.measuredWidth) / 2 + 262 * cat.unit
            // 睡著時頭上的 z 比尾巴那一圈還高，要留位置，不然會疊到上面的日期
            catY = max(LOOP * cat.unit, cat.originY)
            sayY = (catY + (RAFT + 6) * cat.unit).toInt()
            // 尾巴從木筏左邊往下，貼著左邊的空白走到對話框下面
            cat.stream = floatArrayOf((GUTTER * d - catX) / cat.unit, RAFT + 40)
            cat.measure(free, free)
            setMeasuredDimension(w, sayY + say.measuredHeight + (6 * d).toInt())
            return
        }
        cat.unit = unit / 3 * (if (short) 0.9f else 1f)
        cat.stream = NEXT
        cat.measure(free, free)
        ((if (short) 10 else 16) * d).toInt().let { say.setPadding((28 * d).toInt(), it, (16 * d).toInt(), it) }
        findViewById<TextView>(R.id.homeSayTime)?.let { t -> ((if (short) 56 else 70) * d).toInt().let { if (t.layoutParams.height != it) t.layoutParams.height = it } }
        fit((sayWide * unit).toInt() - say.paddingLeft - say.paddingRight)
        say.measure(MeasureSpec.makeMeasureSpec((sayWide * unit).toInt(), MeasureSpec.EXACTLY), free)
        // 木筏的底和對話框的底差不多齊；對話框很矮時往下移，尾巴那一圈才不會頂到上面
        catX = left + (if (short) 101f else 110f) * unit
        catY = max(LOOP * cat.unit, say.measuredHeight + 3 * unit - RAFT * cat.unit)
        sayY = max(0, (catY + RAFT * cat.unit - 3 * unit).toInt() - say.measuredHeight)
        setMeasuredDimension(w, (catY + (RAFT + 16) * cat.unit).toInt())
    }

    /** 「Momo 叫你起床」放不下一行時，字縮小一點，不要只有一個字掉到下一行 */
    private fun fit(width: Int) {
        val line = findViewById<TextView>(R.id.homeSayBig) ?: return
        val scale = resources.displayMetrics.scaledDensity
        val paint = TextPaint(line.paint)
        val rows = line.text.split('\n')
        val size = (23 downTo 18).firstOrNull { sp -> paint.textSize = sp * scale; rows.all { paint.measureText(it) <= width } } ?: 21
        if (abs(line.textSize - size * scale) > 0.5f) line.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * scale)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val say = getChildAt(1)
        val x = (catX - cat.originX).toInt()
        val y = (catY - cat.originY).toInt()
        cat.layout(x, y, x + cat.measuredWidth, y + cat.measuredHeight)
        val sx = if (stacked) (w - say.measuredWidth) / 2 else ((w - 360 * unit(w)) / 2 + sayLeft * unit(w)).toInt()
        say.layout(sx, sayY, sx + say.measuredWidth, sayY + say.measuredHeight)
        // 對話框的尖角指著牠的頭
        (say.background as? InkFrame)?.let { f ->
            f.tail = if (stacked) InkFrame.Tail.UP else InkFrame.Tail.LEFT
            f.tailAt = if (stacked) ((catX + 53 * cat.unit - sx) / say.measuredWidth).coerceIn(0.2f, 0.8f)
                else ((catY - 106 * cat.unit - sayY) / say.measuredHeight).coerceIn(0.32f, 0.66f)
            f.redo()
        }
        follower?.invalidate()
    }

    /** 尾巴交給時間線的地方：前一點、交接點，和之後要經過的幾點（這個 View 自己的座標） */
    fun stream(): FloatArray {
        val u = cat.unit
        val out = ArrayList<Float>()
        fun add(x: Float, y: Float) { out.add(x); out.add(y) }
        for ((x, y) in listOf(HAND_OVER[0] to HAND_OVER[1], HAND_OVER[2] to HAND_OVER[3])) add(catX + x * u, catY + y * u)
        val next = cat.stream ?: NEXT
        add(catX + next[0] * u, catY + next[1] * u)
        if (stacked) {
            // 每 24dp 左右一點：點的間隔差太多，轉彎的地方會折一下
            val tall = getChildAt(1).measuredHeight - 8 * d
            val n = max(3, (tall / (24 * d)).toInt())
            for (i in 1..n) (i / n.toFloat()).let { add((GUTTER + 3 * it) * d, sayY + tall * it) }
        }
        return out.toFloatArray()
    }

    /** 尾巴的線有多粗（像素） */
    val tailWide get() = 4.2f * cat.unit

    override fun generateDefaultLayoutParams(): LayoutParams = LayoutParams(-2, -2)
    override fun shouldDelayChildPressedState() = false

    private companion object {
        // 都是 tools/draw/pet.py 的單位
        /** 尾巴那一圈最高點，和木筏的底，離原點多遠 */
        const val LOOP = 188f
        const val RAFT = 124f
        /** 尾巴最後兩點，和再下去的一點（pet.py 的 LOOP 最後三點） */
        val HAND_OVER = floatArrayOf(-255f, 20f, -251f, 80f)
        val NEXT = floatArrayOf(-237f, 142f)
        /** 字放很大時，尾巴離螢幕左邊幾 dp */
        const val GUTTER = 9f
    }
}
