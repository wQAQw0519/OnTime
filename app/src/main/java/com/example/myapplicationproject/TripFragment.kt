package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Ask
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.inBackground
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.ui.toast
import com.example.myapplicationproject.utils.CheckInProgress
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.Review
import com.example.myapplicationproject.utils.TimeCalculator
import com.example.myapplicationproject.utils.TripNow
import com.example.myapplicationproject.utils.TripScheduler
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** 「出門」：倒數、必帶物品 (M5)、四階段實際耗時打卡、把抵達時間傳給朋友，和時間怎麼算的。從首頁的時間線點進來。 */
class TripFragment : Fragment(R.layout.fragment_trip) {
    private var now: TripNow? = null
    private var items = ""
    /** 按了「到了」，還沒看完結果（按錯了要改得回來）：不再存第二筆，也不能因為行程結束就把這一頁關掉 */
    private var arriving = false
    /** 全程走路：沒有「停好車、下車了」這一步 */
    private val onFoot get() = now?.let { PlanTrip.onFoot(it.trip.transportMode) } == true
    /** 現在畫面上兩個提醒開關的樣子；沒變就不重畫 */
    private var reminding: Pair<Boolean, Boolean>? = null

    // 進度存在 CheckInStore（手機裡）：App 被關掉不會遺失，定位圍欄 (M3) 在背景自動記錄的時間也會顯示在這裡
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> view?.post { view?.let { steps(it) } } }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<View>(R.id.tripBack).setOnClickListener { (activity as? MainActivity)?.goBack() }
        view.findViewById<View>(R.id.btnToggleTrip).setOnClickListener { (activity as? MainActivity)?.openDetailFragment(PlanFragment()) }
        view.findViewById<View>(R.id.btnShareEta).setOnClickListener { EtaShare.open(this, null) }
        view.findViewById<View>(R.id.btnStopTrip).setOnClickListener { stop() }
        items = ""; reminding = null; arriving = false
        // 還沒做的按下去就記現在的時間；做過的再按一次，問是不是按錯了（出門打卡之後不會再提醒出門，按錯一定要改得回來）
        fun step(id: Int, done: String, time: (CheckInProgress) -> Long?, record: (CheckInProgress, Long) -> CheckInProgress, undo: (CheckInProgress) -> CheckInProgress) = view.findViewById<Button>(id).setOnClickListener {
            val trip = now?.trip ?: return@setOnClickListener
            val at = System.currentTimeMillis()
            val was = CheckInStore.load(requireContext(), at)
            if (time(was) != null) { takeBack(view, was, undo); return@setOnClickListener }
            CheckInStore.update(requireContext(), at) { p -> if (time(p) != null) null else record(p, at).copy(tripId = trip.id) }
            steps(view)
            Snackbar.make(view, done, Snackbar.LENGTH_SHORT).show()
        }
        step(R.id.btnStep1Prep, "記下來了，開始準備", { it.startPrep }, { p, at -> p.copy(startPrep = at) }, { CheckInProgress(tripId = it.tripId) })
        step(R.id.btnStep2Leave, "記下來了，路上小心", { it.leftHome }, { p, at -> p.copy(leftHome = at, leftHomeAuto = false) }, { CheckInProgress(tripId = it.tripId, startPrep = it.startPrep) })
        step(R.id.btnStep3Park, "記下來了，再走一段就到", { it.parked }, { p, at -> p.copy(parked = at, parkedAuto = false) }, { it.copy(parked = null, parkedAuto = false) })
        view.findViewById<Button>(R.id.btnStep4Arrive).setOnClickListener { arrive(view) }
        steps(view)
        requireActivity().supportFragmentManager.setFragmentResultListener("plan_saved", viewLifecycleOwner) { _, _ -> refresh(view) }
        // 停在這一頁時，每分鐘更新倒數
        viewLifecycleOwner.lifecycleScope.launch { while (isActive) { refresh(view); delay(60_000 - System.currentTimeMillis() % 60_000 + 50) } }
    }

    override fun onResume() { super.onResume(); CheckInStore.prefs(requireContext()).registerOnSharedPreferenceChangeListener(listener); view?.let { steps(it) } }
    override fun onPause() { CheckInStore.prefs(requireContext()).unregisterOnSharedPreferenceChangeListener(listener); super.onPause() }

    private fun refresh(v: View) {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val at = System.currentTimeMillis()
            val loaded = withContext(Dispatchers.IO) { runCatching { TripNow.load(app, at) }.getOrNull() }
            if (!isAdded || view !== v) return@launch
            now = loaded
            steps(v)
            if (loaded != null) show(v, loaded, at) else if (!arriving) (activity as? MainActivity)?.closeDetailFragment()
        }
    }

    private fun show(v: View, t: TripNow, at: Long) {
        val trip = t.trip
        v.findViewById<TextView>(R.id.tvMeetingName).text = "去${trip.destinationName}"
        // 大字只放「2 小時 5 分」，前面的說明放在上面一行小字
        val full = TimeCalculator.departureCountdownText(t.next, at)
        val prefix = "距離出門還有 "
        val day = if (DayWords.days(t.leaveAt, at) == 0) "" else DayWords.day(t.leaveAt, at) + "，"
        v.findViewById<TextView>(R.id.tvCountdownLabel).text = if (full.startsWith(prefix)) day + "距離出門還有" else "該出發了"
        v.findViewById<TextView>(R.id.tvCountdownToDeparture).apply {
            text = full.removePrefix(prefix).let { if ("小時" in it) it.replace(" 分鐘", " 分") else it }
            setTextColor(ContextCompat.getColor(requireContext(), if (full.startsWith(prefix)) R.color.wake_ink else R.color.wake_accent))
        }

        // 必帶物品最多三樣；內容沒變就不重畫，勾過的才不會跳掉
        val boxes = listOf(R.id.cbItem1, R.id.cbItem2, R.id.cbItem3).map { v.findViewById<CheckBox>(it) }
        if (items != trip.mustBringItems) {
            items = trip.mustBringItems
            val list = trip.mustBringItems.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            boxes.forEachIndexed { i, b -> b.isVisible = i < list.size; b.text = list.getOrNull(i).orEmpty(); b.isChecked = false }
        }
        v.findViewById<View>(R.id.tripItems).isVisible = trip.mustBringItems.isNotBlank()

        v.findViewById<TextView>(R.id.tvMeetingLocation).text = "${trip.destinationName}，${DayWords.short(t.arriveBy, at)} 以前要到"
        v.findViewById<TextView>(R.id.tvEstimatedArrival).text = "照這樣走，大約${DayWords.short(t.next.calcResult.estimatedArrivalAtDestination, at)}會到"
        v.findViewById<TextView>(R.id.tvTimeBreakdown).text = listOfNotNull("準備 ${trip.prepMins} 分鐘", "路上 ${trip.travelMins} 分鐘",
            if (trip.lastMileMins > 0) "下車後走路 ${trip.lastMileMins} 分鐘" else null, if (trip.bufferMins > 0) "多留 ${trip.bufferMins} 分鐘" else null,
            if (trip.isRainyDay) "下雨多抓 ${trip.rainBufferMins} 分鐘" else null).joinToString("\n") { "・$it" }
        val latest = TimeCalculator.alike(trip, t.logs).firstOrNull { it.isComplete }
        v.findViewById<TextView>(R.id.tvLastActualDuration).apply { isVisible = latest != null; text = latest?.let { "上次實際花了 ${it.actualTotalMins} 分鐘" }.orEmpty() }
        // 累積 5 次可用的打卡後只「提醒有建議」，要到「紀錄」頁按套用才會改
        val advice = TimeCalculator.advice(trip, t.logs)
        v.findViewById<TextView>(R.id.tvPersonalizedLabel).apply {
            isVisible = advice != null && (abs(advice.suggestedPrepMins - trip.prepMins) >= 3 || abs(advice.suggestedTravelMins - trip.travelMins) >= 3 || abs(advice.suggestedLastMileMins - trip.lastMileMins) >= 3)
            text = "你的打卡紀錄和設定差了一些，可以到「紀錄」看建議。"
        }
        reminders(v, trip)
    }

    /** 兩種提醒各自可以關；關掉一個，另一個照樣會來 */
    private fun reminders(v: View, trip: Trip) {
        val set = trip.remindEveningBefore to trip.remindDeparture
        if (reminding == set) return
        reminding = set
        val c = requireContext()
        v.findViewById<LinearLayout>(R.id.tripReminders).apply {
            removeViews(1, childCount - 1)
            addView(Paper.switch(c, "前一晚提醒", "晚上 9 點告訴你明天幾點出門、要帶什麼。", trip.remindEveningBefore) { on -> remind(v) { it.copy(remindEveningBefore = on) } }, Paper.lp(c, 6))
            addView(Paper.switch(c, "出門時間提醒", "最晚該出門的時候叫你起身。", trip.remindDeparture) { on -> remind(v) { it.copy(remindDeparture = on) } }, Paper.lp(c, 8))
        }
    }

    private fun remind(v: View, change: (Trip) -> Trip) = inBackground({ c ->
        DatabaseHelper(c).use { db -> db.getTrips().firstOrNull()?.let(change)?.also { db.insertTrip(it) } }?.let { TripScheduler.scheduleTripReminders(c, it) }
    }, after = { reminding = null; if (view === v) refresh(v) })

    /** 不去了：先問鬧鐘要不要一起取消，不能只停提醒、讓鬧鐘照樣把人叫醒（或反過來） */
    private fun stop() {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val alarm = withContext(Dispatchers.IO) { runCatching { PlanSync.alarm(app) }.getOrNull() }
            if (!isAdded) return@launch
            fun done(alarmToo: Boolean) = inBackground({ PlanSync.stop(it, alarmToo) }) {
                toast(if (alarmToo && alarm != null) "行程和鬧鐘都停了，打卡紀錄還在" else "行程停了，打卡紀錄還在")
                activity?.supportFragmentManager?.setFragmentResult("plan_saved", Bundle())
                (activity as? MainActivity)?.closeDetailFragment()
            }
            val box = Ask(requireContext()).setTitle("不用這個行程了？")
            if (alarm == null) box.say("首頁的時間線和提醒都會停。打卡紀錄會留著。").setPositiveButton("不用了") { _, _ -> done(true) }.setNegativeButton("先不要", null)
            else box.say("首頁的時間線和提醒都會停。打卡紀錄會留著。\n\n${DayWords.whenIs(alarm.triggerAt, System.currentTimeMillis())} ${DayWords.clock(alarm.triggerAt)} 的鬧鐘要怎麼辦？")
                .setPositiveButton("鬧鐘也取消") { _, _ -> done(true) }.setNegativeButton("鬧鐘留著") { _, _ -> done(false) }.setNeutralButton("先不要", null)
            box.show()
        }
    }

    /** 按錯了：取消這一步，後面按過的也一起取消 */
    private fun takeBack(v: View, was: CheckInProgress, undo: (CheckInProgress) -> CheckInProgress) {
        fun count(p: CheckInProgress) = listOfNotNull(p.startPrep, p.leftHome, if (onFoot) null else p.parked).size
        Ask(requireContext()).setTitle("按錯了嗎？")
            .say((if (count(was) - count(undo(was)) > 1) "這一步和後面按過的都會取消" else "這一步會取消") + "，可以重新按。")
            .setPositiveButton("取消這一步") { _, _ -> context?.let { CheckInStore.update(it) { p -> undo(p) } }; if (view === v) steps(v) }
            .setNegativeButton("沒有按錯", null).show()
    }

    /** 依手機裡的打卡進度顯示四個步驟；自動記錄的時間標示「（自動）」。只有下一步長得像按鈕。 */
    private fun steps(v: View) {
        val p = CheckInStore.load(requireContext())
        fun stamp(t: Long, auto: Boolean) = DayWords.clock(t) + if (auto) "（自動）" else ""
        val ink = ContextCompat.getColor(requireContext(), R.color.wake_ink)
        var nextFound = false
        fun show(button: Int, icon: Int, done: Boolean, label: String) {
            val b = v.findViewById<MaterialButton>(button)
            val next = !done && !nextFound
            if (next) nextFound = true
            b.text = label
            if (next) b.setBackgroundResource(R.drawable.btn_primary) else b.setBackgroundColor(Color.TRANSPARENT)
            b.setTextColor(if (next) ContextCompat.getColor(requireContext(), R.color.wake_on_primary) else ink)
            b.gravity = if (next) Gravity.CENTER else Gravity.START or Gravity.CENTER_VERTICAL
            b.minHeight = Paper.dp(requireContext(), if (next) 64 else 48); b.minimumHeight = b.minHeight
            v.findViewById<View>(icon).isSelected = done
        }
        show(R.id.btnStep1Prep, R.id.stepIcon1, p.startPrep != null, p.startPrep?.let { "✓ 已開始準備 ${stamp(it, false)}" } ?: "開始準備")
        show(R.id.btnStep2Leave, R.id.stepIcon2, p.leftHome != null, p.leftHome?.let { "✓ 已出門 ${stamp(it, p.leftHomeAuto)}" } ?: "我出門了")
        (v.findViewById<View>(R.id.btnStep3Park).parent as View).isVisible = !onFoot
        if (!onFoot) show(R.id.btnStep3Park, R.id.stepIcon3, p.parked != null, p.parked?.let { "✓ 已停車或下車 ${stamp(it, p.parkedAuto)}" } ?: "停好車、下車了")
        show(R.id.btnStep4Arrive, R.id.stepIcon4, false, "到了")
    }

    /** 抵達：每一步都有真實時間才算完整紀錄；跳過步驟的只記真的有的時間，不納入統計。 */
    private fun arrive(v: View) {
        val trip = now?.trip ?: return
        // 連按兩下也只存一筆
        if (arriving) return
        arriving = true
        val at = System.currentTimeMillis()
        val p = CheckInStore.load(requireContext(), at)
        fun minutes(from: Long?, to: Long?): Int = if (from == null || to == null) 0 else ((to - from) / 60_000L).toInt().coerceAtLeast(1)
        val prep = minutes(p.startPrep, p.leftHome)
        val parked = if (onFoot) null else p.parked
        val travel = minutes(p.leftHome, if (onFoot) at else parked)
        val last = minutes(parked, at)
        val full = p.startPrep != null && p.leftHome != null && (onFoot || parked != null)
        val log = TripLog(id = UUID.randomUUID().toString(), tripId = trip.id, tripTitle = trip.destinationName,
            dateText = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date(at)),
            startPrepTime = p.startPrep, leftHomeTime = p.leftHome, parkedTime = parked, arrivedTime = at,
            actualPrepMins = prep, actualTravelMins = travel, actualLastMileMins = last, actualTotalMins = prep + travel + last,
            isComplete = full, leftHomeAuto = p.leftHomeAuto, parkedAuto = parked != null && p.parkedAuto, transportMode = trip.transportMode)
        var asked = false
        // 到了就不用再提醒出門，提醒跟著重排
        inBackground({ c -> DatabaseHelper(c).use { it.insertTripLog(log) }; CheckInStore.clear(c); TripScheduler.rescheduleCurrentTrip(c) }, after = { if (!asked) arriving = false }) {
            if (view !== v) return@inBackground
            asked = true
            steps(v)
            var mistake = false
            Ask(requireContext()).setTitle(if (full) "到了！這次花了 ${log.actualTotalMins} 分鐘" else "到了！")
                .say(if (full) (listOf("已經存起來：") + Review.parts(log).map { "・$it" } + listOf(Review.auto(log)).filter { it.isNotEmpty() }).joinToString("\n") else "有幾步沒按到，這次先不算進平均，下次再記。")
                .setPositiveButton("好", null).setNegativeButton("按錯了") { _, _ -> mistake = true }
                // 只去一次的行程到了就結束，這一頁會關掉，所以等看完再重讀。按錯的話：紀錄刪掉，打卡和提醒回到剛才的樣子
                .setOnDismissListener {
                    if (view === v) inBackground({ c -> if (mistake) { DatabaseHelper(c).use { it.deleteTripLog(log.id) }; CheckInStore.update(c) { p }; TripScheduler.rescheduleCurrentTrip(c) } }, after = { arriving = false; refresh(v) })
                }.show()
        }
    }
}
