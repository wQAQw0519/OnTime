package com.example.myapplicationproject.utils

/**
 * 每個地點各記自己的位置（名稱 → 緯度、經度）。目的地換了名稱就查不到上一個地方的座標，要重新在地圖上選。
 * 存成一行一個「緯度 Tab 經度 Tab 名稱」，剛存的排最後，只留最近的 [MAX] 個。純計算，實際存放在 [PlanStore]。
 */
object PlaceBook {
    private const val MAX = 30
    private fun key(name: String) = name.replace(Regex("\\s+"), " ").trim().lowercase()

    private fun read(raw: String): List<Pair<String, Pair<Double, Double>>> = raw.lines().mapNotNull { line ->
        val part = line.split('\t', limit = 3)
        val lat = part.getOrNull(0)?.toDoubleOrNull(); val lng = part.getOrNull(1)?.toDoubleOrNull(); val name = part.getOrNull(2).orEmpty()
        if (lat == null || lng == null || name.isEmpty()) null else name to (lat to lng)
    }

    /** 這個名稱選過的位置；沒選過就是 null */
    fun get(raw: String, name: String): Pair<Double, Double>? = read(raw).lastOrNull { it.first == key(name) }?.second

    fun put(raw: String, name: String, lat: Double, lng: Double): String = if (key(name).isEmpty()) raw else
        (read(raw).filter { it.first != key(name) } + (key(name) to (lat to lng))).takeLast(MAX).joinToString("\n") { (n, at) -> "${at.first}\t${at.second}\t$n" }
}
