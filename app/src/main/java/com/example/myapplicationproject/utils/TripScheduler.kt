package com.example.myapplicationproject.utils

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip

/** 把 [TripReminders] 算好的提醒排進系統。要排哪幾個、寫什麼，都由那邊決定。 */
object TripScheduler {

    const val REQUEST_CODE_EVENING = 1001
    const val REQUEST_CODE_DEPARTURE = 1002
    const val REQUEST_CODE_SNOOZE = 1003          // 出門提醒延後 5 分鐘（每次只能一次）
    const val REQUEST_CODE_TEST_DEPARTURE = 1998  // 設定頁「測試現在起身畫面」
    const val REQUEST_CODE_TEST = 1999

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    /**
     * 讀出目前行程並重新排程提醒。開啟 App、開機、改時間／時區、鬧鐘權限開啟時呼叫。
     * 會存取資料庫，請在背景執行緒呼叫。
     */
    fun rescheduleCurrentTrip(context: Context) {
        val trip = DatabaseHelper(context).use { it.getTrips().firstOrNull() } ?: return
        scheduleTripReminders(context, trip)
    }

    /** 開機、更新 App 後呼叫：先補錯過的，再照行程重排。開機時有兩個接收器會叫，一次只讓一個進來，才不會補兩次 */
    @Synchronized fun afterBoot(context: Context) {
        runCatching { ReminderManager.catchUp(context, System.currentTimeMillis()) }
        rescheduleCurrentTrip(context)
    }

    fun scheduleTripReminders(context: Context, trip: Trip) {
        val logs = DatabaseHelper(context).use { it.getTripLogsByTripId(trip.id) }
        // 只換掉這兩個。使用者剛按的「5 分鐘後再提醒」不能因為重新打開 App 就不見
        ReminderManager.cancelReminder(context, REQUEST_CODE_EVENING)
        ReminderManager.cancelReminder(context, REQUEST_CODE_DEPARTURE)
        TripReminders.wanted(trip, logs, System.currentTimeMillis()).forEach { r ->
            ReminderManager.scheduleReminder(context, trip.id, r.title, r.text, r.at,
                if (r.kind == TripReminders.Kind.EVENING) REQUEST_CODE_EVENING else REQUEST_CODE_DEPARTURE, locked = r.locked)
        }
    }

    /** 行程換了一個、或不用了：三個都停 */
    fun cancelTripReminders(context: Context) {
        ReminderManager.cancelReminder(context, REQUEST_CODE_EVENING)
        ReminderManager.cancelReminder(context, REQUEST_CODE_DEPARTURE)
        ReminderManager.cancelReminder(context, REQUEST_CODE_SNOOZE)
    }
}
