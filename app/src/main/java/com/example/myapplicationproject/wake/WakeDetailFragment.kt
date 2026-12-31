package com.example.myapplicationproject.wake

import com.example.myapplicationproject.ui.Ask
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplicationproject.ConfettiView
import com.example.myapplicationproject.GiftFragment
import com.example.myapplicationproject.PaperFragment
import com.example.myapplicationproject.R
import com.example.myapplicationproject.RingCheckFragment
import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetRules
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.pet.PetViews
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.PlanLook
import com.example.myapplicationproject.ui.WakeLook
import com.example.myapplicationproject.ui.follow
import com.example.myapplicationproject.ui.inBackground
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.Motion
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PrepItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.TimeZone

/** 一個鬧鐘：設好之後看它幾點響；響完看結果、拆禮物、回朋友一句話。 */
class WakeDetailFragment : PaperFragment("") {
    companion object {
        fun newInstance(id: String, actor: String) = WakeDetailFragment().apply { arguments = Bundle().apply { putString("id", id); putString("actor", actor) } }
        private val CHEERS = listOf("醒來了，\n今天會準時！", "棉被輸了，\n你贏了！", "你比鬧鐘\n還準！", "眼睛打開了，\n出發吧！")
    }

    /** 最晚幾點要出門（只有照行程排的鬧鐘才有） */
    private class Leave(val clock: String, val mins: Long, val prep: List<PrepItem>)

    private val vm: WakeViewModel by viewModels()
    private val id get() = requireArguments().getString("id").orEmpty()
    private val actor get() = requireArguments().getString("actor") ?: WakeStore.SELF
    private var alarms: List<WakeAlarm> = emptyList()
    private var loaded = false
    private var slow = false
    private var busy = false
    private var error: String? = null
    private var more = false
    private var cheered = false
    private var leaveShown: Long? = null

    private val alarm get() = alarms.find { it.id == id }
    /** 朋友沒有分享結果時，只能知道已經結束 */
    private fun hidden(a: WakeAlarm) = actor != a.receiver && !a.share && a.status in WakeRules.terminals

    override fun heading(): String {
        val a = alarm ?: return ""
        return when {
            hidden(a) || a.status == WakeStatus.SCHEDULED -> a.name
            a.status == WakeStatus.COMPLETED -> "" // 完成頁由貓和那句話當標題
            else -> a.status.label
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) { more = state.getBoolean("more"); cheered = state.getBoolean("cheered") }
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putBoolean("more", more); out.putBoolean("cheered", cheered) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // 從小遊戲畫面過來時把鍵盤收起來，不然會蓋住下面的按鈕
        requireContext().getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
        requireActivity().currentFocus?.clearFocus()
        view.postDelayed({ if (this.view != null && !loaded) { slow = true; render() } }, 900)
        vm.load()
        observe(vm) { s ->
            busy = s.busy
            if (s.busy) return@observe
            // 內容沒變就只更新倒數，不重畫整頁（讀螢幕的人才不會每半分鐘被打斷一次）
            val same = loaded && s.alarms == alarms && s.error == error
            alarms = s.alarms; error = s.error; loaded = true
            if (!same || !tick()) render()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { delay(30_000); vm.load() } }
        }
        // 剛起床、手機才連上網路，留言常常晚幾秒才收到：「拆禮物」要跟著出現或改數字
        follow({ c -> WakeStore(c).use { it.get(id) }?.let { giftWords(c, it) } }) { _, first -> if (!first && loaded) render() }
    }

    /** 只更新會走的數字；需要整頁重畫時回傳 false */
    private fun tick(): Boolean {
        val a = alarm ?: return true
        if (a.status == WakeStatus.SCHEDULED) { paper.findViewWithTag<TextView>(PetViews.NOTE)?.text = left(a.triggerAt); return true }
        return a.status != WakeStatus.COMPLETED || leave(requireContext(), a)?.mins == leaveShown
    }

    override fun draw(c: Context) {
        error?.let { e -> put(Paper.note(c, R.color.tint_pink, R.color.ink_rose, R.color.ink_coral, 4).apply { addView(Paper.text(c, e, 16f, R.color.wake_danger)) }, 10) }
        val a = alarm
        if (a == null) { if (loaded) put(muted("這個鬧鐘已經不在了。", 17f), 14) else if (slow) put(muted("讀取中…", 17f), 14); return }
        when {
            hidden(a) -> put(muted("對方沒有分享結果。", 17f), 10)
            a.status == WakeStatus.COMPLETED -> finished(c, a)
            a.status == WakeStatus.SCHEDULED -> waiting(c, a)
            else -> put(PetViews.say(c, when (a.status) {
                WakeStatus.RINGING -> PetPose.WAKE
                WakeStatus.CANCELLED, WakeStatus.DECLINED -> PetPose.IDLE
                in WakeRules.terminals -> PetPose.COMFORT
                else -> PetViews.poseNow()
            }, when (a.status) {
                WakeStatus.ACCEPTED -> "這個鬧鐘還沒排進手機，時間到了不會響。"
                WakeStatus.INVITED -> "${WakeStore.name(a.sender)} 想在 ${stamp(a.triggerAt)} 叫你起床。"
                WakeStatus.RINGING -> "鬧鐘正在響，回去玩完小遊戲就會停。"
                WakeStatus.CANCELLED -> "取消了，這個鬧鐘不會響。"
                WakeStatus.DECLINED -> "已經回絕，這個鬧鐘不會響。"
                else -> "沒關係，下次再一起完成。"
            }), 10)
        }
        actions(c, a)
        if (more) part(3, "詳細資料") { addView(muted(facts(a), 16f), Paper.lp(c, 6)) }
        put(Paper.button(c, if (more) "收起詳細資料" else "詳細資料", R.style.WakeSecondary) { more = !more; render() }, 12)
        // 取消是不能反悔的動作：放最下面、用警示色，按了還要再確認一次
        if (a.status in setOf(WakeStatus.INVITED, WakeStatus.ACCEPTED, WakeStatus.SCHEDULED)) put(Paper.button(c, if (a.snoozed > 0) "不用再叫我了" else "取消這個鬧鐘", R.style.WakeLink) { cancel(c, a) }.apply { setTextColor(Paper.color(c, R.color.wake_danger)); textSize = 17f }, 6)
    }

    /** 「算時間」設的鬧鐘還連著首頁的行程和出門提醒：一起問清楚要不要停，不會只停一半 */
    private fun cancel(c: Context, a: WakeAlarm) {
        // 正在貪睡：鬧鐘已經響過，不是取消，要先講清楚會怎麼記
        if (a.snoozed > 0) {
            Ask(c).setTitle("不用再叫你了？").say("鬧鐘已經響過了。這次會記成「緊急停止」，不算準時起床。" + (if (a.repeat == WakeRepeat.NONE) "" else "\n\n之後${a.repeat.label}照常會響。"))
                .setNegativeButton("照樣叫我", null).setPositiveButton("不用再叫") { _, _ -> vm.cancel(id, actor, false) { vm.load() } }.show()
            return
        }
        val planned = PlanSync.planned(PlanStore(c), a)
        val words = if (a.repeat == WakeRepeat.NONE) "取消後不會再響鈴。" else "這個鬧鐘${a.repeat.label}都會響。取消後，之後每一次都不會響。"
        val box = Ask(c).setTitle("取消這個鬧鐘？").setNegativeButton("保留", null)
        if (planned) box.say("$words\n\n首頁的行程和出門提醒也要停掉嗎？")
            .setPositiveButton("都停掉") { _, _ -> vm.cancel(id, actor, false) {
                inBackground({ PlanSync.stop(it, alarmToo = true) }, after = { vm.load() })
            } }.setNeutralButton("只取消鬧鐘") { _, _ -> vm.cancel(id, actor, false) { vm.load() } }
        else box.say(words).setPositiveButton("取消鬧鐘") { _, _ -> vm.cancel(id, actor, false) { vm.load() } }
        box.show()
    }

    // ---------- 等它響 ----------

    private fun waiting(c: Context, a: WakeAlarm) {
        val now = System.currentTimeMillis()
        put(PetViews.tell(c, PetViews.poseNow(), DayWords.whenIs(a.triggerAt, now), DayWords.clock(a.triggerAt), if (a.snoozed > 0) "再叫你一次" else "叫你起床", left(a.triggerAt, now)), 10)
        putBlocked()
        // 有朋友的驚喜包時，講清楚到時候可能換成他選的（不說是什麼）
        val packs = if (Surprises.target(c, alarms, now)?.id == a.id) runCatching { Surprises.preview(c, alarms)?.nicks?.size ?: 0 }.getOrDefault(0) else 0
        if (packs > 0) put(Paper.note(c, R.color.tint_mint, R.color.ink_mint, R.color.ink_blue, 3).apply {
            addView(Paper.text(c, "有 $packs 個驚喜包", 18f, bold = true)); addView(muted("抽中誰，就用誰的鈴聲和小遊戲；沒有人參加時才用下面你自己選的。"), Paper.lp(c, 2))
        }, 14)
        // 被朋友叫過、正在貪睡時，鬧鐘上套的是朋友的；這裡一律寫自己選的
        val mine = a.mine
        part(1, if (packs > 0) "你自己選的" else "怎麼叫你") {
            addView(Paper.fact(c, WakeLook.tone(mine.tone), "鈴聲", WakeAudio.label(mine.tone)), Paper.lp(c, 10))
            addView(Paper.fact(c, WakeLook.kind(mine.kind), "玩完小遊戲才會停", game(mine.kind, mine.difficulty, mine.count, mine.quiz.size)), Paper.lp(c, 10))
            if (a.repeat != WakeRepeat.NONE) addView(Paper.fact(c, R.drawable.ico_today, "重複", a.repeat.label), Paper.lp(c, 10))
            if (a.buffer >= 5) addView(Paper.fact(c, R.drawable.ico_bed, "可以賴床", "${a.buffer} 分鐘（一次 5 分）"), Paper.lp(c, 10))
        }
    }

    private fun game(a: WakeAlarm) = game(a.kind, a.difficulty, a.count, a.quiz.size)

    // ---------- 起床了 ----------

    private fun finished(c: Context, a: WakeAlarm) {
        val face = PetViews.face(c, PetPose.HAPPY, if (resources.configuration.let { it.screenHeightDp / it.fontScale } < 700f) 78 else 104)
        paper.addView(face, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Paper.dp(c, 8) })
        fun center(v: TextView, top: Int) = put(v.apply { gravity = Gravity.CENTER }, top)
        center(Paper.text(c, CHEERS[(a.finishedAt / 1000 % CHEERS.size).toInt()], 30f, bold = true), 4)
        val wins = alarms.count { it.receiver == a.receiver && it.status == WakeStatus.COMPLETED }
        // 「第幾次成功起床」是這一頁最值得驕傲的數字
        center(Paper.text(c, "第\u00A0$wins\u00A0次成功起床", 22f, R.color.wake_accent, bold = true), 6)
        center(muted(when {
            a.sender.startsWith("remote:") -> "${WakeStore.name(a.sender)} 成功把你叫醒了。"
            a.owner.isNotEmpty() -> "${a.owner} 的驚喜包把你叫醒了。"
            else -> PetRules.doneLine(PetStore(c).name, a.snoozed)
        }, 17f), 6)
        val go = leave(c, a)
        leaveShown = go?.mins
        if (go != null) put(Paper.note(c, R.color.tint_butter, R.color.ink_gold, R.color.ink_coral, 5).apply {
            addView(Paper.fact(c, R.drawable.ico_leave, if (go.mins >= 0) "還有 ${go.mins} 分鐘" else "已經過了 ${-go.mins} 分鐘，先出門吧", "最晚 ${go.clock} 出門"))
            go.prep.forEach { p -> addView(Paper.fact(c, PlanLook.icon(p.name), "${p.mins} 分鐘", p.name), Paper.lp(c, 8)) }
        }, 16)
        val seconds = if (a.startedAt > 0) (a.finishedAt - a.startedAt).coerceAtLeast(0) / 1000 else 0
        put(Paper.flow(c, listOf(
            Triple(R.drawable.ico_clock, "花了", if (seconds >= 600 || (seconds >= 60 && seconds % 60 == 0L)) "${seconds / 60} 分鐘" else if (seconds >= 60) "${seconds / 60} 分 ${seconds % 60} 秒" else "$seconds 秒"),
            if (a.kind == WakeKind.MEMORY) Triple(WakeLook.kind(a.kind), "翻牌", "配對完成") else Triple(WakeLook.kind(a.kind), "答對", "${a.round} 題"),
            Triple(R.drawable.ico_pencil, if (a.kind == WakeKind.MEMORY) "翻錯" else "答錯", "${a.wrong} 次"))), 14)
        if (cheered) return
        cheered = true
        // 只在剛起床時慶祝；之後從紀錄點進來看就不再撒
        if (!Motion.on(c) || System.currentTimeMillis() - a.finishedAt > 2 * 60_000L) return
        // 小寵物彈出來一次，撒一次紙片
        face.scaleX = 0.4f; face.scaleY = 0.4f
        face.animate().scaleX(1f).scaleY(1f).setDuration(650).setInterpolator(OvershootInterpolator(2f)).start()
        requireActivity().findViewById<ViewGroup>(android.R.id.content).addView(ConfettiView(c).also { v -> v.post { v.play() } }, ViewGroup.LayoutParams(-1, -1))
    }

    private fun leave(c: Context, a: WakeAlarm): Leave? = runCatching {
        val p = PlanStore(c)
        // 重複鬧鐘每一次的編號不同，要認得是同一個，而且算的是那一天的出門時間
        val at = (if (PlanSync.planned(p, a)) PlanSync.plan(p, alarm = a) else null)?.leaveAt ?: return null
        val mins = Math.floorDiv(at - System.currentTimeMillis(), 60_000L)
        if (mins < -120) null else Leave(WakeTime.clock(at, TimeZone.getDefault()), mins, p.last.prep)
    }.getOrNull()

    // ---------- 按鈕 ----------

    private fun actions(c: Context, a: WakeAlarm) {
        fun main(label: String, top: Int = 18, click: () -> Unit) = put(Paper.button(c, label, R.style.WakePrimary) { if (!busy) click() }, top)
        fun side(label: String, click: () -> Unit) = put(Paper.button(c, label, R.style.WakeSecondary) { if (!busy) click() }, 10)
        val mine = actor == a.receiver
        if (a.status == WakeStatus.INVITED && mine) {
            main("好，到時候叫我") { vm.accept(id, actor) { vm.load() } }
            side("不用了") { vm.cancel(id, actor, true) { vm.load() } }
        }
        if (a.status == WakeStatus.ACCEPTED && mine) { if (WakeScheduler.exact(c)) main("排進手機") { vm.restore { vm.load() } } else main("去開「鬧鐘和提醒」") { open(RingCheckFragment()) } }
        if (a.status == WakeStatus.RINGING && mine) main("回去關鬧鐘") { open(WakeRingFragment.newInstance(id)) }
        // 起床後才拆得開
        giftWords(c, a)?.let { put(Paper.iconButton(c, R.drawable.ico_gift, it) { open(GiftFragment.newInstance(id)) }, 16) }
        // 有朋友的驚喜包參加時，起床後可以回大家一句話（只能寫一次）
        if (a.status == WakeStatus.COMPLETED && a.owner.isNotEmpty() && a.reply.isEmpty()) put(Paper.iconButton(c, R.drawable.ico_mail, "回朋友一句話") { reply(c) }, 10)
        if (a.status in WakeRules.terminals || a.status == WakeStatus.SCHEDULED) main(when (a.status) { WakeStatus.COMPLETED -> "好，出發"; WakeStatus.SCHEDULED -> "知道了"; else -> "好" }) { home() }
        if (a.status in WakeRules.pending && mine && a.sender == a.receiver && a.snoozed == 0) side("修改這個鬧鐘") { open(WakeEditorFragment.edit(a, PlanSync.planned(PlanStore(c), a))) }
    }

    /** 「拆禮物」按鈕上的字；還沒起床、或沒有東西可以拆就是 null */
    private fun giftWords(c: Context, a: WakeAlarm): String? = runCatching { Surprises.reveal(c, a) }.getOrNull()?.let { n ->
        "拆禮物（" + listOfNotNull("${n.packs.size} 包".takeIf { n.packs.isNotEmpty() }, "${n.notes.size} 則留言".takeIf { n.notes.isNotEmpty() }).joinToString("、") + "）"
    }

    private fun reply(c: Context) {
        val picks = listOf("我起床了，謝謝你！", "醒了醒了，別再叫了", "今天換我請你早餐", "自己寫…")
        Paper.choose(c, "回大家一句話", picks) { which ->
            if (which < picks.size - 1) return@choose send(picks[which])
            val input = Paper.input(c, "最多 ${WakeRules.MAX_REPLY} 字", "", WakeRules.MAX_REPLY) {}
            Paper.dialog(c, "回大家一句話", input, "送出") { input.text.toString().trim().takeIf { it.isNotEmpty() }?.let { send(it) } }
        }
    }

    private fun send(text: String) = inBackground({ c ->
        WakeStore(c).use { it.change(id) { old -> if (old.reply.isEmpty()) old.copy(reply = text.trim().take(WakeRules.MAX_REPLY)) else old } }
        Remote.syncSoon(c)
    }, after = { vm.load() }) { say("記下了，連上網路就會送給他們") }

    private fun facts(a: WakeAlarm): String = buildList {
        add(if (a.sender == a.receiver) "自己設的鬧鐘" else "${WakeStore.name(a.sender)} 叫 ${WakeStore.name(a.receiver)}")
        val zone = TimeZone.getTimeZone(a.zone)
        add("響鈴時間：${stamp(a.firstAt, zone)}")
        add("時區：${ZoneNames.label(a.zone)}")
        if (a.repeat != WakeRepeat.NONE) add("重複：${a.repeat.label}")
        if (a.snoozed > 0) add("貪睡：${a.snoozed} 次" + (RingWords.lastRing(a)?.let { "（${if (a.status == WakeStatus.SCHEDULED) "下一次" else "最後一次"} ${WakeTime.clock(it, zone)}）" } ?: ""))
        if (a.owner.isNotEmpty()) add("今日鬧鐘主人：${a.owner}")
        add("小遊戲：${game(a)}")
        add("鈴聲：${WakeAudio.label(a.tone)}，${if (a.vibrate) "會震動" else "不震動"}")
        if (a.message.isNotBlank()) add("留言：${a.message}")
        if (a.reply.isNotEmpty()) add("你的回覆：${a.reply}")
        if (a.status in WakeRules.terminals && !hidden(a)) {
            add("結束時間：${stamp(a.finishedAt, zone)}")
            if (a.status != WakeStatus.COMPLETED) { add(RingWords.reached(a)); if (a.wrong > 0) add("答錯 ${a.wrong} 次") }
        }
        if (a.sender.startsWith("remote:")) add("這是好友設的鬧鐘，你可以隨時取消。")
    }.joinToString("\n")
}
