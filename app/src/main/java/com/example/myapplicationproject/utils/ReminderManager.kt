package com.example.myapplicationproject.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.myapplicationproject.receiver.ReminderReceiver
import org.json.JSONObject

object ReminderManager {
    /** 排好、還沒響的提醒。手機一關機系統就忘了，自己記一份，開機後才知道漏了哪個 */
    private fun booked(context: Context) = context.getSharedPreferences("booked_reminders", Context.MODE_PRIVATE)

    fun scheduleReminder(
        context: Context,
        tripId: String,
        title: String,
        message: String,
        triggerTime: Long,
        requestCode: Int,
        isSnooze: Boolean = false,
        isTest: Boolean = false,
        locked: String = message
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = intent(context, tripId, title, message, locked, requestCode, isSnooze, isTest)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            flags
        )

        setExactOrFallbackAlarm(alarmManager, triggerTime, pendingIntent)
        if (!isTest) booked(context).edit().putString("$requestCode", JSONObject().put("at", triggerTime).put("trip", tripId).put("title", title)
            .put("message", message).put("locked", locked).put("snooze", isSnooze).toString()).apply()
    }

    /** 這個提醒響過了 */
    fun rang(context: Context, requestCode: Int) { booked(context).edit().remove("$requestCode").apply() }

    /** 剛開機、或剛更新 App：該響的時候手機沒開的，還有用就現在補；按過「5 分鐘後再提醒」、還沒到的排回去。其他的由 [TripScheduler] 重排 */
    fun catchUp(context: Context, now: Long) = booked(context).all.forEach { (code, words) ->
        val r = runCatching { JSONObject(words as String) }.getOrNull() ?: return@forEach
        val requestCode = code.toInt()
        val at = r.getLong("at"); val snooze = r.getBoolean("snooze")
        fun words(key: String) = r.getString(key)
        if (at > now) {
            if (snooze) scheduleReminder(context, words("trip"), words("title"), words("message"), at, requestCode, isSnooze = true, locked = words("locked"))
        } else {
            rang(context, requestCode)
            val kind = if (requestCode == TripScheduler.REQUEST_CODE_EVENING) TripReminders.Kind.EVENING else TripReminders.Kind.DEPARTURE
            if (TripReminders.stillUseful(kind, at, now)) context.sendBroadcast(intent(context, words("trip"), words("title"), words("message"), words("locked"), requestCode, snooze, isTest = false))
        }
    }

    private fun intent(context: Context, tripId: String, title: String, message: String, locked: String, requestCode: Int, isSnooze: Boolean, isTest: Boolean) =
        Intent(context, ReminderReceiver::class.java).apply {
            putExtra("EXTRA_TRIP_ID", tripId)
            putExtra("EXTRA_TITLE", title)
            putExtra("EXTRA_MESSAGE", message)
            putExtra("EXTRA_LOCKED", locked)
            // 讓 ReminderReceiver 分辨這是前一晚、出門、延後還是測試提醒
            putExtra("EXTRA_REQUEST_CODE", requestCode)
            putExtra("EXTRA_IS_SNOOZE", isSnooze)
            putExtra("EXTRA_IS_TEST", isTest)
        }

    fun cancelReminder(context: Context, requestCode: Int) {
        rang(context, requestCode)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun setExactOrFallbackAlarm(
        alarmManager: AlarmManager,
        triggerTime: Long,
        pendingIntent: PendingIntent
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            }
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
        }
    }
}
