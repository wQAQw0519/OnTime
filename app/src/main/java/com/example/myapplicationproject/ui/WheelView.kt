package com.example.myapplicationproject.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.res.ResourcesCompat
import com.example.myapplicationproject.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 抽「今日鬧鐘主人」的轉盤：每一格一樣大（機率相同），用同一支筆畫線和塗色。指針固定在正上方。 */
class WheelView(context: Context, private val names: List<String>, winner: Int) : View(context) {
    private val d = resources.displayMetrics.density
    private val fills = intArrayOf(R.color.tint_butter, R.color.tint_pink, R.color.tint_mint, R.color.tint_lilac, R.color.tint_peach, R.color.tint_sky).map { Paper.color(context, it) }
    private val shades = fills.map { PorterDuffColorFilter(InkPen.strokeOn(it) or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN) }
    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tile = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Paper.color(context, R.color.wake_ink); textAlign = Paint.Align.CENTER; typeface = ResourcesCompat.getFont(context, R.font.iansui)
    }
    private val box = RectF()
    private val lines = Path()
    private val hub = Path()
    private val pin = Path()
    private val pinLine = Path()
    private var sweepInk: Shader? = null
    /** 一格裡放得下的最大圓的半徑 */
    private var fit = 0f
    /** 每個名字的那幾行和字的大小。大小定了就先算好，轉的時候不用每一格重算 */
    private var written = emptyList<Pair<List<String>, Float>>()
    private val sweep = 360f / names.size.coerceAtLeast(1)
    private var turn = if (winner >= 0) rest(winner) else 0f
    private var animator: ValueAnimator? = null

    init {
        contentDescription = "轉盤，上面有：" + names.joinToString("、")
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    /** 第 index 格的正中央對到正上方（270 度）時，轉盤要轉幾度 */
    private fun rest(index: Int) = 270f - (index + 0.5f) * sweep

    /** 相鄰兩格不同色，頭尾也不同色 */
    private fun tone(i: Int) = if (names.size % fills.size == 1 && i == names.size - 1 && i > 0) 2 else i % fills.size

    fun spinTo(index: Int, still: Boolean, end: () -> Unit) {
        val target = rest(index)
        if (still) { turn = target; invalidate(); end(); return }
        val from = turn % 360f
        var to = target + 360f * 5
        while (to - from < 360f * 4) to += 360f
        animator = ValueAnimator.ofFloat(from, to).apply {
            duration = 4200; interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { turn = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) { turn = target; invalidate(); if (!cancelled) end() }
            })
            start()
        }
    }

    override fun onDetachedFromWindow() { animator?.cancel(); super.onDetachedFromWindow() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val top = 18 * d
        val r = (min(w, h) - top) / 2f - 3 * d
        val cx = w / 2f
        val cy = top + r
        box.set(cx - r, cy - r, cx + r, cy + r)
        val pen = InkPen(names.size * 7 + 3)
        lines.rewind(); hub.rewind(); pin.rewind(); pinLine.rewind()
        for (i in names.indices) {
            if (names.size < 2) break
            val a = Math.toRadians((i * sweep).toDouble())
            val p = floatArrayOf(cx + (14 * d * cos(a)).toFloat(), cy + (14 * d * sin(a)).toFloat(), cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat())
            pen.stroke(lines, pen.even(p, false, 4 * d), false, 0f, 1f, 1.7f * d, 0.06f, 0.04f, 0.5f * d, d)
        }
        val round = pen.even(pen.oval(cx, cy, r, r, 0.005f, 24), true, 4 * d)
        pen.stroke(lines, round, true, 0.1f, 0.66f, 2.6f * d, 0.06f, 0.1f, 0.3f * d, d)
        pen.stroke(lines, round, true, 0.6f, 1.15f, 2.6f * d, 0.1f, 0.06f, 0.3f * d, d)
        pen.stroke(lines, round, true, 0.3f, 0.75f, 1.1f * d, 0.2f, 0.3f, 1.8f * d, d)
        val dot = pen.even(pen.oval(cx, cy, 14 * d, 14 * d, 0.02f), true, 1.5f * d)
        hub.addPath(InkPen.path(dot))
        pen.stroke(lines, dot, true, 0f, 1.04f, 1.8f * d, 0.05f, 0.05f, 0.2f * d, d)
        val tip = pen.even(pen.spline(floatArrayOf(cx - 12 * d, 3 * d, cx, 1.6f * d, cx + 12 * d, 3 * d, cx + 7 * d, 14 * d, cx, top + 14 * d, cx - 7 * d, 14 * d), true), true, 1.5f * d)
        pin.addPath(InkPen.path(tip))
        pen.stroke(pinLine, tip, true, 0f, 1.04f, 2f * d, 0.05f, 0.05f, 0.2f * d, d)
        val tones = intArrayOf(R.color.ink_violet, R.color.ink_blue, R.color.ink_teal, R.color.ink_mint, R.color.ink_gold, R.color.ink_coral, R.color.ink_rose, R.color.ink_violet)
        sweepInk = SweepGradient(cx, cy, IntArray(tones.size) { Paper.color(context, tones[it]) }, null)
        InkTiles.hatch(resources)?.let { tile.shader = BitmapShader(it, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(d / 3f, d / 3f) }) } }
        label.textSize = (if (names.size <= 4) 20f else if (names.size <= 8) 17f else 14f) * d
        val half = Math.toRadians((sweep / 2f).coerceAtMost(90f).toDouble())
        fit = (r * sin(half) / (1 + sin(half))).toFloat()
        written = names.map { lay(it, r) }
    }

    /** 八個人以內像摩天輪的車廂，轉到哪裡字都是正的；人多時每格太窄，改成沿著半徑寫 */
    private val upright = names.size <= 8

    /** 這個名字寫成哪幾行、多大。縮小也寫不完的長名字分成兩行（只有正著寫時放得下兩行） */
    private fun lay(name: String, r: Float): Pair<List<String>, Float> {
        val room = if (upright) fit * 1.8f else r * 0.62f
        val full = label.textSize
        val wide = label.measureText(name)
        var size = if (wide > room) max(full * room / wide, 13 * d) else full
        var space = room
        var rows = listOf(name)
        if (upright && wide * size / full > room + 1) {
            // 兩行離圓心遠一點，能寫的寬度跟著變窄
            fun chord(size: Float) = 2 * sqrt((fit * fit - (1.1f * size) * (1.1f * size)).coerceAtLeast(0f))
            // 先試斷在詞和詞中間；那樣有一行太長的話，就從正中間斷
            for (words in listOf(true, false)) {
                rows = Paper.halves(name, words) { label.measureText(it) }
                val longest = rows.maxOf { label.measureText(it) } / full
                size = full
                while (size > 11 * d && longest * size > chord(size)) size = max(size - d, 11 * d)
                space = chord(size)
                if (longest * size <= space) break
            }
        }
        label.textSize = size
        // 縮小以後量出來會差一點點，多留 1dp，剛好放得下的不要變成「…」
        val shown = rows.map { TextUtils.ellipsize(it, label, space + d, TextUtils.TruncateAt.END).toString() }
        label.textSize = full
        return shown to size
    }

    /** 名字寫在那一格的中間；左半邊沿著半徑寫的要反過來，才不會倒立 */
    private fun write(canvas: Canvas, index: Int, angle: Float, cx: Float, cy: Float, r: Float) {
        val (rows, size) = written[index]
        label.textSize = size
        val drop = -(label.descent() + label.ascent()) / 2f
        val away = if (upright) r - fit else r * 0.58f
        val a = Math.toRadians(angle.toDouble())
        val x = cx + (away * cos(a)).toFloat()
        val y = cy + (away * sin(a)).toFloat()
        val save = canvas.save()
        if (!upright) canvas.rotate(if (angle > 90f && angle < 270f) angle + 180f else angle, x, y)
        rows.forEachIndexed { i, row -> canvas.drawText(row, x, y + drop + (i - (rows.size - 1) / 2f) * size * 1.1f, label) }
        canvas.restoreToCount(save)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = box.centerX()
        val cy = box.centerY()
        val r = box.width() / 2
        canvas.save()
        canvas.rotate(turn, cx, cy)
        names.forEachIndexed { i, name ->
            val start = i * sweep
            val k = tone(i)
            flat.color = fills[k]
            canvas.drawArc(box, start, sweep, true, flat)
            if (tile.shader != null) { tile.colorFilter = shades[k]; tile.alpha = 170; canvas.drawArc(box, start, sweep, true, tile) }
        }
        ink.shader = sweepInk
        canvas.drawPath(lines, ink)
        ink.shader = null
        canvas.restore()
        names.indices.forEach { i -> write(canvas, i, (turn + (i + 0.5f) * sweep) % 360f, cx, cy, r) }
        flat.color = Paper.color(context, R.color.wake_button)
        canvas.drawPath(hub, flat)
        flat.color = Paper.color(context, R.color.wake_primary)
        canvas.drawPath(pin, flat)
        ink.color = Paper.color(context, R.color.ink_coral)
        canvas.drawPath(pinLine, ink)
    }
}
