package com.example.myapplicationproject.wake

import com.example.myapplicationproject.ui.Ask
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplicationproject.MainActivity
import com.example.myapplicationproject.ui.say
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 「（週一）07:00」中間插入不換行記號，字放大時整段一起換行，不會從括號中間斷開。 */
internal fun glue(text: String): String {
    val cut = text.indexOf('（')
    return if (cut < 0) text else text.substring(0, cut) + text.substring(cut).toCharArray().joinToString("\u2060")
}
/** zone：過去的鬧鐘照它響的時候那裡的時鐘寫，之後飛到別的地方看也一樣 */
internal fun stamp(time: Long, zone: TimeZone = TimeZone.getDefault()) = glue(SimpleDateFormat("M 月 d 日（EEE）HH:mm", Locale.TAIWAN).apply { timeZone = zone }.format(Date(time)))

/** 距離響鈴還有多久，給人看的說法。 */
internal fun left(time: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = ((time - now + 59_999) / 60_000).coerceAtLeast(0)
    return when {
        minutes <= 1 -> "馬上就響"
        minutes < 60 -> "還有 $minutes 分鐘"
        minutes < 24 * 60 -> "還有 ${minutes / 60} 小時 ${minutes % 60} 分"
        else -> "還有 ${minutes / 1440} 天 ${minutes % 1440 / 60} 小時"
    }
}

/** 「顏色辨識（中等），4 題」。混搭玩的不一定是題目，叫「個」 */
internal fun game(kind: WakeKind, level: WakeDifficulty, count: Int, questions: Int) =
    if (kind == WakeKind.QUIZ) "${kind.label}，$questions 題" else "${kind.label}（${level.label}）${if (kind == WakeKind.MEMORY) "" else if (kind == WakeKind.MIXED) "，$count 個" else "，$count 題"}"

/** 打開下一頁。instead：取代現在這一頁，返回時不會再回來 */
internal fun Fragment.open(f: Fragment, instead: Boolean = false) = (requireActivity() as MainActivity).openDetailFragment(f, instead)
/** 返回上一頁 */
internal fun Fragment.back() = (requireActivity() as MainActivity).goBack()
/** 做完了，直接回到分頁 */
internal fun Fragment.home() = (requireActivity() as MainActivity).closeDetailFragment()

internal fun Fragment.observe(vm: WakeViewModel, render: (WakeUiState) -> Unit) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.state.collect { render(it) } }
    }
}
internal fun showError(v: TextView, error: String?) { v.isVisible = error != null; v.text = error.orEmpty() }

/** 沒有精確鬧鐘權限時鬧鐘不會響，直接帶使用者去開。 */
internal fun Fragment.askExactAlarm() {
    val c = requireContext()
    if (Build.VERSION.SDK_INT < 31 || WakeScheduler.exact(c)) return
    Ask(c).setTitle("先開啟「鬧鐘和提醒」").say("沒有這個權限，鬧鐘不會響。")
        .setNegativeButton("稍後", null).setPositiveButton("去開啟") { _, _ ->
            runCatching { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}"))) }
        }.show()
}
