package com.example.myapplicationproject

import com.example.myapplicationproject.utils.WallpaperLook
import com.example.myapplicationproject.utils.WallpaperLook.TextChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperLookTest {
    private fun flat(v: Int) = IntArray(32 * 32) { v }
    /** 左半全黑、右半全白 */
    private fun halves() = IntArray(32 * 32) { if (it % 32 < 16) 0 else 255 }
    /** 很暗的夜空，中間一顆大月亮，另外有幾顆只有一個點的星星 */
    private fun moon() = IntArray(32 * 32) { i ->
        val x = i % 32; val y = i / 32
        when { x in 12..19 && y in 4..11 -> 235; (x * 7 + y * 13) % 97 == 0 -> 255; else -> 14 }
    }

    private fun channel(v: Double) = (v / 255).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
    private fun lum(r: Double, g: Double, b: Double) = 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    private fun contrast(a: Double, b: Double) = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    /** 深色字（#1F2D3A）蓋在亮度 grey 的底加白遮罩上的對比 */
    private fun darkTextOn(grey: Int, scrim: Int) = (scrim / 100.0).let { k -> (grey * (1 - k) + 255 * k).let { contrast(lum(it, it, it), lum(31.0, 45.0, 58.0)) } }
    /** 淺色字（#F3EDE2）蓋在亮度 grey 的底加深藍遮罩（#10142E）上的對比 */
    private fun lightTextOn(grey: Int, scrim: Int) = (scrim / 100.0).let { k ->
        contrast(lum(243.0, 237.0, 226.0), lum(grey * (1 - k) + 16 * k, grey * (1 - k) + 20 * k, grey * (1 - k) + 46 * k))
    }

    @Test
    fun 全白的照片配深色字_遮罩最淺() {
        val s = WallpaperLook.analyse(flat(255), 32)
        assertEquals(WallpaperLook.Stats(255, 255, 255), s)
        assertEquals(WallpaperLook.Look(WallpaperLook.MIN_SCRIM, true), WallpaperLook.shown(true, s.lo, s.hi, null, nightNow = false))
    }

    @Test
    fun 全黑的照片自動改用淺色字_遮罩最淺() {
        val s = WallpaperLook.analyse(flat(0), 32)
        assertEquals(WallpaperLook.Night.YES, WallpaperLook.night(true, TextChoice.AUTO, s.mean, late = false))
        assertEquals(WallpaperLook.Look(WallpaperLook.MIN_SCRIM, false), WallpaperLook.shown(true, s.lo, s.hi, null, nightNow = true))
    }

    @Test
    fun 一半黑一半白的照片_不管用哪種字_最不利的那一塊對比都夠() {
        val s = WallpaperLook.analyse(halves(), 32)
        assertEquals(0, s.lo)
        assertEquals(255, s.hi)
        val forDark = WallpaperLook.scrimFor(s.lo, s.hi, darkText = true)
        val forLight = WallpaperLook.scrimFor(s.lo, s.hi, darkText = false)
        assertTrue(forDark in WallpaperLook.MIN_SCRIM + 1..WallpaperLook.MAX_SCRIM)
        assertTrue(forLight in WallpaperLook.MIN_SCRIM + 1..WallpaperLook.MAX_SCRIM)
        assertTrue(darkTextOn(0, forDark) >= 4.5)
        assertTrue(lightTextOn(255, forLight) >= 4.5)
    }

    @Test
    fun 暗的照片裡有一大塊亮的月亮_遮罩要壓到月亮上的字也看得清楚_小星星不算() {
        val s = WallpaperLook.analyse(moon(), 32)
        assertTrue(s.mean < WallpaperLook.DARK_BELOW)
        assertEquals(235, s.hi)
        val scrim = WallpaperLook.shown(true, s.lo, s.hi, null, nightNow = true).scrim
        assertTrue(scrim > 50)
        assertTrue(lightTextOn(235, scrim) >= 4.5)
        // 沒有月亮、只有星星：星星只佔一個點，不用為了它加深遮罩
        val stars = WallpaperLook.analyse(IntArray(32 * 32) { i -> if ((i % 32 * 7 + i / 32 * 13) % 97 == 0) 255 else 14 }, 32)
        assertEquals(WallpaperLook.MIN_SCRIM, WallpaperLook.scrimFor(stars.lo, stars.hi, darkText = false))
    }

    @Test
    fun 自動算出來的遮罩_每一種明暗組合對比都夠() {
        for (grey in 0..255 step 5) {
            assertTrue("深色字 $grey", darkTextOn(grey, WallpaperLook.scrimFor(grey, 255, true)) >= 4.5)
            assertTrue("淺色字 $grey", lightTextOn(grey, WallpaperLook.scrimFor(0, grey, false)) >= 4.5)
        }
    }

    @Test
    fun 亮的照片硬要用淺色字_遮罩會蓋得夠深() {
        assertEquals(WallpaperLook.Night.YES, WallpaperLook.night(true, TextChoice.LIGHT, 250, late = false))
        assertTrue(lightTextOn(255, WallpaperLook.shown(true, 240, 255, null, nightNow = true).scrim) >= 4.5)
    }

    @Test
    fun 自己調的遮罩蓋過自動_文字顏色也可以自己選() {
        assertEquals(WallpaperLook.Look(60, true), WallpaperLook.shown(true, 250, 255, 60, nightNow = false))
        assertEquals(100, WallpaperLook.shown(true, 250, 255, 400, nightNow = false).scrim)
        assertEquals(WallpaperLook.Night.NO, WallpaperLook.night(true, TextChoice.DARK, 10, late = true))
        assertEquals(WallpaperLook.Night.YES, WallpaperLook.night(true, TextChoice.LIGHT, 250, late = false))
    }

    @Test
    fun 內建桌布跟著手機深淺色_夜裡自動換深色版_都不用再蓋遮罩() {
        assertEquals(WallpaperLook.Night.FOLLOW, WallpaperLook.night(false, TextChoice.LIGHT, 0, late = false))
        assertEquals(WallpaperLook.Night.YES, WallpaperLook.night(false, TextChoice.AUTO, 200, late = true))
        assertEquals(WallpaperLook.Night.FOLLOW, WallpaperLook.night(true, TextChoice.AUTO, 200, late = false))
        assertEquals(WallpaperLook.Look(0, true), WallpaperLook.shown(false, 0, 255, 55, nightNow = false))
        // 夜晚版是另外畫的深色圖（drawable-night），配淺色字，不靠遮罩壓暗
        assertEquals(WallpaperLook.Look(0, false), WallpaperLook.shown(false, 0, 255, null, nightNow = true))
    }

    @Test
    fun 每天自動換_同一天同一張_隔天換下一張_跨年不出錯() {
        assertEquals(WallpaperLook.dailyIndex(2026, 363, 3), WallpaperLook.dailyIndex(2026, 363, 3))
        assertNotEquals(WallpaperLook.dailyIndex(2026, 363, 3), WallpaperLook.dailyIndex(2026, 364, 3))
        assertTrue(WallpaperLook.dailyIndex(2027, 1, 3) in 0..2)
        assertEquals(0, WallpaperLook.dailyIndex(2026, 10, 0))
        assertEquals(0, WallpaperLook.dailyIndex(2026, 10, 1))
    }

    @Test
    fun 照片一定蓋滿畫面_拖曳不會露出空白_空資料不會出錯() {
        assertEquals(2f, WallpaperLook.coverScale(1080, 2400, 1200, 1200), 0.001f)
        assertEquals(1f, WallpaperLook.coverScale(1080, 2400, 0, 0), 0.001f)
        assertEquals(0f, WallpaperLook.clampOffset(1080, 2400f, 50f), 0.001f)
        assertEquals(-1320f, WallpaperLook.clampOffset(1080, 2400f, -5000f), 0.001f)
        assertEquals(-300f, WallpaperLook.clampOffset(1080, 2400f, -300f), 0.001f)
        assertEquals(WallpaperLook.Stats(128, 0, 255), WallpaperLook.analyse(IntArray(0), 8))
    }

    @Test
    fun 放大和拖曳_拖到邊就停_放大倍數有上限() {
        // 直的畫面放橫的照片：左右可以拖，上下不能
        val start = WallpaperLook.place(1000, 2000, 4000, 2000, 1f, 0.5f, 0.5f)
        assertEquals(1f, start.scale, 0.001f)
        assertEquals(-1500f, start.left, 0.001f)
        assertEquals(0f, start.top, 0.001f)
        val (cx, cy) = WallpaperLook.drag(1000, 2000, 4000, 2000, 1f, 0.5f, 0.5f, dx = -99999f, dy = 300f)
        assertEquals(0.875f, cx, 0.001f)
        assertEquals(0.5f, cy, 0.001f)
        assertEquals(-3000f, WallpaperLook.place(1000, 2000, 4000, 2000, 1f, cx, cy).left, 0.001f)
        assertEquals(WallpaperLook.MAX_ZOOM, WallpaperLook.place(1000, 2000, 4000, 2000, 99f, 0.5f, 0.5f).scale, 0.001f)
        assertEquals(1f, WallpaperLook.place(1000, 2000, 4000, 2000, 0.1f, 0.5f, 0.5f).scale, 0.001f)
        assertEquals(0.3f to 0.4f, WallpaperLook.drag(0, 0, 0, 0, 1f, 0.3f, 0.4f, 10f, 10f))
    }
}
