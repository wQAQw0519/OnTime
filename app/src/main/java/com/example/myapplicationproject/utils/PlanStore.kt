package com.example.myapplicationproject.utils

import android.content.Context
import com.example.myapplicationproject.wake.WakeTime
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

/** 一套「出門流程」：怎麼去、出門前做什麼、賴床多久。 */
data class Routine(
    val destination: String = "",
    val legs: List<Leg> = emptyList(),
    val prep: List<PrepItem> = emptyList(),
    val snoozeMins: Int = 0,
    val walk: WalkSpeed = WalkSpeed.SLOW,
    /** 幾點要到（一天中的第幾分鐘）；-1＝舊版存的，沒有記 */
    val arrive: Int = -1,
    /** 自己改過的塞車、停車、等車（名稱 → 分鐘）；沒改過就是空的，照估的 */
    val fixed: Map<String, Int> = emptyMap()
)

/** 只存在手機裡。last＝上次用的內容；named＝常用流程（上課日、約會…）。 */
class PlanStore(context: Context, name: String = "plan_prefs") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    var last: Routine
        get() = prefs.getString("last", null)?.let { decode(JSONObject(it)) } ?: Routine()
        set(value) { prefs.edit().putString("last", encode(value).toString()).apply() }

    /** 在「我的習慣」或第一次見面時改的內容。不動已經設好的鬧鐘，下次打開「算時間」先幫忙填好；確認過一次就清掉，之後看 [last]。 */
    var next: Routine?
        get() = prefs.getString("next", null)?.let { decode(JSONObject(it)) }
        set(value) { prefs.edit().apply { if (value == null) remove("next") else putString("next", encode(value).toString()) }.apply() }

    /** 「算時間」一打開要先填好的內容 */
    val start: Routine get() = next ?: last

    /** 改平常的習慣。換了交通工具，之前自己改的塞車、停車、等車就不算了，重新估 */
    fun habit(change: (Routine) -> Routine) {
        val was = start
        fun ways(r: Routine) = r.legs.map { it.mode }
        next = change(was).let { if (ways(it) == ways(was)) it else it.copy(fixed = emptyMap()) }
    }

    /** 上次每種交通工具、每件事花幾分鐘，下次當預設值。 */
    fun remembered(key: String, fallback: Int) = prefs.getInt("m_$key", fallback)
    fun remember(key: String, mins: Int) { prefs.edit().putInt("m_$key", mins).apply() }

    /** 上次由這個畫面設的鬧鐘，重新確認時先取消，避免同一天響兩次。 */
    var alarmId: String
        get() = prefs.getString("alarm", "").orEmpty()
        set(value) { prefs.edit().putString("alarm", value).apply() }

    /** 這個鬧鐘是照幾點要到、自己改早改晚幾分鐘算出來的；睡前重算時要用。存的是當地鐘面，換了時區還是當地的那個時間 */
    var arriveAt: Long
        get() = WakeTime.instant(prefs.getString("arriveWall", "").orEmpty(), TimeZone.getDefault()) ?: prefs.getLong("arriveAt", 0)
        set(value) { prefs.edit().putLong("arriveAt", value).putString("arriveWall", if (value > 0) WakeTime.wall(value, TimeZone.getDefault()) else "").apply() }
    /** 舊版只記了那個時刻。更新後第一次打開就補記當地鐘面，之後換時區才不會跑掉 */
    init { if (prefs.contains("arriveAt") && !prefs.contains("arriveWall")) arriveAt = prefs.getLong("arriveAt", 0) }
    /** 每週固定去哪幾天（bit0＝週日）；0＝只去那一次 */
    var days: Int
        get() = prefs.getInt("days", 0)
        set(value) { prefs.edit().putInt("days", value).apply() }
    var adjust: Int
        get() = prefs.getInt("adjust", 0)
        set(value) { prefs.edit().putInt("adjust", value).apply() }
    /** 這次算的時候有沒有開「下雨天多抓」，多抓幾分鐘（0＝沒開）；睡前重算要用同一個數字 */
    var rainMins: Int
        get() = prefs.getInt("rain", 0)
        set(value) { prefs.edit().putInt("rain", value).apply() }
    /** 舊版存錯的行程修過一次就記下來（見 [PlanSync.repairTrip]） */
    var tripFixed: Boolean
        get() = prefs.getBoolean("tripSplit", false)
        set(value) { prefs.edit().putBoolean("tripSplit", value).apply() }
    /** 「幫我查路上要多久」會把住處和目的地的座標傳到外面，答應過才可以；「設定」裡可以收回 */
    var routeOk: Boolean
        get() = prefs.getBoolean("route_ok", false)
        set(value) { prefs.edit().putBoolean("route_ok", value).apply() }
    /** 這個牌子的手機會自己關掉 App（[com.example.myapplicationproject.wake.WakeRules.phoneCare]），使用者去看過那一項設定了 */
    var careSeen: Boolean
        get() = prefs.getBoolean("care_seen", false)
        set(value) { prefs.edit().putBoolean("care_seen", value).apply() }

    /** 每個地點各記自己的位置（見 [PlaceBook]）；還沒選過位置就是 null */
    fun place(name: String): Pair<Double, Double>? = PlaceBook.get(prefs.getString("places", "").orEmpty(), name)
    fun setPlace(name: String, lat: Double, lng: Double) {
        prefs.edit().putString("places", PlaceBook.put(prefs.getString("places", "").orEmpty(), name, lat, lng)).apply()
    }

    fun forgetPlaces() { prefs.edit().remove("places").apply() }

    fun named(): Map<String, Routine> {
        val array = JSONArray(prefs.getString("named", "[]"))
        return (0 until array.length()).associate { i -> array.getJSONObject(i).let { it.getString("name") to decode(it) } }
    }

    fun saveNamed(name: String, routine: Routine?) {
        val all = LinkedHashMap(named())
        if (routine == null) all.remove(name) else all[name] = routine
        val array = JSONArray()
        all.forEach { (n, r) -> array.put(encode(r).put("name", n)) }
        prefs.edit().putString("named", array.toString()).apply()
    }

    private fun encode(r: Routine) = JSONObject()
        .put("destination", r.destination)
        .put("legs", JSONArray(r.legs.map { JSONObject().put("mode", it.mode.name).put("mins", it.mins).put("looked", it.looked) }))
        .put("prep", JSONArray(r.prep.map { JSONObject().put("name", it.name).put("mins", it.mins) }))
        .put("snooze", r.snoozeMins)
        .put("walk", r.walk.name)
        .put("arrive", r.arrive)
        .put("fixed", JSONObject(r.fixed))

    private fun decode(o: JSONObject): Routine {
        fun list(key: String) = o.optJSONArray(key).let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it) } }
        return Routine(
            destination = o.optString("destination"),
            // 舊版把查到的分鐘數另外記（looked_機車），沒有跟著那段路：分鐘數一樣就算是查到的
            legs = list("legs").mapNotNull { j -> Mode.entries.firstOrNull { it.name == j.optString("mode") }?.let { m ->
                j.optInt("mins").let { Leg(m, it, if (j.has("looked")) j.getBoolean("looked") else it == prefs.getInt("looked_${m.name}", 0)) } } },
            prep = list("prep").map { PrepItem(it.optString("name"), it.optInt("mins")) },
            snoozeMins = o.optInt("snooze"),
            walk = WalkSpeed.entries.firstOrNull { it.name == o.optString("walk") } ?: WalkSpeed.SLOW,
            arrive = o.optInt("arrive", -1),
            fixed = o.optJSONObject("fixed")?.let { f -> f.keys().asSequence().associateWith { f.optInt(it) } }.orEmpty()
        )
    }
}
