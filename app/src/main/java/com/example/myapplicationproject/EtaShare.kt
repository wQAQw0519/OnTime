package com.example.myapplicationproject

import android.content.Intent
import android.widget.LinearLayout
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.EtaAudience
import com.example.myapplicationproject.utils.EtaRules
import com.example.myapplicationproject.utils.EtaShareStore
import com.example.myapplicationproject.utils.TripNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 把預計抵達的時間告訴別人。首頁（快遲到時）和「出門」頁共用。
 * 訊息可以先改；按確認才會開啟系統分享，不會自動傳送，並記下已經告知的時間。
 */
object EtaShare {
    fun open(f: Fragment, audience: EtaAudience?, onShared: () -> Unit = {}) {
        val c = f.requireContext()
        if (audience == null) {
            val audiences = EtaAudience.values()
            Paper.choose(c, "要傳給誰？", audiences.map { it.label }) { which -> if (f.isAdded) open(f, audiences[which], onShared) }
            return
        }
        val app = c.applicationContext
        f.viewLifecycleOwner.lifecycleScope.launch {
            val now = System.currentTimeMillis()
            val loaded = withContext(Dispatchers.IO) { TripNow.load(app, now)?.let { it to EtaRules.currentEstimate(it.trip, it.logs, CheckInStore.load(app, now), now) } }
            if (!f.isAdded) return@launch
            if (loaded == null) { Toast.makeText(c, "還沒有行程，先到首頁點「算時間」", Toast.LENGTH_SHORT).show(); return@launch }
            val (trip, estimate) = loaded
            // 行程時段內用目前進度算；時段外（例如前一晚）用下一次行程的預估時間
            val eta = estimate?.etaMillis ?: trip.next.calcResult.estimatedArrivalAtDestination
            val etaText = DayWords.short(eta, now)
            val input = Paper.area(c, EtaRules.message(audience, etaText, estimate?.lateMinutes ?: 0, trip.place))
            val box = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                addView(Paper.text(c, "可以先改內容。按「選擇傳送 App」才會打開分享，不會自己傳出去。", 16f, R.color.wake_muted), Paper.lp(c))
                addView(input, Paper.lp(c, 12))
            }
            Paper.dialog(c, "傳給${audience.label}", box, "選擇傳送 App") {
                val send = Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_TEXT, input.text.toString()); type = "text/plain" }
                f.startActivity(Intent.createChooser(send, "選擇傳送方式（LINE、簡訊…）"))
                if (estimate != null) { EtaShareStore.markShared(app, estimate.deadlineMillis, estimate.etaMillis); onShared() }
            }
        }
    }
}
