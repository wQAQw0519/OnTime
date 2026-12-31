package com.example.myapplicationproject

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetRules
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.pet.PetViews
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.remote.Surprises
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.WakeLook
import com.example.myapplicationproject.ui.follow
import com.example.myapplicationproject.wake.Night
import com.example.myapplicationproject.wake.Pack
import com.example.myapplicationproject.wake.WakeAudio
import com.example.myapplicationproject.wake.game
import com.example.myapplicationproject.wake.WakeStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 起床後拆禮物：這時候才看得到每位朋友準備的鈴聲、遊戲和留言。響鈴前打不開這一頁。 */
class GiftFragment : PaperFragment("拆禮物") {
    companion object { fun newInstance(id: String) = GiftFragment().apply { arguments = Bundle().apply { putString("id", id) } } }

    private var night: Night? = null
    private var loaded = false
    private var audio: WakeAudio? = null
    private var playing: Job? = null
    private val opened = HashSet<String>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        audio = WakeAudio(requireContext())
        val id = requireArguments().getString("id").orEmpty()
        // reveal 會再檢查一次：鬧鐘還沒結束就回傳 null。晚到的留言收到了，也直接出現在這一頁
        follow({ c -> WakeStore(c).use { it.get(id) }?.let { Surprises.reveal(c, it) } }) { now, _ -> night = now; loaded = true; if (now != null) Surprises.unwrapping(requireContext()); render() }
    }

    override fun onDestroyView() { playing?.cancel(); audio?.stop(); audio = null; super.onDestroyView() }

    override fun draw(c: Context) {
        if (!loaded) return
        put(PetViews.say(c, if (night?.packs.isNullOrEmpty()) PetPose.IDLE else PetPose.GIFT, PetRules.giftLine(PetStore(c).name, night?.packs?.size ?: 0, night?.notes?.size ?: 0)), 8)
        val n = night ?: return put(muted("起床之後才拆得開。", 17f), 14)
        val winner = n.packs.firstOrNull { it.id == n.winner }
        val order = listOfNotNull(winner) + n.packs.filter { it.id != n.winner }.sortedBy { it.at }
        if (order.size > 1 && opened.size < order.size) put(Paper.button(c, "全部拆開", R.style.WakeSecondary) { opened += order.map { it.id }; render() }, 14)
        order.forEachIndexed { i, p -> put(gift(c, p, i, p.id == n.winner), 16) }
        if (n.notes.isNotEmpty()) part(2, "留言") {
            n.notes.sortedBy { it.at }.forEach { note ->
                val words = listOf(note.sticker, note.text).filter { it.isNotBlank() }.joinToString(" ")
                addView(LinearLayout(c).apply { // 留言很長時，頭像也留在名字旁邊
                    addView(Paper.avatar(c, note.nick, Remote.place(c, note.from), 44))
                    addView(LinearLayout(c).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(muted(note.nick, 15f))
                        addView(Paper.text(c, words.ifEmpty { "（語音）" }, 18f))
                    }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Paper.dp(c, 12) })
                }, Paper.lp(c, 12))
                if (note.voice) addView(Paper.button(c, "播放 ${note.nick} 的語音", R.style.WakeSecondary) { play(Surprises.noteTone(note)) }, Paper.lp(c, 8))
            }
        }
    }

    /** 每個驚喜包一種顏色；抽中的那位放第一個 */
    private fun gift(c: Context, p: Pack, index: Int, winner: Boolean): View {
        val looks = arrayOf(
            intArrayOf(R.color.tint_butter, R.color.ink_gold, R.color.ink_coral), intArrayOf(R.color.tint_pink, R.color.ink_rose, R.color.ink_violet),
            intArrayOf(R.color.tint_mint, R.color.ink_mint, R.color.ink_blue), intArrayOf(R.color.tint_lilac, R.color.ink_violet, R.color.ink_blue), intArrayOf(R.color.tint_sky, R.color.ink_blue, R.color.ink_teal))
        val (fill, line, line2) = looks[index % looks.size]
        val open = p.id in opened
        return Paper.note(c, fill, line, line2, index + 2).apply {
            addView(LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(Paper.icon(c, R.drawable.ico_gift), LinearLayout.LayoutParams(Paper.dp(c, 64), Paper.dp(c, 64)))
                addView(LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Paper.text(c, p.nick, 22f, bold = true))
                    val about = listOfNotNull(if (winner) "今日鬧鐘主人，是他叫醒你的" else null, if (open) "你的好友「${p.fromName.ifEmpty { "朋友" }}」" else "包得好好的，還沒拆")
                    about.forEach { addView(muted(it, 15f), Paper.lp(c, 1)) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Paper.dp(c, 12) })
            })
            if (!open) {
                addView(Paper.button(c, Paper.air(if (Paper.bigText(c)) "拆開驚喜包" else "拆開${p.nick}的驚喜包"), if (winner) R.style.WakePrimary else R.style.WakeSecondary) { opened += p.id; render() }.apply { contentDescription = "拆開${p.nick}的驚喜包" }, Paper.lp(c, 12))
                return@apply
            }
            fun item(icon: Int, title: String, detail: String) = addView(LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(Paper.icon(c, icon), LinearLayout.LayoutParams(Paper.dp(c, 48), Paper.dp(c, 48)))
                addView(LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(muted(title, 15f)); addView(Paper.text(c, detail, 18f))
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Paper.dp(c, 12) })
            }, Paper.lp(c, 12))
            item(WakeLook.tone(p.tone), "鈴聲", WakeAudio.label(p.tone))
            item(WakeLook.kind(p.kind), "小遊戲", game(p.kind, p.difficulty, p.count, p.quiz.size))
            if (p.message.isNotBlank()) item(R.drawable.ico_mail, "留言", "「${p.message}」")
            addView(Paper.button(c, "聽聽看", R.style.WakeSecondary) { play(p.tone) }, Paper.lp(c, 14))
            if (!winner) addView(muted("這次沒抽中，所以沒有響。", 15f), Paper.lp(c, 10))
        }
    }

    private fun play(tone: String) {
        playing?.cancel(); audio?.stop()
        if (audio?.play(tone, false, fallback = false) != true) { say("這個聲音放不出來"); return }
        playing = viewLifecycleOwner.lifecycleScope.launch { delay(8000); audio?.stop() }
    }
}
