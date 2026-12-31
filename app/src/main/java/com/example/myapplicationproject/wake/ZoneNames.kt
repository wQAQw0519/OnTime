package com.example.myapplicationproject.wake

import android.icu.text.TimeZoneNames
import android.icu.util.ULocale
import java.util.Locale

/** 把時區代號（例如 Asia/Tokyo）換成看得懂的地名「日本・東京」。 */
object ZoneNames {
    private val taiwan = ULocale("zh_Hant_TW")

    fun label(id: String): String {
        val canonical = runCatching { android.icu.util.TimeZone.getCanonicalID(id) }.getOrNull() ?: id
        val region = runCatching { android.icu.util.TimeZone.getRegion(canonical) }.getOrNull().orEmpty()
        val country = if (region.length == 2) Locale("", region).getDisplayCountry(Locale.TAIWAN) else ""
        val city = runCatching { TimeZoneNames.getInstance(taiwan).getExemplarLocationName(canonical) }.getOrNull().orEmpty()
        return when {
            country.isNotEmpty() && city.isNotEmpty() && city != country -> "$country・$city"
            country.isNotEmpty() -> country
            city.isNotEmpty() -> city
            // GMT、UTC 這類沒有地點的時區：寫出與世界標準時間的差距
            else -> offset(java.util.TimeZone.getTimeZone(id).rawOffset)
        }
    }

    fun offset(millis: Int): String {
        val minutes = millis / 60_000
        if (minutes == 0) return "世界標準時間"
        val sign = if (minutes > 0) "+" else "−"
        val abs = kotlin.math.abs(minutes)
        return "世界標準時間 $sign${abs / 60}" + if (abs % 60 != 0) ":%02d".format(abs % 60) else ""
    }
}
