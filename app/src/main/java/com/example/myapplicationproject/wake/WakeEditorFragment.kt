package com.example.myapplicationproject.wake

import com.example.myapplicationproject.ui.Ask
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.PaperFragment
import com.example.myapplicationproject.PlanFragment
import com.example.myapplicationproject.R
import com.example.myapplicationproject.remote.Friend
import com.example.myapplicationproject.remote.Refused
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.WakeLook
import com.example.myapplicationproject.ui.inBackground
import com.example.myapplicationproject.ui.reason
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.ui.toast
import com.example.myapplicationproject.utils.DayWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 幫自己設鬧鐘、修改已經設好的鬧鐘、幫「算時間」換鈴聲和小遊戲，或幫好友準備驚喜包（可一次選好幾位）。
 * 驚喜包只選「怎麼叫」：幾點響由對方決定，這一頁不會出現任何可以改時間的東西。
 */
class WakeEditorFragment : PaperFragment("") {
    companion object {
        /** 換好鈴聲和小遊戲之後，用這個名字交回給「算時間」 */
        const val STYLE = "wake_style"
        fun newInstance() = WakeEditorFragment()
        fun pack(friends: List<String>) = WakeEditorFragment().apply { arguments = Bundle().apply { putStringArrayList("pack", ArrayList(friends)) } }
        fun style(now: WakeOwn) = WakeEditorFragment().apply { arguments = Bundle().apply { putString(STYLE, WakeStore.encode(now).toString()) } }
        /** planned：這是「算時間」設的，幾點響不能在這裡改，不然首頁的出門時間就對不上 */
        fun edit(alarm: WakeAlarm, planned: Boolean) = WakeEditorFragment().apply { arguments = Bundle().apply { putString("edit", WakeStore.encode(alarm)); putBoolean("planned", planned) } }
        /** 還沒按「更多鈴聲」時看得到幾種內建鈴聲 */
        private const val FRONT = 5
        private val LEVELS = listOf(WakeDifficulty.EASY, WakeDifficulty.NORMAL, WakeDifficulty.HARD)
    }

    private val vm: WakeViewModel by viewModels()
    private val packIds: List<String> by lazy { arguments?.getStringArrayList("pack").orEmpty() }
    private val packMode get() = packIds.isNotEmpty()
    private val styleMode get() = arguments?.containsKey(STYLE) == true
    /** 正在修改的鬧鐘；不是修改就是 null */
    private val editing: WakeAlarm? by lazy { arguments?.getString("edit")?.let { WakeStore.decode(it) } }
    private val planned get() = arguments?.getBoolean("planned") == true
    /** 這一頁可不可以改幾點響 */
    private val timed get() = !packMode && !styleMode && !planned

    // 畫面上的每一個選擇
    /** 選的是當地幾月幾日的幾點幾分。頁面開著時換了時區，還是這個鐘點；日光節約那天可能沒有這個鐘點，實際會往後順延 */
    private var wall = ""
    /** 不照上面換算的時刻：「1 分鐘後響」不是整分 */
    private var exact: Long? = null
    private val ringAt get() = exact ?: WakeTime.instant(wall, TimeZone.getDefault())!!
    private var dayPicked = false // 自己挑過日期，就不再自動幫他挑最近的一天
    private var tone = ""
    private var kind = WakeKind.MATH
    private var level = WakeDifficulty.EASY
    private var style = WakeDifficulty.EASY
    private var max = 20
    private var pairs = 4
    private var count = 3
    private var quiz = ""
    private var repeat = WakeRepeat.NONE
    private var buffer = 0
    private var message = ""
    private var name = ""
    private var nick = ""
    private var remind = true
    private var vibrate = true
    private var fadeIn = false
    private var more = false
    private var allTones = false

    private var audio: WakeAudio? = null
    private var previewJob: Job? = null
    private var recorder: MediaRecorder? = null
    /** 剛剛按了停止，但是什麼都沒錄到 */
    private var missed = false
    private lateinit var error: TextView
    private lateinit var choice: TextView
    private lateinit var save: Button

    override fun heading() = if (packMode) "準備驚喜包" else if (styleMode) "換鈴聲和小遊戲" else if (editing != null) "修改鬧鐘" else "幫自己設鬧鐘"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) { restore(state); return }
        wall = WakeTime.picked("07:00", null, System.currentTimeMillis() + 60_000, TimeZone.getDefault()) // 預設明早 7 點（今天還沒到 7 點就是今天）
        tone = tones().first()
        arguments?.getString(STYLE)?.let { fill(WakeStore.own(JSONObject(it))) }
        editing?.let { a ->
            val zone = TimeZone.getDefault()
            wall = if (a.zone == zone.id && a.wall.isNotEmpty()) a.wall else WakeTime.wall(a.triggerAt, zone)
            exact = a.triggerAt.takeIf { it != ringAt } // 只換鈴聲、不改時間的，照它原本的時刻
            repeat = a.repeat; buffer = a.buffer; name = a.name; fadeIn = a.fadeIn
            // 不是最近的那一天，就是自己挑過日期：只改鐘點時不要換成別天
            dayPicked = WakeTime.picked(wall.takeLast(5), null, System.currentTimeMillis(), zone) != wall
            fill(a.mine)
        }
        if (!packMode) return
        val c = requireContext()
        val old = packIds.firstNotNullOfOrNull { Surprises.myPack(c, it) }
        nick = old?.nick ?: Remote.myName(c)
        if (old != null) fill(WakeOwn(old.message, old.tone, old.vibrate, old.kind, old.difficulty, old.count, old.custom, old.quiz))
    }

    /** 先照已經選過的填好；錄音已經不在的就不選它 */
    private fun fill(o: WakeOwn) {
        if (o.tone in tones()) tone = o.tone
        kind = o.kind; level = o.difficulty; count = o.count; message = o.message; vibrate = o.vibrate
        max = o.custom.max; style = o.custom.style; pairs = o.custom.pairs
        quiz = o.quiz.joinToString("\n") { "${it.q}=${it.a}" }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("wall", wall); out.putLong("exact", exact ?: 0L); out.putBoolean("dayPicked", dayPicked); out.putString("tone", tone)
        out.putString("kind", kind.name); out.putString("level", level.name); out.putString("style", style.name)
        out.putInt("max", max); out.putInt("pairs", pairs); out.putInt("count", count); out.putString("quiz", quiz)
        out.putString("repeat", repeat.name); out.putInt("buffer", buffer); out.putString("message", message); out.putString("name", name)
        out.putString("nick", nick); out.putBoolean("remind", remind); out.putBoolean("vibrate", vibrate); out.putBoolean("fadeIn", fadeIn)
        out.putBoolean("more", more); out.putBoolean("allTones", allTones)
    }

    private fun restore(s: Bundle) {
        wall = s.getString("wall").orEmpty(); exact = s.getLong("exact").takeIf { it > 0 }; dayPicked = s.getBoolean("dayPicked"); tone = s.getString("tone").orEmpty().let { if (it in tones()) it else tones().first() }
        kind = WakeKind.valueOf(s.getString("kind") ?: "MATH"); level = WakeDifficulty.valueOf(s.getString("level") ?: "EASY"); style = WakeDifficulty.valueOf(s.getString("style") ?: "EASY")
        max = s.getInt("max", 20); pairs = s.getInt("pairs", 4); count = s.getInt("count", 3); quiz = s.getString("quiz").orEmpty()
        repeat = WakeRepeat.valueOf(s.getString("repeat") ?: "NONE"); buffer = s.getInt("buffer"); message = s.getString("message").orEmpty(); name = s.getString("name").orEmpty()
        nick = s.getString("nick").orEmpty(); remind = s.getBoolean("remind", true); vibrate = s.getBoolean("vibrate", true); fadeIn = s.getBoolean("fadeIn")
        more = s.getBoolean("more"); allTones = s.getBoolean("allTones")
    }

    /** 可以選的鈴聲：匯入的、自己錄的排最前面 */
    private fun tones(): List<String> =
        listOf(WakeAudio.MY_MUSIC, WakeAudio.MY_RECORDING).filter { voiceOk && WakeAudio.recording(requireContext(), it).length() > 0 } + WakeAudio.ids
    /** 對方不收錄音的話，錄音和匯入的音樂都不列出來 */
    private val voiceOk get() = packIds.none { id -> Surprises.targets(requireContext()).firstOrNull { it.owner == id }?.voice == false }

    // ---------- 畫面 ----------

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val c = requireContext()
        audio = WakeAudio(c)
        val page = super.onCreateView(inflater, container, state).apply { setPadding(paddingLeft, paddingTop, paddingRight, 0) } // 捲到底時紙直接接到底部那一條
        error = Paper.text(c, "", 16f, R.color.wake_danger).apply { gravity = Gravity.CENTER; isVisible = false; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val short = Paper.short(c)
        choice = muted("", if (short) 14f else 15f).apply { gravity = Gravity.CENTER; maxLines = if (Paper.bigText(c)) 3 else 2; ellipsize = TextUtils.TruncateAt.END }
        save = Paper.button(c, if (packMode) "放進驚喜包" else if (styleMode) "就用這個" else if (editing != null) "改好了" else "設好了", R.style.WakePrimary) { check() }.apply { id = R.id.wakeSave; if (short) { minHeight = Paper.dp(c, 54); minimumHeight = minHeight } } // 螢幕矮時底部這條薄一點，內容才露得出來
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(Paper.bar(c).apply { addView(error, Paper.lp(c)); addView(choice, Paper.lp(c)); addView(save, Paper.lp(c, 6)) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = -Paper.dp(c, 26) }) // 波浪邊疊在內容上面，下緣剛好貼到螢幕底
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        observe(vm) { state -> showError(error, state.error); save.isEnabled = !state.busy }
    }

    override fun draw(c: Context) {
        settle()
        if (packMode) friends(c) else if (timed) whenToRing(c)
        if (planned) put(Paper.note(c, R.color.tint_lilac, R.color.ink_violet, R.color.ink_rose, 5).apply {
            addView(Paper.text(c, "${DayWords.whenIs(ringAt, System.currentTimeMillis())} ${DayWords.clock(ringAt)} 是照行程算出來的，在這裡只換鈴聲和小遊戲。", 17f))
            addView(Paper.button(c, "要改幾點響，去「算時間」改", R.style.WakeSecondary) { open(PlanFragment()) }, Paper.lp(c, 10))
        }, 10)
        ringtones(c)
        games(c)
        if (!packMode) put(Paper.button(c, if (more) "收起更多設定" else (listOf("更多設定") + if (timed) listOf("（重複、", "賴床、", "留言、", "難度）") else listOf("（留言、", "難度、", "震動）")).joinToString("") { Paper.hold(it) }, R.style.WakeSecondary) { more = !more; render() }.apply { id = R.id.wakeMore }, 20)
        // 留言、難度、題數都是驚喜包的內容，直接攤開
        if (more || packMode) extras(c)
        // 固定在底部的那一條寫出目前選了什麼，不用捲上捲下也知道
        val now = System.currentTimeMillis()
        choice.text = Paper.words(listOfNotNull(if (packMode || styleMode) null else "${DayWords.whenIs(ringAt, now)} ${DayWords.clock(ringAt)}", WakeAudio.label(tone), kind.label))
    }

    private fun whenToRing(c: Context) {
        val now = System.currentTimeMillis()
        val label = if (DayWords.days(ringAt, now) in 0..2) DayWords.whenIs(ringAt, now) else DayWords.part(Calendar.getInstance().apply { timeInMillis = ringAt }.get(Calendar.HOUR_OF_DAY))
        put(Paper.clock(c, R.drawable.ico_alarm, DayWords.clock(ringAt), label) { pickTime(c) }, 14)
        put(Paper.button(c, Paper.words(listOf(SimpleDateFormat("M 月 d 日 EEE", Locale.TAIWAN).format(Date(ringAt)), "改日期")), R.style.WakeSecondary) { pickDate(c) }, 10)
        val mine = wall.takeLast(5)
        if (exact == null && DayWords.clock(ringAt) != mine) put(muted("那天的時鐘會往前撥，沒有 $mine，所以 ${Paper.hold("${DayWords.clock(ringAt)} 響。")}" + if (repeat == WakeRepeat.NONE) "" else "之後照樣 ${Paper.hold("$mine 響。")}"), 8)
    }

    /** 沒自己挑過日期，選的就是這個鐘點的下一次。頁面開著時剛好過了（06:50 打開、選到 07:10）就換成明天。有換就回傳 true */
    private fun settle(): Boolean = (!dayPicked && exact == null && ringAt <= System.currentTimeMillis()).also {
        if (it) wall = WakeTime.picked(wall.takeLast(5), null, System.currentTimeMillis(), TimeZone.getDefault())
    }

    private fun pickTime(c: Context) {
        Paper.time(c, "幾點叫你", wall.substring(11, 13).toInt(), wall.takeLast(2).toInt()) { h, m ->
            // 沒自己挑過日期，就用這個鐘點的下一次（今晚的 22:30 不該變成明晚）
            wall = WakeTime.picked("%02d:%02d".format(Locale.US, h, m), if (dayPicked) wall.take(10) else null, System.currentTimeMillis(), TimeZone.getDefault())
            exact = null; render()
        }
    }

    private fun pickDate(c: Context) {
        Paper.date(c, "哪一天", ringAt) { day -> wall = "%tF".format(Locale.US, day) + wall.drop(10); exact = null; dayPicked = true; render() }
    }

    /** 驚喜包：給誰、對方幾點起床（只能看）、轉盤上的暱稱 */
    private fun friends(c: Context) {
        val names = Remote.friends(c).filter { it.id in packIds }.joinToString("、") { it.name }.ifEmpty { "朋友" }
        put(Paper.text(c, "給 $names", 21f), 6)
        // 不放進框裡：有框會像可以改的輸入框
        put(Paper.fact(c, R.drawable.ico_alarm, "時間由他決定", packTimes(c)), 10)
        put(muted("轉盤上顯示的暱稱（可以用 emoji）", 15f), 18)
        put(Paper.input(c, "你的暱稱", nick, 24) { nick = it }, 6)
        if (packIds.any { id -> Surprises.targets(c).none { it.owner == id } }) put(Paper.switch(c, "提醒他設定起床時間", "他還沒設，設好了才會收到你的驚喜包。", remind) { remind = it }, 8)
    }

    private fun pick(c: Context, icon: Int, label: String, on: Boolean, click: () -> Unit): LinearLayout =
        Paper.tile(c, icon, label, 60, 15f) { click() }.also { Paper.mark(it, label, on) }

    private fun ringtones(c: Context) = part(1, "鈴聲") {
        addView(muted("點一個就會播給你聽", 15f), Paper.lp(c, 2))
        val all = tones()
        val front = all.size - WakeAudio.ids.size + FRONT
        // 前幾個一直看得到；其餘收在「更多鈴聲」後面，但選中的那個一定露出來
        val shown = all.filterIndexed { i, id -> i < front || allTones || id == tone }
        val tiles = shown.map { id -> pick(c, WakeLook.tone(id), WakeAudio.label(id), id == tone) { tone = id; render(); preview() } }
        addView(Paper.grid(c, tiles + Paper.tile(c, R.drawable.ico_drawer, if (allTones) "收起來" else "更多鈴聲", 60, 15f) { allTones = !allTones; render() }), Paper.lp(c, 12))
        if (voiceOk) addView(Paper.pair(c,
            Paper.iconButton(c, R.drawable.ico_mic, if (recorder != null) "停止（最長 2 分鐘）" else if (WakeAudio.MY_RECORDING in all) "重新錄音" else "錄我的聲音") { record() },
            Paper.iconButton(c, R.drawable.ico_song, "匯入音樂") { stopRecording(); audio?.stop(); pickMusic.launch("audio/*") }), Paper.lp(c, 12))
        if (missed) addView(muted("剛剛沒有錄到聲音，再按一次重錄", 15f), Paper.lp(c, 6))
    }

    private fun games(c: Context) = part(2, "要做什麼才能關掉") {
        addView(muted(when (kind) {
            WakeKind.MATH -> "算對幾題小算術才能關。"
            WakeKind.MEMORY -> "翻出相同水果才能關。"
            WakeKind.COLOR -> "分清楚字和顏色才能關。"
            WakeKind.MIXED -> "數學、翻牌、顏色輪流來。"
            WakeKind.QUIZ -> "答對你出的題目才能關。答錯 3 次會給提示。"
        }, 15f), Paper.lp(c, 2))
        addView(Paper.grid(c, WakeKind.entries.map { k -> pick(c, WakeLook.kind(k), k.label, k == kind) { kind = k; render() } }), Paper.lp(c, 12))
        if (kind != WakeKind.QUIZ) return@part
        addView(Paper.text(c, "你的題目", 17f), Paper.lp(c, 16))
        addView(muted("一行一題，寫成「題目=答案」，最多 10 題", 15f), Paper.lp(c, 2))
        addView(Paper.lines(c, "我最愛喝什麼=珍奶", quiz, 1200, 3) { quiz = it }, Paper.lp(c, 8))
    }

    private fun extras(c: Context) = part(3, if (packMode) "留言和難度" else "更多設定") {
        fun label(text: String, hint: String = "") {
            addView(Paper.text(c, text, 17f), Paper.lp(c, 18))
            if (hint.isNotEmpty()) addView(muted(hint, 15f), Paper.lp(c, 2))
        }
        fun <T> choose(values: List<T>, now: T, words: (T) -> String, set: (T) -> Unit) =
            addView(Paper.chips(c, values.map(words), { values[it] == now }) { set(values[it]); render() }, Paper.lp(c, 8))
        if (timed) {
            label("要不要重複")
            choose(WakeRepeat.entries, repeat, { it.label }) { repeat = it }
            label("可以賴床多久", "貪睡一次 5 分鐘，只能用這裡留的時間。")
            choose(listOf(0, 5, 10, 15), buffer, { if (it == 0) "不賴床" else "$it 分" }) { buffer = it }
        }
        label(if (packMode) "留一句話給他" else "留一句話", "響鈴的時候會顯示。")
        addView(Paper.lines(c, if (packMode) "例如：再不起來我要打給你了" else "例如：快起來，早餐我請", message, 200, 1) { message = it }.apply { id = R.id.wakeMessage }, Paper.lp(c, 8))
        if (kind != WakeKind.QUIZ) {
            label("難度")
            choose(WakeDifficulty.entries, level, { it.label }) { level = it }
            if (level == WakeDifficulty.CUSTOM) {
                if (kind != WakeKind.MEMORY) { label("題型比照"); choose(LEVELS, style, { it.label }) { style = it } }
                if (kind == WakeKind.MATH || kind == WakeKind.MIXED) addView(Paper.stepper(c, 0, "算術最大的數字", max, 5, 5, 99, "") { max = it }, Paper.lp(c, 14))
                if (kind == WakeKind.MEMORY || kind == WakeKind.MIXED) addView(Paper.stepper(c, 0, "翻牌要配幾對", pairs, 1, 2, 6, "對") { pairs = it }, Paper.lp(c, 14))
            }
            if (kind != WakeKind.MEMORY) addView(Paper.stepper(c, 0, if (kind == WakeKind.MIXED) "要玩幾個" else "要答對幾題", count, 1, 1, WakeRules.MAX_COUNT, if (kind == WakeKind.MIXED) "個" else "題") { count = it }, Paper.lp(c, 14))
        }
        if (timed) {
            label("鬧鐘名稱（可不填）")
            addView(Paper.input(c, "起床啦", name, 60) { name = it }.apply { id = R.id.wakeName }, Paper.lp(c, 8))
        }
        addView(Paper.switch(c, "響鈴時震動", "", vibrate) { vibrate = it }, Paper.lp(c, 12))
        if (packMode || styleMode) return@part
        addView(Paper.switch(c, "鈴聲由小漸大", "", fadeIn) { fadeIn = it }, Paper.lp(c, 2))
        if (editing == null) addView(Paper.button(c, "想先試試？改成 1 分鐘後響", R.style.WakeSecondary) { exact = (System.currentTimeMillis() + 60_000).also { wall = WakeTime.wall(it, TimeZone.getDefault()) }; render(); say("改成 1 分鐘後響了，按「設好了」就會開始等") }.apply { id = R.id.wakeSoon }, Paper.lp(c, 14))
    }

    // ---------- 試聽、錄音、匯入 ----------

    private fun preview() {
        previewJob?.cancel()
        // 試聽要聽到選的那一個；放不出來就直說，不偷偷換成別的
        if (audio?.play(tone, false, fallback = false) != true) say("這個鈴聲放不出來，請換一個")
        previewJob = viewLifecycleOwner.lifecycleScope.launch { delay(5000); audio?.stop() }
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else say("沒有麥克風權限就無法錄音，可以改用內建鈴聲")
    }
    private fun record() = when {
        recorder != null -> stopRecording()
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> startRecording()
        else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun startRecording() {
        audio?.stop()
        val target = WakeAudio.recording(requireContext(), "rec:draft")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(requireContext()) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1); r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(64000)
            r.setMaxDuration(120_000)
            r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopRecording() }
            r.setOutputFile(target.path)
            r.prepare(); r.start()
            recorder = r; missed = false
            render()
        } catch (_: Exception) {
            r.release(); say("無法錄音，請確認麥克風沒被其他 App 占用")
        }
    }

    private fun stopRecording() {
        val r = recorder ?: return
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val c = context ?: return
        val draft = WakeAudio.recording(c, "rec:draft")
        missed = !(ok && draft.length() > 0 && draft.renameTo(WakeAudio.recording(c, WakeAudio.MY_RECORDING)))
        if (!missed) tone = WakeAudio.MY_RECORDING
        draft.delete()
        render()
    }

    private val pickMusic = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) importMusic(uri) }
    private fun importMusic(uri: Uri) {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val draft = WakeAudio.recording(app, "rec:import")
                runCatching {
                    val size = app.contentResolver.openInputStream(uri)!!.use { input -> draft.outputStream().use { out ->
                        val chunk = ByteArray(65536); var total = 0L
                        while (total <= WakeAudio.MAX_IMPORT) { val n = input.read(chunk); if (n < 0) break; out.write(chunk, 0, n); total += n }
                        total
                    } }
                    // 確認真的是能播放的聲音檔再取代舊的
                    val playable = size in 1..WakeAudio.MAX_IMPORT && runCatching { MediaPlayer().run { try { setDataSource(draft.path); prepare(); true } finally { release() } } }.getOrDefault(false)
                    if (playable) draft.renameTo(WakeAudio.recording(app, WakeAudio.MY_MUSIC)) else { draft.delete(); false }
                }.getOrDefault(false).also { draft.delete() }
            }
            if (view == null) return@launch
            if (ok) { tone = WakeAudio.MY_MUSIC; render() }
            Toast.makeText(app, if (ok) "已匯入，排在第一個" else "這個檔案無法當鈴聲（需為手機能播放的聲音檔，30 MB 以內）", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStop() { stopRecording(); previewJob?.cancel(); audio?.stop(); super.onStop() }

    // ---------- 存檔 ----------

    private fun check() {
        stopRecording()
        if (settle()) render()
        val questions = if (kind == WakeKind.QUIZ) WakeRules.parseQuiz(quiz) ?: emptyList() else emptyList()
        // 沒用到的欄位一律用預設值，不會被看不到的舊設定卡住
        val number = if (kind == WakeKind.MEMORY || kind == WakeKind.QUIZ) 3 else count
        val mine = level == WakeDifficulty.CUSTOM && kind != WakeKind.QUIZ
        val custom = WakeCustom(if (mine && (kind == WakeKind.MATH || kind == WakeKind.MIXED)) max else 20, if (mine) style else WakeDifficulty.EASY,
            if (mine && (kind == WakeKind.MEMORY || kind == WakeKind.MIXED)) pairs else 4)
        val title = name.ifBlank { "起床啦" }
        val draft = WakeAlarm("draft", WakeStore.SELF, WakeStore.SELF, ringAt, "", title, message.trim(), tone, vibrate, kind, level, number, true, 0, custom = custom, quiz = questions, fadeIn = fadeIn, repeat = repeat, wall = wall, buffer = buffer)
        WakeRules.validate(draft, System.currentTimeMillis())?.let { say(it); return }
        if (styleMode) { parentFragmentManager.setFragmentResult(STYLE, Bundle().apply { putString(STYLE, WakeStore.encode(draft.mine).toString()) }); back() }
        else if (packMode) confirmPack(Pack("", "me", Remote.myName(requireContext()), nick, tone, vibrate, kind, level, number, custom, questions, message, System.currentTimeMillis()))
        else confirmMine(draft)
    }

    private fun confirmMine(draft: WakeAlarm) {
        val c = requireContext()
        val now = System.currentTimeMillis()
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Paper.dp(c, 24), Paper.dp(c, 6), Paper.dp(c, 24), 0)
            addView(muted(DayWords.whenIs(ringAt, now) + SimpleDateFormat("（M/d EEE）", Locale.TAIWAN).format(Date(ringAt)), 16f))
            addView(Paper.text(c, Nine.fix(DayWords.clock(ringAt)), 46f).apply { includeFontPadding = false }, Paper.lp(c, 2))
            addView(Paper.fact(c, WakeLook.tone(tone), "鈴聲", WakeAudio.label(tone)), Paper.lp(c, 12))
            addView(Paper.fact(c, WakeLook.kind(kind), "玩完小遊戲才會停", game(kind, level, draft.count, draft.quiz.size)), Paper.lp(c, 8))
            if (repeat != WakeRepeat.NONE) addView(muted(repeat.label, 16f), Paper.lp(c, 8))
        }
        val old = editing
        Ask(c).setTitle(if (old == null) "設這個鬧鐘？" else "改成這樣？").setView(box).setNegativeButton("再改一下", null).setPositiveButton(if (old == null) "設好了" else "改好了") { _, _ ->
            askExactAlarm()
            if (old != null) vm.edit(old.id, draft) { back() }
            else vm.create(WakeStore.SELF, WakeStore.SELF, ringAt, wall, draft.name, message, tone, vibrate, kind, level, draft.count, draft.custom, draft.quiz, fadeIn, repeat, buffer = buffer) {
                open(WakeDetailFragment.newInstance(it, WakeStore.SELF), instead = true)
            }
        }.show()
    }

    /** 對方那邊幾點、我這邊幾點、有沒有跨日，一位好友一段 */
    private fun packTimes(c: Context): CharSequence {
        val mine = TimeZone.getDefault()
        val targets = Surprises.targets(c).associateBy { it.owner }
        val friends = Remote.friends(c).associateBy { it.id }
        return packIds.joinToString("\n\n") { id ->
            val who = friends[id]?.name ?: "朋友"
            val t = targets[id] ?: return@joinToString "$who 還沒設定起床時間。\n可以先放，等他設定好就會收到。"
            val zone = t.tz.takeIf { it.isNotEmpty() }?.let { TimeZone.getTimeZone(it) } ?: mine
            val cross = zone.getOffset(t.at) != mine.getOffset(t.at)
            fun short(z: TimeZone) = SimpleDateFormat("M/d EEE HH:mm", Locale.TAIWAN).apply { timeZone = z }.format(Date(t.at)).replace(" ", "\u00A0")
            val limit = listOfNotNull(if (t.maxLevel != WakeDifficulty.HARD) "難度最高「${t.maxLevel.label}」" else null, if (!t.voice) "不收錄音和匯入的音樂" else null)
            // 同一個時區只寫一次時間；不同時區才把兩邊都寫出來
            listOfNotNull(if (cross) "$who ${WakeTime.clock(t.at, zone)} 起床（${ZoneNames.label(zone.id)}）" else "$who ${DayWords.whenIs(t.at, System.currentTimeMillis())} ${WakeTime.clock(t.at, zone)} 起床",
                if (cross) "他那邊 ${short(zone)}\n你這邊 ${short(mine)}${WakeTime.dayWord(WakeTime.dayOffset(t.at, mine, zone)).let { if (it.isEmpty()) "" else "（$it）" }}" else null,
                if (t.closed) "他已經收單了，這次放的會留到下一次。" else null,
                if (limit.isNotEmpty()) "他的底線：${limit.joinToString("、")}" else null).joinToString("\n")
        }
    }

    /** 送出前再看一次。這裡沒有時間可以改。 */
    private fun confirmPack(pack: Pack) {
        val c = requireContext()
        val friends = Remote.friends(c).filter { it.id in packIds }
        val targets = Surprises.targets(c).associateBy { it.owner }
        // 超過對方底線的先擋下來，講清楚是誰的底線
        friends.forEach { f -> targets[f.id]?.let { t ->
            val tooHard = pack.kind != WakeKind.QUIZ && pack.difficulty != WakeDifficulty.CUSTOM && pack.difficulty.ordinal > t.maxLevel.ordinal
            val custom = pack.kind != WakeKind.QUIZ && pack.difficulty == WakeDifficulty.CUSTOM && t.maxLevel != WakeDifficulty.HARD
            val text = when {
                tooHard || custom -> "${f.name} 設定難度最高「${t.maxLevel.label}」，請調低一點。"
                pack.tone.startsWith("rec:") && !t.voice -> "${f.name} 不收錄音和匯入的音樂，請改選內建鈴聲。"
                else -> null
            }
            if (text != null) { say(text); return }
        } }
        val tell = remind && packIds.any { it !in targets }
        val unsure = if (pack.tone.startsWith("rec:")) friends.filter { it.id !in targets }.joinToString("、") { it.name } else ""
        Ask(c).setTitle("放驚喜包給 ${friends.joinToString("、") { it.name }}？")
            .say("暱稱「${SurpriseRules.cleanNick(pack.nick, Remote.myName(c))}」\n鈴聲「${WakeAudio.label(pack.tone)}」，${game(pack.kind, pack.difficulty, pack.count, pack.quiz.size)}${if (pack.message.isNotBlank()) "\n留言：${pack.message}" else ""}${if (unsure.isEmpty()) "" else "\n\n$unsure 還沒設定時間，也還不知道收不收錄音。不收的話，會換成內建鈴聲。"}\n\n幾點響由他決定。他在響鈴前看不到鈴聲、遊戲和留言；抽中你，你的驚喜包才會響。")
            .setNegativeButton("再改一下", null).setPositiveButton("放進去") { _, _ -> send(friends, pack, tell) }.show()
    }

    private fun send(friends: List<Friend>, pack: Pack, tell: Boolean) = inBackground({ c ->
        // 連不上的話下一位也一樣，不用一位一位再等半分鐘
        var down: Throwable? = null
        friends.map { f -> f to (down?.let { Result.failure(it) } ?: runCatching { Surprises.sendPack(c, f, pack, tell) }.onFailure { if (it !is Refused) down = it }) }
    }, button = save) { results ->
        if (results.all { it.second.isFailure }) { showError(error, "沒有送出：${results.firstOrNull()?.second?.exceptionOrNull()?.reason("連線失敗") ?: "連線失敗"}"); return@inBackground }
        toast(results.joinToString("\n") { (f, r) -> f.name + "：" + when (r.getOrNull()) {
            "open" -> "放好了，等他的手機收到"
            "late" -> "他已經收單，留到下一次"
            "quiet" -> "他那個時間設了勿擾，留到下一次"
            "no_time" -> "先放好了，等他設定起床時間"
            else -> "沒送出（${r.exceptionOrNull()!!.reason("連線失敗")}）"
        } })
        home()
    }
}
