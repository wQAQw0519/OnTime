package com.example.myapplicationproject

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.Review
import java.util.Locale

// 【準時出門助手】實際耗時紀錄轉接器 (Adapter)
class RecordsAdapter(
    private val logs: List<TripLog>,
    private val onItemClick: (TripLog) -> Unit
) : RecyclerView.Adapter<RecordsAdapter.RecordViewHolder>() {

    class RecordViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvRecordText: TextView = view.findViewById(R.id.tvRecordText)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecordViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_record, parent, false)
        return RecordViewHolder(view)
    }

    override fun onBindViewHolder(holder: RecordViewHolder, position: Int) {
        val log = logs[position]
        // 日期寫成和其他頁一樣的「12 月 28 日（週一）」
        val day = runCatching { java.text.SimpleDateFormat("M 月 d 日（EEE）", Locale.TAIWAN).format(java.text.SimpleDateFormat("yyyy/MM/dd", Locale.US).parse(log.dateText)!!) }.getOrDefault(log.dateText)
        // 只按了「到了」的，沒有一段算得出時間
        val total = if (log.actualTotalMins > 0) "一共 ${log.actualTotalMins} 分鐘" else "只記了到的時間"
        val whole = Paper.flow("$total　$day\n${log.tripTitle}")
        holder.tvRecordText.text = android.text.SpannableString(whole).apply { setSpan(android.text.style.RelativeSizeSpan(1.35f), 0, Paper.reach(whole, total), 0) }
        // 每一段的長短照分鐘數；太短的留一點寬度才看得到，0 分鐘就不畫
        fun weight(id: Int, mins: Int) {
            val bar = holder.itemView.findViewById<View>(id)
            bar.visibility = if (mins > 0) View.VISIBLE else View.GONE
            bar.layoutParams = (bar.layoutParams as android.widget.LinearLayout.LayoutParams).apply { weight = mins.toFloat().coerceAtLeast(log.actualTotalMins * 0.06f) }
        }
        weight(R.id.barPrep, log.actualPrepMins); weight(R.id.barTravel, log.actualTravelMins); weight(R.id.barLast, log.actualLastMileMins)
        holder.itemView.findViewById<TextView>(R.id.tvRecordParts).text = Paper.words(Review.parts(log, "分") + if (log.isComplete) emptyList() else listOf("有幾步沒打卡"))
        holder.itemView.contentDescription = "$day ${log.tripTitle}，$total"
        holder.itemView.setOnClickListener {
            onItemClick(log)
        }
    }

    override fun getItemCount(): Int = logs.size
}
