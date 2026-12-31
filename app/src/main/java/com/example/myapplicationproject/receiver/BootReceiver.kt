package com.example.myapplicationproject.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.myapplicationproject.utils.TripScheduler
import java.util.concurrent.Executors

/** 手機重新開機後，把出門提醒排回去；關機時錯過、現在還有用的先補（鬧鐘由 WakeReceiver 處理）。 */
class BootReceiver : BroadcastReceiver() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val pendingResult = goAsync()
            executor.execute {
                try {
                    TripScheduler.afterBoot(context)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
