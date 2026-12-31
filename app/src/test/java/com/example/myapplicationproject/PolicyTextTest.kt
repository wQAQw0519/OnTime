package com.example.myapplicationproject

import com.example.myapplicationproject.remote.CloudBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 隱私權政策放在 App 裡（assets/privacy.md），內容要和程式真的做的事一致。 */
class PolicyTextTest {
    private val text = File("src/main/assets/privacy.md").let { if (it.exists()) it.readText() else "" }
    private val code = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }

    @Test fun nothingIsLeftToFillIn() {
        assertTrue("政策是空的", text.length > 500)
        assertEquals(emptyList<String>(), listOf("【", "】", "TODO", "草稿").filter { it in text })
    }

    @Test fun everyOutsideServiceTheAppUsesIsNamed() {
        // 程式裡寫死的外部網址，每一個都要在政策裡說清楚是誰
        val named = mapOf("routing.openstreetmap.de" to "FOSSGIS", "TileSourceFactory" to "OpenStreetMap", "LocationServices" to "Google Play 服務", "TextToSpeech" to "語音引擎", "identitytoolkit.googleapis.com" to "Google 的 Firebase")
        named.forEach { (inCode, inText) -> assertTrue("$inCode 不見了，政策要跟著改", inCode in code); assertTrue("政策沒寫到 $inText", inText in text) }
        val hosts = Regex("https?://([A-Za-z0-9.-]+)").findAll(code).map { it.groupValues[1] }.toSet()
        assertEquals("多了一個會連到外面的地方，政策要寫", setOf("routing.openstreetmap.de", "identitytoolkit.googleapis.com", "securetoken.googleapis.com"), hosts - setOf("schemas.android.com", "example.com", "127.0.0.1", "10.0.2.2"))
    }

    /** 政策寫幾天，程式就真的幾天刪掉。測試用的伺服器也一樣 */
    @Test fun theDaysAreTheOnesTheAppUses() {
        val server = File("../relay/relay.py").readText()
        val used = mapOf("KEEP_PACK" to CloudBook.KEEP_PACK, "KEEP_DONE" to CloudBook.KEEP_DONE)
        fun days(name: String) = Regex("(?m)^$name = (\\d+) \\* 86400").find(server)!!.groupValues[1].also { assertEquals(name, it.toLong() * 86_400_000L, used.getValue(name)) } + " 天"
        fun line(start: String) = text.lines().single { it.startsWith("- $start") }
        assertTrue("還沒抽的驚喜包", "最多留 ${days("KEEP_PACK")}" in line("驚喜包") && "勿擾" in line("驚喜包") && days("KEEP_DONE") in line("驚喜包"))
        listOf("你下一次幾點起床", "貪睡或起床時收到的", "抽到誰、起床了沒").forEach { assertTrue(it, days("KEEP_DONE") in line(it)) }
        // Firebase 沒有人幫忙刪很久沒用的帳號，不能寫得像會自動刪
        assertTrue("直接移除 App 的人", "直接移除 App" in text && "90 天" !in text)
    }

    /** 說好只留在這支手機：九種存放位置，雲端備份和換機搬家都要排除 */
    @Test fun nothingIsCopiedToTheCloudOrToANewPhone() {
        val places = listOf("root", "file", "database", "sharedpref").flatMap { listOf(it, "device_$it") }.toSet() + "external"
        fun left(xml: String) = Regex("<exclude domain=\"(\\w+)\" path=\"\\.\"/>").findAll(xml).map { it.groupValues[1] }.toSet()
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        assertEquals("雲端備份", places, left(rules.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")))
        assertEquals("換機搬家", places, left(rules.substringAfter("<device-transfer>").substringBefore("</device-transfer>")))
        assertEquals("Android 11 以下", places, left(File("src/main/res/xml/backup_rules.xml").readText()))
    }
}
