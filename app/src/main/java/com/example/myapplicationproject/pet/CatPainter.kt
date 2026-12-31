package com.example.myapplicationproject.pet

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
import com.example.myapplicationproject.ui.InkPen
import java.util.IdentityHashMap

/**
 * 把一個動作畫到畫布上。畫布要先移動、放大好，座標用 pet.py 的單位。
 * 每一筆只算一次就留著；只有正在抖的耳朵和正在晃的尾巴每一格重算。全部是平塗的線和底色，沒有模糊或發光。
 */
internal class CatPainter(private val pose: PetPose, private val art: CatDrawing, private val night: Boolean, private val grain: Bitmap?, private val home: Home? = null) {
    /** 坐在木筏上。首頁的尾巴還會往下接到時間線：[next] 是交給時間線之後的下一點，[tint] 是接上去的那個顏色；別的地方是 null，尾巴照平常翹著。 */
    class Home(val raft: Bitmap?, val next: FloatArray?, val tint: Int)

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val kept = IdentityHashMap<CatPart, Array<Path?>>()
    private val shaders = HashMap<Long, Shader>()
    private val cream = if (night) CatArt.CREAM_NIGHT else CatArt.CREAM
    private val blinks = art.layers.any { it.name == CatLayer.Name.BLINK }

    // 首頁的尾巴：往上捲的那一段和往下流的那一段，各有自己的顏色
    private val river = home?.next?.let { next ->
        val p = art.river.copyOf()
        p[p.size - 2] = next[0]; p[p.size - 1] = next[1]
        CatPen.raw(arrayOf(p)).let { it.copyOf(it.size - 2 * SEG) }
    }
    private val rising = Path()
    private val falling = Path()
    private val under = Path()
    private val peak = river?.let { p -> (0 until p.size / 2).minByOrNull { p[it * 2 + 1] }!! } ?: 0
    private val up = river?.let { p -> tone(LinearGradient(0f, p[peak * 2 + 1], 0f, p[1], colours(CatLine.OUT).let { intArrayOf(it[1], it[2]) }, null, Shader.TileMode.CLAMP)) }
    private val down = river?.let { p -> tone(LinearGradient(0f, p[peak * 2 + 1], 0f, p[p.size - 1], colours(CatLine.OUT)[1], home!!.tint, Shader.TileMode.CLAMP)) }

    fun draw(canvas: Canvas, m: CatMove) {
        if (home != null) {
            home.raft?.takeIf { !it.isRecycled }?.let { canvas.drawBitmap(it, FLOAT, image) }
            if (river != null) tail(canvas, m) else art.layers.firstOrNull { it.name == CatLayer.Name.TAIL }?.parts?.forEach { p ->
                if (p is CatLine) halo(canvas, CatPen.raw(p.segs).also { if (pose != PetPose.SLEEP) CatPen.sway(it, m.sway, false) })
            }
        }
        for (layer in art.layers) {
            when (layer.name) {
                CatLayer.Name.EYES -> if (m.blink && blinks) continue
                CatLayer.Name.BLINK -> if (!m.blink) continue
                CatLayer.Name.TAIL -> if (river != null) continue
                else -> Unit
            }
            val save = canvas.save()
            canvas.translate(layer.px + layer.x, layer.py + layer.y + (if (pose == PetPose.SLEEP && layer.name == CatLayer.Name.MARKS) -5f * m.act else 0f))
            canvas.rotate(layer.rot + m.act * lean(layer.name))
            canvas.translate(-layer.px, -layer.py)
            for (p in if (home != null && layer.name == CatLayer.Name.BODY) art.floor ?: layer.parts else layer.parts) part(canvas, p, layer, m)
            canvas.restoreToCount(save)
        }
    }

    /** 小動作轉幾度：揮手、拍你、扶著轉盤、手上的花輕輕搖 */
    private fun lean(name: CatLayer.Name) = when {
        pose == PetPose.WAVE && name == CatLayer.Name.PAW_R -> 9f
        pose == PetPose.WAKE && name == CatLayer.Name.PAW_R -> 6f
        pose == PetPose.WHEEL && name == CatLayer.Name.PROP -> 7f
        pose == PetPose.COMFORT && name == CatLayer.Name.PROP -> 5f
        else -> 0f
    }

    private fun part(canvas: Canvas, p: CatPart, layer: CatLayer, m: CatMove) {
        val twitch = layer.name == CatLayer.Name.HEAD && (m.earL != 0f || m.earR != 0f)
        when (p) {
            is CatFill -> {
                flat.color = if (p.col == CatArt.CREAM) cream else p.col
                canvas.drawPath(if (twitch) shape(ears(p.segs, m)) else keep(p, 0) { shape(CatPen.raw(p.segs)) }, flat)
            }
            is CatBrush -> {
                ink.shader = tint(if (night) CatArt.BRUSH_NIGHT else p.col)
                ink.alpha = 205
                keep(p, 0) { CatPen.stroke(CatPen.raw(arrayOf(p.pts)), p.w, 0.8f, 0.5f, 0.4f, 12f, 20f, p.hand)?.let { path(it) } ?: Path() }.let { canvas.drawPath(it, ink) }
                ink.alpha = 255
            }
            is CatLine -> {
                ink.shader = if (p.col != 0) tint(if (night && p.where == CatLine.OUT) InkPen.mix(p.col, Color.WHITE, 0.34f) else p.col) else fade(p.where, layer.y)
                val swing = layer.name == CatLayer.Name.TAIL && pose != PetPose.SLEEP && m.sway != 0f
                val path = when {
                    twitch -> line(p, ears(p.segs, m), m.line)
                    swing -> line(p, CatPen.raw(p.segs).also { CatPen.sway(it, m.sway, false) }, m.line)
                    else -> keep(p, m.line) { line(p, CatPen.raw(p.segs), m.line) }
                }
                canvas.drawPath(path, ink)
            }
        }
    }

    private fun ears(segs: Array<out FloatArray>, m: CatMove) = CatPen.raw(segs).also { raw ->
        val e = CatArt.EARS
        CatPen.twitch(raw, e[0], e[1], e[2], m.earR)
        CatPen.twitch(raw, e[3], e[4], e[5], m.earL)
    }

    private fun line(p: CatLine, raw: FloatArray, shake: Int): Path =
        CatPen.stroke(raw, p.w, p.wob, p.head, p.tail, p.easeIn, p.easeOut, p.hand, shake)?.let { path(it) } ?: Path()

    /** 底下留一道紙的白，桌布很花時也看得清楚細細的尾巴 */
    private fun halo(canvas: Canvas, raw: FloatArray) {
        CatPen.stroke(raw, 17f, 0f, 0.8f, 0.1f, 12f, 60f, HAND)?.let { path(it, under) } ?: return
        flat.color = if (night) HALO_NIGHT else CatArt.CREAM
        flat.alpha = if (night) 120 else 235
        canvas.drawPath(under, flat)
        flat.alpha = 255
    }

    /** 尾巴捲一圈以後一路往下，尾端停在時間線開始的地方 */
    private fun tail(canvas: Canvas, m: CatMove) {
        val p = river?.copyOf() ?: return
        CatPen.sway(p, m.sway, true)
        halo(canvas, p)
        val s = CatPen.stroke(p, WIDE, 1.5f, 1f, 1f, 1f, 1f, HAND, m.line) ?: return
        // 重新取點以後，最高的那一點在哪裡
        val cut = (0 until s.left.size / 2).minByOrNull { s.left[it * 2 + 1] + s.right[it * 2 + 1] } ?: return
        band(s, 0, cut + 1, rising)
        band(s, cut, s.left.size / 2 - 1, falling)
        ink.shader = up
        canvas.drawPath(rising, ink)
        ink.shader = down
        canvas.drawPath(falling, ink)
    }

    private fun band(s: CatPen.Stroke, from: Int, to: Int, out: Path) {
        out.rewind()
        val end = to.coerceAtMost(s.left.size / 2 - 1)
        out.moveTo(s.left[from * 2], s.left[from * 2 + 1])
        for (i in from + 1..end) out.lineTo(s.left[i * 2], s.left[i * 2 + 1])
        for (i in end downTo from) out.lineTo(s.right[i * 2], s.right[i * 2 + 1])
        out.close()
    }

    private inline fun keep(p: CatPart, i: Int, make: () -> Path): Path {
        val all = kept.getOrPut(p) { arrayOfNulls(3) }
        return all[i] ?: make().also { all[i] = it }
    }

    private fun shape(raw: FloatArray) = Path().apply {
        moveTo(raw[0], raw[1])
        for (i in 1 until raw.size / 2) lineTo(raw[i * 2], raw[i * 2 + 1])
        close()
    }

    private fun path(s: CatPen.Stroke, out: Path = Path()): Path = out.apply {
        rewind()
        band(s, 0, s.left.size / 2 - 1, this)
        // 圓點和線要同一個方向，疊在一起的地方才不會變成洞
        for (i in 0 until s.dots.size / 3) addCircle(s.dots[i * 3], s.dots[i * 3 + 1], s.dots[i * 3 + 2], Path.Direction.CCW)
    }

    private fun colours(where: Int) = if (!night) CatArt.INK else when (where) { CatLine.OUT -> CatArt.INK_OUT; CatLine.EDGE -> CatArt.INK_EDGE; else -> CatArt.INK }

    /** 由上到下會變色的線。每一層自己移動過，顏色的高度要扣掉。 */
    private fun fade(where: Int, y: Float) = shaders.getOrPut(where.toLong() shl 40 or (y * 10).toInt().toLong().and(0xFFFFFFFFL)) {
        tone(LinearGradient(0f, art.top - y, 0f, art.low - y, colours(where), null, Shader.TileMode.CLAMP))
    }

    private fun tint(colour: Int) = shaders.getOrPut(1L shl 50 or colour.toLong().and(0xFFFFFFFFL)) { tone(LinearGradient(0f, 0f, 0f, 1f, colour, colour, Shader.TileMode.CLAMP)) }

    /** 線沿著紙紋缺一點一點，才像鉛筆 */
    private fun tone(colour: Shader): Shader =
        if (grain == null) colour else ComposeShader(BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT), colour, PorterDuff.Mode.SRC_IN)

    companion object {
        private const val SEG = 16
        /** 身體的線有多粗；尾巴交給時間線時也是這個粗細 */
        const val WIDE = 4.2f
        private const val HALO_NIGHT = 0xFF1B2158.toInt()
        /** 尾巴怎麼歪 */
        private val HAND = floatArrayOf(212f, 2.1f, 82f, 4.4f, 27f, 0.9f, 150f, 3.3f, 43f, 1.2f)
        /** 木筏圖的左上角和縮放（tools/draw/cat_art.py 的 RAFT、RK） */
        private val FLOAT = Matrix().apply { setScale(1 / CatArt.RAFT[4], 1 / CatArt.RAFT[4]); postTranslate(CatArt.RAFT[0], CatArt.RAFT[1]) }
    }
}
