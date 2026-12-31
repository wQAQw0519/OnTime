package com.example.myapplicationproject.utils

import android.app.Notification
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.myapplicationproject.MainActivity
import com.example.myapplicationproject.R
import com.example.myapplicationproject.remote.Remote

/**
 * OnTime 的每一則通知都從這裡開始寫，而且自己一組（group 用它自己的號碼；朋友的消息共用 [FRIENDS]）。
 * Android 16 會把同一個 App 沒有分組的通知自動收成一組，收進去的不出聲、不震動，也不准跳出整頁：
 * 前一晚的通知還留在通知欄，早上的「該出門了」就會安安靜靜，鬧鐘響了螢幕也不會亮。
 */
internal fun notice(c: Context, channel: String, group: Int): NotificationCompat.Builder =
    NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_wake).setGroup("ontime-$group")

/**
 * 從通知（和系統的鬧鐘圖示）打開 OnTime。不管 App 停在哪裡，都回到同一個 OnTime。
 * 少了後面兩個旗標，之前從 App 打開、沒按返回的手機設定頁會擋在上面：點了通知只看到設定頁，或在上面疊出第二個 OnTime。
 */
internal fun openApp(c: Context): Intent = Intent(c, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

/** 朋友的消息都放在同一疊：這一疊的號碼，也是最上面那一則（組長）的 */
internal const val FRIENDS = 4100

/**
 * 一疊最上面的那一則（組長），照最新的那一則寫。平常看不見；好幾則收成一疊時，直接點那一疊，打開的就是它。
 * 沒有組長的話 Android 16 會自己放一個，點了只到首頁：朋友貪睡時只有幾分鐘可以留言，不能還要自己找是哪一位。
 * 點了不會自己消失：組長一消失，系統會把整疊一起收掉，別位朋友的消息就來不及看。點的那一則由 [Remote.forget] 收。
 */
internal fun leader(c: Context, newest: Notification): Notification = NotificationCompat.Builder(c, newest)
    .setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setAutoCancel(false).build()

/**
 * 鬧鐘正在響的那一則。自己一組還不夠：發出來 3 秒後系統會再收一次，手機用到一半時橫幅就不見了，只剩聲音。
 * 有底色的前景服務通知不會被收，所以加上底色。
 */
internal fun ringNotice(c: Context, channel: String, group: Int): NotificationCompat.Builder =
    notice(c, channel, group).setColorized(true).setColor(ContextCompat.getColor(c, R.color.wake_ink))
