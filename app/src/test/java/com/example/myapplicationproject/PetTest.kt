package com.example.myapplicationproject

import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetRules
import com.example.myapplicationproject.pet.PetScene
import com.example.myapplicationproject.pet.PetSpeech
import com.example.myapplicationproject.utils.Clash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PetTest {
    @Test fun nameAllowsChineseEnglishEmojiAndIsLimited() {
        assertEquals("麻糬", PetRules.cleanName("  麻糬\n", "綿綿"))
        assertEquals("Mochi 🍡", PetRules.cleanName("Mochi   🍡", "綿綿"))
        assertEquals("綿綿", PetRules.cleanName("   ", "綿綿"))
        assertEquals("一二三四五六七八", PetRules.cleanName("一二三四五六七八九十", "綿綿"))
        // emoji 算一個字，不會被切成半個
        val eight = PetRules.cleanName("🍡🍡🍡🍡🍡🍡🍡🍡🍡🍡", "綿綿")
        assertEquals(8, eight.codePointCount(0, eight.length))
        val family = PetRules.cleanName("1234567👨‍👩‍👧", "綿綿")
        assertTrue(family.endsWith("👨‍👩‍👧"))
    }

    @Test fun suggestCyclesThroughIdeas() {
        val first = PetRules.suggest(0)
        assertFalse(first == PetRules.suggest(1))
        assertEquals(first, PetRules.suggest(5))
        assertEquals(first, PetRules.suggest(-5))
    }

    @Test fun catIsCalledACatUntilSomeoneNamesIt() {
        assertEquals("一隻貓", PetRules.NAME)
        assertEquals("一隻貓", PetRules.cleanName("   ", PetRules.NAME))
        assertTrue(PetRules.NAME.length <= PetRules.NAME_MAX)
        assertTrue(PetRules.speak(PetRules.NAME, PetScene(hour = 9, wakeDay = "明天早上", wake = "06:00")).all.contains("一隻貓叫你起床"))
    }

    /** 名字取得很長時，首頁換行換在名字後面，不會拆成「愛睡覺的一隻貓／貓叫你起床」 */
    @Test fun aLongNameGetsItsOwnLine() {
        fun big(name: String, again: Boolean = false) = PetRules.speak(name, PetScene(hour = 9, wakeDay = "明天早上", wake = "06:00", again = again)).big
        listOf("一隻貓", "麻糬", "小麵包貓", "Momo", "Momo喵喵").forEach { assertEquals("${it}叫你起床", big(it)) }
        listOf("愛睡覺的貓", "愛睡覺的一隻貓貓").forEach { assertEquals("$it\n叫你起床", big(it)) }
        assertEquals("麻糬再叫你一次", big("麻糬", again = true))
        assertEquals("愛睡覺的一隻貓貓\n再叫你一次", big("愛睡覺的一隻貓貓", again = true))
        // 朗讀和找地名用的那一句不受換行影響
        assertTrue("愛睡覺的一隻貓貓叫你起床" in PetRules.speak("愛睡覺的一隻貓貓", PetScene(hour = 9, wakeDay = "明天早上", wake = "06:00")).all)
    }

    @Test fun poseFollowsTheSituation() {
        assertEquals(PetPose.IDLE, PetRules.pose(PetScene(hour = 10)))
        assertEquals(PetPose.YAWN, PetRules.pose(PetScene(hour = 21)))
        assertEquals(PetPose.SLEEP, PetRules.pose(PetScene(hour = 23)))
        assertEquals(PetPose.SLEEP, PetRules.pose(PetScene(hour = 3)))
        assertEquals(PetPose.WAKE, PetRules.pose(PetScene(hour = 3, ringing = true)))
        assertEquals(PetPose.HAPPY, PetRules.pose(PetScene(hour = 8, onTime = true)))
        // 晚了只打氣，不擺臉色
        assertEquals(PetPose.COMFORT, PetRules.pose(PetScene(hour = 8, late = true)))
        assertEquals(PetPose.COMFORT, PetRules.pose(PetScene(hour = 23, overdue = true)))
    }

    private fun speak(s: PetScene) = PetRules.speak("麻糬", s)

    @Test fun homeSaysTheWakeTimeExactlyOnceWithThePetName() {
        val usual = speak(PetScene(hour = 15, wakeDay = "明天早上", wake = "06:00", leave = "07:10", place = "嘉義大學", arrive = "08:00"))
        assertEquals(PetSpeech("明天早上", "06:00", "麻糬叫你起床", "要去嘉義大學，08:00 到"), usual)
        assertEquals("明天早上 06:00 麻糬叫你起床。要去嘉義大學，08:00 到", usual.all)
        // 起床時間只出現一次，不會再寫在別行
        listOf(PetScene(hour = 15, wakeDay = "明天早上", wake = "06:00"), PetScene(hour = 22, wakeDay = "明天早上", wake = "06:00"),
            PetScene(hour = 22, wakeDay = "明天早上", wake = "06:00", surprise = true),
            PetScene(hour = 6, wakeDay = "今天早上", wake = "06:00", leave = "06:05", prep = "05:50", clash = Clash.TOO_LATE),
            PetScene(hour = 6, wakeDay = "今天早上", wake = "06:00", leave = "08:56", place = "嘉義大學", clash = Clash.OTHER_TRIP)).forEach {
            assertEquals(1, speak(it).all.split("06:00").size - 1)
        }
        assertTrue(speak(PetScene(hour = 22, wakeDay = "明天早上", wake = "06:00")).note.contains("晚安"))
        // 手機還差設定：起床時間照寫一次，並講清楚到時候會怎樣，不能說「麻糬叫你起床」
        val stuck = speak(PetScene(hour = 22, wakeDay = "明天早上", wake = "06:00", place = "嘉義大學", arrive = "08:00", blocked = "手機的「通知」沒開。"))
        assertEquals(PetSpeech("明天早上", "06:00", "還差一個設定", "手機的「通知」沒開。點這裡去改。"), stuck)
        // 沒有鬧鐘就不提；正在響、快出門時先講眼前的事
        assertFalse(speak(PetScene(hour = 12, blocked = "手機的「通知」沒開。")).all.contains("通知"))
        assertEquals("起床囉！", speak(PetScene(hour = 6, wakeDay = "現在", wake = "06:00", ringing = true, blocked = "手機的「通知」沒開。")).big)
        // 對話框本身就能點，小螢幕上「算時間」的按鈕還在下面看不到，所以說「點這裡」
        listOf(PetScene(hour = 12), PetScene(hour = 19, prep = "08:09", minutesToLeave = 795),
            PetScene(hour = 6, wakeDay = "今天早上", wake = "07:58", leave = "08:56", place = "嘉義大學", clash = Clash.OTHER_TRIP),
            PetScene(hour = 6, wakeDay = "今天早上", wake = "08:14", leave = "08:30", prep = "08:10", clash = Clash.TOO_LATE)).forEach {
            assertTrue(speak(it).note, "點這裡" in speak(it).note && "點「" !in speak(it).note)
            assertTrue("太長：" + speak(it).note, speak(it).note.length <= 32)
        }
        // 行程還在、鬧鐘取消了：照實說沒有鬧鐘，不問「要去哪裡」
        val none = speak(PetScene(hour = 19, prep = "08:09", minutesToLeave = 795, leave = ""))
        assertEquals("還沒設鬧鐘", none.big)
        assertTrue(none.note.contains("08:09"))
    }

    /** 起床之後離出門還很久：人都醒了，不能說「還沒設鬧鐘」，要說幾點出門 */
    @Test fun afterGettingUpHomeTellsWhenToLeave() {
        val up = speak(PetScene(hour = 6, prep = "07:40", leave = "08:10", minutesToLeave = 100, up = true))
        assertEquals("08:10", up.time)
        assertTrue(up.all, "鬧鐘" !in up.all && "出門" in up.all && "07:40" in up.all)
        assertTrue(up.note.length <= 32)
        // 快出門了照樣倒數
        assertEquals("再 12 分鐘", speak(PetScene(hour = 7, leave = "08:10", prep = "07:40", minutesToLeave = 12, up = true)).top)
    }

    @Test fun homeTellsHowLongUntilLeaving() {
        val soon = speak(PetScene(hour = 7, leave = "07:10", minutesToLeave = 12))
        assertEquals("再 12 分鐘", soon.top)
        assertEquals("07:10", soon.time)
        assertEquals("要出門了", soon.big)
        assertEquals("時間到了", speak(PetScene(hour = 7, leave = "07:10", minutesToLeave = 0)).top)
        // 還很久就不催
        assertFalse(speak(PetScene(hour = 3, wakeDay = "今天早上", wake = "06:00", leave = "07:10", minutesToLeave = 200)).big.contains("出門"))
    }

    /** 鬧鐘還沒響、出門也快到了：先說幾點叫起床。響完、或那個鬧鐘是明天的，才說要出門 */
    @Test fun anAlarmThatRingsBeforeLeavingIsToldFirst() {
        val nap = PetScene(hour = 7, wakeDay = "今天早上", wake = "07:40", leave = "08:15", minutesToLeave = 75, wakeFirst = true)
        assertEquals("07:40", speak(nap).time)
        assertEquals("08:15", speak(nap.copy(wakeDay = "明天早上", wakeFirst = false)).time)
    }

    /** 貪睡中：說等一下會再叫一次。朋友的驚喜剛才已經響過，不能再說「響的時候才知道」；人已經起來的，點對話框就能停 */
    @Test fun whileSnoozingTheCatSaysItWillCallAgain() {
        val s = speak(PetScene(hour = 7, wakeDay = "今天早上", wake = "07:05", again = true, wakeFirst = true, surprise = true, leave = "08:15", minutesToLeave = 70))
        assertEquals("07:05", s.time)
        assertTrue(s.big, "再叫你一次" in s.big)
        assertTrue(s.note, "才知道" !in s.note && "點這裡" in s.note && s.note.length <= 32)
    }

    /** 地名太長、對話框放不下：這裡只寫幾點要到（全名寫在時間線那邊） */
    @Test fun aLongPlaceIsLeftToTheTimeLine() {
        assertEquals("09:10 要到", speak(PetScene(hour = 15, wakeDay = "明天早上", wake = "06:00", place = "", arrive = "09:10")).note)
    }

    @Test fun homeSaysSoWhenTheAlarmAndTheTripDisagree() {
        // 對不上時兩個時間都要寫出來，還要說怎麼改
        val other = speak(PetScene(hour = 6, wakeDay = "今天早上", wake = "07:58", leave = "08:56", place = "嘉義大學", clash = Clash.OTHER_TRIP)).all
        assertTrue("算好" !in other && "07:58" in other && "08:56" in other && "嘉義大學" in other && "重算" in other)
        val late = speak(PetScene(hour = 6, wakeDay = "今天早上", wake = "08:14", leave = "08:30", prep = "08:10", clash = Clash.TOO_LATE)).all
        assertTrue("算好" !in late && "08:14" in late && "08:10" in late && "太趕" in late)
    }

    @Test fun otherPagesSpellOutTimeAndNeverBlame() {
        assertEquals("麻糬也要睡了，晚安。", PetRules.sleepLine("麻糬", 0, false))
        assertTrue(PetRules.sleepLine("麻糬", 3, false).contains("轉盤"))
        assertEquals("有人準備了好玩的東西，響的時候就知道。晚安。", PetRules.sleepLine("麻糬", 1, false))
        assertTrue(PetRules.sleepLine("麻糬", 3, true).contains("響的時候才知道"))
        assertTrue(PetRules.giftLine("麻糬", 2).contains("2 位朋友"))
        // 沒有驚喜包、只有留言：不能說「沒有可以拆的」，下面卻寫著留言
        assertEquals("有朋友留言給你，麻糬陪你看。", PetRules.giftLine("麻糬", 0, notes = 1))
        assertTrue(PetRules.doneLine("麻糬", 3).contains("起來了就好"))
    }

    @Test fun lateOnlyEncouragesAndSurpriseRevealsNothing() {
        val late = speak(PetScene(hour = 8, late = true, leave = "07:10")).all
        assertTrue(late.contains("沒關係") && late.contains("07:10"))
        listOf("又", "怎麼", "不可以", "失敗", "懶").forEach { assertFalse(late.contains(it)) }
        assertEquals("同一句話不說兩次", 1, late.split("沒關係").size - 1)
        val overdue = speak(PetScene(hour = 7, overdue = true, leave = "07:10"))
        assertTrue(overdue.time == "07:10" && overdue.all.contains("沒關係"))
        assertEquals("有人準備了好玩的東西，響的時候才知道是什麼。", speak(PetScene(hour = 20, wakeDay = "明天早上", wake = "06:00", surprise = true)).note)
        assertTrue(speak(PetScene(hour = 20, surprise = true)).note.contains("設好起床時間"))
    }
}
