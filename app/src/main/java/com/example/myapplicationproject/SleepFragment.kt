package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Ask
import android.content.Context
import android.os.Bundle
import android.os.PowerManager
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetRules
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.pet.PetViews
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.WheelView
import com.example.myapplicationproject.ui.reason
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.Motion
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.RouteLookup
import com.example.myapplicationproject.wake.Preview
import com.example.myapplicationproject.wake.SurpriseRules
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeDetailFragment
import com.example.myapplicationproject.wake.WakeEditorFragment
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 我要睡了：重查路上時間（變了要本人確認）→ 收朋友的驚喜包 → 自己轉轉盤抽出「今日鬧鐘主人」→ 收單。
 * 這一頁只顯示幾點響、有誰參加、誰被抽中、有幾則留言；鈴聲、遊戲、留言內容都不在這裡出現。
 */
class SleepFragment : PaperFragment("我要睡了") {
    /** 現在要畫的內容；讀資料時先畫一句話 */
    private var stage: (Context) -> Unit = {}
    private var spinning = false

    /** 睡前重查的結果：note 是要顯示的一句話；newMins > 0 表示時間變了，要問本人 */
    private data class Recheck(val note: String, val mode: Mode? = null, val oldMins: Int = 0, val newMins: Int = 0, val newWake: Long = 0)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) = load()
    override fun draw(c: Context) = stage(c)
    private fun show(next: (Context) -> Unit) { if (isAdded) { stage = next; render() } }
    private fun waiting(message: String) = show { c -> put(PetViews.say(c, PetPose.YAWN, message), 8) }

    private fun load() {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            waiting("正在看明天的安排…")
            val now = System.currentTimeMillis()
            var alarm = withContext(Dispatchers.IO) { WakeStore(app).use { Surprises.target(app, it.list(), now) } }
            if (alarm == null) { show { c -> empty(c) }; return@launch }
            var routeNote = ""
            if (alarm.status != WakeStatus.RINGING && alarm.snoozed == 0) {
                waiting("正在重查路上要多久…")
                val check = recheck(app, alarm)
                routeNote = check.note
                if (check.newMins > 0 && isAdded) {
                    val yes = ask(alarm, check)
                    if (yes) { val moved = withContext(Dispatchers.IO) { runCatching { applyChange(app, alarm!!, check) } }
                        // 首頁的「開始準備／出門」時間也要跟著換
                        activity?.supportFragmentManager?.setFragmentResult("plan_saved", Bundle()); routeNote = moved.fold({ if (it) "已改成路上 ${check.newMins} 分，起床時間跟著改了。" else "鬧鐘剛好有變動，沒有改成功，維持原本的時間。" }, { it.reason() }) }
                    else routeNote = "路上時間查到 ${check.newMins} 分，你選擇維持原本的時間。"
                    alarm = withContext(Dispatchers.IO) { WakeStore(app).use { it.get(alarm!!.id) } } ?: alarm
                }
            }
            waiting("正在收朋友的驚喜包…")
            val connected = Remote.connected(app)
            // 訊號弱的時候不能讓人一直等、不能睡：最多等 10 秒，連線留在背景繼續
            val sync = async(Dispatchers.IO) { runCatching { Remote.sync(app) }.isSuccess }
            val offline = connected && withTimeoutOrNull(10_000) { sync.await() } != true
            val preview = withContext(Dispatchers.IO) { Surprises.preview(app) }
            val shown = alarm!!
            show { c -> result(c, shown, preview, routeNote, connected, offline) }
        }
    }

    /** 只有「單一交通工具、上次是查到的估計值」才重查；自己填的數字不去動它 */
    private suspend fun recheck(app: Context, alarm: WakeAlarm): Recheck {
        val store = PlanStore(app)
        if (!PlanSync.planned(store, alarm) || PlanSync.arrival(store, alarm) <= System.currentTimeMillis()) return Recheck("")
        val routine = store.last
        val leg = routine.legs.singleOrNull() ?: return Recheck("路上時間是好幾段組合的，沒有重查，照你填的算。")
        if (RouteLookup.profile(leg.mode) == null || !leg.looked) return Recheck("路上時間是你自己填的 ${leg.mins} 分，沒有重查。")
        if (!store.routeOk) return Recheck("你關掉了「幫我查路上要多久」，照上次查到的 ${leg.mins} 分算。")
        val home = GeofenceHelper.getHome(app)
        val place = store.place(routine.destination)
        if (home == null || place == null) return Recheck("還不知道住處或目的地的位置，沒有重查。")
        val found = RouteLookup.minutes(leg.mode, home.first, home.second, place.first, place.second)?.coerceAtMost(240)
            ?: return Recheck("查不到路線（可能沒有網路），照原本的 ${leg.mins} 分算。")
        if (found == leg.mins) return Recheck("重查過了，路上還是大約 $found 分。")
        val plan = PlanSync.plan(store, routine.copy(legs = listOf(leg.copy(mins = found))), alarm)!!
        if (plan.wakeAt <= System.currentTimeMillis() + 2 * 60_000L)
            return Recheck("重查後路上要 $found 分（原本 ${leg.mins} 分），照這樣算已經來不及改鬧鐘了。先維持原本的時間，請自己提早出門。")
        if (plan.wakeAt == alarm.triggerAt) return Recheck("重查後路上要 $found 分，起床時間不用改。")
        return Recheck("", leg.mode, leg.mins, found, plan.wakeAt)
    }

    private suspend fun ask(alarm: WakeAlarm, check: Recheck): Boolean = suspendCancellableCoroutine { cont ->
        val old = DayWords.clock(alarm.triggerAt); val next = DayWords.clock(check.newWake)
        val dialog = Ask(requireContext()).setTitle("路上時間變了")
            .say("${check.mode!!.label}：原本 ${check.oldMins} 分，現在查到 ${check.newMins} 分。\n\n起床時間要從 $old 改成 $next 嗎？\n\n（查到的是不塞車的估計值）")
            .setNegativeButton("維持 $old") { _, _ -> if (cont.isActive) cont.resume(false) }
            .setPositiveButton("改成 $next") { _, _ -> if (cont.isActive) cont.resume(true) }
            .setOnCancelListener { if (cont.isActive) cont.resume(false) }.show()
        cont.invokeOnCancellation { dialog.dismiss() }
    }

    /** 本人同意後才改：鬧鐘時間、記住的路上時間、出門提醒一起更新。鈴聲和遊戲都不動。 */
    private fun applyChange(app: Context, alarm: WakeAlarm, check: Recheck): Boolean {
        val store = PlanStore(app)
        if (!PlanSync.apply(app, alarm, store.last.copy(legs = listOf(Leg(check.mode!!, check.newMins, looked = true))))) return false
        store.remember(check.mode.name, check.newMins)
        return true
    }

    private fun empty(c: Context) {
        put(PetViews.ask(c, PetPose.YAWN, "還沒有鬧鐘", "知道幾點要起床，就直接設鬧鐘。不知道的話用「算時間」，我幫你算。"), 8)
        fun go(f: Fragment) = (activity as? MainActivity)?.openDetailFragment(f, instead = true)
        put(Paper.button(c, "設鬧鐘", R.style.WakePrimary) { go(WakeEditorFragment.newInstance()) }, 22)
        put(Paper.button(c, "算時間", R.style.WakeSecondary) { go(PlanFragment()) }, 12)
    }

    /** turn：已經抽好、正要轉給他看的結果 */
    private fun result(c: Context, alarm: WakeAlarm, preview: Preview?, routeNote: String, connected: Boolean, offline: Boolean, turn: Preview? = null) {
        val now = System.currentTimeMillis()
        val nicks = preview?.nicks.orEmpty()
        val closed = (preview?.winnerIndex ?: -1) >= 0
        val left = ((alarm.triggerAt - now) / 60_000L).coerceAtLeast(0)
        // 幾點響：只寫在貓的對話框裡
        val waitingSpin = nicks.size >= 2 && !closed
        put(PetViews.tell(c, if (waitingSpin) PetPose.WHEEL else PetPose.YAWN, DayWords.whenIs(alarm.triggerAt, now), DayWords.clock(alarm.triggerAt), if (alarm.snoozed > 0) "再叫你一次" else "叫你起床",
            "還有 ${if (left >= 60) "${left / 60} 小時 " else ""}${left % 60} 分"), 8)
        putBlocked()
        // 貪睡中：驚喜剛才已經響過，只說等一下會再叫一次。人已經起來的，帶他去停掉
        if (alarm.snoozed > 0) {
            put(Paper.text(c, "剛才響過了，再瞇一下吧。", 17f), 14)
            put(Paper.button(c, "晚安", R.style.WakePrimary) { (activity as? MainActivity)?.closeDetailFragment() }, 22)
            put(Paper.button(c, "已經起來了", R.style.WakeSecondary) { (activity as? MainActivity)?.openDetailFragment(WakeDetailFragment.newInstance(alarm.id, WakeStore.SELF), instead = true) }, 12)
            return
        }
        val line = PetRules.sleepLine(PetStore(c).name, nicks.size, closed)
        if (!waitingSpin) put(Paper.text(c, line, 17f), 14)
        if (routeNote.isNotEmpty()) put(muted(routeNote, 15f), 8)

        part(2, when {
            !connected -> "今晚沒有朋友參加"
            nicks.isEmpty() && Surprises.isQuiet(c, alarm.firstAt) -> "這個時間在你的勿擾時段"
            nicks.isEmpty() -> "今晚還沒有驚喜包"
            closed && nicks.size > 1 -> "今日鬧鐘主人：${preview!!.winnerNick}"
            nicks.size == 1 -> "有一個驚喜包等你"
            else -> line.substringBefore("！") + "！"
        }) {
            fun line(value: String) = addView(muted(value), Paper.lp(c, 6))
            when {
                !connected -> line("還沒和朋友連線，會用你自己選的鈴聲和小遊戲。")
                nicks.isEmpty() && Surprises.isQuiet(c, alarm.firstAt) -> line("朋友的驚喜包這次不會用，留到下一次。會用你自己選的鈴聲和小遊戲。要改的話，到「設定」的「朋友叫我的範圍」。")
                nicks.isEmpty() -> line("會用你自己選的鈴聲和小遊戲。之後有朋友放進來，響鈴前 30 分鐘手機會自己抽一位。")
                nicks.size == 1 -> line(if (closed) "已經收單，響了才知道是什麼。之後才來的朋友只能留言，或把驚喜包留到下一次。" else "響了才知道是什麼。之後還有朋友加入的話，響鈴前 30 分鐘手機會自己抽一位。")
                else -> wheel(this, c, preview!!, line.substringAfter("！"), turn) { at, next, go -> result(at, alarm, next, routeNote, connected, offline, go) }
            }
            // 點名字看是哪位好友
            if (nicks.isNotEmpty()) {
                addView(muted("有誰參加（點一下看是哪位好友）", 15f), Paper.lp(c, 14))
                addView(Paper.chips(c, nicks, { false }) { i ->
                    Ask(c).setTitle(nicks[i]).say("是你的好友「${preview!!.names.getOrNull(i).orEmpty().ifEmpty { "朋友" }}」。").setPositiveButton("知道了", null).show()
                }, Paper.lp(c, 8))
            }
            if (offline) addView(Paper.text(c, "網路連不上或太慢，先用手機裡已經收到的驚喜包。", 15f, R.color.wake_danger), Paper.lp(c, 12))
            if (preview != null && preview.messages > 0) addView(Paper.text(c, "留言 ${preview.messages} 則，起床後才能看。", 16f), Paper.lp(c, 12))
        }
        put(muted("鈴聲、小遊戲和留言內容，響了才知道。", 15f), 12)
        put(Paper.button(c, "晚安", if (waitingSpin) R.style.WakeSecondary else R.style.WakePrimary) { (activity as? MainActivity)?.closeDetailFragment() }, 18)
    }

    /** 兩位以上才有轉盤。先抽好、存進手機，再播動畫；動畫中途關掉 App 結果也不會變 */
    private fun wheel(into: LinearLayout, c: Context, preview: Preview, hint: String, turn: Preview?, again: (Context, Preview, Preview?) -> Unit) {
        val done = preview.winnerIndex >= 0
        val view = WheelView(c, preview.nicks, preview.winnerIndex)
        if (!done) into.addView(muted("${hint}每個人的機會一樣，只會轉這一次。"), Paper.lp(c, 4))
        val side = (resources.displayMetrics.widthPixels - Paper.dp(c, 60)).coerceAtMost(Paper.dp(c, 320))
        into.addView(view, LinearLayout.LayoutParams(side, side).apply { topMargin = Paper.dp(c, 10); gravity = Gravity.CENTER_HORIZONTAL })
        if (done) { into.addView(muted("已經收單。之後才來的朋友只能留言，或把驚喜包留到下一次。"), Paper.lp(c, 10)); return }
        fun finish(result: Preview) {
            spinning = false
            show { again(it, result, null) }
            if (isAdded) paper.announceForAccessibility("今日鬧鐘主人：${result.winnerNick}")
        }
        fun go(result: Preview) = view.spinTo(result.winnerIndex, still()) { finish(result) }
        lateinit var spin: Button
        spin = Paper.button(c, "轉！", R.style.WakePrimary) {
            if (spinning) return@button
            spinning = true; spin.isEnabled = false
            val app = c.applicationContext
            viewLifecycleOwner.lifecycleScope.launch {
                val night = withContext(Dispatchers.IO) { Surprises.spin(app) }
                val result = night?.let { SurpriseRules.preview(it) }
                if (result == null || result.winnerIndex < 0 || !isAdded) { spinning = false; if (isAdded) load(); return@launch }
                when {
                    result.nicks == preview.nicks -> go(result)
                    result.nicks.size < 2 -> finish(result)
                    // 這一頁開著時有人加入或收回：先換成現在這幾位的轉盤再轉，才不會停在別人的名字上
                    else -> show { again(it, result.copy(winnerNick = "", winnerIndex = -1), result) }
                }
            }
        }
        into.addView(spin, Paper.lp(c, 14))
        if (turn != null) { spin.isEnabled = false; view.post { go(turn) } }
        view.setOnClickListener { spin.performClick() } // 直接點轉盤也會轉
    }

    /** 省電模式或系統把動畫關掉時，不播轉動動畫 */
    private fun still(): Boolean {
        val saver = (requireContext().getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        return saver || !Motion.on(requireContext())
    }
}
