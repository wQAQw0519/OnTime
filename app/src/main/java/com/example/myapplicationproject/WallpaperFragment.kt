package com.example.myapplicationproject

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.ui.InkFrame
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.DayNight
import com.example.myapplicationproject.utils.WallpaperLook
import com.example.myapplicationproject.utils.WallpaperStore
import com.example.myapplicationproject.utils.Wallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「換桌布」：內建桌布、每天自動換、或自己相簿裡的一張照片。
 * 選照片用系統的照片選擇器，只拿到使用者選的那一張，不需要相簿權限；照片只存在這支手機。
 */
class WallpaperFragment : PaperFragment("換桌布") {
    private var preview: WallpaperPreview? = null
    /** 已經讀好的縮圖，選了別張重畫時才不會閃一下 */
    private val small = HashMap<String, Bitmap>()

    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) import(uri) else render()
    }

    override fun onDestroyView() { preview = null; super.onDestroyView() }

    override fun draw(c: Context) {
        val store = WallpaperStore(c)
        val source = store.effective()
        val photo = source == WallpaperStore.Source.PHOTO
        val look = WallpaperPreview(c).apply {
            movable = photo
            contentDescription = if (photo) "首頁預覽。拖曳可以移動照片，兩指可以放大縮小" else "首頁預覽"
            onMove = { zoom, cx, cy -> store.zoom = zoom; store.cx = cx; store.cy = cy; host()?.refreshWallpaper(false) }
            home = { canvas, w -> host()?.drawHome(canvas, w) == true }
        }
        preview = look
        paper.addView(look, LinearLayout.LayoutParams(Paper.dp(c, 214), -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Paper.dp(c, 8) })
        loadPreview(store)

        if (photo) {
            put(muted("用一根手指拖曳可以移動照片，兩根手指可以放大縮小，也可以按下面的按鈕。", 15f), 10)
            put(LinearLayout(c).apply {
                fun step(label: String, change: () -> Unit) = addView(Paper.button(c, label, R.style.WakeSecondary) {
                    change(); look.read(store); host()?.refreshWallpaper(false)
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (childCount > 0) marginStart = Paper.dp(c, 8) })
                step("放大") { store.zoom = store.zoom * 1.25f }
                step("縮小") { store.zoom = store.zoom / 1.25f }
                step("還原") { store.zoom = 1f; store.cx = 0.5f; store.cy = 0.5f }
            }, 10)
        }

        part(0, "要用哪一張") {
            addView(Paper.switch(c, "每天自動換一張", "照順序輪流用內建的桌布。", source == WallpaperStore.Source.DAILY) { daily ->
                if (!daily) store.builtIn = store.todayIndex()   // 關掉就停在今天這一張，畫面不會突然變
                store.source = if (daily) WallpaperStore.Source.DAILY else WallpaperStore.Source.BUILT_IN
                changed(true)
            }, Paper.lp(c, 6))
            val tiles = ArrayList<View>()
            Wallpapers.builtIn.forEachIndexed { i, item ->
                tiles.add(picture(c, "內建$i", item.name, !photo && store.builtInNow() == i, { opts -> BitmapFactory.decodeResource(c.resources, item.image, opts) }) {
                    store.builtIn = i; store.source = WallpaperStore.Source.BUILT_IN; changed(true)
                })
            }
            tiles.add(
                if (store.hasPhoto()) picture(c, "照片${store.photoFile.lastModified()}", "自己的照片", photo, { opts -> BitmapFactory.decodeFile(store.photoFile.path, opts) }) { store.source = WallpaperStore.Source.PHOTO; changed(true) }
                else Paper.tile(c, R.drawable.ico_photo, "自己的照片", 84) { choosePhoto() })
            addView(Paper.grid(c, tiles), Paper.lp(c, 12))
            if (store.hasPhoto()) addView(Paper.button(c, "換一張照片", R.style.WakeSecondary) { choosePhoto() }, Paper.lp(c, 14))
            addView(muted("自己的照片：只會讀取你選的那一張，不需要相簿權限。照片會縮小後存一份在這支手機裡，不會上傳，朋友也看不到；原本那張之後刪掉也沒關係。", 15f), Paper.lp(c, 12))
        }

        if (photo) part(1, "讓字看得清楚") {
            val amount = muted("", 16f)
            val shownNow = { WallpaperLook.shown(true, store.lo, store.hi, store.manualScrim, night()).scrim }
            fun label() { amount.text = "遮罩 ${shownNow()}%${if (store.manualScrim == null) "（自動）" else "（自己調的）"}。越深，字越清楚。" }
            val bar = Paper.seek(c, "遮罩深淺", shownNow(), 100) { value, _ -> store.manualScrim = value; label(); look.read(store); host()?.refreshWallpaper(false) }
            bar.isEnabled = store.manualScrim != null
            addView(Paper.switch(c, "自動調整遮罩深淺", "", store.manualScrim == null) { auto ->
                store.manualScrim = if (auto) null else shownNow()
                changed(false)
            }, Paper.lp(c, 4))
            label()
            addView(amount, Paper.lp(c, 2))
            addView(bar, LinearLayout.LayoutParams(-1, Paper.dp(c, 52)))

            addView(Paper.text(c, "文字顏色", 18f), Paper.lp(c, 16))
            val choices = listOf(WallpaperLook.TextChoice.AUTO to "自動", WallpaperLook.TextChoice.DARK to "深色字", WallpaperLook.TextChoice.LIGHT to "淺色字")
            addView(Paper.chips(c, choices.map { it.second }, { choices[it].first == store.text }) { i ->
                if (store.text != choices[i].first) { store.text = choices[i].first; changed(false) }
            }, Paper.lp(c, 8))
            addView(muted("選深色字或淺色字時，整個 App 會跟著換成淺色或深色畫面。", 15f), Paper.lp(c, 6))

            addView(Paper.switch(c, "疊上淡淡的流動線條", "", store.lines) { on -> store.lines = on; changed(false) }, Paper.lp(c, 12))
            addView(Paper.button(c, "刪除這張照片，改回內建桌布", R.style.WakeSecondary) { store.deletePhoto(); changed(true) }, Paper.lp(c, 14))
        }
    }

    private fun host() = activity as? MainActivity

    /** 有縮圖的選項：上面是桌布（和手機螢幕差不多的長寬比，整張都看得到），下面是名稱 */
    private fun picture(c: Context, key: String, label: String, on: Boolean, decode: (BitmapFactory.Options) -> Bitmap?, click: () -> Unit): LinearLayout {
        val tile = Paper.tile(c, 0, label, 84, 15f) { click() }
        val image = tile.getChildAt(0) as ImageView
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        image.clipToOutline = true
        image.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, Paper.dp(c, 16).toFloat())
        }
        image.layoutParams = LinearLayout.LayoutParams(Paper.dp(c, 88), Paper.dp(c, 194)).apply { topMargin = Paper.dp(c, 4); bottomMargin = Paper.dp(c, 4) }
        val ready = small[key]
        if (ready != null) image.setImageBitmap(ready)
        else viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) { try { decode(BitmapFactory.Options().apply { inSampleSize = 4 }) } catch (_: Throwable) { null } } ?: return@launch
            small[key] = bitmap; image.setImageBitmap(bitmap)
        }
        Paper.mark(tile, label, on)
        return tile
    }

    private fun choosePhoto() = try {
        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    } catch (_: Exception) {
        say("這支手機打不開照片選擇器。")
    }

    private fun import(uri: Uri) {
        val app = context?.applicationContext ?: return
        if (view != null) say("正在處理照片…")
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { WallpaperStore(app).import(uri) }
            if (!isAdded) return@launch
            if (!ok) say("這張照片讀不出來，換一張試試。原本的桌布沒有變。")
            if (ok) changed(true) else render()
        }
    }

    /** 設定改了：背景跟著換；文字顏色變了就換深淺色畫面（畫面會重建）；否則重畫這一頁。image＝圖片本身換了 */
    private fun changed(image: Boolean) {
        val host = host() ?: return
        host.refreshWallpaper(image)
        if (DayNight.apply(host)) return
        // 等這一下點擊處理完再重畫，不在按鈕自己的事件裡把按鈕拿掉
        view?.post { render() }
    }

    private fun loadPreview(store: WallpaperStore) {
        val target = preview ?: return
        target.read(store)
        Thread {
            val shown = store.load(target.resources)
            target.post { if (preview === target) { target.painter.shown = shown; target.read(store) } }
        }.start()
    }

    private fun night() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}

/** 縮小的首頁預覽：桌布、遮罩和示範文字，和真的背景用同一套畫法。movable 時可以拖曳、兩指縮放。 */
class WallpaperPreview(context: Context) : View(context) {
    val painter = WallpaperPainter()
    var movable = false
    /** 手指放開後回報新的放大倍數和位置 */
    var onMove: ((Float, Float, Float) -> Unit)? = null
    /** 在桌布上畫出真的首頁。第二個值是預覽的寬；回傳 false 表示首頁還沒排好版 */
    var home: ((Canvas, Int) -> Boolean)? = null

    private val shape = Path()
    private val box = RectF()
    private val frame = InkFrame.of(context, InkFrame.Kind.BOX, 0, R.color.ink_violet, R.color.ink_teal, R.color.ink_coral) { radius = Paper.dp(context, 24).toFloat(); lineWidth = 2.2f * context.resources.displayMetrics.density; hatch = 0f; seed = 14 }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hand = ResourcesCompat.getFont(context, R.font.xinyin)
    private val plain = ResourcesCompat.getFont(context, R.font.iansui)
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            painter.zoom = (painter.zoom * detector.scaleFactor).coerceIn(1f, WallpaperLook.MAX_ZOOM)
            shift(0f, 0f)
            return true
        }
    })

    fun read(store: WallpaperStore) {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        painter.read(store, painter.shown, night)
        invalidate()
    }

    /** 高度照手機螢幕的比例 */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val screen = resources.displayMetrics
        val full = rootView?.takeIf { it !== this && it.width > 0 && it.height > 0 }
        setMeasuredDimension(w, (w.toFloat() * (full?.height ?: screen.heightPixels) / (full?.width ?: screen.widthPixels).coerceAtLeast(1)).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = frame.setBounds(0, 0, w, h)

    private fun shift(dx: Float, dy: Float) {
        val bitmap = painter.shown?.bitmap ?: return
        val (cx, cy) = WallpaperLook.drag(width, height, bitmap.width, bitmap.height, painter.zoom, painter.cx, painter.cy, dx, dy)
        painter.cx = cx; painter.cy = cy
        moved = true
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!movable) return super.onTouchEvent(event)
        pinch.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = event.x; lastY = event.y; moved = false; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {
                if (!pinch.isInProgress && event.pointerCount == 1) shift(event.x - lastX, event.y - lastY)
                lastX = event.x; lastY = event.y
            }
            // 兩指變一指時，從剩下那根手指的位置接著拖，照片才不會跳一下
            MotionEvent.ACTION_POINTER_UP -> {
                val left = if (event.actionIndex == 0) 1 else 0
                if (left < event.pointerCount) { lastX = event.getX(left); lastY = event.getY(left) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (moved) onMove?.invoke(painter.zoom, painter.cx, painter.cy) else if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = Paper.dp(context, 3).toFloat()
        val round = Paper.dp(context, 22).toFloat()
        box.set(inset, inset, w - inset, h - inset)
        shape.rewind(); shape.addRoundRect(box, round, round, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(shape)
        painter.draw(canvas, width, height)
        if (home?.invoke(canvas, width) != true) {
            // 首頁還沒排好版（剛換深淺色、畫面重建時）：先用示範文字
            words.color = ContextCompat.getColor(context, R.color.wake_ink)
            words.typeface = plain; words.textSize = w * 0.062f
            canvas.drawText("明天早上", w / 2, h * 0.30f, words)
            words.typeface = hand; words.textSize = w * 0.25f
            canvas.drawText("07:40", w / 2, h * 0.42f, words)
            words.typeface = plain; words.textSize = w * 0.062f
            canvas.drawText("叫你起床", w / 2, h * 0.475f, words)
        }
        canvas.restoreToCount(save)
        frame.draw(canvas)
    }
}
