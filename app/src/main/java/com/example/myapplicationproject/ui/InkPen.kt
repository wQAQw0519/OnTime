package com.example.myapplicationproject.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Path
import com.example.myapplicationproject.R
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 手繪線條的小畫具：抖動的輪廓、兩頭尖中間粗的一筆。算出來都是可以直接填色的形狀，沒有模糊或發光。
 * 同一個 seed 畫出來永遠一樣，畫面重畫時線條才不會跳動。點都存成 x、y 交錯的陣列。
 */
class InkPen(seed: Int) {
    private val r = Random(seed * 7919L + 17)

    fun jit(a: Float) = (r.nextFloat() * 2 - 1) * a
    fun pick(a: Float, b: Float) = a + (b - a) * r.nextFloat()

    /** 通過每一點的平滑曲線 */
    fun spline(p: FloatArray, closed: Boolean, seg: Int = 10): FloatArray {
        val n = p.size / 2
        if (n < 3) return p
        fun x(i: Int, c: Int): Float = when {
            closed -> p[Math.floorMod(i, n) * 2 + c]
            i < 0 -> 2 * p[c] - p[2 + c]
            i >= n -> 2 * p[(n - 1) * 2 + c] - p[(n - 2) * 2 + c]
            else -> p[i * 2 + c]
        }
        val parts = if (closed) n else n - 1
        val out = FloatArray((parts * seg + if (closed) 0 else 1) * 2)
        var k = 0
        for (i in 0 until parts) for (s in 0 until seg) {
            val t = s / seg.toFloat()
            val t2 = t * t
            val t3 = t2 * t
            for (c in 0..1) {
                val a = x(i - 1, c)
                val b = x(i, c)
                val d = x(i + 1, c)
                val e = x(i + 2, c)
                out[k++] = 0.5f * (2 * b + (-a + d) * t + (2 * a - 5 * b + 4 * d - e) * t2 + (-a + 3 * b - 3 * d + e) * t3)
            }
        }
        if (!closed) { out[k++] = p[(n - 1) * 2]; out[k] = p[(n - 1) * 2 + 1] }
        return out
    }

    /**
     * 手畫的圓角方塊：四邊微微往外鼓，四個角大小不完全一樣。
     * 邊和角都密密地取點，不交給 [spline]：邊長和圓角差很多時，平滑曲線會在角上凸出來。
     */
    fun box(l: Float, t: Float, rt: Float, b: Float, radius: Float, bulge: Float): FloatArray {
        val most = min(rt - l, b - t) / 2 * 0.98f
        val r = FloatArray(4) { min(radius * pick(0.90f, 1.08f), most) }   // 左上、右上、右下、左下
        val out = ArrayList<Float>(160)
        fun edge(x0: Float, y0: Float, x1: Float, y1: Float) {
            val long = hypot(x1 - x0, y1 - y0)
            if (long < 1f) return
            // 往外的方向：順時針走時在左手邊
            val nx = (y1 - y0) / long
            val ny = -(x1 - x0) / long
            val swell = bulge * pick(0.55f, 1.15f) * min(1f, long / (radius * 1.5f + 1f))   // 很短的邊不往外鼓，不然膠囊形的兩端會凸一個角
            val lean = swell * jit(0.5f)
            for (i in 1 until EDGE) {
                val k = i / EDGE.toFloat()
                val off = swell * sin(PI * k).toFloat() + lean * sin(2 * PI * k).toFloat()
                out.add(x0 + (x1 - x0) * k + nx * off); out.add(y0 + (y1 - y0) * k + ny * off)
            }
        }
        fun corner(cx: Float, cy: Float, q: Float, from: Double) {
            for (i in 0..CORNER) { val a = from + PI / 2 * i / CORNER; out.add(cx + (q * cos(a)).toFloat()); out.add(cy + (q * sin(a)).toFloat()) }
        }
        corner(l + r[0], t + r[0], r[0], PI)
        edge(l + r[0], t, rt - r[1], t)
        corner(rt - r[1], t + r[1], r[1], -PI / 2)
        edge(rt, t + r[1], rt, b - r[2])
        corner(rt - r[2], b - r[2], r[2], 0.0)
        edge(rt - r[2], b, l + r[3], b)
        corner(l + r[3], b - r[3], r[3], PI / 2)
        edge(l, b - r[3], l, t + r[0])
        return out.toFloatArray()
    }

    fun oval(cx: Float, cy: Float, rx: Float, ry: Float, j: Float = 0.018f, n: Int = 14): FloatArray {
        val p = FloatArray(n * 2)
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            val k = 1 + jit(j)
            p[i * 2] = cx + (rx * k * cos(a)).toFloat()
            p[i * 2 + 1] = cy + (ry * k * sin(a)).toFloat()
        }
        return spline(p, true, 6)
    }

    /** 每隔 step 取一點，粗細和抖動才會平均 */
    fun even(p: FloatArray, closed: Boolean, step: Float): FloatArray {
        val n = p.size / 2
        if (n < 2) return p
        val m = if (closed) n + 1 else n
        val d = FloatArray(m)
        for (i in 1 until m) d[i] = d[i - 1] + hypot(p[i % n * 2] - p[(i - 1) * 2], p[i % n * 2 + 1] - p[(i - 1) * 2 + 1])
        val total = d[m - 1]
        if (total < 1f) return p
        val count = max(4, (total / step).toInt())
        val out = FloatArray((if (closed) count else count + 1) * 2)
        var j = 0
        for (k in 0 until out.size / 2) {
            val s = total * k / count
            while (j < m - 2 && d[j + 1] < s) j++
            val t = ((s - d[j]) / max(1e-3f, d[j + 1] - d[j])).coerceIn(0f, 1f)
            val a = j * 2
            val b = (j + 1) % n * 2
            out[k * 2] = p[a] + (p[b] - p[a]) * t
            out[k * 2 + 1] = p[a + 1] + (p[b + 1] - p[a + 1]) * t
        }
        return out
    }

    /**
     * 沿著 p 的一段（from、to 是全長的比例，封閉的線可以超過 1）畫一筆，加進 out。
     * w：最粗的地方；tin、tout：兩頭收尖的比例；drift：偏離輪廓多少，重複描線時用。
     */
    fun stroke(out: Path, p: FloatArray, closed: Boolean, from: Float, to: Float, w: Float, tin: Float = 0.12f, tout: Float = 0.18f, drift: Float = 0f, unit: Float = 3f) {
        val n = p.size / 2
        val i0 = (from * n).toInt()
        val i1 = if (closed) (to * n).toInt() else min(n - 1, (to * n).toInt())
        val m = i1 - i0
        if (m < 2) return
        fun at(i: Int, c: Int) = p[(if (closed) Math.floorMod(i, n) else i.coerceIn(0, n - 1)) * 2 + c]
        val length = m * hypot(at(i0 + 1, 0) - at(i0, 0), at(i0 + 1, 1) - at(i0, 1))
        val f = max(1f, length / (120f * unit))
        val a1 = pick(0f, 6.28f)
        val a2 = pick(0f, 6.28f)
        val a3 = pick(0f, 6.28f)
        val right = FloatArray((m + 1) * 2)
        for (k in 0..m) {
            val i = i0 + k
            var dx = at(i + 1, 0) - at(i - 1, 0)
            var dy = at(i + 1, 1) - at(i - 1, 1)
            val d = max(1e-3f, hypot(dx, dy))
            dx /= d
            dy /= d
            val t = k / m.toFloat()
            val edge = min(1f, t / tin.coerceAtLeast(1e-3f)).pow(0.65f) * min(1f, (1 - t) / tout.coerceAtLeast(1e-3f)).pow(0.65f)
            val half = w / 2 * edge * (1 + 0.20f * sin(6.283f * 0.9f * f * t + a1))
            val off = drift * (sin(6.283f * 0.6f * f * t + a2) * 0.7f + sin(6.283f * 1.7f * f * t + a3) * 0.3f)
            val x = at(i, 0) - dy * off
            val y = at(i, 1) + dx * off
            if (k == 0) out.moveTo(x - dy * half, y + dx * half) else out.lineTo(x - dy * half, y + dx * half)
            right[k * 2] = x + dy * half
            right[k * 2 + 1] = y - dx * half
        }
        for (k in m downTo 0) out.lineTo(right[k * 2], right[k * 2 + 1])
        out.close()
    }

    companion object {
        private const val EDGE = 14
        private const val CORNER = 9

        fun path(p: FloatArray, closed: Boolean = true): Path = Path().apply {
            if (p.size < 4) return@apply
            moveTo(p[0], p[1])
            for (i in 1 until p.size / 2) lineTo(p[i * 2], p[i * 2 + 1])
            if (closed) close()
        }

        fun mix(a: Int, b: Int, t: Float): Int = Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t).toInt(), (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())

        fun light(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 > 140

        /** 塗在底色上的筆觸：淺色底用深一階、飽和一點的顏色；深色底像色鉛筆畫在深色紙上，筆觸比較亮 */
        fun strokeOn(fill: Int): Int {
            if (!light(fill)) return mix(fill, Color.WHITE, 0.13f)
            val hsv = FloatArray(3)
            Color.colorToHSV(fill, hsv)
            hsv[1] = min(1f, hsv[1] * 1.45f + 0.03f)
            hsv[2] = hsv[2] * 0.955f
            return Color.HSVToColor(Color.alpha(fill), hsv)
        }

        /** 旁邊色塊的深一階，用在側邊的厚度 */
        fun side(fill: Int, line: Int) = mix(fill, line, 0.34f)

        fun near(a: Float, b: Float) = abs(a - b) < 0.5f
    }
}

/** 鉛筆塗色的筆觸圖和紙紋，整個 App 共用一份。讀不出來（記憶體不足）就只剩平塗，不會當掉。 */
object InkTiles {
    private val kept = HashMap<Int, Bitmap?>()

    /** 塗色的筆觸 */
    fun hatch(r: Resources): Bitmap? = tile(r, R.drawable.tile_hatch)

    /** 線條缺一點一點的紙紋 */
    fun grain(r: Resources): Bitmap? = tile(r, R.drawable.tile_grain)

    @Synchronized
    private fun tile(r: Resources, id: Int): Bitmap? = kept.getOrPut(id) {
        try { BitmapFactory.decodeResource(r, id, BitmapFactory.Options().apply { inScaled = false }) } catch (_: Throwable) { null }
    }
}
