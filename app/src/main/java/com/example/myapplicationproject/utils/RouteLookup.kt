package com.example.myapplicationproject.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 免費路線時間查詢：FOSSGIS 的 OSRM 伺服器（routing.openstreetmap.de），不用金鑰、不用註冊。
 * 使用條件：標示 © OpenStreetMap、帶 User-Agent、每秒最多 1 次、不可大量使用。
 * 只有開車、腳踏車、走路三種路網；機車借用開車的時間。公車、火車、捷運查不到，由使用者自己填。
 * 回傳的是「不塞車的路線時間」，一律標成估計值。查不到（沒網路、逾時、伺服器拒絕）回傳 null。
 */
object RouteLookup {
    const val ATTRIBUTION = "路線時間為估計值，資料 © OpenStreetMap 貢獻者"
    /** 只有測試會換成假的伺服器 */
    internal var host = "https://routing.openstreetmap.de"
    private val gate = Mutex()
    private var lastCall = 0L

    fun profile(mode: Mode): String? = when (mode) {
        Mode.WALK -> "routed-foot"
        Mode.BIKE -> "routed-bike"
        Mode.SCOOTER, Mode.CAR -> "routed-car"
        Mode.BUS, Mode.TRAIN, Mode.METRO -> null
    }

    fun url(profile: String, fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): String =
        String.format(Locale.US, "%s/%s/route/v1/driving/%.5f,%.5f;%.5f,%.5f?overview=false", host, profile, fromLng, fromLat, toLng, toLat)

    /** 從 OSRM 的回應取第一條路線的分鐘數（無條件進位，至少 1）；格式不對回傳 null。 */
    fun parseMinutes(json: String): Int? {
        if (!Regex("\"code\"\\s*:\\s*\"Ok\"").containsMatchIn(json)) return null
        val routes = json.indexOf("\"routes\"")
        if (routes < 0) return null
        // routes[0] 自己的 duration 排在 legs 之後也沒關係：兩點路線兩者相同，取最大值最保險
        val seconds = Regex("\"duration\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)").findAll(json, routes)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }.maxOrNull() ?: return null
        if (seconds <= 0) return null
        return Math.ceil(seconds / 60.0 - 1e-9).toInt().coerceAtLeast(1)
    }

    suspend fun minutes(mode: Mode, fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Int? {
        val profile = profile(mode) ?: return null
        return gate.withLock {
            val wait = 1100 - (System.currentTimeMillis() - lastCall)
            if (wait > 0) delay(wait)
            lastCall = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                try {
                    val conn = URL(url(profile, fromLat, fromLng, toLat, toLng)).openConnection() as HttpURLConnection
                    conn.connectTimeout = 6000
                    conn.readTimeout = 8000
                    conn.setRequestProperty("User-Agent", "OnTime-Android (student project)")
                    try {
                        if (conn.responseCode != 200) null
                        else parseMinutes(conn.inputStream.bufferedReader().use { it.readText() })
                    } finally { conn.disconnect() }
                } catch (e: Exception) { null }
            }
        }
    }
}
