package com.example.myapplicationproject

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import kotlin.math.sin
import kotlin.random.Random

/** 完成時撒一次紙片：程式繪製，播完自己移除；省電模式或系統動畫關掉時不出現。 */
class ConfettiView(context: Context) : View(context) {
    private class Bit(val x: Float, val delay: Float, val speed: Float, val size: Float, val sway: Float, val color: Int, val spin: Float)
    private val colors = listOf(R.color.ink_gold, R.color.ink_coral, R.color.ink_rose, R.color.ink_blue, R.color.ink_mint).map { ContextCompat.getColor(context, it) }
    private val bits = List(46) { Bit(Random.nextFloat(), Random.nextFloat() * 0.35f, 0.75f + Random.nextFloat() * 0.5f, 6f + Random.nextFloat() * 8f, Random.nextFloat() * 6.28f, colors[it % colors.size], Random.nextFloat() * 360f) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable = false }

    fun play() {
        if (!com.example.myapplicationproject.utils.Motion.on(context)) { (parent as? ViewGroup)?.removeView(this); return }
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600
            addUpdateListener { t = it.animatedValue as Float;invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { (parent as? ViewGroup)?.removeView(this@ConfettiView) }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        for (b in bits) {
            val p = ((t - b.delay) / (1f - b.delay)).coerceIn(0f, 1f)
            if (p <= 0f) continue
            val x = b.x * width + sin(p * 9f + b.sway) * 18f * d
            val y = -20f * d + p * b.speed * height * 0.8f
            paint.color = b.color
            paint.alpha = (255 * (1f - p * p)).toInt()
            canvas.save();canvas.rotate(b.spin + p * 540f, x, y)
            canvas.drawRoundRect(x - b.size * d / 2, y - b.size * d / 4, x + b.size * d / 2, y + b.size * d / 4, 2f * d, 2f * d, paint)
            canvas.restore()
        }
    }
}
