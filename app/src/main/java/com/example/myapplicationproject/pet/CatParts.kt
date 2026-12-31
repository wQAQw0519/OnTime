package com.example.myapplicationproject.pet

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** 貓身上的一樣東西：一筆線、一塊底色，或淡淡的色鉛筆。座標是 tools/draw/pet.py 的單位（頭大約 222 寬）。 */
internal sealed interface CatPart

/**
 * 一筆線。[segs] 是好幾段平滑的線，段和段相接的地方就是尖角。
 * [hand] 是手怎麼歪：五組波長和起點；[head]、[tail] 是下筆和收筆的粗細。col 是 0 就用由上到下會變色的線。
 */
internal class CatLine(val col: Int, val w: Float, val wob: Float, val head: Float, val tail: Float, val easeIn: Float, val easeOut: Float,
                       val where: Int, val hand: FloatArray, vararg val segs: FloatArray) : CatPart {
    companion object {
        /** 畫在身體裡 */
        const val IN = 0
        /** 畫在身體外：晚上的背景是深色，要換亮一點的線 */
        const val OUT = 1
        /** 跨在身體邊緣（鬍鬚） */
        const val EDGE = 2
    }
}

/** 平平一塊底色 */
internal class CatFill(val col: Int, vararg val segs: FloatArray) : CatPart

/** 來回刷過去的色鉛筆 */
internal class CatBrush(val col: Int, val w: Float, val hand: FloatArray, val pts: FloatArray) : CatPart

/** 一層：一起移動、一起轉的東西。先繞 (px, py) 轉 rot 度，再移 (x, y)。 */
internal class CatLayer(val name: Name, val x: Float, val y: Float, val rot: Float, val px: Float, val py: Float, val parts: List<CatPart>) {
    enum class Name { TAIL, BODY, HEAD, EYES, BLINK, MOUTH, WHISKERS, PAW_L, PAW_R, FOOT_L, FOOT_R, PROP, MARKS }
}

/**
 * 一個動作。top、low：線的顏色從哪個高度變到哪個高度；left 到 bottom：整張圖佔多大。
 * river：在首頁時尾巴怎麼走（捲一圈再往下，接成時間線）；floor：在木筏上時改用的身體。
 */
internal class CatDrawing(val top: Float, val low: Float, val left: Float, val up: Float, val right: Float, val down: Float,
                          val river: FloatArray, val floor: List<CatPart>? = null, val layers: List<CatLayer>)

/** 牠這一刻動到哪裡。全部是 0 就是不動的那一張，關掉系統動畫或省電時只畫這一張。 */
internal data class CatMove(
    val blink: Boolean = false,
    /** 右耳、左耳抖的程度，-1 到 1 */
    val earR: Float = 0f, val earL: Float = 0f,
    /** 尾巴往哪邊晃，-1 到 1 */
    val sway: Float = 0f,
    /** 線條換成第幾種抖法；0 是原本的線 */
    val line: Int = 0,
    /** 手或手上的東西的小動作，-1 到 1 */
    val act: Float = 0f
)

/** 眨眼、抖耳朵、晃尾巴的節奏：只看過了多久，所以同一個時間永遠是同一個樣子。 */
internal object CatMotion {
    const val BLINK = 150L
    private const val EAR = 460L

    /** 每一輪的隨機數，0 到 1 */
    private fun luck(round: Long, salt: Int): Float {
        var x = round * 374761393L + salt * 668265263L
        x = (x xor (x shr 13)) * 1274126177L
        return ((x xor (x shr 16)) and 0xFFFF) / 65536f
    }

    fun at(ms: Long): CatMove {
        if (ms <= 0) return CatMove()
        // 大約 4 到 6 秒眨一次，偶爾連眨兩下
        val round = ms / 5000
        val t = ms % 5000 - (900 + 2600 * luck(round, 1)).toLong()
        val blink = t in 0 until BLINK || (luck(round, 2) < 0.22f && t in 330 until 330 + BLINK)
        // 大約 9 秒抖一次耳朵，兩下就停，左右隨機
        val r2 = ms / 9000
        val e = (ms % 9000 - (2500 + 4500 * luck(r2, 3)).toLong()) / EAR.toFloat()
        val ear = if (e in 0f..1f) (sin(4 * PI * e) * (1 - e)).toFloat() else 0f
        val right = luck(r2, 4) < 0.55f
        val s = ms / 1000f
        // 慢慢開始晃，不會一出現就甩一下
        val sway = (0.8 * sin(2 * PI * s / 4.8) + 0.2 * sin(2 * PI * s / 2.1)).toFloat() * min(1f, s / 2f)
        // 小動作：動一下、停一下
        val a = (s % 4.6f) / 2.1f
        val act = if (a < 1f) (sin(4 * PI * a) * sin(PI * a)).toFloat() else 0f
        return CatMove(blink, if (right) ear else 0f, if (right) 0f else ear, sway, ((ms / 270) % 3).toInt(), act)
    }
}

/**
 * 一筆線怎麼畫：和 tools/draw/cat.py 的 pen 同一套算法，App 裡的線才會和給使用者看過的圖一樣。
 * 只算點，不碰畫布，所以可以在電腦上測。點都存成 x、y 交錯的陣列。
 */
internal object CatPen {
    private const val SEG = 16
    private const val STEP = 1.7f
    private const val FULL = 6.283f

    /** 一筆的左右兩邊，和幾個圓點（x、y、半徑）：下筆、收筆和尖角都是圓的筆尖 */
    class Stroke(val left: FloatArray, val right: FloatArray, val dots: FloatArray)

    /** 中心線：好幾段平滑的線接起來 */
    fun raw(segs: Array<out FloatArray>): FloatArray {
        var size = 0
        for ((i, p) in segs.withIndex()) { val n = p.size / 2; size += (if (n > 2) (n - 1) * SEG + 1 else n) - (if (i > 0) 1 else 0) }
        val out = FloatArray(size * 2)
        var k = 0
        for ((i, p) in segs.withIndex()) {
            val n = p.size / 2
            val skip = i > 0
            if (n <= 2) { for (j in (if (skip) 1 else 0) until n) { out[k++] = p[j * 2]; out[k++] = p[j * 2 + 1] }; continue }
            fun at(j: Int, c: Int) = when {
                j < 0 -> 2 * p[c] - p[2 + c]
                j >= n -> 2 * p[(n - 1) * 2 + c] - p[(n - 2) * 2 + c]
                else -> p[j * 2 + c]
            }
            for (j in 0 until n - 1) for (s in 0 until SEG) {
                if (skip && j == 0 && s == 0) continue
                val t = s / SEG.toFloat()
                for (c in 0..1) {
                    val a = at(j - 1, c); val b = at(j, c); val d = at(j + 1, c); val e = at(j + 2, c)
                    out[k++] = 0.5f * (2 * b + (-a + d) * t + (2 * a - 5 * b + 4 * d - e) * t * t + (-a + 3 * b - 3 * d + e) * t * t * t)
                }
            }
            out[k++] = p[(n - 1) * 2]; out[k++] = p[(n - 1) * 2 + 1]
        }
        return out
    }

    /** 每一點走到全長的幾分之幾 */
    fun share(p: FloatArray): FloatArray {
        val d = FloatArray(p.size / 2)
        for (i in 1 until d.size) d[i] = d[i - 1] + hypot(p[i * 2] - p[i * 2 - 2], p[i * 2 + 1] - p[i * 2 - 1])
        val all = max(1e-3f, d.last())
        for (i in d.indices) d[i] /= all
        return d
    }

    private fun normals(p: FloatArray): FloatArray {
        val n = p.size / 2
        val out = FloatArray(p.size)
        for (i in 0 until n) {
            val a = max(0, i - 1); val b = min(n - 1, i + 1)
            val dx = p[b * 2] - p[a * 2]; val dy = p[b * 2 + 1] - p[a * 2 + 1]
            val m = hypot(dx, dy).let { if (it > 0) it else 1f }
            out[i * 2] = -dy / m; out[i * 2 + 1] = dx / m
        }
        return out
    }

    /** [shake]：線條第幾種抖法（0 不抖）。兩端一定停在原來的點上，另一筆才接得上。 */
    fun stroke(raw: FloatArray, w: Float, wob: Float, head: Float, tail: Float, easeIn: Float, easeOut: Float, hand: FloatArray, shake: Int = 0): Stroke? {
        val from = raw.size / 2
        if (from < 2) return null
        val d = FloatArray(from)
        for (i in 1 until from) d[i] = d[i - 1] + hypot(raw[i * 2] - raw[i * 2 - 2], raw[i * 2 + 1] - raw[i * 2 - 1])
        val total = d.last()
        if (total <= 1e-3f) return null
        val m = max(2, floor(total / STEP).toInt() + 1)
        val n = m + 1
        val p = FloatArray(n * 2)
        var j = 0
        for (k in 0 until n) {
            val s = total * k / m
            while (j < from - 2 && d[j + 1] < s) j++
            val gap = (d[j + 1] - d[j]).let { if (it > 0) it else 1f }
            val t = (s - d[j]) / gap
            p[k * 2] = raw[j * 2] + (raw[j * 2 + 2] - raw[j * 2]) * t
            p[k * 2 + 1] = raw[j * 2 + 1] + (raw[j * 2 + 3] - raw[j * 2 + 1]) * t
        }
        val side = normals(p)
        val c = FloatArray(n * 2)
        for (i in 0 until n) {
            // 法線先抹平，尖角附近才不會亂跳
            var x = 0f; var y = 0f
            for (q in max(0, i - 3)..min(n - 1, i + 3)) { x += side[q * 2]; y += side[q * 2 + 1] }
            val l = hypot(x, y).let { if (it > 0) it else 1f }
            val s = total * i / m
            val edge = min(1f, min(s / 14f, (total - s) / 14f))
            var off = wob * (sin(FULL * s / hand[0] + hand[1]) + 0.50f * sin(FULL * s / hand[2] + hand[3]) + 0.07f * sin(FULL * s / hand[4] + hand[5]))
            if (shake > 0) off += SHAKE * min(1f, wob) * (sin(FULL * s / 46f + shake * 2.4f + hand[1]) + 0.5f * sin(FULL * s / 19f + shake * 4.1f + hand[3]))
            c[i * 2] = p[i * 2] + x / l * off * edge
            c[i * 2 + 1] = p[i * 2 + 1] + y / l * off * edge
        }
        val out = normals(c)
        val left = FloatArray(n * 2)
        val right = FloatArray(n * 2)
        val dots = ArrayList<Float>()
        for (i in 0 until n) {
            val s = total * i / m
            val press = 1 + 0.13f * sin(FULL * s / hand[6] + hand[7]) + 0.09f * sin(FULL * s / hand[8] + hand[9])
            val r = w / 2 * press * (head + (1 - head) * min(1f, s / easeIn)) * (tail + (1 - tail) * min(1f, (total - s) / easeOut))
            left[i * 2] = c[i * 2] + out[i * 2] * r; left[i * 2 + 1] = c[i * 2 + 1] + out[i * 2 + 1] * r
            right[i * 2] = c[i * 2] - out[i * 2] * r; right[i * 2 + 1] = c[i * 2 + 1] - out[i * 2 + 1] * r
            val turn = i in 2..n - 3 && out[i * 2] * out[i * 2 - 4] + out[i * 2 + 1] * out[i * 2 - 3] < 0.6f
            if (i == 0 || i == n - 1 || turn) { dots.add(c[i * 2]); dots.add(c[i * 2 + 1]); dots.add(r) }
        }
        return Stroke(left, right, dots.toFloatArray())
    }

    /** 線條抖動的幅度：只看得出線是活的，看不出在跳 */
    private const val SHAKE = 0.42f

    /** 耳朵抖一下：尖端動最多，底不動。[ear] 是 CatArt.EARS 裡外側的底、尖、內側的底 */
    fun twitch(raw: FloatArray, base: Int, tip: Int, inner: Int, much: Float) {
        if (much == 0f) return
        val out = if (raw[tip * 2] > (raw[base * 2] + raw[inner * 2]) / 2) 1f else -1f
        for (i in min(base, inner)..max(base, inner)) {
            val k = if ((i < tip) == (base < tip)) (i - base) / (tip - base).toFloat() else (i - inner) / (tip - inner).toFloat()
            val pull = k.coerceIn(0f, 1f).pow(1.3f) * much
            raw[i * 2] += out * 9f * pull
            raw[i * 2 + 1] += 3.5f * pull
        }
    }

    /** 尾巴晃一下：[held] 時兩頭都不動（首頁的尾巴尾端接著時間線），不然就是愈靠近尾端晃愈多 */
    fun sway(raw: FloatArray, much: Float, held: Boolean) {
        if (much == 0f) return
        val at = share(raw)
        if (held) {
            for (i in at.indices) { val k = sin(PI * at[i]).toFloat().coerceAtLeast(0f).pow(1.4f) * much; raw[i * 2] += 9f * k; raw[i * 2 + 1] += 2f * k }
            return
        }
        val x0 = raw[0]; val y0 = raw[1]
        for (i in at.indices) {
            val a = 0.085f * much * at[i].pow(1.2f)
            val x = raw[i * 2] - x0; val y = raw[i * 2 + 1] - y0
            val cos = kotlin.math.cos(a); val sin = sin(a)
            raw[i * 2] = x0 + x * cos - y * sin
            raw[i * 2 + 1] = y0 + x * sin + y * cos
        }
    }
}
