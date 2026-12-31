package com.example.myapplicationproject.ui

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.myapplicationproject.R
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 像水流的時間線：貓的尾巴一路往下，旁邊慢慢多出幾條線，一起穿過每一站的圖標，再流出右邊。
 * 每個子元件是一站，裡面第一個元件是圖標。線從 [source] 的木筏旁邊開始；沒有貓的頁面就從左邊流進來。
 * 線會畫到自己外面（到上一層的左右邊緣），所以上一層不能裁切。
 */
class FlowRow @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : LinearLayout(c, a) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val warm = Path()
    private val cool = Path()
    private var warmShader: Shader? = null
    private var coolShader: Shader? = null
    /** 這次的線是照哪些點畫的；位置變了才重畫 */
    private var built = FloatArray(0)

    /** 尾巴從哪裡接過來 */
    var source: HomeHero? = null
        set(value) { field = value; value?.follower = this; invalidate() }

    init { setWillNotDraw(false); isBaselineAligned = false }

    /** 每一站圖標的中心 */
    private fun stops() = (0 until childCount).mapNotNull { i ->
        val stop = getChildAt(i) as? LinearLayout ?: return@mapNotNull null
        val icon = stop.getChildAt(0) ?: return@mapNotNull null
        floatArrayOf(stop.left + icon.left + icon.width / 2f, stop.top + icon.top + icon.height / 2f)
    }

    /** 上一層的右邊緣（自己的座標）：線要一路流到畫面外面 */
    private fun room() = ((parent as? android.view.View)?.width ?: (left + width)) - left.toFloat()

    /** 整條線要經過的點：尾巴前一點、交接的地方、彎過木筏下面、每一站、流出右邊 */
    private fun route(stops: List<FloatArray>): FloatArray {
        val first = stops.first()
        val out = ArrayList<Float>()
        fun add(x: Float, y: Float) { out.add(x); out.add(y) }
        val from = source?.takeIf { it.width > 0 }
        if (from != null) {
            val p = from.stream()
            for (i in 0 until p.size / 2) add(p[i * 2] + from.left - left, p[i * 2 + 1] + from.top - top)
            // 從最後一點彎到第一站：形狀和樣張一樣，照距離拉長或縮短
            val x0 = out[out.size - 2]
            val y0 = out[out.size - 1]
            val bend = if (from.upright) ROUND else BEND
            for (i in 0 until bend.size / 2) add(x0 + (first[0] - x0) * bend[i * 2], y0 + (first[1] - y0) * bend[i * 2 + 1])
        } else { add(-left - 14 * d, first[1] - 12 * d); add((first[0] - left) / 2 - 7 * d, first[1] - 9 * d) }
        stops.forEachIndexed { i, s ->
            add(s[0], s[1])
            val n = stops.getOrNull(i + 1) ?: return@forEachIndexed
            add((s[0] + n[0]) / 2, (s[1] + n[1]) / 2 + (if (i % 2 == 0) 5 else -5) * d)
        }
        add(room() + 14 * d, stops.last()[1] + 12 * d)
        return out.toFloatArray()
    }

    private fun build(points: FloatArray, first: FloatArray) {
        built = points
        warm.rewind(); cool.rewind()
        val pen = InkPen(width / 3 + 5)
        // 第一段（到交接點為止）是貓那邊畫的，這裡只留最後一小截疊著，接的地方才不會斷
        val step = 3 * d
        val lead = if (source != null) 1 else 0
        val whole = pen.spline(points, false)
        val line = pen.even(whole.copyOfRange(max(0, lead * SEG - 1) * 2, whole.size), false, step)
        val n = line.size / 2
        val far = FloatArray(n)
        for (i in 1 until n) far[i] = far[i - 1] + hypot(line[i * 2] - line[i * 2 - 2], line[i * 2 + 1] - line[i * 2 - 1])
        // 走到第一站有多長
        val turn = (0 until n).minByOrNull { hypot(line[it * 2] - first[0], line[it * 2 + 1] - first[1]) } ?: 0
        val bend = max(1f, far[turn])
        val all = max(1f, far[n - 1])
        val w = room()
        val colours = intArrayOf(R.color.ink_violet, R.color.ink_blue, R.color.ink_teal, R.color.ink_mint, R.color.ink_gold, R.color.ink_coral).map { ContextCompat.getColor(context, it) }.toIntArray()
        warmShader = pencil(LinearGradient(line[0], 0f, w, 0f, colours, null, Shader.TileMode.CLAMP))
        coolShader = pencil(LinearGradient(line[0], 0f, w, 0f, colours.copyOfRange(1, colours.size), floatArrayOf(0.12f, 0.36f, 0.56f, 0.78f, 1f), Shader.TileMode.CLAMP))
        for (i in 0 until 6) {
            // 第一條就是尾巴那一條，其他的一條一條從旁邊長出來
            val side = SIDE[i]
            val begin = if (source == null) 0f else bend * START[i]
            val at = (0 until n).firstOrNull { far[it] >= begin } ?: 0
            val ph = pen.pick(0f, 6.28f)
            val p = FloatArray((n - at) * 2)
            for (j in at until n) {
                val a = max(0, j - 1); val b = min(n - 1, j + 1)
                var dx = line[b * 2] - line[a * 2]; var dy = line[b * 2 + 1] - line[a * 2 + 1]
                val m = max(1e-3f, hypot(dx, dy)); dx /= m; dy /= m
                val t = far[j] / all
                val grown = when {
                    source == null -> 1f
                    i == 0 -> ((far[j] - bend * 0.35f) / (bend * 0.5f)).coerceIn(0f, 1f)
                    else -> ((far[j] - begin) / (bend * 0.45f)).coerceIn(0f, 1f)
                }
                val swell = 0.5f + 0.9f * sin(PI * t.coerceIn(0f, 1f)).toFloat().coerceAtLeast(0f).pow(0.5f)
                val o = (side * 2.3f * d * swell + 1.7f * d * (sin(5 * t * 3 + ph) - sin(ph) * (1 - grown))) * grown * grown * (3 - 2 * grown)
                p[(j - at) * 2] = line[j * 2] - dy * o
                p[(j - at) * 2 + 1] = line[j * 2 + 1] + dx * o
            }
            val into = if (i % 2 == 0) warm else cool
            val tail = source?.tailWide
            if (i == 0 && tail != null) lead(pen, into, p, tail)
            else pen.stroke(into, p, false, 0f, 1f, pen.pick(0.9f, 1.5f) * d, if (tail == null) 0.03f else 0.12f, 0.24f, 0.4f * d, d)
        }
    }

    /** 沿著紙紋缺一點一點，和貓的線同一種筆 */
    private fun pencil(colour: Shader): Shader = InkTiles.grain(resources)?.let {
        ComposeShader(BitmapShader(it, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT), colour, PorterDuff.Mode.SRC_IN)
    } ?: colour

    /** 尾巴那一條：接過來時和尾巴一樣粗，過了第一站就和別條差不多 */
    private fun lead(pen: InkPen, out: Path, p: FloatArray, wide: Float) {
        val n = p.size / 2
        val right = FloatArray(p.size)
        val ph = pen.pick(0f, 6.28f)
        for (i in 0 until n) {
            val a = max(0, i - 1); val b = min(n - 1, i + 1)
            var dx = p[b * 2] - p[a * 2]; var dy = p[b * 2 + 1] - p[a * 2 + 1]
            val m = max(1e-3f, hypot(dx, dy)); dx /= m; dy /= m
            val t = i / (n - 1f)
            val half = (wide + (1.35f * d - wide) * min(1f, t * 3)) / 2 * (1 + 0.14f * min(1f, t * 8) * sin(17 * t + ph)) * min(1f, (1 - t) / 0.2f).pow(0.65f)
            if (i == 0) out.moveTo(p[0] - dy * half, p[1] + dx * half) else out.lineTo(p[i * 2] - dy * half, p[i * 2 + 1] + dx * half)
            right[i * 2] = p[i * 2] + dy * half; right[i * 2 + 1] = p[i * 2 + 1] - dx * half
        }
        for (i in n - 1 downTo 0) out.lineTo(right[i * 2], right[i * 2 + 1])
        out.close()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stops = stops()
        if (stops.isEmpty() || width == 0) return
        route(stops).let { if (!it.contentEquals(built)) build(it, stops.first()) }
        paint.shader = warmShader
        canvas.drawPath(warm, paint)
        paint.shader = coolShader
        canvas.drawPath(cool, paint)
        if (source != null && (Paper.bigText(context) || Paper.short(context))) for (i in 0 until childCount) (getChildAt(i) as? LinearLayout)?.let { under(canvas, it) }
    }

    /** 字放大或螢幕矮時，站名會落在桌布畫了花和房子的地方：字後面墊一塊淡淡的紙 */
    private val patch by lazy { InkFrame.of(context, InkFrame.Kind.BOX, R.color.wake_surface, R.color.wake_surface) { radius = 14 * d; lineWidth = 0.6f * d; hatch = 0f; seed = 4 }.apply { alpha = 210 } }
    private fun under(canvas: Canvas, stop: LinearLayout) {
        val words = (1 until stop.childCount).mapNotNull { stop.getChildAt(it) as? TextView }.filter { it.visibility == VISIBLE && it.text.isNotEmpty() && it.layout != null }
        if (words.isEmpty()) return
        val half = words.maxOf { it.layout.getLineWidth(0) } / 2 + 9 * d
        val x = stop.left + words.first().let { it.left + it.width / 2f }
        patch.setBounds((x - half).toInt(), (stop.top + words.first().top - 1 * d).toInt(), (x + half).toInt(), (stop.top + words.last().bottom + 3 * d).toInt())
        patch.draw(canvas)
    }

    private companion object {
        /** InkPen.spline 每一段取幾點 */
        const val SEG = 10
        /** 從木筏左下角彎到第一站的形狀（0 到 1） */
        val BEND = floatArrayOf(0.112f, 0.241f, 0.295f, 0.490f, 0.494f, 0.714f, 0.759f, 0.913f)
        /** 尾巴直直往下走時，慢慢轉成橫的，不要折一下 */
        val ROUND = floatArrayOf(0.049f, 0.309f, 0.191f, 0.588f, 0.412f, 0.809f, 0.691f, 0.951f)
        /** 每一條往旁邊散開多少、從彎的哪裡開始出現 */
        val SIDE = floatArrayOf(-0.5f, 0.5f, -1.5f, 1.5f, -2.5f, 2.5f)
        val START = floatArrayOf(0f, 0.05f, 0.12f, 0.20f, 0.29f, 0.38f)
    }
}
