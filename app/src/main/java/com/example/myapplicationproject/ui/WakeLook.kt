package com.example.myapplicationproject.ui

import com.example.myapplicationproject.R
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeKind

/** 每一種鈴聲、小遊戲配哪張圖標。設鬧鐘、拆禮物、鬧鐘詳細頁共用。 */
object WakeLook {
    fun tone(id: String) = when (id) {
        "morning" -> R.drawable.ico_note; "duck" -> R.drawable.ico_duck; "slide" -> R.drawable.ico_slide; "frog" -> R.drawable.ico_frog; "ufo" -> R.drawable.ico_ufo
        "energy" -> R.drawable.ico_bolt; "classic" -> R.drawable.ico_alarm; "gentle" -> R.drawable.ico_cloud; "funny" -> R.drawable.ico_spark; "electronic" -> R.drawable.ico_wave
        "system" -> R.drawable.ico_bell; WakeAudio.MY_MUSIC -> R.drawable.ico_song; else -> R.drawable.ico_mic
    }

    fun kind(kind: WakeKind) = when (kind) {
        WakeKind.MATH -> R.drawable.ico_math; WakeKind.MEMORY -> R.drawable.ico_cards; WakeKind.COLOR -> R.drawable.ico_colors
        WakeKind.MIXED -> R.drawable.ico_dice; WakeKind.QUIZ -> R.drawable.ico_pencil
    }
}
