package com.example.myapplicationproject.utils

import com.example.myapplicationproject.ui.InkPen
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 一張桌布會動的部分。座標都是桌布自己的 1080×2400。
 * path：中心線，x、y、寬度三個一組；from、to：小東西從沿線的哪裡出現、到哪裡消失（0 到 1）；
 * colours：長線由上到下的顏色；rings：水面圈圈的 x、y、半徑，三個一組。
 */
class WallpaperScene(val path: FloatArray, val from: Float, val to: Float, val movers: List<Mover>, val strands: Strands, val colours: IntArray, val rings: FloatArray) {
    /** 會漂的小圖。s、v：靜止時沿線和橫向的位置；size：在帶子寬 100 的地方放大幾倍；grip：重心在圖片高度的哪裡；turn：要不要跟著線轉方向 */
    class Mover(val image: Int, val s: Float, val v: Float, val size: Float, val grip: Float, val turn: Boolean)

    /** 往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗 */
    class Strands(val count: Int, val lane0: Float, val lane1: Float, val from: Float, val to: Float, val white: Float, val wide: Float)

    companion object {
        const val WIDE = 1080
        const val HIGH = 2400

        private val PHOTO_COLOURS = intArrayOf(0xFF14A3B8.toInt(), 0xFF4FBF7F.toInt(), 0xFFF2A900.toInt(), 0xFFF2643A.toInt(), 0xFFD9479B.toInt(), 0xFF7B5BE6.toInt())
        /** 疊在自己的照片上的流動線條：只走上下兩邊，中間留給照片和文字 */
        val photo = listOf(
            WallpaperScene(floatArrayOf(-80f, 210f, 150f, 190f, 120f, 170f, 470f, 190f, 190f, 760f, 110f, 170f, 1000f, 190f, 150f, 1160f, 130f, 140f), 0f, 1f, emptyList(),
                Strands(7, -0.9f, 0.9f, 0f, 1f, 0.3f, 3.2f), PHOTO_COLOURS, floatArrayOf()),
            WallpaperScene(floatArrayOf(-80f, 1960f, 300f, 180f, 2090f, 330f, 460f, 1980f, 330f, 760f, 2120f, 340f, 980f, 2010f, 320f, 1160f, 2080f, 300f), 0f, 1f, emptyList(),
                Strands(12, -0.95f, 0.95f, 0f, 1f, 0.3f, 3.2f), PHOTO_COLOURS.reversedArray(), floatArrayOf()))
    }
}

/** 一條會變寬的帶子，和畫桌布的 tools/draw/flow.py 用同一種算法。純計算，不碰畫面。 */
class FlowBand(points: FloatArray) {
    private val n: Int
    private val x: FloatArray
    private val y: FloatArray
    private val w: FloatArray
    private val nx: FloatArray
    private val ny: FloatArray
    val top: Float
    val low: Float
    val left: Float
    val right: Float

    init {
        val count = points.size / 3
        val pen = InkPen(1)
        val xy = pen.spline(FloatArray(count * 2) { points[it / 2 * 3 + it % 2] }, false, SEG)
        val ww = pen.spline(FloatArray(count * 2) { if (it % 2 == 0) points[it / 2 * 3 + 2] else 0f }, false, SEG)
        n = xy.size / 2
        x = FloatArray(n) { xy[it * 2] }
        y = FloatArray(n) { xy[it * 2 + 1] }
        w = FloatArray(n) { ww[it * 2] }
        nx = FloatArray(n)
        ny = FloatArray(n)
        for (i in 0 until n) {
            val a = max(0, i - 1)
            val b = min(n - 1, i + 1)
            val d = max(1e-3f, hypot(x[b] - x[a], y[b] - y[a]))
            nx[i] = -(y[b] - y[a]) / d
            ny[i] = (x[b] - x[a]) / d
        }
        top = y.min()
        low = y.max()
        left = x.min()
        right = x.max()
    }

    /** 沿著帶子走到 s（0 到 1）、橫向偏 v（-1 到 1 是兩邊）的位置，寫進 out */
    fun put(s: Float, v: Float, out: FloatArray) {
        val f = s.coerceIn(0f, 1f) * (n - 1)
        val i = min(n - 2, f.toInt())
        val t = f - i
        val x0 = x[i] + nx[i] * v * w[i] / 2
        val y0 = y[i] + ny[i] * v * w[i] / 2
        val x1 = x[i + 1] + nx[i + 1] * v * w[i + 1] / 2
        val y1 = y[i + 1] + ny[i + 1] * v * w[i + 1] / 2
        out[0] = x0 + (x1 - x0) * t
        out[1] = y0 + (y1 - y0) * t
    }

    fun width(s: Float): Float {
        val f = s.coerceIn(0f, 1f) * (n - 1)
        val i = min(n - 2, f.toInt())
        return w[i] + (w[i + 1] - w[i]) * (f - i)
    }

    /** 往前走的方向，單位是度 */
    fun angle(s: Float): Float {
        val f = s.coerceIn(0f, 1f) * (n - 1)
        val i = min(n - 2, f.toInt())
        val t = f - i
        // 法線轉 90 度就是方向；兩點之間慢慢轉過去，不會一格一格跳
        val dx = ny[i] + (ny[i + 1] - ny[i]) * t
        val dy = -(nx[i] + (nx[i + 1] - nx[i]) * t)
        return (atan2(dy, dx) * 180 / PI).toFloat()
    }

    /** 中心線從 a 走到 b 有多長 */
    fun length(a: Float, b: Float): Float {
        var sum = 0f
        for (i in (a * (n - 1)).toInt() until min(n - 1, (b * (n - 1)).toInt())) sum += hypot(x[i + 1] - x[i], y[i + 1] - y[i])
        return max(1f, sum)
    }

    companion object {
        private const val SEG = 22

        /** 從 s 出發往前走了 gone；走到 to 就從 from 再出現 */
        fun along(s: Float, gone: Float, from: Float, to: Float): Float {
            val span = to - from
            return if (span <= 0f) s else from + ((s - from + gone) % span + span) % span
        }

        /** 離兩頭多近：兩頭是 0，走進去 edge 之後都是 1，中間平滑 */
        fun near(s: Float, from: Float, to: Float, edge: Float): Float {
            val t = (min(s - from, to - s) / edge).coerceIn(0f, 1f)
            return t * t * (3 - 2 * t)
        }
    }
}
