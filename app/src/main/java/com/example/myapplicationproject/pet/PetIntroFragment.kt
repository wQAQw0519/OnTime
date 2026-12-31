package com.example.myapplicationproject.pet

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import com.example.myapplicationproject.MainActivity
import com.example.myapplicationproject.R
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.PlanLook
import com.example.myapplicationproject.utils.Leg
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PrepItem
import com.example.myapplicationproject.utils.WalkSpeed

/**
 * 第一次見面：貓先揮手、請你幫牠取名字，再一次問一件事（暱稱、常用交通工具、走路速度、出門前要做的事）。
 * 每一步都可以跳過，之後在「我的習慣」都能改。見過面之後再進來，就只剩改名字。
 */
class PetIntroFragment : Fragment() {
    private lateinit var paper: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var store: PetStore
    /** 打招呼和說完時，紙上面那隻大大的貓；問問題時收起來 */
    private lateinit var floating: CatView
    private var step = 0
    private var turn = 0
    private val prep = LinkedHashSet<String>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        requireContext().let { c ->
            floating = PetViews.face(c, PetPose.WAVE, if (Paper.short(c)) 104 else 136).apply { minimumHeight = Paper.dp(c, 190); setPadding(Paper.dp(c, 10), Paper.dp(c, 30), Paper.dp(c, 6), Paper.dp(c, 10)); raft = true }
            Paper.page(c, above = floating).let { (outer, page) -> scroll = outer; paper = page; outer }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        store = PetStore(requireContext())
        savedInstanceState?.let { step = it.getInt("step"); prep.addAll(it.getStringArrayList("prep").orEmpty()) }
        // 返回鍵：回上一題；第一題才離開
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!store.met && step > 0) { step--; show() } else (activity as? MainActivity)?.run { goBack(); askNotifications() }
            }
        })
        show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("step", step); outState.putStringArrayList("prep", ArrayList(prep))
    }

    private fun next() { step++; show(); scroll.scrollTo(0, 0) }
    private fun finish() { store.met = true; (activity as? MainActivity)?.run { closeDetailFragment(); askNotifications() } }

    private fun show() {
        paper.removeAllViews()
        floating.visibility = if (store.met || step in 1..LAST) View.GONE else View.VISIBLE
        floating.pose = if (step == 0) PetPose.WAVE else PetPose.HAPPY
        floating.contentDescription = Paper.air(store.name + floating.pose.word)
        if (store.met) { rename(); return }
        when (step) {
            0 -> hello()
            1 -> owner()
            2 -> mode()
            3 -> walk()
            4 -> prepare()
            else -> done()
        }
    }

    private fun put(v: View, top: Int = 0) = paper.addView(v, Paper.lp(requireContext(), top))
    private fun centre(v: View, w: Int, h: Int, top: Int = 0) = paper.addView(v, LinearLayout.LayoutParams(w, h).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Paper.dp(requireContext(), top) })
    private fun link(label: String, click: () -> Unit) = centre(Paper.button(requireContext(), label, R.style.WakeLink, click), -2, -2, 6)

    /** 上面是貓和牠說的話 */
    private fun say(words: String) {
        put(Paper.text(requireContext(), "第 $step 題，共 $LAST 題", 14f, R.color.wake_muted))
        put(PetViews.say(requireContext(), PetPose.IDLE, words, 58), 6)
    }

    /** 第一頁就是幫貓取名字；先填好預設的名字，不改也可以 */
    private fun hello() {
        val c = requireContext()
        put(Paper.title(c, "嗨，幫我取個名字").apply { gravity = Gravity.CENTER }, 2)
        put(Paper.text(c, "我住在你的手機裡，會幫你算幾點起床，再把你叫醒。", 17f).apply { gravity = Gravity.CENTER }, 6)
        val input = nameBox()
        put(Paper.button(c, "就叫這個", R.style.WakePrimary) { store.name = input.text.toString(); next() }, 12)
        link("先跳過，之後再說") { finish() }
    }

    /** 名字先填好，點一下就全選，直接打字就會換掉 */
    private fun nameBox() = Paper.input(requireContext(), PetRules.NAME, store.name, PetRules.NAME_MAX * 4) {}.also { input ->
        input.setSelectAllOnFocus(true)
        put(input, 14)
        put(Paper.text(requireContext(), "最多 ${PetRules.NAME_MAX} 個字，中文、英文、emoji 都可以", 14f, R.color.wake_muted), 4)
        put(Paper.button(requireContext(), "幫我想一個", R.style.WakeSecondary) { input.setText(PetRules.suggest(turn++)); input.setSelection(input.text.length) }, 10)
    }

    private fun owner() {
        say("我是${store.name}！\n那我要怎麼叫你？")
        val input = Paper.input(requireContext(), "你的暱稱", store.owner, 12) {}
        put(input, 16)
        put(Paper.button(requireContext(), "好了", R.style.WakePrimary) { store.owner = input.text.toString(); next() }, 14)
        skip()
    }

    private fun mode() {
        val c = requireContext()
        say("你平常最常怎麼出門？\n我先記著，每次都可以改。")
        put(PlanLook.modes(c, emptySet()) { m ->
            PlanStore(c).let { plans -> plans.habit { it.copy(legs = listOf(Leg(m, plans.remembered(m.name, PlanLook.mins(m))))) } }
            next()
        }, 16)
        skip()
    }

    private fun walk() {
        val c = requireContext()
        say("你走路快不快？\n算走路時間會用到。")
        WalkSpeed.entries.forEach { w ->
            put(Paper.button(c, if (w == WalkSpeed.SLOW) Paper.words(listOf(w.label, "（先用這個最保險）"), "") else w.label, if (w == WalkSpeed.SLOW) R.style.WakePrimary else R.style.WakeSecondary) {
                PlanStore(c).habit { it.copy(walk = w) }; next()
            }, 12)
        }
        skip()
    }

    private fun prepare() {
        val c = requireContext()
        say("出門前要做哪些事？\n可以選好幾個，\n每件要多久之後再填。")
        fun toggle(name: String) { if (!prep.add(name)) prep.remove(name); show() }
        put(PlanLook.prep(c, prep, { PlanLook.addPrep(c) { if (it !in prep) toggle(it) } }) { toggle(it) }, 16)
        put(Paper.button(c, "選好了", R.style.WakePrimary) {
            if (prep.isNotEmpty()) PlanStore(c).let { plans -> plans.habit { r -> r.copy(prep = prep.map { PrepItem(it, plans.remembered(it, PlanLook.mins(it))) }) } }
            next()
        }, 18)
        skip()
    }

    private fun done() {
        val c = requireContext()
        put(Paper.title(c, if (store.owner.isNotEmpty()) "好了，${store.owner}！" else "好了！").apply { gravity = Gravity.CENTER }, 4)
        put(Paper.text(c, "之後由${store.name}幫你算幾點起床。剛剛說的都能在「設定」的「我的習慣」改。", 17f).apply { gravity = Gravity.CENTER }, 8)
        if ((activity as? MainActivity)?.willAskNotifications == true)
            put(Paper.text(c, "等一下手機會問能不能通知你，請按「允許」，鬧鐘才跳得出來。", 17f).apply { gravity = Gravity.CENTER }, 10)
        put(Paper.button(c, "開始用", R.style.WakePrimary) { finish() }, 22)
    }

    private fun skip() = link("跳過這題") { next() }

    /** 見過面之後：只改名字 */
    private fun rename() {
        val c = requireContext()
        paper.addView(Paper.back(c) { (activity as? MainActivity)?.goBack() }, LinearLayout.LayoutParams(-2, -2))
        centre(PetViews.face(c, PetPose.WAVE, 84), -2, -2, 4)
        put(Paper.title(c, "幫我改名字").apply { gravity = Gravity.CENTER }, 2)
        val input = nameBox()
        put(Paper.button(c, "就叫這個", R.style.WakePrimary) { store.name = input.text.toString(); (activity as? MainActivity)?.goBack() }, 12)
    }

    private companion object {
        /** 取完名字以後要問幾件事 */
        const val LAST = 4
    }
}
