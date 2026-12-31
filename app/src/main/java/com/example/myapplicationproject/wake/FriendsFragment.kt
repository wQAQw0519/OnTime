package com.example.myapplicationproject.wake

import com.example.myapplicationproject.ui.Ask
import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplicationproject.BuildConfig
import com.example.myapplicationproject.MainActivity
import com.example.myapplicationproject.R
import com.example.myapplicationproject.remote.Friend
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.follow
import com.example.myapplicationproject.ui.inBackground
import com.example.myapplicationproject.ui.reason
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.ui.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 對方的時區；還不知道就先當成和我一樣 */
private fun zone(id: String): TimeZone = if (id.isEmpty()) TimeZone.getDefault() else TimeZone.getTimeZone(id)

/** 朋友目前的狀況，寫成看得懂的幾行。首頁不會用到，只在「朋友」相關頁面。 */
internal fun friendStatus(c: android.content.Context, f: Friend): String {
    val now = System.currentTimeMillis()
    val target = Surprises.targets(c).firstOrNull { it.owner == f.id }
    val theirs = zone(f.tz)
    val main = when {
        f.iBlock -> "已封鎖"
        !f.allowsMe -> "對方還沒同意讓你叫醒"
        target != null -> {
            "${FriendWords.wakes(target.at, theirs, now)}\n${target.stateLabel}${if (target.snoozed > 0 && target.result.isEmpty()) "，貪睡了 ${target.snoozed} 次" else ""}${if (target.reply.isNotEmpty()) "\n他說：「${target.reply}」" else ""}"
        }
        f.id in Surprises.early(c) -> "他還沒設定起床時間，你先放了驚喜包"
        else -> "他還沒設定起床時間"
    }
    // 他已經換成下一個起床時間了：上一次的結果還是看得到
    val last = Surprises.finished(c)[f.id]?.takeIf { target == null || target.at != it.at }?.takeIf { !f.iBlock && f.allowsMe }
        ?.let { "上次 ${SimpleDateFormat("M/d HH:mm", Locale.TAIWAN).apply { timeZone = theirs }.format(Date(it.at))}：${it.label}${if (it.reply.isNotEmpty()) "\n他說：「${it.reply}」" else ""}" }
    // 知道對方時區就寫出他那邊現在幾點，避免半夜誤叫
    val where = f.tz.takeIf { it.isNotEmpty() }?.let { "${ZoneNames.label(it)}，現\u2060在\u00A0${WakeTime.clock(now, TimeZone.getTimeZone(it))}${WakeTime.nowWord(now, TimeZone.getDefault(), TimeZone.getTimeZone(it))}" }
    return listOfNotNull(main, last, where).joinToString("\n")
}

/** 選好要放驚喜包給誰，進到準備驚喜包的頁面。還沒連線或沒有好友時，帶去「朋友」頁 */
internal fun Fragment.giftForFriends() {
    val c = requireContext()
    val host = activity as? MainActivity ?: return
    val friends = Remote.friends(c)
    val ready = friends.filter { it.allowsMe && !it.iBlock }
    when {
        !Remote.connected(c) -> { toast(if (Remote.open(c)) "先在這裡取個名字，就能加朋友" else "朋友功能還沒開通，自己的鬧鐘現在就能用"); host.showFriendsTab() }
        ready.size == 1 -> open(WakeEditorFragment.pack(listOf(ready.first().id)))
        ready.isNotEmpty() -> {
            // 可以一次選好幾位，大家收到的是同一份
            val picked = BooleanArray(ready.size)
            val times = Surprises.targets(c).associateBy { it.owner }
            val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            ready.forEachIndexed { i, f ->
                val at = times[f.id]?.let { t -> FriendWords.wakes(t.at, zone(t.tz), System.currentTimeMillis()).removePrefix("他").trim() } ?: "還沒設定時間"
                list.addView(Paper.person(c, f.name, at, friends.indexOf(f)) { on -> picked[i] = on }, Paper.lp(c, if (i == 0) 0 else 10))
            }
            Paper.dialog(c, "要放驚喜包給誰？", list, "下一步") {
                val ids = ready.filterIndexed { i, _ -> picked[i] }.map { it.id }
                if (ids.isEmpty()) toast("至少選一位") else open(WakeEditorFragment.pack(ids))
            }
        }
        friends.isEmpty() -> { toast("先加一位好友：把配對碼給他，或輸入他的配對碼"); host.showFriendsTab() }
        else -> Ask(c).setTitle("還要等朋友同意").say("請朋友在他的手機打開「讓他叫醒我」。他同意之後，這裡就能叫醒他。").setPositiveButton("好", null).show()
    }
}

/** 「朋友」分頁：取名字、加好友、看好友幾點起床，幫他準備驚喜包 */
class FriendsFragment : Fragment(R.layout.fragment_friends) {
    private var message = ""

    override fun onViewCreated(v: View, s: Bundle?) {
        val c = requireContext()
        v.findViewById<View>(R.id.wakeCreateFriend).setOnClickListener { Paper.bounce(it); giftForFriends() }
        v.findViewById<View>(R.id.wakeShowCode).setOnClickListener { button -> inBackground({ Remote.pairingCode(it) }, button = button) { code -> showCode(code) } }
        v.findViewById<View>(R.id.wakeEnterCode).setOnClickListener {
            val input = Paper.input(c, "好友的 8 碼配對碼", "", 12) {}.apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS }
            Paper.dialog(c, "輸入配對碼", input, "加好友") {
                val code = input.text.toString()
                inBackground({ Remote.pair(it, code) }, after = { render(v) }) { toast("已加為好友，雙方各自決定要不要讓對方叫醒") }
            }
        }
        // 服務還沒開通：照實說，不問名字也不問網址。測試的人按住標題，才會出現可以填網址的欄位
        val title = v.findViewById<TextView>(R.id.wakeJoinTitle)
        val hint = v.findViewById<TextView>(R.id.wakeJoinHint)
        val form = listOf<View>(v.findViewById(R.id.wakeMyName), v.findViewById(R.id.wakeConnect))
        if (!Remote.open(c)) {
            title.text = "朋友功能還沒開通"
            hint.text = "自己的鬧鐘、算時間和小遊戲現在就能用。"
            form.forEach { it.isVisible = false }
        }
        title.setOnLongClickListener { (form + v.findViewById<View>(R.id.wakeDeveloper)).forEach { it.isVisible = true }; true }
        val url = v.findViewById<EditText>(R.id.wakeServerUrl)
        val name = v.findViewById<EditText>(R.id.wakeMyName).also(Paper::grow)
        url.setText(Remote.url(c))
        name.setText(Remote.myName(c).ifEmpty { com.example.myapplicationproject.pet.PetStore(c).owner })
        v.findViewById<Button>(R.id.wakeConnect).setOnClickListener { button ->
            // 一般人只要填名字：網址用 App 內建的；開發者選項有填才用自訂的
            val u = url.text.toString().trim().ifEmpty { BuildConfig.RELAY_URL }
            val n = name.text.toString()
            when {
                n.isBlank() -> toast("先取個名字")
                u.isEmpty() -> toast("先填伺服器網址")
                else -> inBackground({ Remote.connect(it, u, n) }, after = { render(v) }, button = button) { toast("好了，可以加好友了") }
            }
        }
        Paper.stackIfBig(v.findViewById(R.id.wakeCodes))
        render(v)
        requireActivity().supportFragmentManager.setFragmentResultListener("friends_changed", viewLifecycleOwner) { _, _ -> render(v) }
        // 手機裡存的一變就重畫：剛放好驚喜包、背景同步完，不用等下面那一輪
        follow({ c -> Remote.friends(c).map { it to friendStatus(c, it) } }) { _, first -> if (!first) render(v) }
        // 停在這一頁時每 10 秒同步一次
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    if (Remote.connected(c)) {
                        val error = withContext(Dispatchers.IO) { runCatching { Remote.sync(c.applicationContext) }.exceptionOrNull() }
                        message = error?.let { "${it.reason("連線失敗")}。你的鬧鐘照常會響。" }.orEmpty()
                    }
                    render(v)
                    delay(10_000)
                }
            }
        }
    }

    private var drawn = ""
    private fun render(v: View) {
        val c = context ?: return
        val connected = Remote.connected(c)
        showError(v.findViewById(R.id.wakeError), message.ifEmpty { null })
        v.findViewById<View>(R.id.wakeJoin).isVisible = !connected
        v.findViewById<View>(R.id.wakeCreateFriend).isVisible = connected
        v.findViewById<View>(R.id.wakeFriendsCard).isVisible = connected
        v.findViewById<TextView>(R.id.wakeConnectionHint).text = if (connected) "嗨，${Remote.myName(c)}" else "互相叫起床，也能送驚喜包"
        val all = Remote.friends(c)
        v.findViewById<View>(R.id.wakeFriendsEmpty).isVisible = all.isEmpty()
        // 內容沒變就不重畫，讀螢幕的工具才不會每 10 秒跳一次
        val lines = all.map { it to friendStatus(c, it) }
        val key = lines.joinToString("|") { "${it.first}${it.second}" }
        val list = v.findViewById<LinearLayout>(R.id.wakeFriends)
        if (key == drawn && list.childCount == all.size) return
        drawn = key
        list.removeAllViews()
        lines.forEachIndexed { i, (f, status) ->
            val row = Paper.row(c, R.drawable.ico_friends, f.name, if (f.iAllow && !f.iBlock) "$status\n他可以叫醒你" else status) { open(FriendFragment.newInstance(f.id)) }
            // 第一格換成他的頭像
            row.removeViewAt(0); row.addView(Paper.avatar(c, f.name, i), 0)
            list.addView(row, Paper.lp(c, if (i == 0) 8 else 10))
        }
    }

    private fun showCode(code: String) {
        val c = requireContext()
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(Paper.dp(c, 22), Paper.dp(c, 8), Paper.dp(c, 22), 0) }
        box.addView(Paper.text(c, code.chunked(4).joinToString(" "), 36f).apply { gravity = android.view.Gravity.CENTER; letterSpacing = 0.06f; oneLine = true; setTextIsSelectable(true); contentDescription = "配對碼 " + code.toList().joinToString(" ") }, Paper.lp(c))
        box.addView(Paper.text(c, "10 分鐘內請好友在他的手機輸入，只能用一次。", 16f, R.color.wake_muted), Paper.lp(c, 10))
        Ask(c).setTitle("我的配對碼").setView(box).setPositiveButton("好", null).show()
    }
}

/** 一位朋友：他的起床時間、幫他準備驚喜包、留言，以及我允許他做什麼 */
class FriendFragment : Fragment() {
    companion object { fun newInstance(id: String) = FriendFragment().apply { arguments = Bundle().apply { putString("friend", id) } } }
    private lateinit var paper: LinearLayout
    private lateinit var status: TextView
    /** 畫面上能按的東西是照什麼畫的 */
    private var drawn: Any? = null
    /** 我正在移除他：名單上馬上就沒有他了，但這一頁等伺服器回答才離開，中間不要換成「已經不是好友」 */
    private var removing = false

    override fun onCreateView(i: LayoutInflater, p: ViewGroup?, s: Bundle?): View = Paper.page(requireContext()).let { (scroll, page) -> paper = page; scroll }
    override fun onViewCreated(v: View, s: Bundle?) {
        render()
        // 這一頁開著時他貪睡、收單或起床了，畫面跟著變。底下的「朋友」分頁還在同步，這裡看存好的就行
        follow({ c -> me(c)?.let { (_, f) -> listOf(buttons(c, f), friendStatus(c, f)) } }) { _, first ->
            if (!first) refresh()
            Surprises.seen(requireContext(), requireArguments().getString("friend").orEmpty())
        }
    }

    /** 這位朋友，還有他排第幾個（頭像的顏色照順序）。已經中斷連線就是 null */
    private fun me(c: android.content.Context) = Remote.friends(c).withIndex().firstOrNull { it.value.id == requireArguments().getString("friend") }
    private fun target(c: android.content.Context, f: Friend) = Surprises.targets(c).firstOrNull { it.owner == f.id }
    private fun buttons(c: android.content.Context, f: Friend): Any = target(c, f).let { listOf(f, it?.mine, it?.canNote, f.id in Surprises.early(c)) }

    /** 只有那幾行字變了就只改字，讀螢幕的工具才不會一直跳回最上面；能按的東西變了才整頁重畫 */
    private fun refresh() {
        if (removing) return
        val c = context ?: return
        val f = me(c)?.value
        if (f == null || buttons(c, f) != drawn) render() else status.text = friendStatus(c, f)
    }

    /** 連線動作做完後重畫，並讓朋友清單也更新 */
    private fun change(done: String, block: (android.content.Context) -> Unit) = inBackground(block, ::changed) { toast(done) }
    /** 同意和封鎖是我自己的決定，連不上也算數；只是照實說伺服器還不知道 */
    private fun decide(done: String?, block: (android.content.Context) -> Boolean) = inBackground(block, ::changed) { told -> (if (told) done else FriendWords.later())?.let(::toast) }
    private fun changed() {
        activity?.supportFragmentManager?.setFragmentResult("friends_changed", Bundle())
        render()
    }
    /** 不管伺服器怎麼說，這支手機已經沒有他了：說清楚結果，回到名單 */
    private fun remove(f: Friend, button: View) {
        removing = true
        inBackground({ runCatching { Remote.unfriend(it, f.id) } }, button = button) { told ->
            toast(told.fold({ if (it) "已移除${f.name}" else FriendWords.removedLater() }, { it.reason() }))
            activity?.supportFragmentManager?.setFragmentResult("friends_changed", Bundle())
            back()
            removing = false   // 剛好切到別的 App，這時退不回去：再打開時就寫「已經不是好友」
        }
    }

    /** 他中斷連線或移除我了：可能是點到以前的通知，也可能是我在準備驚喜包時他離開的。這一頁還在打開，不能自己退回去（會閃退），也要讓人知道他怎麼不見了 */
    private fun gone(c: android.content.Context) {
        paper.removeAllViews()
        paper.addView(Paper.back(c) { back() }, LinearLayout.LayoutParams(-2, -2))
        paper.addView(Paper.title(c, "已經不是好友"), Paper.lp(c, 6))
        paper.addView(Paper.text(c, "他已經不在你的好友名單裡，可能是他中斷連線，或移除了好友。想再互相叫起床，重新交換一次配對碼就好。", 17f), Paper.lp(c, 14))
    }

    private fun render() {
        val c = requireContext()
        val (index, f) = me(c) ?: return gone(c)
        drawn = buttons(c, f)
        paper.removeAllViews()
        paper.addView(Paper.back(c) { back() }, LinearLayout.LayoutParams(-2, -2))
        paper.addView(LinearLayout(c).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(Paper.avatar(c, f.name, index, 76))
            addView(Paper.title(c, f.name), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Paper.dp(c, 16) })
        }, Paper.lp(c, 6))
        status = Paper.text(c, friendStatus(c, f), 17f)
        paper.addView(status, Paper.lp(c, 14))

        val target = target(c, f)
        val mine = target?.mine.orEmpty().isNotEmpty() || f.id in Surprises.early(c)
        if (f.allowsMe && !f.iBlock) {
            paper.addView(Paper.button(c, if (mine) "修改我的驚喜包" else "幫他準備驚喜包", R.style.WakePrimary) { open(WakeEditorFragment.pack(listOf(f.id))) }, Paper.lp(c, 18))
            if (target?.canNote == true) paper.addView(Paper.button(c, "留言叫他起床", R.style.WakeSecondary) { note(f) }, Paper.lp(c, 10))
            if (mine && target?.mine != "in") paper.addView(Paper.button(c, "收回我的驚喜包", R.style.WakeLink) { change("已收回") { Surprises.withdrawPack(it, f.id) } }, LinearLayout.LayoutParams(-2, -2).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
        } else if (!f.iBlock) paper.addView(Paper.text(c, "請他在自己的手機點你的名字，打開「讓他叫醒我」。他同意之後，你才能幫他準備驚喜包。", 16f, R.color.wake_muted), Paper.lp(c, 8))

        f.stats?.let { s ->
            val part = Paper.section(c, 2)
            part.addView(Paper.text(c, "他的起床統計", 21f))
            part.addView(Paper.text(c, listOfNotNull(
                if (s.rate >= 0) "準時率 ${s.rate}%（共 ${s.total} 次鬧鐘）" else "還沒有紀錄",
                if (s.avg >= 0) "平均 ${WakeStats.clock(s.avg)} 起床（他當地時間）" else null,
                "貪睡 ${s.snoozes} 次", if (s.streak > 0) "連續 ${s.streak} 天準時" else null).joinToString("\n"), 17f), Paper.lp(c, 4))
            part.addView(Paper.text(c, "這是他同意給你看的摘要，他可以隨時關掉。", 14f, R.color.wake_muted), Paper.lp(c, 6))
            paper.addView(part, Paper.lp(c, 20))
        }

        val rights = Paper.section(c, 1)
        rights.addView(Paper.text(c, "我允許他做什麼", 21f))
        if (f.iBlock) rights.addView(Paper.text(c, "已封鎖：他不能叫醒你，也看不到你的任何狀態。", 16f, R.color.wake_muted), Paper.lp(c, 4))
        else {
            rights.addView(Paper.switch(c, "讓他叫醒我", FriendWords.consent(Surprises.shareSnooze(c)), f.iAllow) { on ->
                decide(null) { Remote.permission(it, f.id, on, false) }
                if (on) askExactAlarm()
            }, Paper.lp(c, 6))
            rights.addView(Paper.switch(c, "讓他看我的起床統計", "只有準時率、平均起床時間、貪睡次數和連續準時天數。看不到每一天的紀錄和行程。", f.iShare) { on ->
                decide(if (on) "已同意" else "已關閉，伺服器上的也刪掉了") { Remote.shareStats(it, f.id, on) }
            }, Paper.lp(c, 10))
        }
        paper.addView(rights, Paper.lp(c, 20))
        fun last(text: CharSequence, color: Int, click: (View) -> Unit) {
            lateinit var button: Button
            button = Paper.button(c, text, R.style.WakeLink) { click(button) }.apply { setTextColor(Paper.color(c, color)) }
            paper.addView(button, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Paper.dp(c, 12); gravity = android.view.Gravity.CENTER_HORIZONTAL })
        }
        if (f.iBlock) last("解除封鎖", R.color.wake_muted) { decide(null) { Remote.permission(it, f.id, false, false) } }
        else last(Paper.air("封鎖${f.name}"), R.color.wake_danger) {
            Ask(c).setTitle(Paper.air("封鎖${f.name}？")).say(FriendWords.block())
                .setNegativeButton("取消", null).setPositiveButton("封鎖") { _, _ -> decide(null) { Remote.permission(it, f.id, false, true) } }.show()
        }
        last("移除好友", R.color.wake_danger) { button ->
            Ask(c).setTitle(Paper.air("移除${f.name}？")).say(FriendWords.remove())
                .setNegativeButton("取消", null).setPositiveButton("移除") { _, _ -> remove(f, button) }.show()
        }
    }

    /** 錄語音留言時才問麥克風；答應了就接著錄，不用再按一次 */
    private var afterMic: ((Boolean) -> Unit)? = null
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { afterMic?.invoke(it); afterMic = null }

    /** 留言叫他起床：文字、貼圖或一段短語音。他貪睡後下一次響鈴會先聽到。 */
    private fun note(f: Friend) {
        val c = requireContext()
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(Paper.dp(c, 22), Paper.dp(c, 8), Paper.dp(c, 22), 0) }
        val input = Paper.input(c, "打一句話，例如：快起來！", "", 200) {}
        box.addView(input, Paper.lp(c))
        var sticker = ""
        val stickers = listOf("⏰", "🐓", "💦", "🔥", "🥱", "🙏")
        val row = LinearLayout(c)
        val buttons = stickers.map { s -> Paper.text(c, s, 24f).apply { gravity = android.view.Gravity.CENTER; background = ContextCompat.getDrawable(c, R.drawable.day_chip); isClickable = true; isFocusable = true; contentDescription = "貼圖 $s" } }
        buttons.forEachIndexed { i, b ->
            b.setOnClickListener { sticker = if (sticker == stickers[i]) "" else stickers[i]; buttons.forEachIndexed { j, x -> x.isSelected = sticker == stickers[j]; x.contentDescription = "貼圖 ${stickers[j]}" + if (x.isSelected) "，已選" else "" } }
            row.addView(b, LinearLayout.LayoutParams(0, Paper.dp(c, 48), 1f).apply { if (i > 0) marginStart = Paper.dp(c, 4) })
        }
        box.addView(row, Paper.lp(c, 12))
        var recorder: MediaRecorder? = null
        var recorded = false
        lateinit var voice: Button
        fun stop() {
            val r = recorder ?: return
            recorder = null
            recorded = runCatching { r.stop() }.isSuccess // 一按就停，什麼都還沒錄到時會失敗
            r.release()
            voice.text = if (recorded) "已錄好，點一下重錄" else "沒有錄到聲音，點一下重錄"
        }
        fun start() {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(c) else @Suppress("DEPRECATION") MediaRecorder()
            runCatching {
                r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(32_000); r.setAudioSamplingRate(22_050); r.setOutputFile(WakeAudio.recording(c, "rec:note-out").path); r.setMaxDuration(15_000)
                r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stop() }
                r.prepare(); r.start(); recorder = r; recorded = false; voice.text = "錄音中…點一下停止"
            }.onFailure { r.release(); toast("現在無法錄音") }
        }
        voice = Paper.button(c, "錄一段語音（最多 15 秒）", R.style.WakeSecondary) {
            if (recorder != null) stop()
            else if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
            else { afterMic = { ok -> if (ok) start() else toast("沒有麥克風權限就不能錄音，可以打字或選貼圖") }; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
        }
        // 對方不收錄音就不列出語音
        voice.isVisible = Surprises.targets(c).firstOrNull { it.owner == f.id }?.voice != false
        box.addView(voice, Paper.lp(c, 12))
        box.addView(Paper.text(c, "他貪睡後，下一次響鈴會先播你的語音，或由手機念出你打的字。", 15f, R.color.wake_muted), Paper.lp(c, 8))
        val window = Ask(c).setTitle(Paper.air("留言給${f.name}")).setView(box).setNegativeButton("取消", null).setPositiveButton("送出", null)
            .setOnDismissListener { afterMic = null; stop() }.show()
        // 送出去了才關。還沒寫就按、或連不上，寫好的都留著
        window.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
            stop()
            val text = input.text.toString().trim()
            if (text.isEmpty() && sticker.isEmpty() && !recorded) return@setOnClickListener toast("先打字、選貼圖或錄音")
            val nick = Surprises.myPack(c, f.id)?.nick.orEmpty()
            val said = if (recorded) "rec:note-out" else null
            inBackground({ Surprises.sendNote(it, f.id, nick, text, sticker, said) }, ::changed, button) { toast("送出了，他下一次響鈴前會收到"); window.dismiss() }
        }
    }
}
