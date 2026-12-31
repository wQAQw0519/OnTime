package com.example.myapplicationproject.ui

import android.content.Context
import android.text.Layout
import android.util.AttributeSet
import android.util.TypedValue
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.Keep
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatTextView
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.textview.MaterialTextView
import com.google.android.material.theme.MaterialComponentsViewInflater

/*
 * 畫面上的字自己照詞換行（Paper.flow）：不管是程式放上去的，還是寫在版面檔裡的，都不用每一句記得先排好。
 * 排好以後還是放不下、被手機硬切了一刀，就鬆開一點再排一次（Paper.loosen）。
 * 已經放大、換過顏色的字（SpannableString）不動：那種要先排好再上色。
 * 讀螢幕、點字機拿到的是沒有記號的原句（Paper.hear）。
 */

/** 程式裡用 [Paper.text] 放的字 */
class Words(c: Context) : AppCompatTextView(c) {
    /** 一定要寫在同一行的（幾點起床、配對碼）：放不下就縮小，不會只看到「06:」 */
    var oneLine = false
        set(on) { field = on; maxLines = if (on) 1 else Int.MAX_VALUE }

    override fun setText(s: CharSequence?, type: BufferType?) = super.setText(Paper.arranged(s), type)
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - compoundPaddingLeft - compoundPaddingRight
        if (oneLine && room > 0) Layout.getDesiredWidth(text, paint).let { if (it > room) setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize * room / it * 0.98f) }
        super.onMeasure(w, h)
        while (Paper.loosen(this)) super.onMeasure(w, h)
    }
    override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); Paper.hear(n) }
}

/** 程式裡用 [Paper.button] 放的按鈕 */
internal class WordsButton(c: Context) : AppCompatButton(c, null, 0) {
    override fun setText(s: CharSequence?, type: BufferType?) = super.setText(Paper.arranged(s), type)
    override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); while (Paper.loosen(this)) super.onMeasure(w, h) }
    override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); Paper.hear(n) }
}

/** 開關和它的名稱 */
internal class WordsSwitch(c: Context) : SwitchCompat(c, null) {
    override fun setText(s: CharSequence?, type: BufferType?) = super.setText(Paper.arranged(s), type)
    override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); while (Paper.loosen(this)) super.onMeasure(w, h) }
    override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); Paper.hear(n) }
}

/** 版面檔和提問視窗裡的 TextView、Button、CheckBox 換成會自己照詞換行的。主題的 viewInflaterClass 指到這裡 */
@Keep
class WordsInflater : MaterialComponentsViewInflater() {
    override fun createTextView(c: Context, attrs: AttributeSet): AppCompatTextView = Text(c, attrs)
    override fun createButton(c: Context, attrs: AttributeSet): AppCompatButton = Press(c, attrs)
    override fun createCheckBox(c: Context, attrs: AttributeSet) = Check(c, attrs)

    class Text(c: Context, attrs: AttributeSet) : MaterialTextView(c, attrs) {
        override fun setText(s: CharSequence?, type: BufferType?) = super.setText(Paper.arranged(s), type)
        override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); while (Paper.loosen(this)) super.onMeasure(w, h) }
        override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); Paper.hear(n) }
    }
    class Press(c: Context, attrs: AttributeSet) : MaterialButton(c, attrs) {
        override fun setText(s: CharSequence?, type: BufferType?) = super.setText(Paper.arranged(s), type)
        override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); while (Paper.loosen(this)) super.onMeasure(w, h) }
        override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(n); Paper.hear(n) }
    }
    class Check(c: Context, attrs: AttributeSet) : MaterialCheckBox(c, attrs) {
        override fun setText(s: CharSequence?, type: BufferType?) = super.setText(Paper.arranged(s), type)
        override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); while (Paper.loosen(this)) super.onMeasure(w, h) }
        override fun onInitializeAccessibilityNodeInfo(n: AccessibilityNodeInfo?) { super.onInitializeAccessibilityNodeInfo(n); Paper.hear(n) }
    }
}
