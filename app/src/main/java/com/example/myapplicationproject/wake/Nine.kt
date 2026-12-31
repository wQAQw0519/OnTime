package com.example.myapplicationproject.wake

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan

/**
 * 內文字體的「9」尾巴是斜直的，大字時容易看成 q。
 * 大數字（時鐘、算式、數字鍵、時間）改畫成同一套字的「6」轉半圈，筆畫一致、尾巴是彎的。
 * 文字內容仍是 9，朗讀與測試讀到的都不變。
 */
object Nine {
    fun fix(text: CharSequence): CharSequence {
        if (!text.contains('9')) return text
        return SpannableString(text).apply {
            text.forEachIndexed { i, c -> if (c == '9') setSpan(Turned(), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
    }

    private class Turned : ReplacementSpan() {
        private val box = Rect()
        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            fm?.let { paint.getFontMetricsInt(it) }
            return paint.measureText("6").toInt()
        }
        override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val width = paint.measureText("6")
            val underline = paint.isUnderlineText
            paint.isUnderlineText = false
            paint.getTextBounds("6", 0, 1, box)
            canvas.save()
            canvas.rotate(180f, x + box.exactCenterX(), y + box.exactCenterY())
            canvas.drawText("6", x, y.toFloat(), paint)
            canvas.restore()
            if (underline) {
                val thick = (paint.textSize / 18f).coerceAtLeast(2f)
                val line = y + paint.textSize / 9f
                canvas.drawRect(x, line, x + width, line + thick, paint)
            }
            paint.isUnderlineText = underline
        }
    }
}
