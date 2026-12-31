package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Ask
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.ALL_DAYS
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.pet.PetViews
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.PlanLook
import com.example.myapplicationproject.ui.WakeLook
import com.example.myapplicationproject.ui.reason
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.ui.toast
import com.example.myapplicationproject.utils.DayWords
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.Mode
import com.example.myapplicationproject.utils.Plan
import com.example.myapplicationproject.utils.PlanChoice
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.PlanWarning
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.RouteLookup
import com.example.myapplicationproject.utils.Routine
import com.example.myapplicationproject.utils.Segment
import com.example.myapplicationproject.utils.WakePlan
import com.example.myapplicationproject.utils.WalkSpeed
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeCustom
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeEditorFragment
import com.example.myapplicationproject.wake.WakeKind
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import com.example.myapplicationproject.wake.game
import com.example.myapplicationproject.wake.open
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** 一步一步算出起床時間：去哪、哪天幾點到 → 怎麼去 → 出門前做什麼 → 賴床 → 確認。每一步由貓問一件事。 */
class PlanFragment : Fragment() {
    private lateinit var store: PlanStore
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private var step = 0
    private var destination = ""
    private var hour = 9
    private var minute = 0
    /** 哪一天要到（yyyy-MM-dd）；空的＝最近的那一次 */
    private var date = ""
    /** 每週固定去哪幾天（bit0＝週日）；0＝只去一次 */
    private var days = 0
    private val legs = LinkedHashMap<Mode, Int>()
    private val prep = LinkedHashMap<String, Int>()
    /** 自己改過的塞車、停車、等車，還有那時候是去哪裡、怎麼去 */
    private var fixed = emptyMap<String, Int>()
    private var fixedFor = ""
    private var snooze = 10
    private var walk = WalkSpeed.SLOW
    private var adjust = 0
    /** 出門要帶什麼（逗號分隔，最多三樣） */
    private var bring = ""
    private var rain = false
    /** 怎麼叫你：鈴聲、小遊戲和留言 */
    private var style = WakeOwn("", "gentle", true, WakeKind.MATH, WakeDifficulty.EASY, 3, WakeCustom(), emptyList())
    private var showExtras = false
    private var loaded = false
    /** 正在查路上要多久。離開這一頁就停，回來可以再查一次 */
    private var look: Job? = null
    private val looking get() = look?.isActive == true
    private var saving = false
    /** 想查路線，但住處或目的地還沒選過位置：在這一頁直接請他選 */
    private var asking = false
    /** 去別頁再回來時，捲回剛才看的地方 */
    private var seen = 0
    /** 查詢結果說明，直接寫在按鈕下面（不用一閃而過的提示） */
    private var lookNote = ""
    /** 分鐘數是查路線查到的交通工具，標示「估計值」 */
    private val looked = HashSet<Mode>()
    /** 這些分鐘數是去哪裡要多久。目的地換了，就不算查到的 */
    private var minsFor = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val context = requireContext()
        store = PlanStore(context)
        // 從地圖或別頁回來時，這個畫面會重建，但已經填的內容要留著
        if (!loaded) {
            if (state == null) {
                val last = store.arriveAt
                if (last > 0) Calendar.getInstance().apply { timeInMillis = last }.let { hour = it.get(Calendar.HOUR_OF_DAY); minute = it.get(Calendar.MINUTE) }
                apply(store.start)
                // 還在改同一次行程（抵達時間還沒到）才沿用日期和下雨的設定；新的一天要重新決定
                if (last > System.currentTimeMillis()) { rain = store.rainMins > 0; if (store.days == 0) date = WakeTime.wall(last, TimeZone.getDefault()).take(10) }
                load()
            } else restore(state)
            loaded = true
        }
        Paper.page(context).let { (outer, page) -> scroll = outer; body = page }
        render()
        if (seen > 0) seen.let { y -> scroll.post { scroll.scrollTo(0, y) } }
        return scroll
    }

    override fun onDestroyView() { seen = scroll.scrollY; super.onDestroyView() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // 返回鍵：回上一步；第一步才離開
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (step > 0) go(step - 1) else (activity as? MainActivity)?.goBack()
            }
        })
        parentFragmentManager.setFragmentResultListener(WakeEditorFragment.STYLE, viewLifecycleOwner) { _, result ->
            style = WakeStore.own(JSONObject(result.getString(WakeEditorFragment.STYLE).orEmpty())); render()
        }
        // 缺的位置都選好了：接著查，不用再按一次
        parentFragmentManager.setFragmentResultListener(MapPickFragment.SAVED, viewLifecycleOwner) { _, _ ->
            if (asking && GeofenceHelper.getHome(requireContext()) != null && store.place(destination) != null) lookUp() else render()
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("step", step); out.putString("dest", destination); out.putInt("h", hour); out.putInt("min", minute)
        out.putStringArray("legs", legs.map { "${it.key.name}=${it.value}" }.toTypedArray())
        out.putStringArray("prep", prep.map { "${it.key}=${it.value}" }.toTypedArray())
        out.putStringArray("fixed", fixed.map { "${it.key}=${it.value}" }.toTypedArray()); out.putString("fixedFor", fixedFor)
        out.putInt("snooze", snooze); out.putString("walk", walk.name); out.putInt("adjust", adjust)
        out.putString("bring", bring); out.putString("date", date); out.putInt("days", days); out.putBoolean("extras", showExtras); out.putBoolean("rain", rain)
        out.putString("style", WakeStore.encode(style).toString()); out.putStringArray("looked", looked.map { it.name }.toTypedArray()); out.putString("minsFor", minsFor)
    }

    /** 上次帶什麼、每週哪幾天、選了什麼鈴聲和小遊戲，先幫忙填好 */
    private fun load() {
        val app = requireContext().applicationContext
        lifecycleScope.launch {
            val (trip, alarm) = withContext(Dispatchers.IO) { runCatching {
                DatabaseHelper(app).use { it.getTrips().firstOrNull() } to (PlanSync.alarm(app) ?: WakeStore(app).use { it.get(store.alarmId) })
            }.getOrNull() } ?: return@launch
            // 錄音後來刪掉了，就不要再選它
            if (alarm != null) style = alarm.mine.let { if (it.tone.startsWith("rec:") && WakeAudio.recording(app, it.tone).length() == 0L) it.copy(tone = style.tone) else it }
            if (trip != null) {
                bring = PlanTrip.items(trip.mustBringItems)
                // 舊版沒有「只去一次」，每個行程都存成每天；那種不算他選過每週固定
                if (date.isEmpty() && days == 0 && trip.repeat == TripRepeat.WEEKLY && (trip.wall.isNotEmpty() || trip.weekdays != ALL_DAYS)) days = PlanTrip.days(trip.weekdays)
            }
            if (view != null) render()
        }
    }

    private fun restore(s: Bundle) {
        step = s.getInt("step"); destination = s.getString("dest").orEmpty(); hour = s.getInt("h"); minute = s.getInt("min")
        fun pairs(key: String) = s.getStringArray(key).orEmpty().map { it.substringBeforeLast('=') to it.substringAfterLast('=').toInt() }
        legs.clear(); pairs("legs").forEach { legs[Mode.valueOf(it.first)] = it.second }
        prep.clear(); pairs("prep").forEach { prep[it.first] = it.second }
        fixed = pairs("fixed").toMap(); fixedFor = s.getString("fixedFor").orEmpty()
        snooze = s.getInt("snooze"); walk = WalkSpeed.valueOf(s.getString("walk") ?: "SLOW"); adjust = s.getInt("adjust")
        bring = s.getString("bring").orEmpty(); date = s.getString("date").orEmpty(); days = s.getInt("days"); showExtras = s.getBoolean("extras"); rain = s.getBoolean("rain")
        s.getString("style")?.let { style = WakeStore.own(JSONObject(it)) }
        looked.clear(); s.getStringArray("looked").orEmpty().mapTo(looked) { Mode.valueOf(it) }; minsFor = s.getString("minsFor").orEmpty()
    }

    private fun apply(r: Routine) {
        stopLooking()
        destination = r.destination
        legs.clear(); r.legs.forEach { legs[it.mode] = it.mins }
        looked.clear(); r.legs.filter { it.looked }.mapTo(looked) { it.mode }; minsFor = r.destination
        fixed = r.fixed; fixedFor = road()
        prep.clear(); r.prep.forEach { prep[it.name] = it.mins }
        snooze = r.snoozeMins; walk = r.walk; adjust = 0
        if (r.arrive in 0 until 24 * 60) { hour = r.arrive / 60; minute = r.arrive % 60 }
    }

    private fun current() = Routine(destination.trim(), legs.map { Leg(it.key, it.value, isLooked(it.key)) }, prep.map { PrepItem(it.key, it.value) }, snooze, walk, hour * 60 + minute, if (fixedFor == road()) fixed else emptyMap())
    /** 自己改過的塞車、停車、等車只算在同一個地方、同樣的交通工具上；換了就重新估 */
    private fun road() = "${destination.trim()}|${legs.keys.joinToString()}"
    private fun isLooked(mode: Mode) = mode in looked && minsFor == destination.trim()
    /** 換了目的地或交通工具：查到一半的是舊的那一趟，不能填進來 */
    private fun stopLooking() { look?.cancel(); lookNote = "" }

    /** 第一次要到的時刻。選了日期就是那天，已經過去也照實回傳；每週固定的，今天來不及叫了就從下一次開始 */
    private fun arrival(): Long = PlanTrip.arrival(hour * 60 + minute, date, days, System.currentTimeMillis()) { planFor(it).wakeAt }
    private fun late() = arrival() <= System.currentTimeMillis()

    private fun planFor(at: Long): Plan = current().let { WakePlan.plan(at, it.legs, it.prep, it.snoozeMins, it.walk, adjust, rainMins = if (rain) RAIN_MINS else 0, busyAt = PlanTrip.busiest(at, days), fixed = it.fixed) }
    /** 拿掉自己改的那一項，看原本會估多少 */
    private fun guess(name: String) = arrival().let { at -> current().let { WakePlan.plan(at, it.legs, it.prep, it.snoozeMins, it.walk, adjust, busyAt = PlanTrip.busiest(at, days)) } }.segments.firstOrNull { it.name == name }?.mins ?: 0

    /** 按了最下面的按鈕，結果也寫在最下面：自動捲過去，不然會以為沒反應 */
    private fun showEnd() { scroll.post { scroll.smoothScrollTo(0, body.height) } }

    private fun go(next: Int) { step = next; render(); scroll.scrollTo(0, 0) }

    // ---------- 畫面 ----------

    private fun render() {
        val c = requireContext()
        body.removeAllViews()
        body.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Paper.button(c, if (step == 0) "‹ 離開" else "‹ 上一步", R.style.WakeBack) { if (step == 0) (activity as? MainActivity)?.goBack() else go(step - 1) }.apply { minHeight = Paper.dp(c, 48) }, LinearLayout.LayoutParams(-2, -2))
            addView(Space(c), LinearLayout.LayoutParams(0, 1, 1f))
            addView(Paper.steps(c, step, 5))
        }, LinearLayout.LayoutParams(-1, -2))
        when (step) {
            0 -> where(c)
            1 -> how(c)
            2 -> before(c)
            3 -> lazy(c)
            else -> result(c)
        }
    }

    private fun put(v: View, top: Int = 0) = body.addView(v, Paper.lp(requireContext(), top))
    private fun muted(value: String, size: Float = 15f) = Paper.text(requireContext(), value, size, R.color.wake_muted)
    private fun next(value: String, click: () -> Unit) = put(Paper.button(requireContext(), value, R.style.WakePrimary, click), 26)
    private fun part(pattern: Int, title: String, fill: LinearLayout.() -> Unit) = put(Paper.section(requireContext(), pattern).apply {
        addView(Paper.text(context, title, 21f)); fill()
    }, 18)

    private fun where(c: Context) {
        put(PetViews.ask(c, PetPose.THINK, "要去哪裡？\n幾點要到？"), 8)
        val named = store.named()
        if (named.isNotEmpty()) {
            put(muted("常用流程（長按可以刪除）"), 14)
            val names = named.keys.toList()
            put(Paper.chips(c, names, { false }, { i ->
                Ask(c).say("刪除「${names[i]}」？")
                    .setPositiveButton("刪除") { _, _ -> store.saveNamed(names[i], null); render() }.setNegativeButton("取消", null).show()
            }) { i -> apply(named.getValue(names[i])); render() }, 8)
        }
        put(Paper.input(c, "去哪裡，例如：學校、公司", destination, 30) { if (it.trim() != destination.trim()) stopLooking(); destination = it }, 18)
        put(Paper.clock(c, R.drawable.ico_arrive, "%02d:%02d".format(hour, minute), "要到") {
            Paper.time(c, "幾點要到", hour, minute) { h, m -> hour = h; minute = m; render() }
        }, 14)
        whichDay(c)
        next("下一步") { if (destination.isBlank()) toast("先寫要去哪裡") else if (late()) toast(LATE) else go(1) }
    }

    /** 只去一次就選哪一天；每週都要去就選哪幾天 */
    private fun whichDay(c: Context) {
        val now = System.currentTimeMillis()
        val at = arrival()
        val ahead = DayWords.days(at, now)
        val far = days == 0 && ahead !in 0..2
        put(Paper.text(c, "哪一天", 18f), 16)
        put(Paper.chips(c, listOf("今天", "明天", "後天", if (far) DayWords.day(at, now) else "選日期", "每週固定"), { i -> when (i) { 3 -> far; 4 -> days != 0; else -> days == 0 && ahead == i } }) { i ->
            when (i) {
                3 -> Paper.date(c, "哪一天要到", maxOf(at, now)) { day -> days = 0; date = iso(day); render() }
                4 -> { if (days == 0) days = store.days.takeIf { it != 0 } ?: WEEKDAYS; render() }
                else -> { days = 0; date = iso(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, i) }); render() }
            }
        }, 8)
        if (days != 0) {
            put(muted("每週哪幾天"), 14)
            put(Paper.week(c, days) { next -> days = next; render() }, 8)
            val soon = PlanTrip.arrival(hour * 60 + minute, "", days, now)
            put(muted((if (soon < at) "${DayWords.day(soon, now)}來不及叫了，" else "") + "下一次是${DayWords.spaced(at, now)}。"), 8)
        } else if (at <= now) put(Paper.text(c, LATE, 16f, R.color.wake_danger), 10)
    }

    private fun iso(day: Calendar) = "%04d-%02d-%02d".format(Locale.US, day.get(Calendar.YEAR), day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH))

    private fun how(c: Context) {
        put(PetViews.ask(c, PetPose.THINK, "怎麼去？", "可以複選，例如走路加公車。"), 8)
        put(PlanLook.modes(c, legs.keys) { m ->
            stopLooking()
            if (m in legs) { legs.remove(m); looked.remove(m) } else legs[m] = store.remembered(m.name, PlanLook.mins(m))
            render()
        }, 18)
        if (legs.isNotEmpty()) part(1, "平常要多久") {
            val place = destination.trim()
            val moved = minsFor.isNotEmpty() && minsFor != place
            if (moved) addView(Paper.text(c, "這是去「$minsFor」的時間，記得改成去「$place」要多久。", 16f), Paper.lp(c, 8))
            legs.keys.toList().forEach { mode ->
                addView(Paper.stepper(c, PlanLook.icon(mode), mode.label + if (isLooked(mode)) "（估計值）" else "", legs.getValue(mode), 1, 1, 240) {
                    // 自己填的：不再標估計值，也不用再提醒要改
                    val told = moved || isLooked(mode)
                    legs[mode] = it; store.remember(mode.name, it)
                    if (moved) looked.clear() else looked.remove(mode)
                    minsFor = place
                    if (told) { lookNote = ""; render() }
                }, Paper.lp(c, 10))
            }
            // 每一段各走多遠我不知道：不放按了也查不到的按鈕，直接請他自己填
            if (legs.size > 1) addView(Paper.text(c, "有好幾段路時我不會查，請自己填每一段平常要多久，我會記住。", 16f), Paper.lp(c, 10))
            addView(muted("填不塞車、一般走路速度的時間；塞車、停車、等車我會另外估。"), Paper.lp(c, 10))
            if (legs.size == 1) addView(Paper.button(c, if (looking) "查詢中…" else "幫我查路上要多久", R.style.WakeSecondary) { if (!looking) lookUp() }, Paper.lp(c, 12))
            if (asking) missing(c)
            if (lookNote.isNotEmpty()) addView(Paper.text(c, lookNote, 16f), Paper.lp(c, 10))
            if (legs.keys.any(::isLooked)) addView(muted(RouteLookup.ATTRIBUTION, 13f), Paper.lp(c, 6))
        }
        next("下一步") { if (legs.isEmpty()) toast("至少選一種") else go(2) }
    }

    /** 查路線要先知道兩個位置。缺哪個就在這裡選，不用跑去設定 */
    private fun LinearLayout.missing(c: Context) {
        val place = destination.trim()
        addView(Paper.text(c, "先在地圖上點出位置，我才查得到。", 16f), Paper.lp(c, 12))
        if (GeofenceHelper.getHome(c) == null) addView(Paper.button(c, "在地圖上選住處", R.style.WakeSecondary) { open(MapPickFragment.newInstance(MapPickFragment.MODE_HOME)) }, Paper.lp(c, 8))
        if (store.place(place) == null) addView(Paper.button(c, "在地圖上選「$place」", R.style.WakeSecondary) { open(MapPickFragment.newInstance(MapPickFragment.MODE_DESTINATION, place)) }, Paper.lp(c, 8))
    }

    /** 查路線前先確認：會把兩個座標傳到外部伺服器。查不到就留給使用者自己填。 */
    private fun lookUp() {
        val c = requireContext()
        fun tell(words: String) { asking = false; lookNote = words; render(); showEnd() }
        val mode = legs.keys.singleOrNull() ?: return
        if (RouteLookup.profile(mode) == null) return tell("${mode.label}的時間我查不到，請自己填平常要多久，我會記住。")
        val home = GeofenceHelper.getHome(c)
        val place = store.place(destination)
        if (home == null || place == null) { asking = true; lookNote = ""; render(); showEnd(); return }
        asking = false
        fun run() {
            val before = legs[mode]
            lookNote = ""
            look = viewLifecycleOwner.lifecycleScope.launch {
                val mins = RouteLookup.minutes(mode, home.first, home.second, place.first, place.second)?.coerceAtMost(240)
                look = null
                val mine = legs[mode] != before // 等的時候自己填了
                if (mins != null && !mine) { legs[mode] = mins; looked.add(mode); minsFor = destination.trim() }
                lookNote = if (mins == null) "查不到路線（可能沒有網路）。請自己填平常要多久，我會記住。" else if (mine) "查到大約 $mins 分，先照你填的。" else "已填入估計值，覺得不準可以直接改。"
                if (step == 1) { render(); showEnd() }
                // 已經翻到最後一頁：起床時間跟著改，講一聲
                else if (step == 4 && legs[mode] != before && !mine) { render(); toast("查到路上大約 $mins 分，時間跟著改了。") }
            }
            render()
        }
        if (store.routeOk) run()
        else {
            render()
            Ask(c).setTitle("幫你查路上要多久？")
                .say("我會把住處和「${destination.trim()}」的座標傳給 OpenStreetMap 德國社群（FOSSGIS）的免費路線伺服器，不會附上你的名字或帳號。結果是不塞車的估計值。\n\n答應之後，你點「我要睡了」時我也會再查一次。不想查了，可以到「設定」的「資料與隱私」關掉。")
                .setPositiveButton("好，幫我查") { _, _ -> store.routeOk = true; run() }
                .setNegativeButton("我自己填", null).show()
        }
    }

    private fun before(c: Context) {
        put(PetViews.ask(c, PetPose.THINK, "出門前要做什麼？", "只算你選的，沒選就不加。"), 8)
        put(PlanLook.prep(c, prep.keys, { PlanLook.addPrep(c) { n -> prep[n] = store.remembered(n, 10); render() } }) { n ->
            if (n in prep) prep.remove(n) else prep[n] = store.remembered(n, PlanLook.mins(n))
            render()
        }, 18)
        if (prep.isNotEmpty()) part(2, "每件要多久") {
            prep.keys.toList().forEach { n ->
                addView(Paper.stepper(c, PlanLook.icon(n), n, prep.getValue(n), 5, 1, 240) { prep[n] = it; store.remember(n, it) }, Paper.lp(c, 10))
            }
        }
        next("下一步") { go(3) }
    }

    private fun lazy(c: Context) {
        put(PetViews.ask(c, PetPose.YAWN, "想留多久賴床？", "之後貪睡只能用這段時間。"), 8)
        val choices = listOf(0, 5, 10, 15)
        put(Paper.chips(c, choices.map { if (it == 0) "不賴床" else "$it 分" }, { choices[it] == snooze }) { i -> snooze = choices[i]; render() }, 20)
        next("算起床時間") { adjust = 0; go(4) }
    }

    private fun result(c: Context) {
        val now = System.currentTimeMillis()
        val at = arrival()
        val plan = planFor(at)
        // 只去這一次、該起床的時間卻過了：不能設鬧鐘，但還來得及出門的話可以提醒出門
        val passed = plan.wakeAt <= now
        val canLeave = plan.leaveAt > now
        // 比「開始準備」還晚起床：直接講太趕了，不能一邊寫「起床剛剛好」一邊列出更早的準備時間
        val rushed = PlanWarning.MAY_BE_LATE in plan.warnings
        val prepareAt = plan.leaveAt - prep.values.sum() * 60_000L
        val by = "照${if (adjust == 0) "建議" else "你改"}的時間"
        // 時間只在貓的對話框裡強調一次
        put(when {
            !passed -> PetViews.tell(c, if (rushed) PetPose.COMFORT else PetPose.HAPPY, DayWords.whenIs(plan.wakeAt, now), DayWords.clock(plan.wakeAt), if (rushed) "起床會太趕" else "起床剛剛好", by)
            canLeave -> PetViews.tell(c, PetPose.WAVE, DayWords.whenIs(plan.leaveAt, now), DayWords.clock(plan.leaveAt), "出門剛剛好", by)
            else -> PetViews.ask(c, PetPose.COMFORT, "這次來不及準時到了", "$by，${DayWords.clock(plan.leaveAt)} 就要出門。")
        }, 8)
        put(Paper.flow(c, listOfNotNull(
            if (prep.isEmpty()) null else Triple(R.drawable.ico_prepare, "準備", DayWords.clock(prepareAt)),
            Triple(R.drawable.ico_leave, "出門", DayWords.clock(plan.leaveAt)),
            Triple(R.drawable.ico_arrive, "到$destination", "%02d:%02d".format(hour, minute)))), -6)
        plan.warnings.forEach { w ->
            val words = when (w) {
                PlanWarning.PASSED -> "起床時間 ${DayWords.clock(plan.wakeAt)} 已經過了"
                PlanWarning.MAY_BE_LATE -> "${DayWords.clock(prepareAt)} 就要${if (prep.isEmpty()) "出門" else "開始準備"}，這樣可能會遲到"
                else -> w.text
            }
            put(Paper.note(c, R.color.tint_pink, R.color.ink_rose, R.color.ink_coral, 4).apply { addView(Paper.text(c, "注意：$words", 17f)) }, 14)
        }
        val tune = listOf("早 5 分", if (adjust == 0) "照建議" else if (adjust < 0) "已提早 ${-adjust} 分" else "已延後 $adjust 分", "晚 5 分")
        put(Paper.chips(c, tune, { false }) { i -> adjust = when (i) { 0 -> adjust - 5; 2 -> adjust + 5; else -> 0 }; render() }, 16)
        // 晚起先用掉賴床的時間：講清楚還剩多少
        if (adjust > 0 && snooze > 0) put(muted(if (plan.snoozeMins > 0) "晚起的 $adjust 分從賴床扣，還能賴床 ${plan.snoozeMins} 分。" else "賴床的時間用完了，不能再貪睡。"), 10)
        put(muted("不塞車最快 ${plan.fastestTravelMins} 分鐘到，最晚 ${DayWords.clock(plan.fastestWakeAt)} 起床（估計值）"), 10)
        // 看完時間就能按；下面是想調整的人才需要看的
        if (passed) {
            if (canLeave) put(Paper.button(c, if (saving) "設定中…" else "我起床了，提醒我出門就好", R.style.WakePrimary) { confirm(true) }, 14)
            val next = PlanTrip.arriveAfter(maxOf(at, now), hour * 60 + minute)
            put(Paper.button(c, "改成${DayWords.spaced(next, now)}", if (canLeave) R.style.WakeSecondary else R.style.WakePrimary) { date = WakeTime.wall(next, TimeZone.getDefault()).take(10); go(step) }, if (canLeave) 10 else 14)
        } else {
            put(Paper.text(c, PlanTrip.rings(days, plan.wakeAt, at, now), 17f), 14)
            put(Paper.button(c, if (saving) "設定中…" else "確認，設成鬧鐘", R.style.WakePrimary) { confirm() }, 14)
            howToRing(c)
        }
        if (Mode.WALK in legs) {
            put(muted("走路速度"), 14)
            put(Paper.chips(c, WalkSpeed.entries.map { it.label }, { WalkSpeed.entries[it] == walk }) { i -> walk = WalkSpeed.entries[i]; render() }, 8)
        }
        breakdown(c, 0, "我幫你估的", plan, true)
        breakdown(c, 1, "你自己加的", plan, false)
        extras(c)
        put(Paper.button(c, "存成常用流程", R.style.WakeSecondary) { saveRoutine() }, 12)
    }

    /** 時間花在哪裡：估計的和自己加的分開列，點哪一項就改哪一項 */
    private fun breakdown(c: Context, pattern: Int, title: String, plan: Plan, estimated: Boolean) = put(Paper.section(c, pattern).apply {
        val rows = plan.segments.filter { it.estimated == estimated }
        addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Paper.text(c, title, 21f), LinearLayout.LayoutParams(0, -2, 1f))
            if (rows.isNotEmpty()) addView(Paper.text(c, "共 ${rows.sumOf { it.mins }} 分", 17f, R.color.wake_muted))
        })
        rows.forEach { s -> addView(Paper.line(c, if (s.changed) Paper.words(listOf(s.name, "（你改的）"), "") else s.name, "${s.mins} 分") { change(s) }, Paper.lp(c, 2)) }
        if (!estimated) addView(Paper.button(c, "加減要做的事", R.style.WakeQuiet) { go(2) }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; topMargin = Paper.dp(c, 6) })
    }, 16)

    /** 車程、走路、準備和賴床回到那一步改；塞車、停車、等車是照公式估的，當場改 */
    private fun change(s: Segment) = when {
        s.estimated && s.name in WakePlan.ADJUSTABLE -> own(s)
        s.estimated -> go(1)
        s.name == WakePlan.RAIN -> { showExtras = true; render() }
        s.name == WakePlan.SNOOZE -> go(3)
        else -> go(2)
    }

    private fun own(s: Segment) {
        val c = requireContext()
        val others = current().fixed - s.name
        fun use(next: Map<String, Int>) { fixed = next; fixedFor = road(); render() }
        var mins = s.mins
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(muted(when (s.name) {
                WakePlan.JAM -> "照平日、假日和尖峰時段估的。"
                WakePlan.PARK -> "照交通工具估的。有固定車位就可以改短。"
                else -> "每搭一段車多抓幾分鐘。班次多就可以改短。"
            }))
            addView(Paper.stepper(c, 0, s.name, mins, 1, 0, 90) { mins = it }, Paper.lp(c, 10))
        }
        Paper.dialog(c, "${s.name}要留幾分鐘？", box, other = if (s.changed) "用估的 ${guess(s.name)} 分" to { use(others) } else null) { if (mins != s.mins) use(others + (s.name to mins)) }
    }

    /** 鈴聲和小遊戲，按確認之前就看得到，也可以換 */
    private fun howToRing(c: Context) = part(3, "怎麼叫你") {
        addView(Paper.fact(c, WakeLook.tone(style.tone), "鈴聲", WakeAudio.label(style.tone)), Paper.lp(c, 10))
        addView(Paper.fact(c, WakeLook.kind(style.kind), "玩完小遊戲才會停", game(style.kind, style.difficulty, style.count, style.quiz.size)), Paper.lp(c, 10))
        if (style.message.isNotBlank()) addView(Paper.fact(c, R.drawable.ico_mail, "留給自己的話", style.message), Paper.lp(c, 10))
        if (Remote.friends(c).isNotEmpty()) addView(muted("朋友放了驚喜包，就換成抽中那位準備的。"), Paper.lp(c, 4))
        addView(Paper.button(c, "換鈴聲和小遊戲", R.style.WakeSecondary) { open(WakeEditorFragment.style(style)) }, Paper.lp(c, 12))
    }

    /** 可不設的兩件事：下雨多抓時間、出門要帶什麼。收起來時只有一顆按鈕，不擋住主要流程 */
    private fun extras(c: Context) {
        val summary = listOfNotNull(
            if (rain) "下雨多抓 $RAIN_MINS 分" else null,
            PlanTrip.items(bring).takeIf { it.isNotEmpty() }?.let { "要帶：$it" }
        ).joinToString("；")
        if (!showExtras) {
            put(Paper.button(c, if (summary.isEmpty()) "下雨、要帶什麼（可不設）" else "$summary（點一下修改）", R.style.WakeSecondary) { showExtras = true; render() }, 22)
            return
        }
        part(2, "其他（可不設）") {
            addView(Paper.switch(c, "下雨天多抓 $RAIN_MINS 分鐘", "打開後，出門和起床都會提早 $RAIN_MINS 分鐘。", rain) { rain = it; render() }, Paper.lp(c, 6))
            addView(Paper.text(c, "出門要帶什麼", 18f), Paper.lp(c, 16))
            addView(Paper.input(c, "例如：鑰匙，學生證", bring, 30) { bring = it }, Paper.lp(c, 8))
            addView(muted("最多三樣，用逗號分開。"), Paper.lp(c, 4))
            addView(Paper.button(c, "收起來", R.style.WakeQuiet) { showExtras = false; render() }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; topMargin = Paper.dp(c, 6) })
        }
    }

    private fun saveRoutine() {
        val c = requireContext()
        val input = Paper.input(c, "例如：上課日、約會、懶人版", "", 10) {}
        Paper.dialog(c, "流程名稱", input, "儲存") {
            val n = input.text.toString().trim()
            if (n.isNotEmpty()) { store.saveNamed(n, current()); toast("已存成「$n」") }
        }
    }

    /** 使用者按了確認才設。上次設的鬧鐘換掉之後，別天會沒人叫：先問，不能默默不見。awake：人已經起床，只要提醒出門 */
    private fun confirm(awake: Boolean = false) {
        if (saving) return
        look?.cancel() // 照現在看到的時間設，不等還沒查到的
        val c = requireContext()
        val app = c.applicationContext
        saving = true; render()
        viewLifecycleOwner.lifecycleScope.launch {
            val old = withContext(Dispatchers.IO) { runCatching { PlanSync.alarm(app) }.getOrNull() }
            saving = false; render()
            val now = System.currentTimeMillis()
            val at = arrival()
            val wake = if (awake) null else planFor(at).wakeAt
            val repeat = wake?.let { PlanTrip.wakeRepeat(days, it, at) } ?: WakeRepeat.NONE
            if (old == null || !PlanTrip.leavesGap(old.repeat, old.firstAt, repeat, wake, now)) return@launch save(false, awake)
            val weekly = old.repeat != WakeRepeat.NONE
            Ask(c).setTitle(if (weekly) "每週固定的鬧鐘要換掉嗎？" else "上次設的鬧鐘要換掉嗎？")
                .say("上次設的「${old.name}」${if (weekly) "${old.repeat.label} ${DayWords.clock(old.triggerAt)} 都會響" else "${DayWords.whenIs(old.triggerAt, now)} ${DayWords.clock(old.triggerAt)} 會響"}，" +
                    "${if (awake) "這次不設鬧鐘" else if (weekly && repeat == WakeRepeat.NONE) "這次只響一次" else "這次選的日子不一樣"}。\n\n首頁一次只記一個行程，會換成這次的。")
                .setPositiveButton("換掉舊的") { _, _ -> save(false, awake) }.setNegativeButton("兩個都留著") { _, _ -> save(true, awake) }.setNeutralButton("先不要", null).show()
        }
    }

    /** 設鬧鐘、寫行程和提醒（見 [PlanSync.confirm]）；人已經起床就只提醒出門 */
    private fun save(keepOld: Boolean, awake: Boolean) {
        val app = requireContext().applicationContext
        val choice = PlanChoice(current(), arrival(), days, adjust, if (rain) RAIN_MINS else 0, bring, style, keepOld)
        saving = true; render()
        viewLifecycleOwner.lifecycleScope.launch {
            // 記好了要說的話：幾點叫，或幾點提醒出門
            val made = withContext(Dispatchers.IO) { runCatching {
                if (awake) "${DayWords.clock(PlanSync.leaveOnly(app, choice).leaveAt)} 提醒你出門"
                else PlanSync.confirm(app, choice).let { "${DayWords.whenIs(it.triggerAt, System.currentTimeMillis())} ${DayWords.clock(it.triggerAt)} 叫你" }
            } }
            saving = false
            val done = made.getOrNull() ?: return@launch run { render(); toast(made.exceptionOrNull()!!.reason("沒有設好，請再按一次")) }
            val host = requireActivity() as MainActivity
            host.supportFragmentManager.setFragmentResult("plan_saved", Bundle())
            // 手機還差設定就直接帶去開；開好之後會自己補排
            val problem = RingCheckFragment.blocked(app)
            Toast.makeText(app, if (problem.isEmpty()) "${PetStore(app).name}記好了，$done" else "時間記好了。$problem", Toast.LENGTH_LONG).show()
            if (problem.isEmpty()) host.closeDetailFragment() else host.openDetailFragment(RingCheckFragment(), instead = true)
        }
    }

    private companion object {
        const val RAIN_MINS = 10
        const val WEEKDAYS = 0b0111110
        const val LATE = "這個時間已經過了，換一天或改晚一點。"
    }
}
