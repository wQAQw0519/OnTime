package com.example.myapplicationproject

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.pet.CatView
import com.example.myapplicationproject.pet.PetIntroFragment
import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetRules
import com.example.myapplicationproject.pet.PetScene
import com.example.myapplicationproject.pet.PetSpeech
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.FlowRow
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.CheckInProgress
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.Clash
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.EtaAudience
import com.example.myapplicationproject.utils.EtaEstimate
import com.example.myapplicationproject.utils.EtaRules
import com.example.myapplicationproject.utils.EtaShareStore
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.TripNow
import com.example.myapplicationproject.wake.Nine
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDetailFragment
import com.example.myapplicationproject.wake.WakeRingFragment
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 首頁：貓直接說幾點叫你起床，牠的尾巴往下變成時間線（準備、出門、抵達），再來是「叫起床」「我要睡了」和三個其他功能。
 * 起床時間只寫在貓的對話框裡。打卡、必帶物品和時間怎麼算的，都在點時間線之後的「出門」頁。
 */
class HomeFragment : Fragment(R.layout.fragment_home) {
    private var job: Job? = null

    /**
     * 【動態註冊】timeTickReceiver
     * 接收廣播：Intent.ACTION_TIME_TICK（系統每分鐘整點發出一次）
     * 註冊方式：onResume 用 ContextCompat.registerReceiver 註冊，onPause 時 unregisterReceiver；
     * 只有使用者正在看首頁時才接收，離開畫面就不再耗電，也不會造成記憶體洩漏。
     * 用途：每分鐘更新貓說的話、時間線和「會晚到」的提醒。（期末報告用）
     */
    private val timeTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { if (intent?.action == Intent.ACTION_TIME_TICK) refresh() }
    }
    private var tickRegistered = false

    // 定位圍欄在背景寫入打卡進度時，若正在看首頁就立即更新
    private val checkInListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> view?.post { refresh() } }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val host = requireActivity()
        val manager = host.supportFragmentManager
        // 桌布一直在後面流動：把首頁的內容先存成一張圖，每一格只要重畫桌布，不用把所有手繪線條再畫一次
        view.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        fun tap(id: Int, action: (MainActivity) -> Unit) = view.findViewById<View>(id).setOnClickListener { Paper.bounce(it); (activity as? MainActivity)?.let(action) }
        tap(R.id.homeWake) { it.openDetailFragment(com.example.myapplicationproject.wake.WakeStartFragment()) }
        tap(R.id.homeSleep) { it.openDetailFragment(SleepFragment()) }
        tap(R.id.homePlan) { it.openDetailFragment(PlanFragment()) }
        tap(R.id.homeGift) { openGift(it) }
        tap(R.id.homeWallpaper) { it.openDetailFragment(WallpaperFragment()) }
        tap(R.id.homeGo) { it.openDetailFragment(TripFragment()) }
        // 點貓：改名字，或重新回答那幾個問題
        tap(R.id.homePet) { it.openDetailFragment(PetIntroFragment()) }
        view.findViewById<View>(R.id.btnLateTeacher).setOnClickListener { EtaShare.open(this, EtaAudience.TEACHER, ::refresh) }
        view.findViewById<View>(R.id.btnLateWork).setOnClickListener { EtaShare.open(this, EtaAudience.WORK, ::refresh) }
        view.findViewById<View>(R.id.btnLateFriend).setOnClickListener { EtaShare.open(this, EtaAudience.FRIEND, ::refresh) }
        view.findViewById<FlowRow>(R.id.homeFlow).source = view.findViewById(R.id.homeTop)
        Paper.stackIfBig(view.findViewById(R.id.homeMain), 10)
        if (Paper.bigText(view.context)) view.findViewById<TextView>(R.id.homeSleepText).text = "我要睡了" // 自己占一整排時就不用拆成兩行
        Paper.stackIfBig(view.findViewById(R.id.layoutLateShareButtons), 0)
        if (Paper.bigText(view.context)) roomyBubbles(view)

        // 算好行程、從別頁回來（設了鬧鐘、改了名字）時重讀
        manager.setFragmentResultListener("plan_saved", viewLifecycleOwner) { _, _ -> refresh() }
        val stack = FragmentManager.OnBackStackChangedListener { if (isAdded && this.view != null && manager.backStackEntryCount == 0) refresh() }
        manager.addOnBackStackChangedListener(stack)
        viewLifecycleOwner.lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_DESTROY) manager.removeOnBackStackChangedListener(stack)
        })
    }

    /** 字放很大時，三顆圓按鈕跟著變大；名稱最多放大到剛好寫得進圓裡 */
    private fun roomyBubbles(view: View) {
        val c = view.context
        val size = minOf(c.resources.configuration.screenWidthDp * 0.31f, 128f)
        for (id in intArrayOf(R.id.homePlan, R.id.homeGift, R.id.homeWallpaper)) view.findViewById<LinearLayout>(id).apply {
            layoutParams = layoutParams.apply { width = Paper.dp(c, size); height = Paper.dp(c, size) }
            (getChildAt(1) as TextView).setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, minOf(15f * c.resources.configuration.fontScale, size * 0.215f))
        }
    }

    override fun onResume() {
        super.onResume()
        if (!tickRegistered) {
            ContextCompat.registerReceiver(requireContext(), timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK), ContextCompat.RECEIVER_NOT_EXPORTED)
            tickRegistered = true
        }
        CheckInStore.prefs(requireContext()).registerOnSharedPreferenceChangeListener(checkInListener)
        // 回到首頁時立即更新一次，不必等下一分鐘
        refresh()
    }

    override fun onPause() {
        CheckInStore.prefs(requireContext()).unregisterOnSharedPreferenceChangeListener(checkInListener)
        if (tickRegistered) { requireContext().unregisterReceiver(timeTickReceiver); tickRegistered = false }
        super.onPause()
    }

    /** 首頁要用到的資料，一次在背景讀完 */
    private class State(
        val trip: TripNow?, val progress: CheckInProgress, val alarm: WakeAlarm?, val friends: Int,
        /** 行程被單獨改過、和「算時間」設的鬧鐘對不上時，算那個鬧鐘時的出門時間；對得上就是 0 */
        val planLeave: Long,
        /** 沒有鬧鐘要響，而且這一趟該起床的時間已經過了：人已經醒了 */
        val up: Boolean,
        val estimate: EtaEstimate?, val shared: Long?)

    private fun load(app: Context, now: Long): State {
        val trip = runCatching { TripNow.load(app, now) }.getOrNull()
        val progress = CheckInStore.load(app, now)
        val list = runCatching { WakeStore(app).use { it.list() } }.getOrDefault(emptyList())
        // 寫的一定是最早響的那一個。驚喜包可能是給後面那個鬧鐘的，那就不能說這次有人準備了東西
        val alarm = WakeRules.soonest(list, now)
        val friends = if (alarm == null) 0 else runCatching { if (Surprises.target(app, list, now)?.id == alarm.id) Surprises.preview(app, list)?.nicks?.size else 0 }.getOrNull() ?: 0
        val planLeave = if (alarm == null || trip == null) 0L else runCatching { PlanSync.strayLeave(PlanStore(app), alarm, trip.trip) }.getOrDefault(0L)
        val up = alarm == null && trip != null && runCatching { PlanSync.wakePassed(PlanStore(app), trip.prepAt, trip.arriveBy, now) }.getOrDefault(false)
        val estimate = trip?.let { EtaRules.currentEstimate(it.trip, it.logs, progress, now) }
        return State(trip, progress, alarm, friends, planLeave, up, estimate, estimate?.let { EtaShareStore.lastSharedEta(app, it.deadlineMillis) })
    }

    private fun refresh() {
        val v = view ?: return
        val app = requireContext().applicationContext
        job?.cancel()
        job = viewLifecycleOwner.lifecycleScope.launch {
            val now = System.currentTimeMillis()
            val s = withContext(Dispatchers.IO) { load(app, now) }
            if (isAdded && view === v) render(v, s, now)
        }
    }

    private fun render(v: View, s: State, now: Long) {
        v.findViewById<TextView>(R.id.tvAppHeader).text = SimpleDateFormat("M 月 d 日　EEE", Locale.TAIWAN).format(Date(now))
        val trip = s.trip
        // 出門打卡和最晚出門時間差 6 小時以上，就當成不是同一趟
        val due = trip?.leaveAt ?: 0L
        val left = s.progress.leftHome
        val sameTrip = due > 0 && left != null && abs(left - due) < 6 * 3_600_000L
        val clash = if (s.alarm == null || trip == null) Clash.NONE else PlanTrip.clash(s.alarm.firstAt, s.planLeave, trip.prepAt, due, trip.arriveBy)
        // 鬧鐘和下一趟不是同一天時，不要把別天的行程接在起床時間後面
        val together = s.alarm != null && trip != null && PlanTrip.sameTrip(s.alarm.firstAt, trip.arriveBy)
        val scene = PetScene(
            hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            wakeDay = s.alarm?.let { DayWords.whenIs(it.triggerAt, now) }.orEmpty(), wake = s.alarm?.let { DayWords.clock(it.triggerAt) }.orEmpty(),
            leave = if (due > 0 && (s.alarm == null || together || due - now < 90 * 60_000L)) DayWords.clock(due) else "",
            minutesToLeave = if (due > now && left == null) ((due - now) / 60_000).toInt() else null,
            wakeFirst = s.alarm != null && trip != null && s.alarm.triggerAt <= trip.prepAt, again = s.alarm != null && s.alarm.snoozed > 0,
            surprise = s.friends > 0, ringing = s.alarm?.status == WakeStatus.RINGING,
            onTime = sameTrip && left!! <= due + 59_999, late = sameTrip && left!! > due + 59_999,
            overdue = due in 1..now && left == null && now - due < 3 * 3_600_000L,
            up = s.up, blocked = if (s.alarm != null) RingCheckFragment.blocked(requireContext()) else "",
            clash = clash, prep = trip?.let { DayWords.clock(it.prepAt) }.orEmpty(),
            place = if (together) shortPlace(trip!!.place) else "", arrive = if (together) trip!!.due else "")
        val name = PetStore(requireContext()).name
        val speech = PetRules.speak(name, scene)
        showPet(v, name, PetRules.pose(scene))
        // 點貓說的話，就到那件事的頁面：響的時候回小遊戲，說幾點叫起床就是那個鬧鐘（可以看、可以改）
        val page: (() -> Fragment)? = when {
            scene.ringing -> ({ WakeRingFragment.newInstance(s.alarm!!.id) })
            scene.blocked.isNotEmpty() -> ({ RingCheckFragment() })
            scene.again -> ({ WakeDetailFragment.newInstance(s.alarm!!.id, WakeStore.SELF) })
            clash != Clash.NONE || s.alarm == null -> ({ PlanFragment() })
            speech.time == scene.wake -> ({ WakeDetailFragment.newInstance(s.alarm.id, WakeStore.SELF) })
            else -> null
        }
        say(v, speech, page?.let { open -> { (activity as? MainActivity)?.openDetailFragment(open()) } })
        timeline(v, s, now, mentioned = trip != null && shortPlace(trip.place).let { it.isNotEmpty() && it in speech.all })
        // 快出門了、或已經開始打卡，才出現這顆按鈕
        v.findViewById<View>(R.id.homeGo).isVisible = trip != null && (s.progress.startPrep != null || left != null || due - now in -3 * 3_600_000L..90 * 60_000L)
        late(v, s.estimate, s.shared)
    }

    /** 對話框裡放得下的地名。太長就不寫在那裡，改在時間線旁邊寫全名，不能只寫一半 */
    private fun shortPlace(place: String) = if (place.length > 10) "" else place

    private fun showPet(v: View, name: String, next: PetPose) {
        v.findViewById<CatView>(R.id.homePet).apply { pose = next; contentDescription = "$name${next.word}，點一下可以改名字" }
    }

    private fun say(v: View, words: PetSpeech, click: (() -> Unit)?) {
        fun line(id: Int, value: CharSequence) = v.findViewById<TextView>(id).apply { val next = if (value is String) Paper.flow(value) else value; if (text.toString() != next.toString()) text = next; isVisible = value.isNotEmpty() }
        line(R.id.homeSayTop, words.top)
        line(R.id.homeSayTime, Nine.fix(words.time))
        v.findViewById<View>(R.id.homeSayLine).isVisible = words.time.isNotEmpty()
        line(R.id.homeSayBig, words.big.replace("叫你起床", Paper.hold("叫你起床"))) // 名字很長要換行時，斷在名字後面
        // 小手機的對話框很窄，這句只留前半，斷在剛好的地方
        line(R.id.homeSayNote, if (Paper.narrow(requireContext()) && !Paper.bigText(requireContext())) words.note.replace("有人準備了好玩的東西，響的時候才知道是什麼。", "有人準備了\n好玩的東西") else words.note)
        v.findViewById<LinearLayout>(R.id.homeSay).apply {
            contentDescription = Paper.air(words.all)
            setOnClickListener(if (click == null) null else View.OnClickListener { click() })
            isClickable = click != null
        }
    }

    private fun timeline(v: View, s: State, now: Long, mentioned: Boolean) {
        val trip = s.trip
        fun stop(time: Int, icon: Int, at: Long?, done: Boolean) {
            v.findViewById<TextView>(time).apply { isVisible = at != null; text = at?.let { Nine.fix(DayWords.clock(it)) } }
            v.findViewById<View>(icon).isSelected = done
        }
        stop(R.id.tvPrepTime, R.id.stopPrep, trip?.prepAt, s.progress.startPrep != null)
        stop(R.id.tvLeaveTime, R.id.stopLeave, trip?.leaveAt, s.progress.leftHome != null)
        stop(R.id.tvArriveBy, R.id.stopArrive, trip?.arriveBy, false)
        val flow = v.findViewById<View>(R.id.homeFlow)
        v.findViewById<TextView>(R.id.homeFlowNote).apply {
            isVisible = trip != null && !mentioned
            if (trip != null) text = "${trip.day(now)}去${trip.place}"
            setOnClickListener { flow.performClick() }
        }
        flow.apply {
            contentDescription = if (trip == null) "準備、出門、抵達，還沒有行程。點一下算時間"
                else "${trip.day(now)}去${trip.place}，${DayWords.clock(trip.prepAt)} 開始準備，${DayWords.clock(trip.leaveAt)} 出門，${trip.due} 要到。點一下看出門打卡和必帶物品"
            setOnClickListener { Paper.bounce(it); (activity as? MainActivity)?.openDetailFragment(if (trip == null) PlanFragment() else TripFragment()) }
        }
    }

    /** S1：會晚到才顯示。已告知對方後收起按鈕，除非又晚了 5 分鐘以上。 */
    private fun late(v: View, estimate: EtaEstimate?, shared: Long?) {
        val card = v.findViewById<View>(R.id.layoutLateCard)
        card.isVisible = estimate != null && estimate.lateMinutes > 0
        if (estimate == null || estimate.lateMinutes <= 0) return
        val eta = DayWords.clock(estimate.etaMillis)
        val offer = EtaRules.shouldOfferShare(estimate, shared)
        v.findViewById<TextView>(R.id.tvLateTitle).text = if (offer && shared != null) "比剛才說的又晚了 ${(estimate.etaMillis - shared) / 60000} 分鐘：預計 $eta 到"
            else "預計 $eta 到，比約定晚 ${estimate.lateMinutes} 分鐘"
        v.findViewById<TextView>(R.id.tvLateHint).text = if (offer) "要先跟對方說一聲嗎？會先讓你看過訊息，確認後才傳送。"
            else "已告知對方 ${DayWords.clock(shared ?: estimate.etaMillis)} 到。如果又晚 5 分鐘以上會再提醒你。"
        v.findViewById<View>(R.id.layoutLateShareButtons).isVisible = offer
    }

    private fun openGift(host: MainActivity) {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            // 最近一次已經結束、而且有驚喜包或留言的鬧鐘
            val id = withContext(Dispatchers.IO) { runCatching { WakeStore(app).use { store ->
                store.list().sortedByDescending { it.finishedAt }.firstOrNull { Surprises.reveal(app, it) != null }?.id } }.getOrNull() }
            val v = view ?: return@launch
            if (!isAdded) return@launch
            if (id != null) host.openDetailFragment(GiftFragment.newInstance(id))
            else {
                say(v, PetSpeech(big = "還沒有禮物", note = "朋友幫你準備、你起床之後，就能來這裡拆。"), null)
                v.findViewById<View>(R.id.homeSay).let { it.announceForAccessibility(it.contentDescription); it.requestRectangleOnScreen(android.graphics.Rect(0, 0, it.width, it.height)) }
            }
        }
    }
}
