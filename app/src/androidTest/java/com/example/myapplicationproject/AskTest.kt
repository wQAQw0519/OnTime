package com.example.myapplicationproject

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplicationproject.ui.Ask
import org.junit.Test
import org.junit.runner.RunWith

/** 鬧鐘一響就把開著的視窗收掉（Ask.closeAll） */
@RunWith(AndroidJUnit4::class)
class AskTest {
    /** 關掉的視窗過一會兒會被系統回收。鬧鐘剛好在那一瞬間響，App 不能閃退（12/31 在 Android 12 的模擬器上真的閃退過一次） */
    @Test fun ringingWhileAnOldWindowIsBeingThrownAwayDoesNotCrash() = Screen().use { s ->
        repeat(40) {
            s.onMain { Ask(s.activity).setMessage("用完就關掉的視窗").create(); Unit }
            // 剛回收完、還沒從名單上拿掉的那一小段時間最容易出事，所以回收一結束馬上就收視窗
            s.onMain { repeat(3) { Runtime.getRuntime().gc(); Ask.closeAll() } }
        }
    }
}
