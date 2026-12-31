package com.example.myapplicationproject

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.SweepGradient
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.pet.PetPose
import com.example.myapplicationproject.pet.PetViews
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.ui.InkFrame
import com.example.myapplicationproject.ui.InkPen
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.wake.StatLine
import com.example.myapplicationproject.wake.Stats
import com.example.myapplicationproject.wake.WakeStats
import com.example.myapplicationproject.wake.WakeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** 起床統計：準時率、平均起床時間、貪睡次數、連續成功天數；自己起床和朋友叫醒分開看。資料只在這支手機上算。 */
class StatsFragment : PaperFragment("起床統計") {
    private var stats: Stats? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            stats = withContext(Dispatchers.IO) { WakeStore(app).use { store -> WakeStats.of(store.list().mapNotNull { WakeStats.record(it) }) } }
            render()
        }
    }

    override fun draw(c: Context) {
        val s = stats ?: return
        if (s.all.total == 0) {
            put(PetViews.ask(c, PetPose.IDLE, "還沒有紀錄", "鬧鐘響過一次之後，這裡就會開始幫你算。"), 10)
            friends(c)
            return
        }
        // 最上面：準時率圓環和連續天數
        put(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(RingView(c, s.all.rate ?: 0), LinearLayout.LayoutParams(Paper.dp(c, 148), Paper.dp(c, 148)))
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                addView(Paper.text(c, if (s.streak > 0) "連續 ${s.streak} 天\n準時" else "今天\n重新開始", 27f, hand = true, bold = true))
                addView(muted("自己玩完小遊戲關掉、沒超過賴床時間，才算準時。", 15f), Paper.lp(c, 6))
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Paper.dp(c, 14) })
        }, 8)
        put(Paper.flow(c, listOf(
            Triple(R.drawable.ico_alarm, "平均起床", s.all.avgMinute?.let { WakeStats.clock(it) } ?: "—"),
            Triple(R.drawable.ico_moon, "貪睡", "${s.all.snoozes} 次"),
            Triple(R.drawable.ico_bell, "響過", "${s.all.total} 次"))), 4)

        part(1, "最近 ${s.days.size} 個有鬧鐘的日子") {
            // 一排七天，用滿兩個星期就是兩排；圓圈才不會擠到被切掉
            s.days.withIndex().chunked(7).forEach { week -> addView(LinearLayout(c).apply {
                weightSum = 7f
                week.forEach { (i, day) ->
                    val (date, ok) = day
                    addView(LinearLayout(c).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                        contentDescription = "${date / 100 % 100} 月 ${date % 100} 日，${if (ok) "準時" else "沒有準時"}"
                        addView(View(c).apply {
                            isSelected = ok
                            background = InkFrame.of(c, InkFrame.Kind.ROUND, if (ok) R.color.tint_mint else R.color.wake_button, if (ok) R.color.ink_mint else R.color.ink_violet, if (ok) R.color.ink_teal else R.color.ink_blue) {
                                lineWidth = (if (ok) 1.1f else 1.5f) * resources.displayMetrics.density; hatch = if (ok) 0.8f else 0f; seed = i + 1; tick = true
                            }
                        }, LinearLayout.LayoutParams(Paper.dp(c, 30), Paper.dp(c, 30)))
                        addView(muted("${date % 100}", 14f).apply { gravity = Gravity.CENTER })
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
            }, Paper.lp(c, 10)) }
            addView(muted("打勾的是準時的日子，下面是幾號。", 15f), Paper.lp(c, 6))
        }

        part(2, "誰叫的比較有用？") {
            bar(this, "自己起床", s.self)
            bar(this, "朋友叫醒", s.friend)
        }
        val shared = runCatching { Remote.friends(c).filter { it.iShare && !it.iBlock }.map { it.name } }.getOrDefault(emptyList())
        put(muted(if (shared.isEmpty()) "這些數字只在你的手機上計算，朋友看不到。要給哪位好友看，到「朋友」頁點他的名字。"
            else "你同意給 ${shared.joinToString("、")} 看摘要（準時率、平均起床、貪睡次數、連續天數）。到「朋友」頁點他的名字可以關掉。", 15f), 14)
        friends(c)
    }

    /** 好友同意給我看的摘要。沒同意的好友不會出現在這裡 */
    private fun friends(c: Context) {
        val list = runCatching { Remote.friends(c).filter { it.stats != null && !it.iBlock } }.getOrDefault(emptyList())
        if (list.isEmpty()) return
        part(3, "好友的起床統計") {
            list.forEach { f ->
                val s = f.stats!!
                addView(LinearLayout(c).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(Paper.avatar(c, f.name, Remote.place(c, f.id), 48))
                    addView(LinearLayout(c).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(Paper.text(c, f.name, 18f))
                        addView(muted(if (s.rate < 0) "還沒有紀錄" else listOfNotNull("準時率 ${s.rate}%", if (s.avg >= 0) "平均 ${WakeStats.clock(s.avg)} 起床" else null,
                            "貪睡 ${s.snoozes} 次", if (s.streak > 0) "連續 ${s.streak} 天" else null).joinToString("，"), 15f))
                    }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Paper.dp(c, 12) })
                }, Paper.lp(c, 12))
            }
            addView(muted("只有同意分享的好友會出現在這裡，他們可以隨時關掉。", 15f), Paper.lp(c, 10))
        }
    }

    private fun bar(into: LinearLayout, label: String, line: StatLine) {
        val c = into.context
        val rate = line.rate
        into.addView(Paper.text(c, if (rate == null) "$label：還沒有紀錄" else "$label：$rate%（${line.onTime}/${line.total} 次準時）", 17f), Paper.lp(c, 10))
        if (rate == null) return
        into.addView(View(c).apply { background = ContextCompat.getDrawable(c, R.drawable.ink_slide)?.mutate()?.apply { level = rate * 100 } }, LinearLayout.LayoutParams(-1, Paper.dp(c, 24)).apply { topMargin = Paper.dp(c, 4) })
    }

    /** 準時率圓環：手畫的一圈，畫到幾分就是幾分 */
    private class RingView(context: Context, private val percent: Int) : View(context) {
        private val d = resources.displayMetrics.density
        private val rail = Path()
        private val done = Path()
        private val railPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Paper.color(context, R.color.wake_outline); alpha = 150 }
        private val donePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Paper.color(context, R.color.wake_ink); textAlign = Paint.Align.CENTER; typeface = ResourcesCompat.getFont(context, R.font.iansui)
            textSize = 32 * d * min(1.25f, resources.configuration.fontScale)
        }
        private val small = Paint(number).apply { textSize = 15 * d * min(1.25f, resources.configuration.fontScale) }

        init { contentDescription = "準時率 $percent%" }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            rail.rewind(); done.rewind()
            val pen = InkPen(percent + 5)
            val r = min(w, h) / 2f - 14 * d
            fun ring(radius: Float) = FloatArray(122).also { p ->
                for (i in 0..60) {
                    val a = -PI / 2 + 2 * PI * i / 60
                    val k = radius * (1 + pen.jit(0.006f))
                    p[i * 2] = w / 2f + (k * cos(a)).toFloat(); p[i * 2 + 1] = h / 2f + (k * sin(a)).toFloat()
                }
            }
            for (off in listOf(-8f, 8f)) pen.stroke(rail, ring(r + off * d), false, 0f, 1f, 1.4f * d, 0.03f, 0.03f, 0.5f * d, d)
            if (percent > 0) {
                val line = ring(r)
                pen.stroke(done, line, false, 0f, (percent / 100f).coerceAtLeast(0.05f), 13 * d, 0.05f, 0.05f, 0f, d)
                donePaint.shader = SweepGradient(w / 2f, h / 2f, intArrayOf(R.color.ink_teal, R.color.ink_blue, R.color.ink_violet, R.color.ink_mint, R.color.ink_teal).map { Paper.color(context, it) }.toIntArray(), null)
            }
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawPath(rail, railPaint)
            canvas.drawPath(done, donePaint)
            canvas.drawText("$percent%", width / 2f, height / 2f + number.textSize * 0.2f, number)
            canvas.drawText("準時率", width / 2f, height / 2f + number.textSize * 0.2f + small.textSize * 1.5f, small)
        }
    }
}
