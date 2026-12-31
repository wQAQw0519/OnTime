package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Paper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 斷行：只加看不見的記號，字不能變；短句和引號裡的名字不拆成兩行。 */
class PaperTextTest {
    private val lines = listOf(
        "你的打卡紀錄和設定差了一些，可以到「紀錄」看建議。",
        "之後由一隻貓幫你算幾點起床。剛剛說的都能在「設定」的「我的習慣」改。",
        "等一下手機會問能不能通知你，請按「允許」，鬧鐘才跳得出來。",
        "短句。", "", "第一行，後面還有\n第二行也很長很長很長，結束。",
        "他說「這一句引號裡的話其實很長所以可以拆開沒有關係」，對吧？",
        "還有 2 小時 47 分", "2 天 1 小時", "12 月 30 日，第 3 題",
        "一共 63 分鐘　12 月 28 日（週一）\n嘉義大學", "1 月 2 日（週六）早上 07:00 會響"
    )

    /** 兩個字中間能不能換行 */
    private fun joined(text: String, a: String, b: String) = "$a\u2060$b" in text

    @Test fun onlyInvisibleMarksAreAdded() = lines.forEach { assertEquals(it, Paper.spoken(Paper.tidy(it))) }

    @Test fun shortNamesInQuotesStayOnOneLine() {
        val a = Paper.tidy(lines[0])
        assertTrue(joined(a, "「", "紀") && joined(a, "紀", "錄") && joined(a, "錄", "」"))
        val b = Paper.tidy(lines[1])
        assertTrue(joined(b, "設", "定") && joined(b, "我", "的") && joined(b, "的", "習") && joined(b, "習", "慣"))
    }

    @Test fun aShortSentenceDoesNotLeaveOneWordBehind() {
        listOf("那我要怎麼叫你？", "算走路時間會用到。", "出門前要做哪些事？").forEach { s ->
            val t = Paper.tidy(s)
            assertEquals(s, Paper.spoken(t))
            s.takeLast(4).zipWithNext().forEach { (a, b) -> assertTrue(t, joined(t, "$a", "$b")) }
            assertTrue("短句也要有地方可以換行：$t", !joined(t, s.take(1), s.substring(1, 2)))
        }
    }

    /** 「一共 63 分鐘」要整個放大，不能只剩「鐘」是小的 */
    @Test fun theBigPartCoversEveryWord() = listOf("一共 63 分鐘", "一共 5 分鐘", "").forEach { total ->
        val shown = Paper.tidy("$total　12 月 28 日（週一）\n嘉義大學")
        assertEquals(total, Paper.spoken(shown.take(Paper.reach(shown, total))))
    }

    @Test fun aNumberStaysWithItsUnit() {
        val a = Paper.tidy("還有 2 小時 47 分")
        assertTrue(joined(a, "2 ", "小") && joined(a, "小", "時") && joined(a, "47 ", "分"))
        assertTrue("兩段中間要能換行", "有 2" in a && "時 47" in a)
        val hint = Paper.tidy("提示：答案 2 個字，開頭是「嘉」")
        assertTrue(hint, joined(hint, "2 ", "個") && joined(hint, "個", "字"))
        val b = Paper.tidy("響鈴前 30 分鐘手機會自己抽一位，抽到誰就用誰的鈴聲。")
        assertTrue(joined(b, "30 ", "分") && joined(b, "分", "鐘") && "前 30" in b)
    }

    /** 貓的對話框在小手機上一行只有六個字。整句黏住放不下，手機就會隨便切（「走路加公／車。」），所以只黏最後幾個字 */
    @Test fun aLastPhraseTooLongForTheBubbleMayBreakBetweenWords() {
        val shown = Paper.tidy("可以複選，例如走路加公車。")
        assertTrue(shown, !joined(shown, "如", "走") && !joined(shown, "路", "加") && joined(shown, "加", "公") && joined(shown, "公", "車") && joined(shown, "車", "。"))
    }

    /** 按鈕上括號裡的短說明：要換行就整個換到下一行，不會只有「（含」留在上面 */
    @Test fun aShortBracketStaysInOnePiece() = listOf("刪除錄音和匯入的音樂（含朋友傳來的）" to "（含朋友傳來的）", "下雨、要帶什麼（可不設）" to "（可不設）",
        "轉盤上顯示的暱稱（可以用 emoji）" to "（可以用 emoji）", "拆禮物（3 包、3 則留言）" to "（3 包、3 則留言）").forEach { (all, end) ->
        assertTrue(Paper.tidy(all), Paper.hold(end) in Paper.tidy(all))
    }

    /** 很長的括號還是要能換行，不然整串會擠出去 */
    @Test fun aLongBracketMayStillWrap() = assertTrue("\u2060賴" !in Paper.tidy("更多設定（重複、賴床、留言、難度）"))

    /** 「12 月 28 日（週一）」要換行就整個換，不會只有「日（週一）」掉到下一行 */
    @Test fun aDateStaysInOnePiece() = listOf(lines[9], lines[10], lines[11]).forEach { line ->
        val date = Regex("\\d+ 月 \\d+ 日(（週.）)?").find(line)!!.value
        assertTrue(line, Paper.hold(date) in Paper.tidy(line))
        assertTrue("日期前後要能換行：$line", line.startsWith(date) || "\u2060${date[0]}" !in Paper.tidy(line))
    }

    /** 「1 月 2 日（週六）早上」整句黏成一塊就放不下，手機會隨便切成「早／上」。日期後面要留一個能換行的地方 */
    @Test fun aDateAndPartOfDayWrapBetweenThem() {
        val t = Paper.tidy("1 月 2 日（週六）早上")
        assertTrue(t, Paper.hold("1 月 2 日（週六）") in t && Paper.hold("早上") in t)
        assertTrue("日期後面要能換行：$t", "）早" in t)
        val three = Paper.tidy(listOf("音量", "小遊戲難度", "勿擾時段").joinToString("、") { Paper.hold(it) })
        assertTrue("頓號後面要能換行：$three", "、勿" in three && Paper.hold("勿擾時段") in three)
        // 前面那一串很短的話還是一起換，不會只剩「裡。」掉到下一行
        assertTrue(Paper.hold("「書包」裡。") in Paper.tidy("把它放在「書包」裡。"))
    }

    @Test fun longQuotesMayStillWrap() = assertTrue("裡的話其實很長" in Paper.tidy(lines[6]))

    @Test fun tidyingTwiceChangesNothingYouCanSee() = lines.forEach { assertEquals(it, Paper.spoken(Paper.tidy(Paper.tidy(it)))) }
}
