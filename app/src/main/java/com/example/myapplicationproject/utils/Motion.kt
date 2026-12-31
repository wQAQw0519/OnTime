package com.example.myapplicationproject.utils

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings

object Motion {
    /** 系統有沒有開動畫。Android 8 以前沒有直接問的方法，改讀設定值。 */
    fun on(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled()
        else Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
}
