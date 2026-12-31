package com.example.myapplicationproject.utils

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import java.util.Calendar

/** 什麼時候用深色畫面。內建桌布和插畫都有白天、夜晚兩套，跟著一起換。 */
object DayNight {
    /** 晚上 8 點半到清晨 5 點，整個 App 改用深色，眼睛比較不刺 */
    fun isNight(minute: Int) = minute >= 20 * 60 + 30 || minute < 5 * 60

    fun minuteNow(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /**
     * 決定整個 App 用深色還是淺色畫面；要在畫面建立前呼叫。回傳值：模式有沒有變。
     * 夜裡自動轉深色；用自己的照片時，文字顏色（深色字＝淺色畫面）照「換桌布」裡選的或照片的明暗。
     */
    fun apply(context: Context): Boolean {
        val w = WallpaperStore(context)
        val want = when (WallpaperLook.night(w.effective() == WallpaperStore.Source.PHOTO, w.text, w.mean, isNight(minuteNow()))) {
            WallpaperLook.Night.YES -> AppCompatDelegate.MODE_NIGHT_YES
            WallpaperLook.Night.NO -> AppCompatDelegate.MODE_NIGHT_NO
            WallpaperLook.Night.FOLLOW -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() == want) return false
        AppCompatDelegate.setDefaultNightMode(want); return true
    }
}
