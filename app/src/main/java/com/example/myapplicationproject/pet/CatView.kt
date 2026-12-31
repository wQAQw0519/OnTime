package com.example.myapplicationproject.pet

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.PowerManager
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import com.example.myapplicationproject.R
import com.example.myapplicationproject.ui.InkTiles
import com.example.myapplicationproject.utils.Motion
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 線條貓：眨眼、抖一下耳朵、慢慢晃尾巴、線條微微抖動。
 * 系統關掉動畫、開省電模式、或畫面不在最前面時就停在不動的那一張；一分鐘沒有人碰也會慢慢停下來。
 */
class CatView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val art get() = CatArt.of(kind, pose)
    private val kind = PetStore(context).kind
    private var painter: CatPainter? = null

    var pose: PetPose = PetPose.IDLE
        set(value) { if (field != value) { field = value; redo() } }

    /** 左右翻過來 */
    var flip = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** 一個單位幾個像素。同一頁都用同一個大小，換動作時頭才不會忽大忽小 */
    var unit = resources.displayMetrics.density * 0.27f
        set(value) { if (field != value) { field = value; requestLayout(); invalidate() } }

    /** 在首頁：坐在木筏上，尾巴交給時間線之後的下一點；不在首頁就是 null */
    var stream: FloatArray? = null
        set(value) { if (!(field contentEquals value)) { field = value; redo() } }

    /** 坐在小木筏上，尾巴照平常翹著（第一次見面時漂在桌布的水上） */
    var raft = false
        set(value) { if (field != value) { field = value; redo() } }
    private val floats get() = raft || stream != null

    init {
        context.obtainStyledAttributes(attrs, R.styleable.CatView).apply {
            pose = PetPose.entries[getInt(R.styleable.CatView_catPose, 0)]
            flip = getBoolean(R.styleable.CatView_catFlip, false)
            unit = getDimension(R.styleable.CatView_catHead, unit * HEAD) / HEAD
            recycle()
        }
    }

    private fun redo() { painter = null; requestLayout(); invalidate(); if (running) begin() }

    // 整張圖佔多大（單位）；在木筏上時要連木筏一起算
    private fun left() = if (floats) min(art.left, CatArt.RAFT[0]) else art.left
    private fun up() = if (stream != null) min(art.up, RIVER_TOP) else art.up
    private fun right() = if (floats) max(art.right, CatArt.RAFT[2]) else art.right
    private fun down() = if (floats) CatArt.RAFT[3] else art.down

    /** 牠的原點（身體中間、地面上方）在這個 View 裡的位置，首頁排位置用 */
    val originX get() = -left() * unit
    val originY get() = -up() * unit

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = ceil((right() - left()) * unit).toInt() + paddingLeft + paddingRight
        val h = ceil((down() - up()) * unit).toInt() + paddingTop + paddingBottom
        setMeasuredDimension(resolveSize(max(w, suggestedMinimumWidth), widthMeasureSpec), resolveSize(max(h, suggestedMinimumHeight), heightMeasureSpec))
    }

    private fun ready() = painter ?: run {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val home = if (!floats) null else {
            val wood = try { BitmapFactory.decodeResource(resources, R.drawable.raft, BitmapFactory.Options().apply { inScaled = false }) } catch (_: Throwable) { null }
            CatPainter.Home(wood, stream, ContextCompat.getColor(context, R.color.ink_violet))
        }
        CatPainter(pose, art, night, InkTiles.grain(resources), home).also { painter = it }
    }

    override fun onDraw(canvas: Canvas) {
        val wide = (right() - left())
        val high = (down() - up())
        val roomW = (width - paddingLeft - paddingRight).toFloat()
        val roomH = (height - paddingTop - paddingBottom).toFloat()
        if (roomW <= 0 || roomH <= 0) return
        // 放不下時縮小一點，不會被切掉
        val k = min(unit, min(roomW / wide, roomH / high))
        val save = canvas.save()
        canvas.translate(paddingLeft + (roomW - wide * k) / 2, paddingTop + (roomH - high * k) / 2)
        if (flip) { canvas.translate(wide * k, 0f); canvas.scale(-1f, 1f) }
        canvas.scale(k, k)
        canvas.translate(-left(), -up())
        ready().draw(canvas, move)
        canvas.restoreToCount(save)
    }

    // ---- 動 ----

    private var move = CatMove()
    private var seen = false
    private var focused = false
    private var running = false
    private var since = 0L
    private var touchedAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.uptimeMillis()
            val pace = 1f - (now - touchedAt - REST) / 2000f
            val next = if (pace <= 0f) CatMove() else CatMotion.at(now - since).let { if (pace < 1f) it.copy(sway = it.sway * pace, act = it.act * pace) else it }
            if (next != move) { move = next; invalidate() }
            if (pace <= 0f) { running = false; return }
            postDelayed(this, FRAME)
        }
    }

    private fun begin() { since = SystemClock.uptimeMillis(); touchedAt = since }

    /** 有人碰了螢幕：停下來的話再動起來 */
    fun touched() { touchedAt = SystemClock.uptimeMillis(); if (!running) decide() }

    private fun decide() {
        val want = seen && focused && Motion.on(context) && context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
        if (want == running) return
        running = want
        removeCallbacks(tick)
        if (want) { begin(); postDelayed(tick, FRAME) } else if (move != CatMove()) { move = CatMove(); invalidate() }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); seen = isVisible; decide() }
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) { super.onWindowFocusChanged(hasWindowFocus); focused = hasWindowFocus; decide() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); focused = hasWindowFocus(); decide() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); seen = false; decide(); painter = null }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean { touched(); return super.dispatchTouchEvent(event) }

    /** 答對：跳一下 */
    fun cheer() {
        if (!Motion.on(context)) return
        ObjectAnimator.ofPropertyValuesHolder(this, PropertyValuesHolder.ofFloat(SCALE_X, 1f, 1.18f, 1f), PropertyValuesHolder.ofFloat(SCALE_Y, 1f, 1.18f, 1f))
            .apply { duration = 420; interpolator = OvershootInterpolator(); start() }
    }

    /** 答錯：搖搖頭 */
    fun shake() {
        if (!Motion.on(context)) return
        val d = resources.displayMetrics.density
        ObjectAnimator.ofFloat(this, TRANSLATION_X, 0f, -5 * d, 5 * d, -3 * d, 3 * d, 0f).apply { duration = 360; start() }
    }

    companion object {
        /** 頭有幾個單位寬：版面上說的「頭多大」用這個換算 */
        const val HEAD = 222f
        /** 首頁尾巴那一圈最高到哪裡 */
        private const val RIVER_TOP = -196f
        /** 每秒 12 格：手繪的感覺，也省電 */
        private const val FRAME = 83L
        private const val REST = 60_000L
    }
}
