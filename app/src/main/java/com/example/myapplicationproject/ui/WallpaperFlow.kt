package com.example.myapplicationproject.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Shader
import com.example.myapplicationproject.utils.FlowBand
import com.example.myapplicationproject.utils.WallpaperScene
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 桌布上慢慢流動的那一層：順著中心線往前滑的長線、跟著漂的花和小魚、水面散開的圈圈。
 * 全部是一筆一筆的線和手繪的小圖，沒有模糊或發光。座標是桌布自己的 1080×2400，畫布要先放大移動好。
 * 時間停在 0 就是靜止的樣子，所以關掉動畫、預覽、縮圖都用同一段程式。
 */
class WallpaperFlow(private val scene: WallpaperScene, private val sprites: Map<Int, Bitmap>, night: Boolean, grain: Bitmap?) {
    private class Strand(val lane: Float, val long: Float, val start: Float, val pace: Float, val wide: Float, val wave: Float, val turn: Float, val white: Boolean)

    private val band = FlowBand(scene.path)
    private val strands: List<Strand>
    private val tinted: Shader
    private val pale: Shader
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()
    private val path = Path()
    private val p = FloatArray(2)
    private val q = FloatArray(2)
    private val right = FloatArray((STEPS + 1) * 2)
    private var strength = 1f

    /** 一秒走掉中心線的多少（0 到 1）：長線比較快，漂著的東西慢慢跟在後面 */
    private val glide: Float
    private val drift: Float

    init {
        val r = Random(scene.path.size * 131L + scene.strands.count)
        val k = scene.strands
        strands = List(k.count) { i ->
            // 橫向和出發的時間都平均錯開，才不會擠成一團
            Strand(k.lane0 + (k.lane1 - k.lane0) * ((i * 0.382f + 0.07f) % 1f), 0.11f + 0.13f * r.nextFloat(), (i * 0.618f + 0.1f * r.nextFloat()) % 1f,
                0.75f + 0.5f * r.nextFloat(), k.wide * (0.62f + 0.6f * r.nextFloat()), 0.03f + 0.05f * r.nextFloat(), 6.28f * r.nextFloat(), (i * 0.73f + 0.02f) % 1f < k.white)
        }
        glide = STRAND_PACE / band.length(k.from, k.to) * (k.to - k.from)
        drift = MOVER_PACE / band.length(scene.from, scene.to) * (scene.to - scene.from)
        fun tone(c: Int) = if (night) InkPen.mix(c, Color.WHITE, 0.34f) else c
        fun textured(colour: Shader) = if (grain == null) colour else ComposeShader(BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT), colour, PorterDuff.Mode.SRC_IN)
        // 顏色跟著位置變（直的水流看高度，橫的看左右），所以同一條線往前滑的時候會慢慢換顏色
        val tall = band.low - band.top > band.right - band.left
        tinted = textured(LinearGradient(if (tall) 0f else band.left, if (tall) band.top else 0f, if (tall) 0f else band.right, if (tall) band.low else 0f,
            IntArray(scene.colours.size) { tone(scene.colours[it]) }, null, Shader.TileMode.CLAMP))
        val white = if (night) 0xFFBFD0FF.toInt() else Color.WHITE
        pale = textured(LinearGradient(0f, 0f, 0f, 1f, white, white, Shader.TileMode.CLAMP))
    }

    /** strength：線條的濃淡，疊在照片上時要淡一點 */
    fun draw(canvas: Canvas, time: Float, strength: Float = 1f) {
        this.strength = strength
        for (i in 0 until scene.rings.size / 3) ring(canvas, i, time)
        for (s in strands) strand(canvas, s, time)
        scene.movers.forEachIndexed { i, m -> mover(canvas, m, i, time) }
    }

    private fun strand(canvas: Canvas, s: Strand, time: Float) {
        val k = scene.strands
        // 從起點外面滑進來，到終點外面才算走完一趟
        val trip = k.to - k.from + s.long
        val head = k.from + (s.start + time * glide * s.pace / trip) % 1f * trip
        path.rewind()
        for (i in 0..STEPS) {
            val t = i / STEPS.toFloat()
            val at = (head - s.long * (1 - t)).coerceIn(k.from, k.to)
            val lane = s.lane + s.wave * sin(14f * at + s.turn)
            band.put(at, lane, p)
            band.put(at + 0.004f, lane, q)
            var dx = q[0] - p[0]
            var dy = q[1] - p[1]
            val d = max(1e-3f, sqrt(dx * dx + dy * dy))
            dx /= d; dy /= d
            val taper = min(1f, t / 0.42f).pow(0.65f) * min(1f, (1 - t) / 0.3f).pow(0.65f)
            val half = s.wide / 2 * taper * FlowBand.near(at, k.from, k.to, 0.07f) * (band.width(at) / 170f).coerceIn(0.4f, 1.25f) * (1 + 0.18f * sin(9f * t + s.turn))
            if (i == 0) path.moveTo(p[0] - dy * half, p[1] + dx * half) else path.lineTo(p[0] - dy * half, p[1] + dx * half)
            right[i * 2] = p[0] + dy * half
            right[i * 2 + 1] = p[1] - dx * half
        }
        for (i in STEPS downTo 0) path.lineTo(right[i * 2], right[i * 2 + 1])
        path.close()
        ink.shader = if (s.white) pale else tinted
        ink.alpha = ((if (s.white) 235 else 215) * strength).toInt()
        canvas.drawPath(path, ink)
    }

    private fun mover(canvas: Canvas, m: WallpaperScene.Mover, i: Int, time: Float) {
        val bitmap = sprites[m.image]?.takeIf { !it.isRecycled } ?: return
        val s = FlowBand.along(m.s, time * drift, scene.from, scene.to)
        val shown = FlowBand.near(s, scene.from, scene.to, 0.05f)
        if (shown <= 0f) return
        // 在水上輕輕晃；時間是 0 的時候剛好沒有偏移
        val bob = sin(time * 0.8f + i * 1.7f) - sin(i * 1.7f)
        band.put(s, m.v + bob * 0.03f, p)
        val size = m.size * sqrt(max(1f, band.width(s)) / 100f) * (0.55f + 0.45f * shown)
        val angle = if (m.turn) band.angle(s) else 0f
        // 往左游的時候翻個身，肚子才不會朝上
        val flip = if (m.turn) ((cos(angle * PI / 180).toFloat() + 0.5f) / 0.12f).coerceIn(-1f, 1f) else 1f
        matrix.setTranslate(-bitmap.width / 2f, -bitmap.height * m.grip)
        matrix.postScale(size, size * flip)
        matrix.postRotate(angle + bob * 2.4f)
        matrix.postTranslate(p[0], p[1])
        image.alpha = (255 * shown).toInt()
        canvas.drawBitmap(bitmap, matrix, image)
    }

    /** 水面上慢慢散開的圈：上下兩段手畫的弧，中間不接起來 */
    private fun ring(canvas: Canvas, i: Int, time: Float) {
        val t = (time / RING_SECONDS + i * 0.41f) % 1f
        val seen = if (time <= 0f) 0f else sin(PI * t).toFloat()
        if (seen < 0.02f) return
        val rx = scene.rings[i * 3 + 2] * (0.35f + 0.95f * t)
        path.rewind()
        for (half in 0..1) {
            for (k in 0..STEPS) {
                val u = k / STEPS.toFloat()
                val a = PI * (half + 0.08 + 0.84 * u) + i
                val w = 1.5f * sin(PI * u).toFloat()
                val x = scene.rings[i * 3] + rx * cos(a).toFloat()
                val y = scene.rings[i * 3 + 1] + rx * 0.30f * sin(a).toFloat()
                if (k == 0) path.moveTo(x, y - w) else path.lineTo(x, y - w)
                right[k * 2] = x; right[k * 2 + 1] = y + w
            }
            for (k in STEPS downTo 0) path.lineTo(right[k * 2], right[k * 2 + 1])
            path.close()
        }
        ink.shader = pale
        ink.alpha = (230 * seen * strength).toInt()
        canvas.drawPath(path, ink)
    }

    companion object {
        private const val STEPS = 18
        /** 一秒走幾點（桌布的座標，寬 1080） */
        private const val STRAND_PACE = 86f
        private const val MOVER_PACE = 13f
        private const val RING_SECONDS = 8f
    }
}
