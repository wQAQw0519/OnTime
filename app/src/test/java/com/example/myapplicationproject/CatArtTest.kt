package com.example.myapplicationproject

import com.example.myapplicationproject.pet.CatArt
import com.example.myapplicationproject.pet.CatDrawing
import com.example.myapplicationproject.pet.CatLayer
import com.example.myapplicationproject.pet.CatLayer.Name.*
import com.example.myapplicationproject.pet.CatLine
import com.example.myapplicationproject.pet.CatMotion
import com.example.myapplicationproject.pet.CatMove
import com.example.myapplicationproject.pet.CatPen
import com.example.myapplicationproject.pet.PetKind
import com.example.myapplicationproject.pet.PetPose
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** 線條貓：十個動作都要是同一隻貓，而且只有輕輕的動作。 */
class CatArtTest {
    private fun all(): List<Pair<String, CatDrawing>> = PetKind.entries.flatMap { k -> PetPose.entries.map { "$k $it" to CatArt.of(k, it) } }
    private fun CatDrawing.layer(name: CatLayer.Name) = layers.firstOrNull { it.name == name }
    private fun CatDrawing.lines(name: CatLayer.Name) = layer(name)?.parts.orEmpty().filterIsInstance<CatLine>()
    private fun shape(l: CatLine) = l.segs.joinToString("/") { it.joinToString(",") } + " w${l.w}"

    @Test fun everyPoseIsDrawnInSeparateLayers() {
        assertEquals(10, PetPose.entries.size)
        for ((name, d) in all()) {
            for (part in listOf(TAIL, BODY, HEAD, EYES, MOUTH, WHISKERS)) assertNotNull("$name 少了 $part", d.layer(part))
            assertTrue("$name 的範圍不對", d.left < d.right && d.up < d.down)
        }
        // 眼睛張開的動作才需要眨眼；本來就閉著的不用
        for (kind in PetKind.entries) for (pose in PetPose.entries) {
            val open = pose in listOf(PetPose.IDLE, PetPose.WAVE, PetPose.THINK, PetPose.WAKE, PetPose.WHEEL, PetPose.GIFT)
            assertEquals("$pose 的眨眼", open, CatArt.of(kind, pose).layer(BLINK) != null)
        }
        // 捲成一團睡覺時手收在身體下面，其他動作都看得到手
        for ((name, d) in all()) if (!name.endsWith("SLEEP")) assertTrue("$name 沒有手", d.layer(PAW_R) != null || d.layer(FOOT_R) != null)
    }

    @Test fun faceAndLineWidthNeverChange() {
        for (kind in PetKind.entries) {
            val idle = CatArt.of(kind, PetPose.IDLE)
            for (pose in PetPose.entries) {
                val d = CatArt.of(kind, pose)
                assertEquals("$pose 的頭不一樣", idle.lines(HEAD).map(::shape), d.lines(HEAD).map(::shape))
                assertEquals("$pose 的鬍鬚不一樣", idle.lines(WHISKERS).map(::shape), d.lines(WHISKERS).map(::shape))
                assertEquals("$pose 的身體線條粗細不一樣", idle.lines(BODY).maxOf { it.w }, d.lines(BODY).maxOf { it.w }, 0f)
                assertEquals("$pose 的尾巴線條粗細不一樣", idle.lines(TAIL).first().w, d.lines(TAIL).first().w, 0f)
            }
        }
    }

    @Test fun homeTailAlwaysEndsAtTheTimeLine() {
        // 首頁的時間線從同一個地方接過去，所以每個動作的尾巴都要收在那裡
        for ((name, d) in all()) assertArrayEquals(name, floatArrayOf(-237f, 142f), d.river.takeLast(2).toFloatArray(), 0f)
    }

    @Test fun poseNamesInLayoutsMatchTheCode() {
        val xml = File("src/main/res/values").listFiles().orEmpty().map { it.readText() }.first { "name=\"catPose\"" in it }.substringAfter("name=\"catPose\"").substringBefore("</attr>")
        val found = Regex("name=\"(\\w+)\" value=\"(\\d+)\"").findAll(xml).map { it.groupValues[1].uppercase() to it.groupValues[2].toInt() }.toList()
        assertEquals(PetPose.entries.map { it.name to it.ordinal }, found)
    }

    @Test fun motionIsStillAtFirstAndAlwaysSmall() {
        assertEquals(CatMove(), CatMotion.at(0))
        var blinking = 0
        for (ms in 0L..60_000L step 10) {
            val m = CatMotion.at(ms)
            assertEquals(m, CatMotion.at(ms))
            for (v in listOf(m.earL, m.earR, m.sway, m.act)) assertTrue("$ms: $v", abs(v) <= 1.0001f)
            assertTrue(m.line in 0..2)
            if (m.blink) blinking++
        }
        // 一分鐘眨十幾次，眼睛絕大部分時間是張開的
        assertTrue("$blinking", blinking in 150..400)
    }

    @Test fun shakingNeverMovesTheEndsOfALine() {
        for ((name, d) in all()) for (l in d.layers) for (q in l.parts.filterIsInstance<CatLine>()) {
            val raw = CatPen.raw(q.segs)
            val still = CatPen.stroke(raw, q.w, q.wob, q.head, q.tail, q.easeIn, q.easeOut, q.hand) ?: continue
            for (shake in 1..2) {
                val s = requireNotNull(CatPen.stroke(raw, q.w, q.wob, q.head, q.tail, q.easeIn, q.easeOut, q.hand, shake))
                assertEquals(still.left.size, s.left.size)
                assertTrue("$name ${l.name}", s.left.all { it.isFinite() } && s.right.all { it.isFinite() })
                for (i in listOf(0, 1, s.left.size - 2, s.left.size - 1)) {
                    assertEquals("$name ${l.name}", (still.left[i] + still.right[i]) / 2, (s.left[i] + s.right[i]) / 2, 0.02f)
                }
                val most = s.left.indices.maxOf { abs((s.left[it] + s.right[it]) - (still.left[it] + still.right[it])) / 2 }
                assertTrue("$name ${l.name} 抖太多：$most", most < 1.2f)
            }
        }
    }
}
