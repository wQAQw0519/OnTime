package com.example.myapplicationproject.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import com.example.myapplicationproject.R

/** 選到的記號：右上角一個手畫的小圓，裡面打勾。放在 foreground，格子裡的字不會被擠動。 */
class InkCheck(c: Context) : Drawable() {
    private val d = c.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Paper.color(c, R.color.wake_ink) }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Paper.color(c, R.color.wake_surface) }
    private val dot = Path()
    private val mark = Path()

    override fun onBoundsChange(b: Rect) {
        val pen = InkPen(5)
        val x = b.right - 21 * d
        val y = b.top + 20 * d
        dot.rewind(); dot.addPath(InkPen.path(pen.oval(x, y, 11 * d, 10.6f * d)))
        mark.rewind()
        pen.stroke(mark, pen.even(floatArrayOf(x - 5 * d, y, x - 1.4f * d, y + 4.2f * d, x + 5.4f * d, y - 4.6f * d), false, 1.2f * d), false, 0f, 1f, 2.6f * d, 0.1f, 0.2f)
    }

    override fun draw(canvas: Canvas) { canvas.drawPath(dot, fill); canvas.drawPath(mark, tick) }
    override fun setAlpha(alpha: Int) { fill.alpha = alpha; tick.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { fill.colorFilter = filter; tick.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** 手畫的加號、減號。用字型裡的符號會太短太細，看起來像一個小點 */
class InkSign(c: Context, private val plus: Boolean) : Drawable() {
    private val d = c.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Paper.color(c, R.color.wake_ink) }
    private val path = Path()

    override fun onBoundsChange(b: Rect) {
        val pen = InkPen(if (plus) 8 else 4)
        val x = b.exactCenterX()
        val y = b.exactCenterY() + d
        val r = 8 * d
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) =
            pen.stroke(path, pen.even(floatArrayOf(x0, y0, (x0 + x1) / 2 + pen.jit(0.4f * d), (y0 + y1) / 2 + pen.jit(0.4f * d), x1, y1), false, 1.2f * d), false, 0f, 1f, 2.4f * d, 0.12f, 0.2f)
        path.rewind()
        line(x - r, y, x + r, y - 0.6f * d)
        if (plus) line(x - 0.3f * d, y - r, x + 0.4f * d, y + r)
    }

    override fun draw(canvas: Canvas) = canvas.drawPath(path, paint)
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
