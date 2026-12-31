package com.example.myapplicationproject

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import com.example.myapplicationproject.ui.WallpaperFlow
import com.example.myapplicationproject.utils.Motion
import com.example.myapplicationproject.utils.WallpaperLook
import com.example.myapplicationproject.utils.WallpaperScene
import com.example.myapplicationproject.utils.WallpaperStore
import kotlin.math.min

/**
 * 把桌布畫出來：圖片（鋪滿、可放大移動）、讓字看得清楚的遮罩、慢慢流動的線條和小東西。
 * 背景和「換桌布」的預覽共用，兩邊看到的才會一樣。全部是平塗，沒有模糊或發光。
 */
class WallpaperPainter {
    var shown: WallpaperStore.Shown? = null
    var zoom = 1f
    var cx = 0.5f
    var cy = 0.5f
    var look = WallpaperLook.Look(0, true)
    /** 流動了幾秒；0 就是靜止的樣子 */
    var time = 0f

    private val image = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private var flows = emptyList<WallpaperFlow>()
    private var flowsFor: Any? = null
    /** 現在的桌布有沒有會動的東西 */
    val moves get() = flows.isNotEmpty()

    fun read(store: WallpaperStore, shown: WallpaperStore.Shown?, night: Boolean) {
        this.shown = shown
        val photo = shown?.photo == true
        zoom = if (photo) store.zoom else 1f
        cx = if (photo) store.cx else 0.5f
        cy = if (photo) store.cy else 0.5f
        look = WallpaperLook.shown(photo, store.lo, store.hi, store.manualScrim, night)
        // 換了圖、開關線條或換了深淺色才重新準備，拖曳照片時不用
        val want = Triple(shown, photo && store.lines, night)
        if (want != flowsFor) {
            flowsFor = want
            val scenes = when { shown == null -> emptyList(); photo -> if (store.lines) WallpaperScene.photo else emptyList(); else -> listOfNotNull(shown.scene) }
            flows = scenes.map { WallpaperFlow(it, shown?.sprites.orEmpty(), night, shown?.grain) }
        }
    }

    fun draw(canvas: Canvas, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        canvas.drawColor(if (look.darkText) BASE_DAY else BASE_NIGHT)
        shown?.bitmap?.takeIf { !it.isRecycled }?.let { bitmap ->
            val p = WallpaperLook.place(w, h, bitmap.width, bitmap.height, zoom, cx, cy)
            matrix.setScale(p.scale, p.scale)
            matrix.postTranslate(p.left, p.top)
            canvas.drawBitmap(bitmap, matrix, image)
        }
        if (look.scrim > 0) {
            val tint = if (look.darkText) SCRIM_LIGHT else SCRIM_DARK
            canvas.drawColor(Color.argb(look.scrim * 255 / 100, Color.red(tint), Color.green(tint), Color.blue(tint)))
        }
        if (flows.isEmpty()) return
        val p = WallpaperLook.place(w, h, WallpaperScene.WIDE, WallpaperScene.HIGH, 1f, 0.5f, 0.5f)
        val save = canvas.save()
        canvas.translate(p.left, p.top)
        canvas.scale(p.scale, p.scale)
        val strength = if (shown?.photo == true) 0.62f else 1f
        for (flow in flows) flow.draw(canvas, time, strength)
        canvas.restoreToCount(save)
    }

    companion object {
        const val SCRIM_LIGHT = 0xFFFFFFFF.toInt()
        const val SCRIM_DARK = 0xFF10142E.toInt()
        const val BASE_DAY = 0xFFD5ECF9.toInt()
        const val BASE_NIGHT = 0xFF151936.toInt()
    }
}

/**
 * App 的背景：一張桌布。圖在背景執行緒讀，讀到之前先畫底色。
 * 只有停在首頁、而且畫面在最前面時才慢慢流動；手機關掉動畫或開省電模式時不動。
 */
class WallpaperView(context: Context) : View(context) {
    private val painter = WallpaperPainter()
    private var request = 0
    /** 現在是不是停在首頁 */
    private var home = true
    private var seen = false
    private var focused = false
    /** 現在是不是正在流動 */
    var running = false
        private set
    private var last = 0L
    private var touchedAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.uptimeMillis()
            val pace = 1f - (now - touchedAt - REST) / 2000f
            if (pace <= 0f) { running = false; return }
            painter.time += min(now - last, 120L) / 1000f * min(1f, pace)
            last = now
            invalidate()
            postDelayed(this, FRAME)
        }
    }

    /** 有人碰了螢幕。一分鐘都沒有人碰就慢慢停下來，碰一下又繼續；螢幕一直亮著的時候才不會一直耗電 */
    fun touched() { touchedAt = SystemClock.uptimeMillis(); if (!running) decide() }

    init { reload() }

    /** 設定改了（換桌布、調遮罩、移動照片）就重讀 */
    fun reload() {
        val store = WallpaperStore(context)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val mine = ++request
        painter.read(store, painter.shown, night)
        invalidate()
        Thread {
            val shown = store.load(resources)
            post { if (mine == request) { painter.read(store, shown, night); painter.time = 0f; invalidate(); decide() } }
        }.start()
    }

    /** 只是遮罩、位置、線條這類設定改了，圖不用重讀 */
    fun restyle() {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        painter.read(WallpaperStore(context), painter.shown, night)
        invalidate()
        decide()
    }

    /** 停在首頁才流動；其他頁面的桌布幾乎都被紙蓋住，讓它停著，省電也不干擾閱讀 */
    fun flowing(onHome: Boolean) { home = onHome; decide() }

    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); seen = isVisible; decide() }

    /** 拉下通知欄時先停；收回去時再看一次動畫和省電模式有沒有被改掉 */
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) { super.onWindowFocusChanged(hasWindowFocus); focused = hasWindowFocus; decide() }

    private fun decide() {
        val want = home && seen && focused && painter.moves && Motion.on(context) && context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
        if (want == running) return
        running = want
        removeCallbacks(tick)
        if (want) { last = SystemClock.uptimeMillis(); touchedAt = last; postDelayed(tick, FRAME) }
    }

    override fun onDraw(canvas: Canvas) = painter.draw(canvas, width, height)

    private companion object {
        /** 每秒約 20 格就夠順了，不用跟著螢幕更新率跑 */
        const val FRAME = 50L
        const val REST = 60_000L
    }
}
