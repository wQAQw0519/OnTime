package com.example.myapplicationproject.utils

import com.example.myapplicationproject.models.TripLog

/** 把一次出門打卡寫成看得懂的話 */
object Review {
    /** 每一段花了幾分鐘。有打卡的最少記 1 分鐘，所以 0 就是沒記到，不寫。定位記的是「到了附近」，那時候可能還沒停好車 */
    fun parts(log: TripLog, unit: String = "分鐘"): List<String> =
        listOf("準備" to log.actualPrepMins, "路上" to log.actualTravelMins, (if (log.parkedAuto) "到附近之後" else "下車後走路") to log.actualLastMileMins)
            .filter { it.second > 0 }.map { "${it.first} ${it.second} $unit" }

    /** 哪些時間是定位自動記的；都是自己按的就是空的 */
    fun auto(log: TripLog): String =
        listOfNotNull(if (log.leftHomeAuto) "出門" else null, if (log.parkedAuto) "到附近" else null).let { if (it.isEmpty()) "" else it.joinToString("、") + "的時間由定位自動記錄" }

    /** 漏算回顧：實際比預估多花最多時間的是哪一段。 */
    fun missed(prepEstimate: Int, travelEstimate: Int, lastMileEstimate: Int, log: TripLog): String {
        if (!log.isComplete) return "這次打卡不完整，無法比較。"
        val gaps = listOf(
            "準備" to log.actualPrepMins - prepEstimate,
            "路上" to log.actualTravelMins - travelEstimate,
            "下車後走路" to log.actualLastMileMins - lastMileEstimate
        ).filter { it.second > 0 }.sortedByDescending { it.second }
        if (gaps.isEmpty()) return "每一段都在預估內。"
        return "比預估多花：" + gaps.joinToString("、") { "${it.first} ${it.second} 分鐘" }
    }
}
