package com.example.myapplicationproject

import com.example.myapplicationproject.utils.FlowBand
import com.example.myapplicationproject.utils.Wallpapers
import com.example.myapplicationproject.utils.WallpaperScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** 桌布上慢慢流動的線條和小東西：位置算得對不對、會不會跑出範圍或突然跳一大步 */
class WallpaperFlowTest {
    private val straight = FlowBand(floatArrayOf(0f, 100f, 40f, 100f, 100f, 40f, 200f, 100f, 40f, 300f, 100f, 40f))

    @Test fun straightBandGoesWhereItShould() {
        val p = FloatArray(2)
        straight.put(0.5f, 0f, p)
        assertEquals(150f, p[0], 0.5f); assertEquals(100f, p[1], 0.01f)
        // 往右走的時候，橫向 +1 是下緣、-1 是上緣
        straight.put(0.5f, 1f, p); assertEquals(120f, p[1], 0.01f)
        straight.put(0.5f, -1f, p); assertEquals(80f, p[1], 0.01f)
        assertEquals(0f, straight.angle(0.5f), 0.1f)
        assertEquals(40f, straight.width(0.2f), 0.01f)
        assertEquals(300f, straight.length(0f, 1f), 1f)
    }

    @Test fun outOfRangeStaysAtTheEnds() {
        val p = FloatArray(2)
        straight.put(-3f, 0f, p); assertEquals(0f, p[0], 0.01f)
        straight.put(9f, 0f, p); assertEquals(300f, p[0], 0.01f)
    }

    @Test fun driftingComesBackToTheStart() {
        assertEquals(0.3f, FlowBand.along(0.3f, 0f, 0.1f, 0.7f), 1e-5f)
        assertEquals(0.5f, FlowBand.along(0.3f, 0.2f, 0.1f, 0.7f), 1e-5f)
        assertEquals(0.2f, FlowBand.along(0.6f, 0.2f, 0.1f, 0.7f), 1e-5f)
        // 走很久也一直在範圍裡
        for (i in 0..5000) FlowBand.along(0.6f, i * 0.037f, 0.1f, 0.7f).let { assertTrue("$it", it in 0.0999f..0.7001f) }
    }

    @Test fun thingsFadeInAndOutAtBothEnds() {
        assertEquals(0f, FlowBand.near(0.1f, 0.1f, 0.7f, 0.05f), 0f)
        assertEquals(0f, FlowBand.near(0.7f, 0.1f, 0.7f, 0.05f), 0f)
        assertEquals(1f, FlowBand.near(0.4f, 0.1f, 0.7f, 0.05f), 0f)
        assertTrue(FlowBand.near(0.12f, 0.1f, 0.7f, 0.05f) in 0.2f..0.6f)
    }

    /** 每一張內建桌布：靜止時每個小東西都看得到、都在畫面裡；往前漂一小段不會突然跳走 */
    @Test fun everyBuiltInWallpaperIsReadyToMove() {
        assertTrue("至少 8 張", Wallpapers.builtIn.size >= 8)
        assertEquals("名稱不能重複", Wallpapers.builtIn.size, Wallpapers.builtIn.map { it.name }.toSet().size)
        for (item in Wallpapers.builtIn) {
            val s = item.scene
            assertEquals(item.name, 0, s.path.size % 3)
            assertEquals(item.name, 0, s.rings.size % 3)
            assertTrue(item.name, s.from in 0f..1f && s.to in 0f..1f && s.from < s.to)
            assertTrue(item.name, s.strands.from < s.strands.to && s.strands.count in 1..24)
            assertTrue(item.name, s.movers.isNotEmpty())
            val band = FlowBand(s.path)
            val p = FloatArray(2)
            val q = FloatArray(2)
            for (m in s.movers) {
                assertTrue("${item.name} ${m.s}", FlowBand.near(m.s, s.from, s.to, 0.05f) > 0.3f)
                band.put(m.s, m.v, p)
                assertTrue("${item.name} 在畫面外 ${p.toList()}", p[0] in 0f..WallpaperScene.WIDE.toFloat() && p[1] in 0f..WallpaperScene.HIGH.toFloat())
            }
            var at = s.from
            while (at < s.to - 0.002f) {
                band.put(at, 0f, p); band.put(at + 0.002f, 0f, q)
                assertTrue("${item.name} 在 $at 跳了一步", hypot(q[0] - p[0], q[1] - p[1]) < 30f)
                val turn = abs(((band.angle(at + 0.002f) - band.angle(at) + 540f) % 360f) - 180f)
                assertTrue("${item.name} 在 $at 突然轉向 $turn 度", turn < 20f)
                at += 0.002f
            }
        }
    }
}
