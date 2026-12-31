package com.example.myapplicationproject

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** 每一種字的顏色，放在會用到它的底色上，都要看得清楚（一般文字的標準是 4.5）。 */
class ColorContrastTest {
    private fun colors(folder: String) = Regex("name=\"(\\w+)\">#([0-9A-Fa-f]{6})<").findAll(File("src/main/res/$folder/colors.xml").readText()).associate { it.groupValues[1] to it.groupValues[2] }
    private fun light(hex: String) = listOf(0.2126, 0.7152, 0.0722).withIndex().sumOf { (i, w) ->
        val c = hex.substring(i * 2, i * 2 + 2).toInt(16) / 255.0
        w * if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    private fun contrast(a: String, b: String) = light(a).let { x -> light(b).let { y -> (max(x, y) + 0.05) / (min(x, y) + 0.05) } }

    @Test fun everyTextColorIsReadableOnEveryPaper() {
        val paper = listOf("wake_surface", "wake_dialog", "wake_button")
        val tint = paper + listOf("tint_butter", "tint_lilac", "tint_mint", "tint_sky", "tint_pink", "tint_peach", "wake_pick_soft", "btn_sleep")
        val used = mapOf("wake_ink" to tint, "wake_muted" to tint, "wake_accent" to tint, "wake_hint" to tint, "wake_danger" to paper, "wake_on_primary" to listOf("wake_primary"),
            "quiz_red" to paper, "quiz_blue" to paper, "quiz_green" to paper, "quiz_purple" to paper)
        val weak = listOf("values", "values-night").flatMap { folder ->
            val all = colors(folder)
            used.flatMap { (text, papers) -> papers.map { p -> Triple("$folder $text 在 $p 上", contrast(all.getValue(text), all.getValue(p)), 4.5) } }
        }.filter { it.second < it.third }
        assertEquals(emptyList<String>(), weak.map { "${it.first} ${"%.2f".format(it.second)}" })
    }
}
