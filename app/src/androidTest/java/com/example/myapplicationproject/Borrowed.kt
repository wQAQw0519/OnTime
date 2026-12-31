package com.example.myapplicationproject

import android.content.Context
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.wake.Night
import com.example.myapplicationproject.wake.Note
import com.example.myapplicationproject.wake.Pack
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeStore

/** 朋友「小橙」替這個鬧鐘準備好、也抽中了的驚喜包。直接放進手機，不用連伺服器。先用 Borrowed(c, "surprise", "remote") 借 */
internal fun giftFor(c: Context, alarm: WakeAlarm, tone: String = "duck", kind: WakeKind = WakeKind.MATH, message: String = "", notes: List<Note> = emptyList(), drawnFor: String = alarm.id) {
    val pack = Pack("p", "u", "小橙", "小橙", tone, kind = kind, message = message)
    c.getSharedPreferences("remote", 0).edit().putString("friends", """[{"id":"u","name":"小橙","iAllow":true,"iBlock":false,"allowsMe":true}]""").commit()
    c.getSharedPreferences("surprise", 0).edit().putString("night", Surprises.encode(Night(alarm.firstAt, listOf(pack), closed = true, winner = pack.id, notes = notes, alarm = drawnFor))).commit()
}

/** 測試借用 App 裡真正的行程、鬧鐘和設定，測完放回原樣（連提醒也排回去），使用者的資料不會被換掉。 */
internal class Borrowed(private val c: Context, private vararg val prefs: String) {
    private val trips = DatabaseHelper(c).use { it.getTrips() }
    private val alarms = alarms()
    private val saved = (prefs.toList() + CheckInStore.PREFS_NAME).associateWith { HashMap(c.getSharedPreferences(it, 0).all) }

    init {
        TripScheduler.cancelTripReminders(c)
        clearTrips(); clearAlarms()
        saved.keys.forEach { c.getSharedPreferences(it, 0).edit().clear().commit() }
    }

    private fun clearTrips() = DatabaseHelper(c).use { it.writableDatabase.delete(DatabaseHelper.TABLE_TRIP, null, null) }

    /** 一個一個拿掉：空間滿了、只記在 App 裡的也要一起清 */
    private fun clearAlarms() = WakeStore(c).use { s -> s.list().forEach { s.forget(it.id) } }

    private fun alarms() = WakeStore(c).use { it.list() }
    /** 測試開始之後才設的鬧鐘。原本的先收起來，測完放回去 */
    fun mine(): List<WakeAlarm> = alarms()

    /** 行程表裡只放這一筆 */
    fun only(trip: Trip) { clearTrips(); DatabaseHelper(c).use { it.insertTrip(trip) } }

    fun giveBack() {
        TripScheduler.cancelTripReminders(c)
        mine().forEach { WakeScheduler.cancel(c, it.id) }
        clearTrips(); clearAlarms()
        WakeStore(c).use { s -> alarms.forEach { s.insert(it) } }
        DatabaseHelper(c).use { db -> trips.forEach { db.insertTrip(it) } }
        saved.forEach { (name, all) ->
            val e = c.getSharedPreferences(name, 0).edit().clear()
            all.forEach { (k, v) -> when (v) {
                is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is Long -> e.putLong(k, v); is Float -> e.putFloat(k, v); is String -> e.putString(k, v)
                is Set<*> -> e.putStringSet(k, v.map { it.toString() }.toSet())
            } }
            e.commit()
        }
        TripScheduler.rescheduleCurrentTrip(c)
    }
}
