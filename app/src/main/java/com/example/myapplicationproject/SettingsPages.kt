package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Ask
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.receiver.ReminderReceiver
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.PlanLook
import com.example.myapplicationproject.ui.inBackground
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.utils.CheckInStore
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.ReminderManager
import com.example.myapplicationproject.utils.TripReminders
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.utils.WalkSpeed
import com.example.myapplicationproject.wake.Nine
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.WakeDifficulty
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeStats
import com.example.myapplicationproject.wake.WakeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「設定」裡的每一頁：一張紙，最上面是返回和標題。內容改了就重畫 [draw]，捲動位置不變。 */
abstract class PaperFragment(private val title: String) : Fragment() {
    protected lateinit var paper: LinearLayout
    /** 標題；空字串就不放 */
    protected open fun heading(): String = title

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        Paper.page(requireContext()).let { (scroll, page) -> paper = page; scroll }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) = render()

    protected fun render() {
        if (view == null) return
        val c = requireContext()
        paper.removeAllViews()
        paper.addView(Paper.back(c) { (activity as? MainActivity)?.goBack() }.apply { id = R.id.paperBack }, LinearLayout.LayoutParams(-2, -2))
        heading().let { if (it.isNotEmpty()) paper.addView(Paper.title(c, it), Paper.lp(c, 2)) }
        draw(c)
    }

    protected abstract fun draw(c: Context)

    protected fun say(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()
    protected fun muted(text: CharSequence, size: Float = 16f) = Paper.text(requireContext(), text, size, R.color.wake_muted)
    protected fun put(v: View, top: Int = 0) = paper.addView(v, Paper.lp(requireContext(), top))

    /** 鬧鐘設了，手機卻還差一個設定：放一條提醒，點了就去開。都好了就什麼都不放 */
    protected fun putBlocked(top: Int = 14) {
        val c = requireContext()
        val problem = RingCheckFragment.blocked(c)
        if (problem.isNotEmpty()) put(Paper.text(c, "${problem}點這裡去改 ›", 16f).apply {
            background = ContextCompat.getDrawable(c, R.drawable.late_note)
            setPadding(Paper.dp(c, 18), Paper.dp(c, 14), Paper.dp(c, 18), Paper.dp(c, 18))
            isClickable = true; isFocusable = true
            setOnClickListener { (activity as? MainActivity)?.openDetailFragment(RingCheckFragment()) }
        }, top)
    }

    /** 一段：標題和內容 */
    protected fun part(pattern: Int, title: String, fill: LinearLayout.() -> Unit) = put(Paper.section(requireContext(), pattern).apply {
        addView(Paper.text(context, title, 21f)); fill()
    }, 18)

    /** 在背景做一件事，做成了才說 done，做完重畫 */
    protected fun work(done: String? = null, block: (Context) -> Unit) = inBackground(block, after = ::render) { if (done != null) say(done) }
}

/** 我的習慣：稱呼、平常怎麼去、出門前做什麼、賴床多久。改了就存，下次「算時間」會先幫忙填好。 */
class HabitFragment : PaperFragment("我的習慣") {
    override fun draw(c: Context) {
        val store = PlanStore(c)
        val pet = PetStore(c)
        val now = store.start
        put(muted("改了就會記住。下次打開「算時間」會先幫你填好，已經設好的鬧鐘不會變。"), 4)

        put(muted("怎麼稱呼你", 15f), 16)
        put(Paper.input(c, "你的暱稱", pet.owner, 12) { pet.owner = it }, 6)

        part(0, "平常怎麼去") {
            addView(PlanLook.modes(c, now.legs.map { it.mode }.toSet()) { m ->
                store.habit { r -> r.copy(legs = if (r.legs.any { it.mode == m }) r.legs.filter { it.mode != m } else r.legs + Leg(m, store.remembered(m.name, PlanLook.mins(m)))) }
                render()
            }, Paper.lp(c, 10))
            now.legs.forEach { leg ->
                addView(Paper.stepper(c, PlanLook.icon(leg.mode), leg.mode.label, leg.mins, 1, 1, 240) { mins ->
                    store.habit { r -> r.copy(legs = r.legs.map { if (it.mode == leg.mode) Leg(it.mode, mins) else it }) }
                    store.remember(leg.mode.name, mins)
                }, Paper.lp(c, 12))
            }
            if (now.legs.isNotEmpty()) addView(muted("填不塞車時要多久。塞車、停車、等車會另外算。", 15f), Paper.lp(c, 10))
        }

        part(1, "走路快不快") {
            addView(Paper.chips(c, WalkSpeed.entries.map { it.label }, { it == now.walk.ordinal }) { i -> store.habit { it.copy(walk = WalkSpeed.entries[i]) }; render() }, Paper.lp(c, 10))
        }

        part(2, "出門前做什麼") {
            fun toggle(name: String) {
                store.habit { r -> r.copy(prep = if (r.prep.any { it.name == name }) r.prep.filter { it.name != name } else r.prep + PrepItem(name, store.remembered(name, PlanLook.mins(name)))) }
                render()
            }
            addView(PlanLook.prep(c, now.prep.map { it.name }.toSet(), { PlanLook.addPrep(c) { name -> if (now.prep.none { it.name == name }) toggle(name) } }) { toggle(it) }, Paper.lp(c, 10))
            now.prep.forEach { item ->
                addView(Paper.stepper(c, PlanLook.icon(item.name), item.name, item.mins, 5, 1, 240) { mins ->
                    store.habit { r -> r.copy(prep = r.prep.map { if (it.name == item.name) PrepItem(it.name, mins) else it }) }
                    store.remember(item.name, mins)
                }, Paper.lp(c, 12))
            }
        }

        part(3, "想留多久賴床") {
            val choices = listOf(0, 5, 10, 15)
            addView(Paper.chips(c, choices.map { if (it == 0) "不賴床" else "$it 分" }, { choices[it] == now.snoozeMins }) { i -> store.habit { it.copy(snoozeMins = choices[i]) }; render() }, Paper.lp(c, 10))
        }
    }
}

/** 朋友叫我的範圍：最大聲、最難的遊戲、錄音、留言、勿擾時段 */
class BoundaryFragment : PaperFragment("朋友叫我的範圍") {
    override fun draw(c: Context) {
        put(muted("朋友只能在這個範圍裡選怎麼叫你，改不了時間。緊急停止一直都在。"), 4)

        part(0, "最大聲到哪裡") {
            val label = Paper.text(c, "", 17f)
            fun show() { label.text = "${Remote.capPercent(c)}%（照手機的鬧鐘音量算）" }
            show()
            addView(label, Paper.lp(c, 4))
            addView(Paper.seek(c, "朋友的驚喜包音量上限", Remote.capPercent(c) - 20, 80) { value, _ ->
                Remote.prefs(c).edit().putInt("cap", value + 20).apply(); show()
            }, LinearLayout.LayoutParams(-1, Paper.dp(c, 52)))
        }

        part(1, "小遊戲最難到哪裡") {
            val levels = listOf(WakeDifficulty.EASY, WakeDifficulty.NORMAL, WakeDifficulty.HARD)
            val now = Surprises.limits(c).maxDifficulty
            addView(Paper.chips(c, levels.map { it.label }, { levels[it] == now }) { i ->
                if (levels[i] != now) { Surprises.setMaxLevel(c, levels[i]); Remote.syncSoon(c); render() }
            }, Paper.lp(c, 10))
        }

        part(2, "聲音和留言") {
            addView(Paper.switch(c, "收朋友的錄音和音樂", "關掉後，朋友只能用內建鈴聲，已經送來的錄音也不會播。", Remote.allowRecordings(c)) { Remote.prefs(c).edit().putBoolean("allowRec", it).apply(); Remote.syncSoon(c) }, Paper.lp(c, 4))
            addView(Paper.switch(c, "貪睡後念出朋友的留言", "", Surprises.readAloud(c)) { Surprises.setReadAloud(c, it) }, Paper.lp(c, 8))
            addView(Paper.switch(c, "貪睡時告訴參加的朋友", "他們就能留言叫你起床。", Surprises.shareSnooze(c)) { Surprises.setShareSnooze(c, it) }, Paper.lp(c, 8))
        }

        part(3, "勿擾時段") {
            val on = Surprises.quietOn(c)
            addView(Paper.switch(c, "開啟勿擾時段", "這段時間響的鬧鐘不用朋友的驚喜包，留到下一次；朋友的通知也不出聲。沒開的話，鬧鐘響之前 9 小時、螢幕關著的時候，朋友的通知一樣不出聲。", on) { Surprises.setQuiet(c, it); render() }, Paper.lp(c, 4))
            if (on) {
                val from = Surprises.quietFrom(c)
                val to = Surprises.quietTo(c)
                addView(Paper.button(c, Nine.fix("${WakeStats.clock(from)} 到${if (to <= from) "隔天 " else " "}${WakeStats.clock(to)}"), R.style.WakeSecondary) {
                    Paper.time(c, "勿擾從幾點開始", from / 60, from % 60) { h, m ->
                        Paper.time(c, "到幾點結束", to / 60, to % 60) { h2, m2 -> Surprises.setQuiet(c, true, h * 60 + m, h2 * 60 + m2); render() }
                    }
                }.apply { contentDescription = "$text，點一下修改" }, Paper.lp(c, 12))
            }
        }
    }
}

/** 靠左的文字連結：字的左邊和上面的段落對齊 */
private fun linkEdge(c: Context) = LinearLayout.LayoutParams(-2, -2).apply { marginStart = -Paper.dp(c, 8) }

/** 鬧鐘會不會響：要開的權限一項一項列出來，並且可以馬上試 */
class RingCheckFragment : PaperFragment("鬧鐘會不會響") {
    companion object {
        /** 還有幾項沒開；0 表示都好了 */
        fun missing(c: Context, maker: String = Build.MANUFACTURER) = listOf(WakeScheduler.exact(c), NotificationManagerCompat.from(c).areNotificationsEnabled(), fullScreen(c), silent(c).isEmpty(), !restricted(c), !careWaits(c, maker)).count { !it }
        /** 這個牌子會自己關掉 App，而使用者還沒去看過那一項 */
        private fun careWaits(c: Context, maker: String) = WakeRules.phoneCare(maker) != null && !PlanStore(c).careSeen
        private fun audio(c: Context) = c.getSystemService(AudioManager::class.java)
        /** 鬧鐘音量，0 到 100 */
        private fun volume(c: Context) = audio(c).let { it.getStreamVolume(AudioManager.STREAM_ALARM) * 100 / it.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1) }
        private fun totalSilence(c: Context) = c.getSystemService(NotificationManager::class.java).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
        private fun silent(c: Context) = WakeRules.silentPhone(volume(c), totalSilence(c))
        private fun fullScreen(c: Context) = Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        /** 「電池用量」設成「受限制」：起床鬧鐘以外，要在背景做的事都被系統擋到打開 App 為止（A-018） */
        private fun restricted(c: Context) = Build.VERSION.SDK_INT >= 28 && c.getSystemService(ActivityManager::class.java).isBackgroundRestricted
        /** 設了鬧鐘，手機卻還差什麼沒開：一句話講清楚到時候會怎樣；都好了就是空字串。全螢幕沒開時會響也有通知可以點，所以不算 */
        fun blocked(c: Context, maker: String = Build.MANUFACTURER) = when {
            !WakeScheduler.exact(c) -> "手機的「鬧鐘和提醒」沒開，時間到了不會響。"
            silent(c).isNotEmpty() -> silent(c)
            !NotificationManagerCompat.from(c).areNotificationsEnabled() -> "手機的「通知」沒開，會響，但畫面跳不出來。"
            restricted(c) -> "手機限制了 App 的電池用量，鬧鐘會響，但不會提醒「該出門了」。"
            careWaits(c, maker) -> "這支手機會關掉沒在用的 App，時間到了可能不會響。"
            else -> ""
        }
    }

    internal var maker = Build.MANUFACTURER

    /** 從系統設定回來時，權限可能已經改變。音量面板只是蓋在上面，關掉時不會經過 onResume，所以也看視窗回到最前面 */
    override fun onResume() { super.onResume(); render() }
    private val focus = ViewTreeObserver.OnWindowFocusChangeListener { if (it) render() }
    override fun onStart() { super.onStart(); view?.viewTreeObserver?.addOnWindowFocusChangeListener(focus) }
    override fun onStop() { view?.viewTreeObserver?.removeOnWindowFocusChangeListener(focus); super.onStop() }

    override fun draw(c: Context) {
        val left = missing(c, maker)
        val care = WakeRules.phoneCare(maker)
        put(muted(if (left > 0) "還有 $left 項要改，點一下就能去開。" else if (care == null) "都設定好了，鬧鐘會準時響。" else "App 看得到的設定都開好了。"), 4)
        val pack = Uri.parse("package:${c.packageName}")
        check(R.drawable.ico_alarm, WakeScheduler.exact(c), "鬧鐘和提醒", "沒開的話，鬧鐘不會響") {
            go(Intent(if (Build.VERSION.SDK_INT >= 31) Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM else Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pack))
        }
        check(R.drawable.ico_bell, NotificationManagerCompat.from(c).areNotificationsEnabled(), "通知", "沒開的話，鬧鐘會響，但畫面和提醒都跳不出來") {
            notices(c)
        }
        check(R.drawable.ico_phone, fullScreen(c), "鎖定畫面全螢幕", "沒開的話，響鈴時要從通知點進來") {
            go(Intent(if (Build.VERSION.SDK_INT >= 34) Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT else Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pack))
        }
        val volume = volume(c)
        if (totalSilence(c)) check(R.drawable.ico_moon, false, "勿擾模式", "現在是「完全靜音」，鬧鐘也不會有聲音", always = true) { go(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        check(R.drawable.ico_volume, volume > 0, "鬧鐘音量", "現在是 0，響的時候沒有聲音", "✓ 現在是 $volume%" + if (volume <= 30) "，怕叫不醒可以調大聲一點" else "", always = true) {
            go(if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_VOLUME) else Intent(Settings.ACTION_SOUND_SETTINGS))
        }
        if (restricted(c)) check(R.drawable.ico_shield, false, "電池用量", "現在設成受限制：鬧鐘會響，但「該出門了」和朋友的驚喜包要等打開 App 才會來。點進去，在「電池」那一項改掉", always = true) {
            go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pack))
        }
        if (care != null) {
            val seen = PlanStore(c).careSeen
            put(Paper.row(c, R.drawable.ico_shield, care.title, if (seen) "去看過了。App 查不到有沒有開，鬧鐘沒響就再看一次。" else care.steps) {
                PlanStore(c).careSeen = true
                go(if (care.battery) Intent(Intent.ACTION_POWER_USAGE_SUMMARY) else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pack))
            }, 10)
        }
        val quiet = c.getSystemService(NotificationManager::class.java).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY
        put(muted((if (quiet) "手機的勿擾模式現在開著，請確認裡面有允許「鬧鐘」。\n" else "") + "手機半夜自動重新開機也會響：還沒解鎖前先用內建鈴聲，解鎖後才出現小遊戲。", 15f), 14)

        part(1, "現在就試一次") {
            addView(Paper.button(c, "試通知和震動", R.style.WakeSecondary) {
                c.sendBroadcast(Intent(c, ReminderReceiver::class.java).putExtra("EXTRA_TRIP_ID", "test_vibration").putExtra("EXTRA_TITLE", "通知測試").putExtra("EXTRA_MESSAGE", "看到這則通知、手機也震了一下，就表示提醒正常。"))
                say("送出了，看一下通知欄")
            }, Paper.lp(c, 12))
            addView(Paper.button(c, "1 分鐘後試「前一晚提醒」", R.style.WakeSecondary) { trip { evening(c, it) } }, Paper.lp(c, 10))
            addView(Paper.button(c, "1 分鐘後試「現在起身」畫面", R.style.WakeSecondary) {
                trip { t ->
                    ReminderManager.scheduleReminder(context = c.applicationContext, tripId = t.id, title = "該出門了（試一次）", message = "真的要出門時，就會像這樣提醒你",
                        triggerTime = System.currentTimeMillis() + 60_000L, requestCode = TripScheduler.REQUEST_CODE_TEST_DEPARTURE, isTest = true)
                    say("1 分鐘後會跳出來，先按電源鍵關掉螢幕")
                }
            }, Paper.lp(c, 10))
            addView(muted("試了沒跳出來、沒聲音或沒震動？" + care?.notices.orEmpty(), 15f), Paper.lp(c, 14))
            addView(Paper.button(c, "檢查 OnTime 的通知設定", R.style.WakeLink) { notices(c) }, linkEdge(c))
        }
    }

    private fun notices(c: Context) = go(if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))

    /** always：沒問題也可以點進去改（例如音量） */
    private fun check(icon: Int, ok: Boolean, title: String, detail: String, fine: String = "✓ 開了", always: Boolean = false, open: () -> Unit) {
        val c = requireContext()
        put(Paper.row(c, icon, title, if (ok) fine else if (always) detail else "還沒開。$detail", if (ok && !always) null else open), 10)
    }

    private fun go(intent: Intent) { runCatching { startActivity(intent) }.onFailure { say("這支手機沒有這個設定頁，請從系統的應用程式設定打開") } }

    private fun trip(then: (com.example.myapplicationproject.models.Trip) -> Unit) {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val trip = withContext(Dispatchers.IO) { DatabaseHelper(app).use { it.getTrips().firstOrNull() } }
            if (!isAdded) return@launch
            if (trip == null) say("還沒有行程，先到首頁點「算時間」") else then(trip)
        }
    }

    private fun evening(c: Context, trip: com.example.myapplicationproject.models.Trip) {
        val real = TripReminders.example(trip, System.currentTimeMillis())
        ReminderManager.scheduleReminder(c, trip.id, real.title, real.text, System.currentTimeMillis() + 60_000L, TripScheduler.REQUEST_CODE_TEST, isTest = true, locked = real.locked)
        say("1 分鐘後會收到提醒")
    }
}

/** 資料與隱私：資料放在哪裡、刪除、字體授權、中斷連線 */
class DataFragment : PaperFragment("資料與隱私") {
    override fun draw(c: Context) {
        part(0, "資料放在哪裡") {
            addView(Paper.text(c, "行程、紀錄、住處和地點的位置、桌布照片和錄音都存在這支手機，不會備份到雲端。", 16f), Paper.lp(c, 6))
            addView(Paper.text(c, "只有在「朋友」頁取了名字、開始連線之後，才會把這些交給朋友伺服器（Google 的 Firebase，放在新加坡）：暱稱、好友關係、幾點起床和手機的時區、你傳的驚喜包和留言（含錄音）、起床了沒、貪睡幾次，還有起床後回朋友的那句話。", 16f), Paper.lp(c, 10))
            addView(Paper.text(c, "你同意給好友看起床統計時，只會送準時率、平均起床時間、貪睡次數和連續天數。", 16f), Paper.lp(c, 10))
        }
        part(1, "會連到外面的時候") {
            addView(Paper.text(c, "在地圖上選位置，會從 OpenStreetMap 下載地圖圖片，對方會知道你看的是哪一區。", 16f), Paper.lp(c, 6))
            val store = PlanStore(c)
            addView(Paper.switch(c, "幫我查路上要多久", "把住處和目的地的座標傳給 OpenStreetMap 德國社群（FOSSGIS）的免費路線伺服器，不附上名字。點「我要睡了」也會再查一次。關掉就不再傳，時間自己填。", store.routeOk) { store.routeOk = it }, Paper.lp(c, 10))
            addView(Paper.button(c, "看隱私權政策", R.style.WakeLink) { (activity as? MainActivity)?.openDetailFragment(PolicyFragment()) }, linkEdge(c))
        }
        part(2, "刪除") {
            addView(delete("刪除所有出門與鬧鐘紀錄") {
                DatabaseHelper(it).use { db -> db.deleteTripLogs() }
                CheckInStore.clear(it)
                // 先回報狀態，避免刪掉的好友鬧鐘被重新收下
                val synced = runCatching { Remote.sync(it) }.isSuccess
                Surprises.forgetPast(it)
                WakeStore(it).use { store -> store.deleteFinished(includeRemote = synced) }
            }, Paper.lp(c, 12))
            addView(delete("刪除住處和所有地點的位置", "自動記錄出門會一起關掉。") {
                GeofenceHelper.clearHome(it)
                PlanStore(it).forgetPlaces()
                MapPickFragment.forgetMaps(it)
                GeofenceHelper.syncFromDb(it)
            }, Paper.lp(c, 10))
            addView(delete("刪除錄音和匯入的音樂（含朋友傳來的）") {
                Remote.deleteFriendRecordings(it)
                listOf(WakeAudio.MY_MUSIC, "rec:import", WakeAudio.MY_RECORDING).forEach { id -> WakeAudio.recording(it, id).delete() }
            }, Paper.lp(c, 10))
            if (Remote.connected(c)) addView(Paper.button(c, "中斷連線並刪除伺服器上的資料", R.style.WakeSecondary) { disconnect(c) }.apply { setTextColor(Paper.color(c, R.color.wake_danger)) }, Paper.lp(c, 10))
        }
        part(3, "字體授權") {
            addView(Paper.text(c, "芫荽和 XinYin Accent，都是 SIL\u00A0OFL\u00A01.1。", 16f), Paper.lp(c, 6))
            addView(Paper.button(c, "看授權全文", R.style.WakeLink) {
                val text = listOf("iansui_OFL.txt", "xinyin_OFL.txt").joinToString("\n\n——————\n\n") { name -> c.assets.open(name).bufferedReader().use { r -> r.readText() } }
                Ask(c).setTitle("字體授權（SIL OFL 1.1）").setMessage(text).setPositiveButton("關閉", null).show()
            }, linkEdge(c))
        }
    }


    private fun delete(label: String, note: String = "", action: (Context) -> Unit) = Paper.button(requireContext(), label, R.style.WakeSecondary) {
        Ask(requireContext()).setTitle("$label？").say("${note}刪除後無法復原。").setNegativeButton("取消", null)
            .setPositiveButton("刪除") { _, _ -> work("刪掉了", action) }.show()
    }

    private fun disconnect(c: Context) {
        Ask(c).setTitle("中斷連線並刪除資料？").say("伺服器上的暱稱、好友和驚喜包都會刪除，手機裡朋友傳來的驚喜包、留言和錄音也會刪掉。你自己設的鬧鐘照樣會響。")
            .setNegativeButton("取消", null).setPositiveButton("刪除") { _, _ ->
                inBackground({ Remote.disconnect(it) }, after = { activity?.supportFragmentManager?.setFragmentResult("friends_changed", Bundle()); render() }) { deleted ->
                    say(if (deleted) "已中斷並刪除資料" else "已中斷連線。現在連不到伺服器，下次打開 App、有網路時會再刪一次")
                }
            }.show()
    }
}

/** 隱私權政策全文（assets/privacy.md）：「## 」是小標題，「- 」是一項，其他是一段話。上架時公開網址放同一份 */
class PolicyFragment : PaperFragment("OnTime 隱私權政策") {
    override fun draw(c: Context) {
        val rows = c.assets.open("privacy.md").bufferedReader().use { it.readLines() }.drop(1).filter { it.isNotBlank() }
        rows.forEach { row ->
            when {
                row.startsWith("## ") -> put(Paper.text(c, row.drop(3), 21f, bold = true), 26)
                row.startsWith("- ") -> put(Paper.item(c, row.drop(2)), 8)
                else -> put(Paper.text(c, row, 16f), 8)
            }
        }
    }
}
