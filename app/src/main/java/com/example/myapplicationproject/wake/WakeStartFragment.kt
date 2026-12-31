package com.example.myapplicationproject.wake

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.example.myapplicationproject.R
import com.example.myapplicationproject.RingCheckFragment
import com.example.myapplicationproject.StatsFragment
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.DayWords
import java.util.TimeZone

/** 「叫起床」：先選叫自己或叫朋友，下面列出接下來會響的鬧鐘 */
class WakeStartFragment : Fragment(R.layout.fragment_wake_start) {
    private val vm: WakeViewModel by viewModels()

    override fun onViewCreated(v: View, s: Bundle?) {
        v.findViewById<View>(R.id.wakeStartBack).setOnClickListener { back() }
        v.findViewById<View>(R.id.wakeCreateSelf).setOnClickListener { Paper.bounce(it); open(WakeEditorFragment.newInstance()) }
        v.findViewById<View>(R.id.wakeCreateFriend).setOnClickListener { Paper.bounce(it); giftForFriends() }
        v.findViewById<View>(R.id.wakePermissionNote).setOnClickListener { open(RingCheckFragment()) }
        v.findViewById<View>(R.id.wakeHistory).setOnClickListener { open(WakeHistoryFragment()) }
        Paper.stackIfBig(v.findViewById(R.id.wakeWho), 10)
        observe(vm) { state -> showError(v.findViewById(R.id.wakeError), state.error); render(v, state) }
    }

    override fun onResume() {
        super.onResume()
        // 鬧鐘權限剛開好的話，把還沒排進系統的鬧鐘補排
        vm.restore { vm.load() }
        val problem = RingCheckFragment.blocked(requireContext())
        view?.findViewById<TextView>(R.id.wakePermissionNote)?.apply { isVisible = problem.isNotEmpty(); text = "${problem}點這裡去改 ›" }
    }

    private fun render(v: View, state: WakeUiState) {
        val c = requireContext()
        val now = System.currentTimeMillis()
        val mine = state.alarms.filter { it.receiver == WakeStore.SELF && it.status !in WakeRules.terminals }.sortedBy { it.triggerAt }
        // 朋友準備的驚喜：只說有幾位、抽中誰，不說內容。勿擾時段裡的鬧鐘講清楚這次不會用
        val peek = runCatching { Surprises.preview(c, state.alarms) }.getOrNull()
        val aim = runCatching { Surprises.target(c, state.alarms, now) }.getOrNull()
        val hush = aim != null && peek != null && peek.winnerIndex < 0 && Surprises.isQuiet(c, aim.firstAt) && Remote.connected(c) && Remote.friends(c).any { it.iAllow && !it.iBlock }
        v.findViewById<TextView>(R.id.wakeSurprise).apply {
            text = when {
                hush -> "這個時間在你的勿擾時段，朋友的驚喜包這次不會用"
                peek == null || peek.nicks.isEmpty() -> ""
                peek.winnerIndex >= 0 -> "今日鬧鐘主人：${peek.winnerNick}"
                peek.nicks.size == 1 -> "有一個驚喜包等你"
                else -> "${peek.nicks.size} 位朋友準備了驚喜包，睡前按「我要睡了」來轉轉盤"
            }
            isVisible = text.isNotEmpty()
        }
        v.findViewById<View>(R.id.wakeListEmpty).isVisible = mine.isEmpty()
        val list = v.findViewById<LinearLayout>(R.id.wakeList)
        list.removeAllViews()
        mine.forEachIndexed { i, a -> list.addView(alarmRow(a, now), Paper.lp(c, if (i == 0) 8 else 10)) }
    }

    /** 大大的時間、哪一天、名稱 */
    private fun alarmRow(a: WakeAlarm, now: Long): View {
        val c = requireContext()
        val day = if (a.status == WakeStatus.RINGING) "正在響" else DayWords.whenIs(a.triggerAt, now)
        val detail = Paper.words(listOfNotNull(if (a.snoozed > 0 && a.status != WakeStatus.RINGING) "貪睡中" else null, a.name.takeIf { it.isNotBlank() }, a.kind.label, if (a.repeat == WakeRepeat.NONE) null else a.repeat.label,
            if (a.sender == WakeStore.SELF) null else "來自 ${WakeStore.name(a.sender)}", if (a.status == WakeStatus.ACCEPTED) "還沒排進系統，先開「鬧鐘和提醒」" else null))
        // 小手機或字放很大時，時間接在日期後面，名稱才不會擠成幾個字一行
        val tight = Paper.tight(c)
        val row = Paper.row(c, R.drawable.ico_alarm, if (tight) "$day ${DayWords.clock(a.triggerAt)}" else day, detail) { open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF)) }
        row.contentDescription = Paper.spoken("$day ${DayWords.clock(a.triggerAt)}，$detail")
        if (!tight) row.addView(Paper.text(c, Nine.fix(DayWords.clock(a.triggerAt)), 28f), 2, LinearLayout.LayoutParams(-2, -2).apply { marginStart = Paper.dp(c, 8) })
        return row
    }
}

/** 以前的鬧鐘：準時起床幾次，和每一次的結果 */
class WakeHistoryFragment : Fragment(R.layout.fragment_wake_history) {
    private val vm: WakeViewModel by viewModels()

    override fun onViewCreated(v: View, s: Bundle?) {
        v.findViewById<View>(R.id.wakeHistoryBack).setOnClickListener { back() }
        v.findViewById<View>(R.id.wakeHistoryStats).setOnClickListener { open(StatsFragment()) }
        observe(vm) { state -> render(v, state) }
    }
    override fun onResume() { super.onResume(); vm.load() }

    private fun render(v: View, state: WakeUiState) {
        val c = requireContext()
        // 還沒響就取消的不算起床紀錄
        val mine = state.alarms.filter { it.receiver == WakeStore.SELF && it.status in WakeRules.terminals && it.status != WakeStatus.CANCELLED }.sortedByDescending { it.firstAt }
        val completed = mine.count { it.status == WakeStatus.COMPLETED }
        v.findViewById<View>(R.id.wakeHistoryStats).isVisible = mine.isNotEmpty() // 還沒有紀錄就沒有統計可看
        v.findViewById<TextView>(R.id.wakeAchievements).text = when {
            mine.isEmpty() -> "還沒有紀錄。鬧鐘響過之後，這裡就會出現。"
            completed == 0 -> "玩完小遊戲關掉鬧鐘，就會記成一次起床成功。"
            else -> "起床成功 $completed 次"
        }
        val list = v.findViewById<LinearLayout>(R.id.wakeList)
        list.removeAllViews()
        mine.take(30).forEachIndexed { i, a ->
            val good = a.status == WakeStatus.COMPLETED
            val row = Paper.row(c, if (good) R.drawable.ico_today else R.drawable.ico_bed, stamp(a.firstAt, TimeZone.getTimeZone(a.zone)), Paper.words(listOfNotNull(a.status.label, a.name.takeIf { it.isNotBlank() },
                if (a.sender == WakeStore.SELF) null else "來自 ${WakeStore.name(a.sender)}"))) { open(WakeDetailFragment.newInstance(a.id, WakeStore.SELF)) }
            list.addView(row, Paper.lp(c, if (i == 0) 8 else 10))
        }
    }
}
