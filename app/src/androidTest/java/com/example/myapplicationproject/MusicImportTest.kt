package com.example.myapplicationproject

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeEditorFragment
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 匯入自己的音樂當鈴聲：系統的選檔案畫面交回一個檔案，App 只複製那一個 */
@RunWith(AndroidJUnit4::class)
class MusicImportTest {
    init { TestPhone.allow() }

    private val i = InstrumentationRegistry.getInstrumentation()
    private val c get() = i.targetContext
    private val music get() = WakeAudio.recording(c, WakeAudio.MY_MUSIC)
    private val picked by lazy { File(c.cacheDir, "我的歌.wav") }
    private lateinit var borrowed: Borrowed
    private lateinit var screen: Screen
    private var chooser: Instrumentation.ActivityMonitor? = null
    /** 手機裡本來就有匯入過的音樂：先收起來，測完放回去 */
    private var before: ByteArray? = null

    @Before fun open() {
        borrowed = Borrowed(c, "surprise", "remote")
        before = music.takeIf { it.exists() }?.readBytes()
        music.delete()
        screen = Screen()
        screen.open(WakeEditorFragment.newInstance())
    }
    @After fun giveBack() {
        chooser?.let(i::removeMonitor)
        screen.close(); borrowed.giveBack()
        picked.delete(); music.delete(); before?.let { music.writeBytes(it) }
    }

    /** 放得出來的聲音檔（安靜的一段），一共這麼多位元組 */
    private fun wav(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(size - 8); put("WAVEfmt ".toByteArray()); putInt(16)
        putShort(1); putShort(1); putInt(22_050); putInt(44_100); putShort(2); putShort(16)
        put("data".toByteArray()); putInt(size - 44)
    }.array()

    /** 按「匯入音樂」，在系統的選檔案畫面選了這個檔案 */
    private fun choose(file: ByteArray) {
        picked.writeBytes(file)
        chooser?.let(i::removeMonitor)
        chooser = i.addMonitor(IntentFilter(Intent.ACTION_GET_CONTENT, "audio/*").apply { addCategory(Intent.CATEGORY_OPENABLE) },
            Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(picked))), true)
        screen.tap("匯入音樂")
        assertEquals("沒有打開系統的選檔案畫面", 1, chooser!!.hits)
    }

    @Test fun aSongIPickBecomesTheRingtoneEvenIfTheOriginalIsDeleted() {
        val song = wav(200_000)
        choose(song)
        screen.told("已匯入，排在第一個")
        screen.until("選的就是剛匯入的") { screen.enabled("匯入的音樂，已選") }
        picked.delete()
        screen.tap("設好了"); screen.waitFor("設這個鬧鐘？"); screen.tap("設好了")
        screen.until("存好") { borrowed.mine().isNotEmpty() }
        assertEquals(WakeAudio.MY_MUSIC, borrowed.mine().single().tone)
        assertArrayEquals(song, music.readBytes())
        val player = WakeAudio(c)
        try { assertTrue("放不出來", player.play(WakeAudio.MY_MUSIC, false, 0f, fallback = false)) } finally { player.stop() }
    }

    /** 選到不是聲音的檔案：說清楚，之前匯入的那一首還在 */
    @Test fun aFileThatIsNotSoundIsRefusedAndTheOldSongStays() {
        val old = wav(100_000)
        choose(old)
        screen.told("已匯入，排在第一個")
        choose("這是一封信，不是歌".repeat(500).toByteArray())
        screen.told("這個檔案無法當鈴聲")
        assertArrayEquals("之前那首不見了", old, music.readBytes())
        assertFalse("沒用到的檔案留在手機裡", WakeAudio.recording(c, "rec:import").exists())
    }

    /** 放得出來但太大（30 MB 以上）：不收，不佔手機空間 */
    @Test fun aSongThatIsTooBigIsRefused() {
        choose(wav(WakeAudio.MAX_IMPORT.toInt() + 1_000))
        screen.told("30 MB 以內")
        assertFalse(music.exists())
        assertFalse("沒用到的檔案留在手機裡", WakeAudio.recording(c, "rec:import").exists())
    }
}
