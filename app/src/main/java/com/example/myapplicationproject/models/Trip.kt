package com.example.myapplicationproject.models

/**
 * 準時出門助手 - 行程資料模型
 */
const val ALL_DAYS = 0b1111111

/** 這個行程多久去一次：每週固定那幾天、只去這一次、已經不用了（紀錄留著，但不再提醒）。順序就是資料庫存的 0、1、2 */
enum class TripRepeat { WEEKLY, ONCE, OFF }

/**
 * 行程
 */
data class Trip(
    val id: String = "",
    val title: String = "", // 例如：早八資管課、送小宇上學+上班
    val destinationName: String = "嘉義大學蘭潭校區", // 目的地名稱 (例：嘉義大學蘭潭校區)
    val destinationAddress: String = "嘉義市東區學府路300號",
    val latitude: Double = 23.4697,
    val longitude: Double = 120.4855,
    val arrivalDeadline: Long = 0L, // 抵達期限 (epoch millis, 例如 08:00)
    val transportMode: String = "機車", // 機車, 大眾運輸, 步行, 汽車, 腳踏車
    val prepMins: Int = 20, // 準備時間
    val travelMins: Int = 8, // 出門到停好車、下車（含塞車、停車、等車）
    val lastMileMins: Int = 10, // 停好車、下車後走到門口要多久；停車和等車算在 travelMins
    val bufferMins: Int = 5, // 緩衝時間
    val rainBufferMins: Int = 10, // 雨天額外加算時間
    val isRainyDay: Boolean = false,
    val mustBringItems: String = "安全帽,鑰匙,學生證", // 必帶清單 (最多3項，逗號分隔)
    val remindEveningBefore: Boolean = true, // 前一晚提醒
    val remindStartPrep: Boolean = true, // 開始準備提醒
    val remindDeparture: Boolean = true, // 最晚出門提醒
    val isMultiStop: Boolean = false, // 是否為多站行程 (例：住處->幼兒園->公司)
    val stopsSummary: String = "", // 多站說明
    val createdAt: Long = System.currentTimeMillis(), // 這一趟是什麼時候算好的；之前的「到了」不算這一趟的
    val weekdays: Int = ALL_DAYS, // 每週哪幾天：bit0=週日 … bit6=週六（只有 repeat 是 WEEKLY 才看）
    /** 幾點要到，寫成當地鐘面的時間（yyyy-MM-ddTHH:mm），換了時區還是當地的這個時間。空字串＝舊資料，只有 arrivalDeadline */
    val wall: String = "",
    val repeat: TripRepeat = TripRepeat.WEEKLY
)

/**
 * 實際耗時紀錄資料模型 (4階段時間戳記)
 */
data class TripLog(
    val id: String = "",
    val tripId: String = "",
    val tripTitle: String = "",
    val dateText: String = "",
    val startPrepTime: Long? = null, // 1. 開始準備時間
    val leftHomeTime: Long? = null, // 2. 已出門時間
    val parkedTime: Long? = null, // 3. 已停車/下車時間
    val arrivedTime: Long? = null, // 4. 已到達實際目的地時間
    val actualPrepMins: Int = 0, // 實際準備耗時
    val actualTravelMins: Int = 0, // 實際交通耗時
    val actualLastMileMins: Int = 0, // 實際最後一段耗時
    val actualTotalMins: Int = 0, // 實際總耗時
    val isComplete: Boolean = false,
    val leftHomeAuto: Boolean = false, // 出門時間由定位圍欄自動記錄 (M3)
    val parkedAuto: Boolean = false, // 抵達目的地附近時間由定位圍欄自動記錄 (M3)
    val transportMode: String = "" // 那一次怎麼去，寫法和 Trip.transportMode 一樣；空字串＝很舊的紀錄，沒有記
)
