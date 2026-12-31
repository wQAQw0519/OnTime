package com.example.myapplicationproject.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.accessibility.AccessibilityNodeInfo
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.example.myapplicationproject.R

/**
 * 直接寫在桌布上的字：外面描一圈紙的顏色，像剪下來的貼紙，桌布再花都看得清楚。
 * 是實心的描邊，不是發光或陰影；底下是淺色天空時幾乎看不出來。
 */
class OutlineText @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : AppCompatTextView(c, a) {
    private val edge = ContextCompat.getColor(c, R.color.text_edge)
    private val wide = 5f * resources.displayMetrics.density

    override fun setText(s: CharSequence?, type: BufferType?) = super.setText(Paper.arranged(s), type)
    override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); while (Paper.loosen(this)) super.onMeasure(w, h) }
    override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); Paper.hear(n) }

    override fun onDraw(canvas: Canvas) {
        layout?.let { l ->
            val ink = paint.color
            val save = canvas.save()
            canvas.translate(compoundPaddingLeft.toFloat() - scrollX, totalPaddingTop.toFloat() - scrollY)
            paint.color = edge
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = wide
            paint.strokeJoin = Paint.Join.ROUND
            l.draw(canvas)
            paint.style = Paint.Style.FILL
            paint.strokeWidth = 0f
            paint.color = ink
            canvas.restoreToCount(save)
        }
        super.onDraw(canvas)
    }
}
