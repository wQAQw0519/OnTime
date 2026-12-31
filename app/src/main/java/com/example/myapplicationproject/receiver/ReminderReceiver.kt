package com.example.myapplicationproject.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.myapplicationproject.DepartureActivity
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.notice
import com.example.myapplicationproject.utils.openApp
import com.example.myapplicationproject.utils.ReminderManager
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.utils.onLockScreen
import java.util.concurrent.Executors

/**
 * 【靜態註冊】ReminderReceiver（在 AndroidManifest.xml 註冊）
 * 接收 AlarmManager 到時間發出的行程提醒：
 * - 1001 前一晚 21:00 必帶物品提醒 → 一般通知
 * - 1002 出門提醒、1003 延後 5 分鐘、1998 測試 → 全螢幕「現在起身」畫面（DepartureActivity）
 * 正式提醒響完後自動排下一次；延後與測試提醒不重排。（期末報告用）
 */
class ReminderReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "ontime_alerts"
        const val DEPARTURE_CHANNEL_ID = "departure_channel"
        const val DEPARTURE_NOTIFICATION_ID = 3002
        /** 「該出門了」的組長，平常看不見。沒有它，手機用到一半時 Android 16 過 3 秒就把橫幅收走（見 utils/Notices.kt） */
        private const val DEPARTURE_LEADER = 3003
        private const val SWIPED = "ontime.DEPARTURE_SWIPED"

        /** 「該出門了」和它的組長要一起收，只收一則的話會冒出另一則 */
        fun clearDeparture(context: Context) = context.getSystemService(NotificationManager::class.java).run {
            cancel(DEPARTURE_NOTIFICATION_ID); cancel(DEPARTURE_LEADER)
        }

        /** 手機鎖著時，通知和整頁的提醒都用這句代替要去的地方 */
        const val HIDDEN_PLACE = "解鎖後看得到要去哪裡"

        /** 建立通知頻道；MainActivity 啟動時與收到提醒時都會呼叫，重複建立不會出錯。 */
        fun createNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "準時出門提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "前一晚必帶物品提醒"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 250, 250, 250)
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(DEPARTURE_CHANNEL_ID, "現在起身（出門提醒）", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "出門時間到時的全螢幕提醒，使用鬧鐘鈴聲"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 250, 500)
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                }
            )
        }
    }

    private val executor = Executors.newSingleThreadExecutor()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == SWIPED) { clearDeparture(context); return }
        val title = intent.getStringExtra("EXTRA_TITLE") ?: "OnTime 提醒"
        // 有些手機設成鎖定時也顯示全部內容：鎖著時發的就不寫要去哪裡
        val message = (if (onLockScreen(context)) intent.getStringExtra("EXTRA_LOCKED") else null) ?: intent.getStringExtra("EXTRA_MESSAGE") ?: "點開看看接下來要去哪裡"
        val tripId = intent.getStringExtra("EXTRA_TRIP_ID") ?: ""
        val requestCode = intent.getIntExtra("EXTRA_REQUEST_CODE", 0)
        val isSnooze = intent.getBooleanExtra("EXTRA_IS_SNOOZE", false)
        val isTest = intent.getBooleanExtra("EXTRA_IS_TEST", false)
        if (!isTest) ReminderManager.rang(context, requestCode)

        createNotificationChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)

        val isDeparture = isSnooze || requestCode in setOf(
            TripScheduler.REQUEST_CODE_DEPARTURE,
            TripScheduler.REQUEST_CODE_SNOOZE,
            TripScheduler.REQUEST_CODE_TEST_DEPARTURE
        )

        if (isDeparture) {
            // 提早出門、已經打卡了（自己按的、定位記的都算）就不用再催
            if (isTest || !CheckInStore.load(context).gone) showDeparture(context, manager, title, message, tripId, isSnooze, isTest)
        } else {
            val notificationId = if (tripId.isNotEmpty()) tripId.hashCode() else System.currentTimeMillis().toInt()
            val builder = words(context, CHANNEL_ID, notificationId, title, message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVibrate(longArrayOf(0, 250, 250, 250))
                .setContentIntent(PendingIntent.getActivity(context, requestCode, openApp(context), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
            manager.notify(notificationId, builder.build())
        }

        // 正式提醒響完後排下一次；延後與測試提醒不重排，避免打亂排程
        if (!isTest && !isSnooze) {
            val pendingResult = goAsync()
            executor.execute {
                try {
                    TripScheduler.rescheduleCurrentTrip(context)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    /** 手機設成鎖定時隱藏內容的，鎖定畫面上只看得到標題和 [HIDDEN_PLACE] */
    private fun words(context: Context, channel: String, id: Int, title: String, text: String): NotificationCompat.Builder {
        fun of(text: String) = notice(context, channel, id).setContentTitle(title).setContentText(text)
        return of(text).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(of(HIDDEN_PLACE).build())
    }

    private fun showDeparture(
        context: Context,
        manager: NotificationManager,
        title: String,
        message: String,
        tripId: String,
        isSnooze: Boolean,
        isTest: Boolean
    ) {
        val screen = Intent(context, DepartureActivity::class.java).apply {
            putExtra(DepartureActivity.EXTRA_TRIP_ID, tripId)
            putExtra(DepartureActivity.EXTRA_IS_SNOOZE, isSnooze)
            putExtra(DepartureActivity.EXTRA_IS_TEST, isTest)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, TripScheduler.REQUEST_CODE_DEPARTURE, screen,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Android 14 以上可能被系統收回全螢幕權限；沒有權限時改發一般高優先通知，點擊一樣開起身畫面
        val canFullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            manager.canUseFullScreenIntent()

        val swiped = PendingIntent.getBroadcast(context, DEPARTURE_NOTIFICATION_ID, Intent(context, ReminderReceiver::class.java).setAction(SWIPED),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // 組長寫一樣的字：萬一有的手機把它也畫出來，看到的還是對的
        fun card() = words(context, DEPARTURE_CHANNEL_ID, DEPARTURE_NOTIFICATION_ID, title, message)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setContentIntent(pending)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
        manager.notify(DEPARTURE_LEADER, card().setGroupSummary(true).build())
        val builder = card().setDeleteIntent(swiped)
        if (canFullScreen) builder.setFullScreenIntent(pending, true)
        manager.notify(DEPARTURE_NOTIFICATION_ID, builder.build())
    }
}
