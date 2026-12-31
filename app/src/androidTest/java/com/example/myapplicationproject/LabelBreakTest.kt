package com.example.myapplicationproject

import android.content.res.Configuration
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.pet.PetViews
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.ui.OutlineText
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.WordsInflater
import com.example.myapplicationproject.utils.Wallpapers
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 小螢幕加大字時，格子裡的名稱要換行也換在詞和詞中間（晨光／音樂盒），不會剩一個字掉到下一行。 */
@RunWith(AndroidJUnit4::class)
class LabelBreakTest {
    /** 可以換行的地方畫一條線 */
    private fun cuts(label: String, shown: String = Paper.phrase(label)) = shown.let { s ->
        buildString { s.forEachIndexed { i, ch -> if (ch != '\u2060') { if (i > 0 && s[i - 1] != '\u2060') append('|'); append(ch) } } }
    }

    @Test fun labelsBreakBetweenWords() = mapOf(
        "晨光音樂盒" to "晨光|音樂盒", "外星人降落" to "外星人|降落", "時間的水流" to "水流", "自己的照片" to "照片", "錄我的聲音" to "聲音"
    ).forEach { (label, end) -> assertEquals(label, end.substringAfter('|'), cuts(label).substringAfterLast('|')) }

    /** 「的」「了」「嗎」這種跟在別人後面的字，不會自己跑到一行的開頭 */
    @Test fun littleWordsStayWithTheWordBefore() {
        mapOf("時間的水流" to "時間的|水流", "自己的照片" to "自己的|照片", "錄我的聲音" to "我的|聲音").forEach { (label, end) -> assertTrue(cuts(label), cuts(label).endsWith(end)) }
        cuts("準備好了嗎？").let { assertTrue(it, "好了嗎？" in it) }
        cuts("點一下了解更多").let { assertTrue("「了解」是一個詞，可以換到下一行：$it", "|了解" in it) }
    }

    /** 「不」「沒」留在一行的最後面會看錯意思，要和後面的詞一起換行 */
    @Test fun notStaysWithTheWordAfterIt() {
        val some = "只會讀取你選的那一張，不需要整個相簿的權限；這一次用過的，每一天都看得到。"
        listOf("免費路線伺服器，不附上名字。" to "不附上", "上面的資料九十天沒使用也會自動刪除。" to "沒使用", some to "那一張", some to "這一次", some to "每一天", some to "看得到").forEach { (all, word) ->
            // 一行放不下、鬆開以後（phrase）也一樣
            listOf(cuts(all, Paper.flow(all)), cuts(all)).forEach { assertTrue(it, word in it) }
        }
    }

    /** 手機的字典不一定有這些說法，也不能拆成兩行（「走路加公／車」） */
    @Test fun ourOwnWordsAreNotSplit() {
        val words = ("公車 捷運 機車 腳踏車 火車 貪睡 賴床 鬧鐘 驚喜包 配對碼 暱稱 小遊戲 轉盤 打卡 勿擾 桌布 相簿 鈴聲 統計 紀錄 準時 起床 出門 抵達 停車 下車 塞車 等車 轉乘 緩衝 住處 目的地 行程 " +
            "通知 權限 解鎖 鎖定 伺服器 連線 封鎖 留言 貼圖 錄音 語音 震動 音量 難度 簡單 中等 困難 自訂 翻牌 暖身 辨識 混搭 出題 晚安 禮物 拆禮物 算時間 換桌布 叫起床 化妝 早餐 洗澡 衣服 包包 寵物 收單 抽籤 時區 座標 好友 朋友 主人 記下 社群 了沒 的話").split(' ')
        val split = words.mapNotNull { w -> cuts("這裡寫著今天${w}也可以", Paper.flow("這裡寫著今天${w}也可以")).takeIf { w !in it } }
        assertEquals(emptyList<String>(), split)
    }

    /** 字典會看前後文切字，同一個詞換一句就可能切錯：「手機會自己抽」被切成「手／機會」。這些都是 App 裡真的句子 */
    @Test fun wordsTheDictionaryMisreadsStayWhole() {
        val misread = listOf(
            "響鈴前 30 分鐘手機會自己抽一位。" to "手機", "出門前要做什麼？" to "出門", "他不收錄音和匯入的音樂，請改選內建鈴聲。" to "錄音", "朋友放了驚喜包，就換成抽中那位準備的。" to "驚喜包",
            "先加一位好友：把配對碼給他，或輸入他的配對碼" to "配對碼", "算對幾題小算術才能關。" to "小算術", "題數請填 1 到 5" to "題數", "題型比照" to "題型", "只有同意分享的好友會出現在這裡。" to "出現",
            "首頁預覽。拖曳可以移動照片，兩指可以放大縮小" to "預覽", "首頁預覽。拖曳可以移動照片，兩指可以放大縮小" to "兩指", "離開藍圈就算出門。" to "藍圈", "打勾的是準時的日子，下面是幾號。" to "打勾",
            "已加為好友，雙方各自決定要不要讓對方叫醒" to "要不要", "沒有設好，請再按一次" to "設好", "重查過了，路上還是大約 3 分。" to "重查", "這段時間響的鬧鐘不用朋友的驚喜包，留到下一次；朋友的通知也不出聲。" to "下一次",
            "晚上 9 點的前一晚提醒會告訴你" to "前一晚", "原本那張之後刪掉也沒關係。" to "那張", "這張照片讀不出來，換一張試試。" to "這張",
            "你同意給 小橙 看摘要（準時率、平均起床、貪睡次數、連續天數）。" to "準時率", "12/29 21:44 起床（你這邊 10:44，對方是昨天）" to "你這邊")
        assertEquals(emptyList<String>(), misread.map { (all, word) -> word to cuts(all, Paper.flow(all)) }.filter { (word, shown) -> word !in shown }.map { "${it.first}：${it.second}" })
    }

    /** 使用者自己打的地名、鬧鐘名稱、要帶的東西和留言。字典不認得的詞會散成「高鐵／站」「暖／暖包」，也不能拆成兩行 */
    @Test fun everydayWordsPeopleTypeStayWhole() {
        val words = "悠遊卡 充電線 防曬乳 筆電 暖暖包 高鐵站 捷運站 早餐店 朋友家 模擬考 段考 畢旅 晨跑 早八 第二格 第一堂 二十分 八點半 三零一 小懶蟲".split(' ')
        val said = words.map { "今天要記得$it，不要忘了" to it } + listOf("響鈴前 30 分鐘自動抽一位" to "響鈴前", "開啟後再試一次" to "開啟後", "手機裡朋友的錄音" to "手機裡", "在地圖上選位置" to "地圖上", "照片不會上傳到別的地方" to "上傳")
        assertEquals(emptyList<String>(), said.filter { (all, word) -> listOf(cuts(all, Paper.flow(all)), cuts(all)).any { word !in it } }.map { (all, word) -> "$word：${cuts(all)}" })
    }

    /** 只接回一個詞，不會把前後兩個詞也連成一長串 */
    @Test fun joiningStopsAtTheEndOfTheWord() = mapOf("${Paper.whole("小橘貓")}喵了一聲，朋友就醒了" to "小橘貓|喵了", "貪睡後念出朋友的留言，再接著響鈴" to "貪睡後|念出", "請先把前一個鬧鐘關掉，再試一次" to "把|前一個", "選了好幾種交通工具，會自己加起來" to "選了|好",
        "起床後回朋友一句話，他們會很高興" to "起床後|回", "顏色越深字越清楚，可以慢慢調整" to "字|越清楚").forEach { (all, two) -> assertTrue(cuts(all), two in cuts(all)) }

    /** 最後一小段前面剛好是「的」或引號時不要連過去，不然整串長到一行放不下，手機就會隨便切 */
    @Test fun theLastPieceDoesNotGrowIntoTheWordBefore() = listOf("記住「嘉義大學」的位置了" to "的|位置了", "「嘉義大學」在哪裡" to "」|在哪裡", "起床時間要改嗎？（查到的是不塞車的估計值）" to "的|估計值）").forEach { (all, end) ->
        cuts(all, Paper.flow(all)).let { assertTrue(it, it.endsWith(end)) }
    }

    /** 貓和朋友的名字不管寫在哪一句，都不拆成兩行（「一隻／貓幫你算」） */
    @Test fun aNameIsNeverSplit() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pet = PetStore(c)
        val before = pet.name
        try {
            listOf("一隻貓", "小橙橙").forEach { name ->
                pet.name = name
                val all = "點這裡，${pet.name}幫你算幾點該起床。"
                assertTrue(cuts(all, Paper.flow(all)), name in cuts(all, Paper.flow(all)))
            }
        } finally { pet.name = before }
    }

    @Test fun aFriendsNameIsNeverSplit() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val kept = Borrowed(c, "remote")
        try {
            Remote.prefs(c).edit().putString("friends", """[{"id":"f1","name":"檸檬紅茶去冰","iAllow":true,"iBlock":false,"allowsMe":true}]""").commit()
            val name = Remote.friends(c).single().name
            val all = "今天早上${name}叫你起床。"
            assertTrue(cuts(all, Paper.flow(all)), name in cuts(all, Paper.flow(all)))
        } finally { kept.giveBack() }
    }

    /** 按鈕上的字也一樣，而且兩行差不多長，不會第二行只剩「錄」 */
    @Test fun buttonsWrapLikeSentences() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val words = "刪除所有出門與鬧鐘紀錄"
        listOf(R.style.WakePrimary, R.style.WakeSecondary).forEach { style ->
            val b = Paper.button(c, words, style) {}
            assertEquals(Paper.flow(words), b.text.toString())
            assertEquals(android.text.Layout.BREAK_STRATEGY_BALANCED, b.breakStrategy)
        }
    }

    /** 貓的對話框在小手機上一行只有六個字左右：每一行差不多長，不會中間一行只有「例如」 */
    @Test fun theCatsWordsWrapEvenly() {
        val i = InstrumentationRegistry.getInstrumentation()
        lateinit var lines: List<String>
        i.runOnMainSync {
            val all = ArrayList<android.widget.TextView>()
            fun walk(v: android.view.View) { if (v is android.widget.TextView) all.add(v) else if (v is android.view.ViewGroup) (0 until v.childCount).forEach { walk(v.getChildAt(it)) } }
            walk(PetViews.ask(i.targetContext, PetPose.THINK, "怎麼去？", "可以複選，例如走路加公車。"))
            val hint = all.single { "可以複選" in Paper.spoken(it.text) }
            hint.measure(android.view.View.MeasureSpec.makeMeasureSpec((hint.paint.measureText("加") * 6.5f).toInt(), android.view.View.MeasureSpec.EXACTLY), 0)
            lines = (0 until hint.layout.lineCount).map { Paper.spoken(hint.text.substring(hint.layout.getLineStart(it), hint.layout.getLineEnd(it))) }
        }
        assertEquals(listOf("可以複選，", "例如走路", "加公車。"), lines)
    }

    /** 字放到最大或格子很窄時，黏好的一段比一行還長：改成只保住一個一個的詞，不會讓手機隨便切成「（週／三）」 */
    @Test fun aPieceWiderThanTheLineStillBreaksBetweenWords() {
        val i = InstrumentationRegistry.getInstrumentation()
        fun lines(v: android.widget.TextView, letters: Float): List<String> {
            v.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(v.paddingLeft + v.paddingRight + (v.paint.measureText("加") * letters).toInt(), android.view.View.MeasureSpec.EXACTLY), 0)
            return (0 until v.layout.lineCount).map { Paper.spoken(v.text.subSequence(v.layout.getLineStart(it), v.layout.getLineEnd(it))).trim() }
        }
        i.runOnMainSync {
            val c = i.targetContext
            val date = Paper.text(c, "12 月 30 日（週三）10:02", 19f)
            assertEquals(listOf("12 月 30 日", "（週三）", "10:02"), lines(date, 5.5f))
            assertEquals("早上和幾點不分開", listOf("1 月 3 日", "（週日）", "早上 06:15"), lines(Paper.text(c, "1 月 3 日（週日）早上 06:15", 19f), 6f))
            Paper.whole("早安我是小明") // 名字平常不拆開；格子比名字還窄時才照詞拆
            assertEquals("寬度夠的話照原來的排", listOf("12 月 30 日（週三）", "10:02"), lines(Paper.text(c, "12 月 30 日（週三）10:02", 19f), 10f))
            assertEquals(listOf("拆開早安", "我是小明的", "驚喜包"), lines(Paper.button(c, "拆開早安我是小明的驚喜包", R.style.WakeSecondary) {}.apply { breakStrategy = android.text.Layout.BREAK_STRATEGY_SIMPLE }, 5.5f))
        }
    }

    /** 排版用的看不見的字只給眼睛看的人：讀螢幕、點字機拿到的是原來那句話，不然「早上」可能被念成一個字一個字 */
    @Test fun aScreenReaderGetsPlainWords() {
        val i = InstrumentationRegistry.getInstrumentation()
        val said = "明天早上要去教室"
        i.runOnMainSync {
            val c = i.targetContext
            listOf(Paper.text(c, said, 17f), Paper.button(c, said, R.style.WakeSecondary) {}, OutlineText(c, null).apply { text = said }).forEach { v ->
                assertTrue("這一句本來就要有看不見的字，測試才有意義", '\u2060' in v.text)
                assertEquals(v.javaClass.simpleName, said, v.createAccessibilityNodeInfo().text.toString())
            }
        }
    }

    /** 晚上（深色）的畫面也要照詞換行：主題以前有白天、晚上兩份，晚上那份漏了這一項 */
    @Test fun theNightLookArrangesWordsToo() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        for (night in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val look = Configuration(app.resources.configuration).apply { uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night }
            val c = ContextThemeWrapper(app.createConfigurationContext(look), R.style.Theme_MyApplicationproject)
            val inflater = TypedValue().also { c.theme.resolveAttribute(androidx.appcompat.R.attr.viewInflaterClass, it, true) }.string
            assertEquals(if (night == Configuration.UI_MODE_NIGHT_YES) "晚上" else "白天", WordsInflater::class.java.name, inflater?.toString())
        }
    }

    /** 先黏好一段再排的句子，英文名字後面一樣要空一格（首頁的「Momo 叫你起床」） */
    @Test fun aNameKeepsItsSpaceBeforeAHeldPhrase() = assertEquals("Momo 叫你起床", Paper.spoken(Paper.flow("Momo" + Paper.hold("叫你起床"))))

    /** 一部分先黏好的句子，其他規則一樣要用上（「台灣・台北，現在 05:14」那幾行夾著先黏好的字，前面的「明天）」就被拆開了） */
    @Test fun aPartHeldBeforehandDoesNotSwitchOffTheRest() {
        val shown = Paper.flow("他 12/30 07:00 起床（你這邊 23:00，對方是明天）\n台灣・台北，現\u2060在 05:14，還有 30 分鐘")
        listOf("對方是明天）", "30 分鐘").forEach { assertTrue(cuts("", shown), Paper.hold(it) in shown) }
        assertTrue(cuts("", shown), "現\u2060在" in shown)
    }

    /** 貓說的話和提問視窗：整句也只在詞和詞中間換行 */
    @Test fun sentencesBreakBetweenWords() {
        val say = "點這裡，一隻貓幫你算幾點該起床。"
        val ask = "沒有通知權限，鬧鐘畫面和出門提醒都跳不出來。要開啟的話，到「設定」的「鬧鐘會不會響」。"
        listOf(say to "幾點", ask to "權限", ask to "提醒", ask to "開啟", ask to "「設定」", ask to "「鬧鐘會不會響」。").forEach { (all, word) ->
            val shown = Paper.flow(all)
            assertEquals(all, Paper.spoken(shown))
            assertTrue("「$word」被拆開了：${cuts(all, shown)}", word in cuts(all, shown))
        }
    }

    /** 小螢幕加大字時，對話框一行只放得下七八個字：最後一行不會只剩「你？」 */
    @Test fun shortQuestionsEndWithAWholePhrase() = mapOf("那我要怎麼叫你？" to "怎麼叫你？", "出門前要做哪些事？" to "哪些事？").forEach { (all, end) ->
        val shown = cuts(all, Paper.text(InstrumentationRegistry.getInstrumentation().targetContext, all, 17f).text.toString())
        assertTrue(shown, shown.substringAfterLast('|').endsWith(end) && '|' in shown)
    }

    /** 排好的字再經過一次也不會變：格子上的「外星人降落」不會變成「外星人降／落」 */
    @Test fun arrangingTwiceChangesNothing() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        mapOf("外星人降落" to "降落", "錄我的聲音" to "聲音", "晨光音樂盒" to "音樂盒").forEach { (label, end) ->
            assertEquals(label, end, cuts(label, Paper.text(c, Paper.phrase(label), 15f).text.toString()).substringAfterLast('|'))
        }
        listOf("點這裡，一隻貓幫你算幾點該起床。", "會用你自己選的鈴聲和小遊戲。之後有朋友放進來，響鈴前 30 分鐘手機會自己抽一位。").forEach { assertEquals(Paper.flow(it), Paper.flow(Paper.flow(it))) }
        val parts = Paper.words(listOf("晨光音樂盒", "數學暖身"))
        assertEquals(parts, Paper.text(c, parts, 15f).text.toString())
    }

    @Test fun nothingYouCanReadChanges() {
        val all = WakeAudio.ids.map { WakeAudio.label(it) } + WakeKind.entries.map { it.label } + Wallpapers.builtIn.map { it.name } + listOf("停止（最長 2 分鐘）", "Momo 的歌", "🐸 青蛙", "")
        all.forEach { assertEquals(it, Paper.spoken(Paper.phrase(it))) }
    }
}
