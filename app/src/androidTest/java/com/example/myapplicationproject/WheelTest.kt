package com.example.myapplicationproject

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.ui.WheelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 轉盤上的名字：八個人以內都寫得完，不會變成「全班最早起…」 */
@RunWith(AndroidJUnit4::class)
class WheelTest {
    private val c = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, R.style.Theme_MyApplicationproject)
    private val dp = c.resources.displayMetrics.density

    /** 記下寫了哪些字、多大 */
    private class Pen(b: Bitmap) : Canvas(b) {
        val said = ArrayList<Pair<String, Float>>()
        override fun drawText(text: String, x: Float, y: Float, paint: Paint) { said += text to paint.textSize; super.drawText(text, x, y, paint) }
    }

    /** 360dp 寬的手機上，轉盤是 300dp */
    private fun wheel(names: List<String>): List<Pair<String, Float>> {
        val side = (300 * dp).toInt()
        val pen = Pen(Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            WheelView(c, names, -1).apply { View.MeasureSpec.makeMeasureSpec(side, View.MeasureSpec.EXACTLY).let { measure(it, it) }; layout(0, 0, side, side); draw(pen) }
        }
        return pen.said
    }

    @Test fun longNamesAreWrittenInFull() {
        val long = listOf("全班最早起床的那個人喔喔", "Christopher R", "住在隔壁班的小胖同學", "每天都遲到五分鐘的我啦", "早安我是小明", "很會賴床的大學生同學一", "阿嬤說要早睡早起身體好", "Momo的飼主兼鬧鐘")
        for (people in 2..8) {
            val said = wheel(long.take(people))
            val all = said.joinToString("") { it.first }.filter { it != ' ' }
            long.take(people).forEach { assertTrue("$people 個人的轉盤少寫了「$it」：$all", it.filter { ch -> ch != ' ' } in all) }
            said.forEach { (words, size) -> assertTrue("$people 個人：「$words」只有 ${size / dp}dp", size >= 11 * dp - 0.01f) }
        }
    }

    /** 分兩行的時候斷在詞和詞中間 */
    @Test fun aLongNameBreaksBetweenWords() =
        assertEquals(listOf("全班最早起床的", "那個人喔喔"), wheel(listOf("全班最早起床的那個人喔喔", "阿德", "小安", "大白", "小橙", "阿嬤")).map { it.first }.take(2))

    /** 放得下的名字照舊寫一行 */
    @Test fun shortNamesStayOnOneLine() = assertEquals(listOf("阿德", "早安我是小明", "小安"), wheel(listOf("阿德", "早安我是小明", "小安")).map { it.first })
}
