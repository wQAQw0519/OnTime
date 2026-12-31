package com.example.myapplicationproject.utils

import kotlin.math.max
import kotlin.math.min

/** 桌布的外觀怎麼決定：遮罩多深、文字用深色還是淺色、今天輪到哪一張、照片怎麼鋪滿。純計算，不碰畫面。 */
object WallpaperLook {
    enum class TextChoice { AUTO, DARK, LIGHT }

    /** 整個 App 要用深色畫面（淺色字）、淺色畫面（深色字），還是跟著手機 */
    enum class Night { YES, NO, FOLLOW }

    /** scrim：遮罩的不透明度（百分比）。深色字配白遮罩，淺色字配深藍遮罩。 */
    data class Look(val scrim: Int, val darkText: Boolean)

    /** 圖片畫在哪：放大幾倍、左上角在畫面的哪裡 */
    data class Place(val scale: Float, val left: Float, val top: Float)

    /** 照片的明暗：mean 平均亮度；lo、hi 是「最暗的一塊」和「最亮的一塊」（把照片切成約 8 欄的小塊，各自取平均） */
    data class Stats(val mean: Int, val lo: Int, val hi: Int)

    const val MIN_SCRIM = 15
    const val MAX_SCRIM = 70
    const val MAX_ZOOM = 4f
    /** 平均亮度低於這個值的照片算暗，自動時用淺色字 */
    const val DARK_BELOW = 140
    /** 深色字底下至少要這麼亮、淺色字底下最多這麼亮（0 到 255），字和底的對比才有 4.5:1 以上 */
    const val LIGHT_ENOUGH = 155
    const val DARK_ENOUGH = 100
    /** 深色遮罩本身的亮度 */
    private const val DARK_SCRIM_GREY = 20
    private const val BLOCK = 4

    /**
     * lum：縮小後照片每一點的亮度（0 到 255），w 是寬（建議 32）。
     * 用小塊的平均而不是單一像素：星星那種小亮點不影響閱讀，月亮那種一大塊亮的才會。
     */
    fun analyse(lum: IntArray, w: Int): Stats {
        if (lum.isEmpty() || w <= 0) return Stats(128, 0, 255)
        val h = lum.size / w
        if (h == 0) return Stats(lum.average().toInt(), lum.min(), lum.max())
        var lo = 255
        var hi = 0
        for (by in 0 until h step BLOCK) for (bx in 0 until w step BLOCK) {
            var sum = 0
            var n = 0
            for (y in by until min(by + BLOCK, h)) for (x in bx until min(bx + BLOCK, w)) { sum += lum[y * w + x]; n++ }
            val block = sum / n
            lo = min(lo, block)
            hi = max(hi, block)
        }
        return Stats((lum.sumOf { it.toLong() } / lum.size).toInt(), lo, hi)
    }

    /**
     * 自動的遮罩深淺：蓋到照片上最不利的那一塊也看得清楚為止。
     * 深色字配白遮罩，要把最暗的一塊提亮到 [LIGHT_ENOUGH]；淺色字配深藍遮罩，要把最亮的一塊壓暗到 [DARK_ENOUGH]。
     */
    fun scrimFor(lo: Int, hi: Int, darkText: Boolean): Int {
        val need = if (darkText) (LIGHT_ENOUGH - lo) / (255 - lo).coerceAtLeast(1).toFloat()
            else (hi - DARK_ENOUGH) / (hi - DARK_SCRIM_GREY).coerceAtLeast(1).toFloat()
        return Math.ceil(need * 100.0).toInt().coerceIn(MIN_SCRIM, MAX_SCRIM)
    }

    /**
     * 文字顏色是靠整個 App 的深淺色畫面來換的。
     * 自己選了深色字或淺色字就照選的；自動時：夜裡（late）用淺色字，暗的照片用淺色字，其他跟著手機設定。
     */
    fun night(photo: Boolean, text: TextChoice, mean: Int, late: Boolean): Night = when {
        photo && text == TextChoice.DARK -> Night.NO
        photo && text == TextChoice.LIGHT -> Night.YES
        late -> Night.YES
        photo && mean < DARK_BELOW -> Night.YES
        else -> Night.FOLLOW
    }

    /** 畫面上實際要蓋的遮罩。nightNow：現在是不是深色畫面（淺色字）。manualScrim：使用者自己調的，null 表示自動。 */
    fun shown(photo: Boolean, lo: Int, hi: Int, manualScrim: Int?, nightNow: Boolean): Look {
        val darkText = !nightNow
        val scrim = when {
            // 內建桌布的白天版配深色字、夜晚版配淺色字，畫的時候就留好對比，不用再蓋遮罩
            !photo -> 0
            manualScrim != null -> manualScrim.coerceIn(0, 100)
            else -> scrimFor(lo, hi, darkText)
        }
        return Look(scrim, darkText)
    }

    /** 每天自動換：同一天不管開幾次都是同一張，隔天換下一張。 */
    fun dailyIndex(year: Int, dayOfYear: Int, count: Int): Int = if (count <= 0) 0 else Math.floorMod(year * 366 + dayOfYear, count)

    /** 剛好蓋滿畫面的縮放倍率，不會露出空白。 */
    fun coverScale(viewW: Int, viewH: Int, imageW: Int, imageH: Int): Float =
        if (imageW <= 0 || imageH <= 0) 1f else max(viewW / imageW.toFloat(), viewH / imageH.toFloat())

    /** 把位移限制在不露出空白的範圍。view：畫面邊長；content：縮放後圖片邊長；offset：圖片左上角的位置。 */
    fun clampOffset(view: Int, content: Float, offset: Float): Float = offset.coerceIn(min(view - content, 0f), 0f)

    /** zoom：使用者放大的倍數（1 到 4）；cx、cy：圖片上哪一點（0 到 1）要放在畫面正中間。 */
    fun place(viewW: Int, viewH: Int, imageW: Int, imageH: Int, zoom: Float, cx: Float, cy: Float): Place {
        val scale = coverScale(viewW, viewH, imageW, imageH) * zoom.coerceIn(1f, MAX_ZOOM)
        val w = imageW * scale
        val h = imageH * scale
        return Place(scale, clampOffset(viewW, w, viewW / 2f - cx * w), clampOffset(viewH, h, viewH / 2f - cy * h))
    }

    /** 手指拖了 dx、dy 之後，畫面正中間對到圖片上的哪一點。已經限制在不露白的範圍，所以拖到邊就停。 */
    fun drag(viewW: Int, viewH: Int, imageW: Int, imageH: Int, zoom: Float, cx: Float, cy: Float, dx: Float, dy: Float): Pair<Float, Float> {
        if (imageW <= 0 || imageH <= 0 || viewW <= 0 || viewH <= 0) return cx to cy
        val p = place(viewW, viewH, imageW, imageH, zoom, cx, cy)
        val w = imageW * p.scale
        val h = imageH * p.scale
        val left = clampOffset(viewW, w, p.left + dx)
        val top = clampOffset(viewH, h, p.top + dy)
        return ((viewW / 2f - left) / w) to ((viewH / 2f - top) / h)
    }
}
