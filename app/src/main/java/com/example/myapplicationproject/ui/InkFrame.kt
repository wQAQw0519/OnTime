package com.example.myapplicationproject.ui

import android.content.Context
import android.content.res.Resources
import android.content.res.TypedArray
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import androidx.core.content.res.ResourcesCompat
import com.example.myapplicationproject.R
import org.xmlpull.v1.XmlPullParser
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 手繪的底和框：先鋪一層平塗，再順著同一個方向塗上筆觸，最後用會變色、有粗有細的線描兩三次。
 * 按鈕、對話框、紙張、分隔線都用這一個畫，所以整個 App 看起來像同一個人畫的。
 * 在 drawable XML 裡用 `<drawable class="…InkFrame" app:inkKind="…"/>`，程式裡用 [of]。
 */
class InkFrame : Drawable() {
    enum class Kind {
        /** 圓角方塊：按鈕、選項 */
        BOX,
        /** 手畫的圓 */
        ROUND,
        /** 有尾巴的對話框 */
        SPEECH,
        /** 一張紙：上緣和下緣是波浪和彩色長線。pattern 填 1 時下緣不畫，直接鋪到底（底部導覽） */
        SHEET,
        /** 只在最上面畫一條分隔用的圖案（流動的線、點、弧、放射線），其他地方透明 */
        NOTE,
        /** 輸入框：淡淡的底，下面一條比較粗的線 */
        FIELD,
        /** 選到時才出現的一塊顏色（底部導覽） */
        SPOT,
        /** 清單的一列：沒有框，只有底下一條手畫的線；按下去才淡淡上色 */
        LINE
    }
    enum class Tail { LEFT, RIGHT, UP, DOWN }

    var kind = Kind.BOX
    var fill = Color.WHITE
    var fillOn = 0
    var lines = intArrayOf(0xFF2F6FE4.toInt(), 0xFF7B5BE6.toInt())
    var linesOn: IntArray? = null
    var radius = 0f
    var depth = 0f
    var lineWidth = 0f
    var hatch = 0.6f
    var seed = 1
    var tail = Tail.LEFT
    /** 對話框尾巴的位置：沿著那一邊的比例 */
    var tailAt = 0.5f
    /** NOTE 用哪一種圖案：0 流動的線、1 由大到小的點、2 同心弧、3 放射短線、4 一筆粗線 */
    var pattern = 0
    /** 選到時中間手畫一個勾：勾選框、日曆上準時的日子。不用字型的「✓」，字放很大才不會被切掉 */
    var tick = false
    /** 本身的大小：開關、拉桿的圓頭要用，其他的跟著畫面大小走 */
    var wide = -1
    var high = -1
    private var d = 3f
    private var res: Resources? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var alphaNow = 255

    // 算好的形狀；大小或狀態變了才重算
    private var built = false
    private var body: Path? = null
    private val main = Path()
    private val thin = Path()
    private var shader: Shader? = null
    // 紙的上緣和下緣分開畫，中間是普通的長方形，很長的頁面才不會慢
    private var foot: Path? = null
    private val footMain = Path()
    private val footThin = Path()
    private var rest = 0f
    private var restEnd = 0f
    private var pressed = false
    private var on = false
    private var enabled = true
    private var focused = false

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        use(r)
        val a: TypedArray = theme?.obtainStyledAttributes(attrs, R.styleable.InkFrame, 0, 0) ?: r.obtainAttributes(attrs, R.styleable.InkFrame)
        try {
            kind = Kind.entries[a.getInt(R.styleable.InkFrame_inkKind, 0)]
            fill = a.getColor(R.styleable.InkFrame_inkFill, Color.TRANSPARENT)
            fillOn = a.getColor(R.styleable.InkFrame_inkFillOn, 0)
            val first = a.getColor(R.styleable.InkFrame_inkLine, 0xFF2F6FE4.toInt())
            val second = a.getColor(R.styleable.InkFrame_inkLine2, first)
            lines = when {
                kind == Kind.SHEET && !a.hasValue(R.styleable.InkFrame_inkLine) -> rainbow(r, theme)
                a.hasValue(R.styleable.InkFrame_inkLine3) -> intArrayOf(first, second, a.getColor(R.styleable.InkFrame_inkLine3, second))
                else -> intArrayOf(first, second)
            }
            radius = a.getDimension(R.styleable.InkFrame_inkRadius, 22 * d)
            depth = a.getDimension(R.styleable.InkFrame_inkDepth, 0f)
            lineWidth = a.getDimension(R.styleable.InkFrame_inkWidth, 1.7f * d)
            hatch = a.getFloat(R.styleable.InkFrame_inkHatch, 0.6f)
            seed = a.getInt(R.styleable.InkFrame_inkSeed, 1)
            pattern = a.getInt(R.styleable.InkFrame_inkPattern, 0)
            tick = a.getBoolean(R.styleable.InkFrame_inkTick, false)
            wide = a.getDimensionPixelSize(R.styleable.InkFrame_inkWide, -1)
            high = a.getDimensionPixelSize(R.styleable.InkFrame_inkHigh, -1)
        } finally { a.recycle() }
    }

    private fun use(r: Resources) { res = r; d = r.displayMetrics.density }

    // ---- 狀態 ----
    override fun isStateful() = true
    /** 取得焦點時自己會把線描粗，不要系統再蓋一塊灰色 */
    override fun hasFocusStateSpecified() = true
    override fun onStateChange(state: IntArray): Boolean {
        val p = android.R.attr.state_pressed in state
        val o = android.R.attr.state_checked in state || android.R.attr.state_selected in state || android.R.attr.state_activated in state
        val e = android.R.attr.state_enabled in state
        val f = android.R.attr.state_focused in state
        if (p == pressed && o == on && e == enabled && f == focused) return false
        // 只有按下和停用不用重算形狀
        if (o != on || f != focused) built = false
        pressed = p; on = o; enabled = e; focused = f
        invalidateSelf()
        return true
    }

    override fun onBoundsChange(bounds: Rect) { built = false }

    /** 換了顏色或種類之後叫一次 */
    fun redo() { built = false; invalidateSelf() }

    // ---- 形狀 ----
    private fun build() {
        built = true
        main.rewind(); thin.rewind(); footMain.rewind(); footThin.rewind(); body = null; foot = null; shader = null; rest = 0f; restEnd = 0f
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        // 大小也算進去，上下兩顆不同寬的按鈕線條才不會一模一樣
        val pen = InkPen(seed * 31 + b.width() / 8 + b.height() / 3)
        val w = lineWidth * (if (on || focused) 1.5f else 1f)
        val l = b.left.toFloat()
        val t = b.top.toFloat()
        val r = b.right.toFloat()
        val bt = b.bottom.toFloat()
        val c = if (on) linesOn ?: lines else lines
        when (kind) {
            Kind.BOX, Kind.SPOT, Kind.ROUND, Kind.FIELD -> {
                val bulge = min(1.6f * d, min(b.width(), b.height()) * 0.03f)
                val m = w * 0.8f + bulge
                val x1 = r - m - depth * 0.7f
                val y1 = bt - m - depth
                if (x1 - l - m < 4 || y1 - t - m < 4) return
                val shape = when (kind) {
                    Kind.ROUND -> pen.oval((l + m + x1) / 2, (t + m + y1) / 2, (x1 - l - m) / 2, (y1 - t - m) / 2)
                    else -> pen.box(l + m, t + m, x1, y1, radius, bulge)
                }
                // 小小的圓也要取夠多點，不然會變成多邊形
                val e = pen.even(shape, true, min(4f * d, (x1 - l - m + y1 - t - m) / 24f))
                body = InkPen.path(e)
                shader = gradient(c, l, t, r, bt)
                if (kind == Kind.FIELD) {
                    // 下緣描粗，其他三邊只輕輕帶過
                    pen.stroke(thin, e, true, 0f, 1.02f, w * 0.55f, 0.03f, 0.03f, 0.3f * d, d)
                    val low = pen.even(pen.spline(floatArrayOf(l + m + radius * 0.35f, y1 - bulge * 0.4f, (l + x1) / 2, y1 + bulge * 0.7f, x1 - radius * 0.35f, y1 - bulge * 0.4f), false), false, 4f * d)
                    pen.stroke(main, low, false, 0f, 1f, w * 1.25f, 0.12f, 0.2f, 0.4f * d, d)
                } else if (kind != Kind.SPOT || lineWidth > 0) {
                    val a = pen.pick(0.05f, 0.35f)
                    pen.stroke(main, e, true, a, a + 0.56f, w, 0.10f, 0.16f, 0.25f * d, d)
                    pen.stroke(main, e, true, a + 0.50f, a + 1.05f, w, 0.12f, 0.12f, 0.25f * d, d)
                    val a2 = pen.pick(0f, 1f)
                    pen.stroke(thin, e, true, a2, a2 + 0.42f, w * 0.52f, 0.16f, 0.3f, 1.1f * d, d)
                    pen.stroke(thin, e, true, a2 + 0.52f, a2 + 0.86f, w * 0.45f, 0.2f, 0.35f, 1.3f * d, d)
                }
                if (tick && on) {
                    val s = min(x1 - l - m, y1 - t - m)
                    val cx = (l + m + x1) / 2
                    val cy = (t + m + y1) / 2
                    pen.stroke(main, pen.even(floatArrayOf(cx - s * 0.25f, cy + s * 0.02f, cx - s * 0.07f, cy + s * 0.21f, cx + s * 0.27f, cy - s * 0.21f), false, 1.2f * d), false, 0f, 1f, w * 1.3f, 0.1f, 0.2f)
                }
            }
            Kind.SPEECH -> speech(pen, l, t, r, bt, w, c)
            Kind.SHEET -> {
                val amp = 3.4f * d
                val n = max(4, (b.width() / (52 * d)).toInt())
                fun wave(y: Float): FloatArray {
                    val p = FloatArray((n + 1) * 2)
                    val ph = pen.pick(0f, 6.28f)
                    for (i in 0..n) {
                        p[i * 2] = l - 10 * d + (b.width() + 20 * d) * i / n
                        p[i * 2 + 1] = y + amp * sin(ph + 2 * PI * 1.6 * i / n).toFloat() * (if (i % 2 == 0) 1f else 0.6f) + pen.jit(0.8f * d)
                    }
                    return pen.even(pen.spline(p, false), false, 5f * d)
                }
                fun ink(line: FloatArray, bold: Path, light: Path) {
                    pen.stroke(bold, line, false, 0f, 1f, w, 0.03f, 0.03f, 0.2f * d, d)
                    val a = pen.pick(0.05f, 0.35f)
                    pen.stroke(light, line, false, a, a + 0.45f, w * 0.55f, 0.2f, 0.4f, 1.6f * d, d)
                }
                fun half(line: FloatArray, y: Float) = InkPen.path(line, false).apply { lineTo(r + 10 * d, y); lineTo(l - 10 * d, y); close() }
                val y0 = t + w + amp + 1.5f * d
                val top = wave(y0)
                rest = y0 + amp + 6 * d
                body = half(top, rest)
                shader = gradient(c, l, 0f, r, 0f)
                ink(top, main, thin)
                restEnd = bt
                val y1 = bt - w - amp - 1.5f * d
                if (pattern != 1 && y1 - amp - 6 * d > rest) {
                    val low = wave(y1)
                    restEnd = y1 - amp - 6 * d
                    foot = half(low, restEnd)
                    ink(low, footMain, footThin)
                }
            }
            Kind.NOTE -> note(pen, l, t, r, w, c)
            Kind.LINE -> {
                val y = bt - w - 1.6f * d
                val wide = r - l
                val line = pen.even(pen.spline(floatArrayOf(l, y + pen.jit(0.8f * d), l + wide * 0.3f, y + pen.jit(1.2f * d), l + wide * 0.66f, y + pen.jit(1.2f * d), r, y + pen.jit(0.8f * d)), false), false, 5f * d)
                pen.stroke(main, line, false, 0f, 1f, w, 0.05f, 0.45f, 0.4f * d, d)
                shader = gradient(c, l, 0f, r, 0f)
                if (y - t > 16 * d) body = InkPen.path(pen.box(l, t + 2 * d, r, y - 3 * d, min(16f * d, (y - t) / 3), d))
            }
        }
    }

    private fun gradient(c: IntArray, l: Float, t: Float, r: Float, b: Float): Shader =
        LinearGradient(l, t, r, b, if (c.size > 1) c else intArrayOf(c[0], c[0]), null, Shader.TileMode.CLAMP)

    private fun speech(pen: InkPen, l: Float, t: Float, r: Float, b: Float, w: Float, c: IntArray) {
        val tip = 13 * d
        val m = w + 2 * d
        val x0 = l + m + if (tail == Tail.LEFT) tip else 0f
        val x1 = r - m - if (tail == Tail.RIGHT) tip else 0f
        val y0 = t + m + if (tail == Tail.UP) tip else 0f
        val y1 = b - m - if (tail == Tail.DOWN) tip else 0f
        if (x1 - x0 < 20 * d || y1 - y0 < 16 * d) return
        val shape = pen.even(pen.box(x0, y0, x1, y1, radius, 2.2f * d), true, 4f * d)
        val n = shape.size / 2
        // 找到尾巴那一邊最靠近位置的點，把那一小段換成尖尖的尾巴
        val ax: Float
        val ay: Float
        val px: Float
        val py: Float
        when (tail) {
            Tail.LEFT -> { ax = x0; ay = y0 + (y1 - y0) * tailAt; px = l + 2 * d; py = ay + 3 * d }
            Tail.RIGHT -> { ax = x1; ay = y0 + (y1 - y0) * tailAt; px = r - 2 * d; py = ay + 3 * d }
            Tail.UP -> { ax = x0 + (x1 - x0) * tailAt; ay = y0; px = ax - 3 * d; py = t + 2 * d }
            Tail.DOWN -> { ax = x0 + (x1 - x0) * tailAt; ay = y1; px = ax - 3 * d; py = b - 2 * d }
        }
        var best = 0
        var bd = Float.MAX_VALUE
        for (i in 0 until n) {
            val q = (shape[i * 2] - ax).let { it * it } + (shape[i * 2 + 1] - ay).let { it * it }
            if (q < bd) { bd = q; best = i }
        }
        val gap = 2       // 尾巴根部的寬度：左右各兩點，每點 4dp
        val keep = n - gap * 2
        val open = FloatArray((keep + 1) * 2)
        for (i in 0..keep) {
            val k = Math.floorMod(best + gap + i, n)
            open[i * 2] = shape[k * 2]
            open[i * 2 + 1] = shape[k * 2 + 1]
        }
        body = InkPen.path(open, false).apply { lineTo(px, py); close() }
        shader = gradient(c, l, t, r, b)
        pen.stroke(main, open, false, 0f, 0.56f, w, 0.04f, 0.14f, 0.25f * d, d)
        pen.stroke(main, open, false, 0.50f, 1f, w, 0.12f, 0.04f, 0.25f * d, d)
        val horn = floatArrayOf(open[keep * 2], open[keep * 2 + 1], px, py, open[0], open[1])
        val hornE = pen.even(horn, false, 2.5f * d)
        pen.stroke(main, hornE, false, 0f, 1f, w * 0.95f, 0.06f, 0.06f, 0f, d)
        val a = pen.pick(0.05f, 0.4f)
        pen.stroke(thin, open, false, a, a + 0.42f, w * 0.5f, 0.2f, 0.35f, 1.2f * d, d)
    }

    /** 分隔用的圖案，畫在最上面 20dp 裡 */
    private fun note(pen: InkPen, l: Float, t: Float, r: Float, w: Float, c: IntArray) {
        val y = t + 10 * d
        val width = r - l
        shader = gradient(c, l, 0f, r, 0f)
        when (pattern) {
            1 -> { // 由大到小的點，中間接一條線
                val n = 9
                for (i in 0 until n) dot(main, l + 6 * d + i * 11 * d, y + pen.jit(0.8f * d), (3.6f - i * 0.36f) * d, pen)
                val line = pen.even(pen.spline(floatArrayOf(l + 108 * d, y, l + width * 0.55f, y - 2.4f * d, l + width * 0.8f, y + 2f * d, r, y), false), false, 5 * d)
                pen.stroke(main, line, false, 0f, 1f, w * 0.8f, 0.05f, 0.5f, 0.3f * d, d)
            }
            2 -> { // 同心弧
                for (k in 0..2) for (s in 0..1) {
                    val rr = (5 + k * 4.4f) * d
                    val cx = l + (18 + s * 34) * d
                    arc(main, pen, cx, y + 6 * d, rr, 190f, 350f, w * 0.75f)
                }
                val line = pen.even(pen.spline(floatArrayOf(l + 74 * d, y + 4 * d, l + width * 0.5f, y + 1f * d, l + width * 0.78f, y + 5f * d, r, y + 3f * d), false), false, 5 * d)
                pen.stroke(main, line, false, 0f, 1f, w * 0.8f, 0.05f, 0.5f, 0.3f * d, d)
            }
            3 -> { // 放射短線
                val cx = l + 16 * d
                for (i in 0 until 9) {
                    val a = PI * (1.06 + 0.88 * i / 8)
                    val r0 = 5.5f * d
                    val r1 = (if (i % 2 == 0) 13f else 10f) * d
                    val p = floatArrayOf(cx + (r0 * cos(a)).toFloat(), y + 6 * d + (r0 * sin(a)).toFloat(), cx + (r1 * cos(a)).toFloat(), y + 6 * d + (r1 * sin(a)).toFloat())
                    pen.stroke(main, pen.even(p, false, 1.6f * d), false, 0f, 1f, w * 0.8f, 0.1f, 0.6f, 0f, d)
                }
                val line = pen.even(pen.spline(floatArrayOf(l + 36 * d, y + 6 * d, l + width * 0.42f, y + 2f * d, l + width * 0.72f, y + 7f * d, r, y + 4f * d), false), false, 5 * d)
                pen.stroke(main, line, false, 0f, 1f, w * 0.8f, 0.05f, 0.5f, 0.3f * d, d)
            }
            4 -> { // 一筆粗一點的彩色線，畫在時間底下當強調
                val m = t + bounds.height() / 2f
                val line = pen.even(pen.spline(floatArrayOf(l, m - 0.6f * d, l + width * 0.33f, m + 1.6f * d, l + width * 0.70f, m - 1.2f * d, r, m + 0.8f * d), false), false, 4 * d)
                pen.stroke(main, line, false, 0f, 1f, w, 0.2f, 0.5f, 0.3f * d, d)
            }
            else -> for (k in 0..2) { // 三條會交錯的長線，像同一股水流
                val ph = pen.pick(0f, 6.28f)
                val n = 7
                val p = FloatArray((n + 1) * 2)
                for (i in 0..n) { p[i * 2] = l + width * i / n; p[i * 2 + 1] = y + (3.6f * sin(ph + 2 * PI * (0.9 + 0.25 * k) * i / n).toFloat() + (k - 1) * 1.6f) * d }
                pen.stroke(if (k == 1) main else thin, pen.even(pen.spline(p, false), false, 5 * d), false, 0.02f * k, 1f - 0.05f * k, w * (if (k == 1) 0.95f else 0.7f), 0.08f, 0.22f, 0.2f * d, d)
            }
        }
    }

    private fun dot(out: Path, x: Float, y: Float, r: Float, pen: InkPen) { out.addPath(InkPen.path(pen.oval(x, y, r, r, 0.07f, 7))) }

    private fun arc(out: Path, pen: InkPen, cx: Float, cy: Float, r: Float, from: Float, to: Float, w: Float) {
        val n = 14
        val p = FloatArray((n + 1) * 2)
        for (i in 0..n) { val a = (from + (to - from) * i / n) * PI / 180; p[i * 2] = cx + (r * cos(a)).toFloat(); p[i * 2 + 1] = cy + (r * sin(a)).toFloat() }
        pen.stroke(out, p, false, 0f, 1f, w, 0.2f, 0.25f, 0f, d)
    }

    // ---- 畫出來 ----
    override fun draw(canvas: Canvas) {
        if (kind == Kind.SPOT && !on) return
        if (!built) build()
        val b = bounds
        val tint = when {
            !enabled && depth > 0 -> InkPen.mix(fill, 0xFF9AA0C8.toInt(), 0.45f)
            on && fillOn != 0 -> fillOn
            else -> fill
        }
        val push = if (pressed && depth > 0) depth * 0.8f else 0f
        val save = canvas.save()
        body?.let { shape ->
            if (kind == Kind.LINE) {
                if (on && fillOn != 0) flat(canvas, shape, fillOn)
                if (pressed) flat(canvas, shape, lines[0] and 0xFFFFFF or 0x24000000)
                return@let
            }
            if (depth > 0 && push == 0f) {
                canvas.translate(depth * 0.7f, depth)
                flat(canvas, shape, InkPen.side(tint, lines[lines.size - 1]))
                canvas.translate(-depth * 0.7f, -depth)
            }
            canvas.translate(push * 0.7f, push)
            if (Color.alpha(tint) > 0) {
                val now = if (pressed && depth == 0f) InkPen.mix(tint, lines[0], 0.14f) else tint
                flat(canvas, shape, now)
                if (kind == Kind.SHEET && rest < restEnd) canvas.drawRect(b.left.toFloat(), rest - 0.5f, b.right.toFloat(), restEnd + 0.5f, paint)
                foot?.let { canvas.drawPath(it, paint) }
                if (hatch > 0 && kind != Kind.SHEET) shadeWith(canvas, shape, InkPen.strokeOn(now))
            }
        }
        paint.shader = shader
        paint.color = Color.BLACK
        val fade = if (enabled) 1f else 0.5f
        paint.alpha = (alphaNow * fade).toInt()
        if (shader != null) {
            canvas.drawPath(main, paint)
            if (foot != null) canvas.drawPath(footMain, paint)
            paint.alpha = (alphaNow * 0.72f * fade).toInt()
            canvas.drawPath(thin, paint)
            if (foot != null) canvas.drawPath(footThin, paint)
        }
        paint.shader = null
        canvas.restoreToCount(save)
    }

    private fun flat(canvas: Canvas, shape: Path, color: Int) {
        paint.shader = null
        paint.color = color
        paint.alpha = Color.alpha(color) * alphaNow / 255
        canvas.drawPath(shape, paint)
    }

    private val turn = Matrix()
    private var tileFor = 0
    private fun shadeWith(canvas: Canvas, shape: Path, color: Int) {
        val bitmap = res?.let { InkTiles.hatch(it) } ?: return
        if (tilePaint.shader == null) tilePaint.shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        turn.setScale(d / 3f, d / 3f)
        turn.postTranslate(bounds.left + (seed * 137 % 512) * d / 3f, bounds.top + (seed * 71 % 512) * d / 3f)
        tilePaint.shader.setLocalMatrix(turn)
        if (tileFor != color) { tileFor = color; tilePaint.colorFilter = PorterDuffColorFilter(color or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN) }
        tilePaint.alpha = (255 * hatch * alphaNow / 255).toInt().coerceIn(0, 255)
        canvas.drawPath(shape, tilePaint)
    }

    override fun getIntrinsicWidth() = wide
    override fun getIntrinsicHeight() = high
    override fun setAlpha(alpha: Int) { alphaNow = alpha; invalidateSelf() }
    override fun getAlpha() = alphaNow
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** 紙張上緣的線：從藍紫一路變到粉紅 */
        private val RAINBOW = intArrayOf(R.color.ink_violet, R.color.ink_blue, R.color.ink_teal, R.color.ink_mint, R.color.ink_gold, R.color.ink_coral, R.color.ink_rose)
        fun rainbow(r: Resources, theme: Resources.Theme?) = IntArray(RAINBOW.size) { ResourcesCompat.getColor(r, RAINBOW[it], theme) }

        /** 程式裡建立：顏色用資源編號 */
        fun of(c: Context, kind: Kind, fill: Int, vararg lines: Int, block: InkFrame.() -> Unit = {}) = from(c.resources, c.theme, kind, fill, *lines, block = block)

        fun from(r: Resources, theme: Resources.Theme?, kind: Kind, fill: Int, vararg lines: Int, block: InkFrame.() -> Unit = {}): InkFrame = InkFrame().apply {
            use(r)
            this.kind = kind
            this.fill = if (fill == 0) Color.TRANSPARENT else ResourcesCompat.getColor(r, fill, theme)
            this.lines = IntArray(lines.size) { ResourcesCompat.getColor(r, lines[it], theme) }
            radius = 22 * d
            lineWidth = 1.7f * d
            block()
        }
    }
}
