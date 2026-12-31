package com.example.myapplicationproject.ui

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import com.example.myapplicationproject.R
import org.xmlpull.v1.XmlPullParser

/** 拉桿的軌道：手畫的長條，拉到哪裡就塗到哪裡。drawable/ink_slide.xml 用這個。 */
class InkSlide : Drawable() {
    private var base: InkFrame? = null
    private var filled: InkFrame? = null
    private var high = 0

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        val d = r.displayMetrics.density
        high = (16 * d).toInt()
        base = InkFrame.from(r, theme, InkFrame.Kind.BOX, R.color.wake_tonal, R.color.ink_blue, R.color.ink_violet) { radius = 8 * d; lineWidth = 1.2f * d; hatch = 0f; seed = 12 }
        filled = InkFrame.from(r, theme, InkFrame.Kind.BOX, R.color.wake_primary, R.color.ink_gold, R.color.ink_coral) { radius = 8 * d; lineWidth = 1.4f * d; hatch = 0.75f; seed = 13 }
    }

    override fun onBoundsChange(bounds: Rect) {
        val top = bounds.centerY() - high / 2
        base?.setBounds(bounds.left, top, bounds.right, top + high)
        filled?.setBounds(bounds.left, top, bounds.right, top + high)
    }

    override fun onLevelChange(level: Int): Boolean { invalidateSelf(); return true }

    override fun draw(canvas: Canvas) {
        base?.draw(canvas)
        val save = canvas.save()
        canvas.clipRect(bounds.left.toFloat(), bounds.top.toFloat() - high, bounds.left + bounds.width() * level / 10000f, bounds.bottom.toFloat() + high)
        filled?.draw(canvas)
        canvas.restoreToCount(save)
    }

    override fun getIntrinsicHeight() = high
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
