package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Ask
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.inBackground
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.utils.PersonalizedSuggestion
import com.example.myapplicationproject.utils.PlanStore
import com.example.myapplicationproject.utils.PlanSync
import com.example.myapplicationproject.utils.PlanTrip
import com.example.myapplicationproject.utils.Review
import com.example.myapplicationproject.utils.TimeCalculator
import com.example.myapplicationproject.utils.TripScheduler
import com.example.myapplicationproject.wake.WakeHistoryFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 【準時出門助手】歷史耗時紀錄、4階段統計與個人化中位數建議
class RecordsFragment : Fragment() {

    private lateinit var tvStats: TextView
    private lateinit var tvSuggestionHeader: TextView
    private lateinit var tvSuggestionDetails: TextView
    private lateinit var btnApplySuggestion: Button
    private lateinit var layoutSuggestionCard: LinearLayout

    private lateinit var rvRecords: RecyclerView
    private var job: Job? = null
    /** 紀錄很多時先列最近的，按「看更早的」才全部列出來 */
    private var all = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_records, container, false)
        tvStats = view.findViewById(R.id.tvStats)
        layoutSuggestionCard = view.findViewById(R.id.layoutSuggestionCard)
        tvSuggestionHeader = view.findViewById(R.id.tvSuggestionHeader)
        tvSuggestionDetails = view.findViewById(R.id.tvSuggestionDetails)
        btnApplySuggestion = view.findViewById(R.id.btnApplySuggestion)
        rvRecords = view.findViewById(R.id.rvRecords)
        val c = requireContext()
        view.findViewById<LinearLayout>(R.id.recordTiles).addView(Paper.grid(c, listOf(
            Paper.tile(c, R.drawable.ico_stats, "起床統計", 68, 18f) { (activity as? MainActivity)?.openDetailFragment(StatsFragment()) },
            Paper.tile(c, R.drawable.ico_alarm, "起床紀錄", 68, 18f) { (activity as? MainActivity)?.openDetailFragment(WakeHistoryFragment()) }), 2))
        view.findViewById<View>(R.id.btnMoreRecords).setOnClickListener { all = true; loadData() }

        rvRecords.layoutManager = LinearLayoutManager(requireContext())

        return view
    }

    override fun onResume() {
        super.onResume()
        loadData()
    }

    private fun loadData() {
        val app = requireContext().applicationContext
        job?.cancel()
        job = viewLifecycleOwner.lifecycleScope.launch {
            val (trip, logs) = withContext(Dispatchers.IO) {
                DatabaseHelper(app).use { db ->
                    val trip = db.getTrips().firstOrNull()
                    trip to if (trip != null) db.getTripLogsByTripId(trip.id) else db.getTripLogs()
                }
            }
            view?.let { if (isAdded) show(it, trip, logs) }
        }
    }

    private fun show(v: View, currentTrip: Trip?, logs: List<TripLog>) {
        val count = logs.count { it.isComplete }
        // 只有去同一個地方、同樣去法的才能拿來比；有五次可用的才給建議（中位數）
        val alike = if (currentTrip == null) emptyList() else TimeCalculator.alike(currentTrip, logs)
        val suggestion = currentTrip?.let { TimeCalculator.advice(it, logs) }

        v.findViewById<View>(R.id.tvRecordsEmpty).isVisible = logs.isEmpty()
        tvStats.isVisible = logs.isNotEmpty()
        val words = arrayListOf(if (count > 0) "已經記了 $count 次出門" else "還沒有每一步都打卡的紀錄")
        if (currentTrip != null) {
            alike.firstOrNull { it.isComplete }?.let { words += "上次去${currentTrip.destinationName}，" + Review.missed(currentTrip.prepMins, currentTrip.travelMins, currentTrip.lastMileMins, it) }
            if (suggestion == null) words += "去${currentTrip.destinationName}再打卡 ${5 - alike.count { TimeCalculator.isUsable(it) }} 次，就能依你的習慣建議要抓多少時間。換地方或改搭別的會重新算，幾分鐘內連按完的不算。"
        }
        tvStats.text = words.joinToString("\n")

        layoutSuggestionCard.isVisible = suggestion != null
        if (currentTrip != null && suggestion != null) {
            tvSuggestionHeader.text = Paper.air("依你最近 ${suggestion.sampleCount} 次去${currentTrip.destinationName}的紀錄")
            tvSuggestionDetails.text = "建議這樣抓：\n準備 ${suggestion.suggestedPrepMins} 分鐘\n路上 ${suggestion.suggestedTravelMins} 分鐘" +
                if (suggestion.suggestedLastMileMins > 0) "\n下車後走路 ${suggestion.suggestedLastMileMins} 分鐘" else ""
            btnApplySuggestion.setOnClickListener { applySuggestion(currentTrip, suggestion) }
        }

        rvRecords.adapter = RecordsAdapter(if (all) logs else logs.take(RECENT)) { log -> showLogDetailDialog(log) }
        v.findViewById<View>(R.id.btnMoreRecords).isVisible = !all && logs.size > RECENT
    }

    /**
     * 套用建議：起床鬧鐘、首頁時間、出門提醒一起改。鬧鐘還沒響的話，先問過本人才改起床時間；
     * 選「維持」就什麼都不改，不會只改一半。
     */
    private fun applySuggestion(trip: Trip, s: PersonalizedSuggestion) {
        val app = requireContext().applicationContext
        val store = PlanStore(app)
        viewLifecycleOwner.lifecycleScope.launch {
            val alarm = withContext(Dispatchers.IO) { PlanSync.alarm(app) }
            val before = PlanSync.plan(store, alarm = alarm)
            if (before == null || !PlanTrip.agrees(trip, store.last, before, PlanSync.arrival(store, alarm))) {
                // 不是用「算起床時間」排的行程：沒有對應的鬧鐘，只改行程和提醒
                inBackground({ c ->
                    DatabaseHelper(c).use { it.updateTripTimeSettings(trip.id, s.suggestedPrepMins, s.suggestedTravelMins, s.suggestedLastMileMins) }
                    TripScheduler.rescheduleCurrentTrip(c)
                }) { done("已照建議調整行程") }
                return@launch
            }
            val routine = PlanTrip.fit(store.last, s.suggestedPrepMins, s.suggestedTravelMins, s.suggestedLastMileMins) { legs ->
                PlanSync.plan(store, store.last.copy(legs = legs), alarm)!!.segments.filter { it.estimated }.sumOf { it.mins } }
            val after = PlanSync.plan(store, routine, alarm)!!
            if (alarm != null && after.wakeAt <= System.currentTimeMillis() + 2 * 60_000L) {
                done("照建議算，起床時間已經過了。這次先不改，鬧鐘響過後再套用。"); return@launch
            }
            fun save() = inBackground({ c ->
                PlanSync.apply(c, alarm, routine).also { ok ->
                    // 下次算起床時間也從這裡開始
                    if (ok) { store.next = null; routine.legs.forEach { store.remember(it.mode.name, it.mins) } }
                }
            }) { ok ->
                done(if (!ok) "鬧鐘剛好有變動，沒有改" else if (alarm == null) "已照建議調整，下次算起床時間會用這個" else "改好了，${clock(after.wakeAt)} 叫你")
            }
            if (alarm == null || alarm.triggerAt == after.wakeAt) { save(); return@launch }
            Ask(requireContext()).setTitle("起床時間要一起改嗎？")
                .say("照建議抓時間的話：\n起床 ${clock(alarm.triggerAt)} 改成 ${clock(after.wakeAt)}\n出門 ${clock(before.leaveAt)} 改成 ${clock(after.leaveAt)}")
                .setNegativeButton("都維持原本", null)
                .setPositiveButton("改成 ${clock(after.wakeAt)}") { _, _ -> save() }.show()
        }
    }

    private fun clock(at: Long) = SimpleDateFormat("HH:mm", Locale.TAIWAN).format(Date(at))

    private fun done(message: String) {
        if (!isAdded) return
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        activity?.supportFragmentManager?.setFragmentResult("plan_saved", Bundle())
        loadData()
    }

    private fun showLogDetailDialog(log: TripLog) {
        val context = requireContext()
        val statusText = if (log.isComplete) "每一步都有打卡" else "有幾步沒打卡"
        val parts = Review.parts(log).let { if (it.isEmpty()) it else it + "一共 ${log.actualTotalMins} 分鐘" }
        val msg = listOf("${log.dateText}，$statusText", parts.joinToString("\n"), Review.auto(log)).filter { it.isNotEmpty() }.joinToString("\n\n")

        Ask(context)
            .setTitle(log.tripTitle)
            .say(msg)
            .setPositiveButton("好", null)
            .show()
    }

    private companion object { const val RECENT = 20 }
}
