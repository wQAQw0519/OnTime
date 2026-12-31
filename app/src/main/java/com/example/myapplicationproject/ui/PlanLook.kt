package com.example.myapplicationproject.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import com.example.myapplicationproject.R
import com.example.myapplicationproject.utils.Mode

/** 交通工具和準備事項的圖標、平常要幾分鐘。「算時間」「我的習慣」「第一次見面」共用，三個地方才會長得一樣。 */
object PlanLook {
    fun icon(mode: Mode) = when (mode) {
        Mode.WALK -> R.drawable.ico_walk; Mode.BIKE -> R.drawable.ico_bike; Mode.SCOOTER -> R.drawable.ico_scooter; Mode.CAR -> R.drawable.ico_car
        Mode.BUS -> R.drawable.ico_bus; Mode.TRAIN -> R.drawable.ico_train; Mode.METRO -> R.drawable.ico_metro
    }
    fun mins(mode: Mode) = if (mode == Mode.WALK) 5 else 15

    /** 內建的準備事項和預設分鐘；使用者自己加的不在這裡 */
    val prep = linkedMapOf("洗澡" to 15, "化妝" to 15, "早餐" to 15, "換衣服" to 5, "整理包包" to 5, "餵寵物" to 5)
    fun icon(prep: String) = when (prep) {
        "洗澡" -> R.drawable.ico_shower; "化妝" -> R.drawable.ico_makeup; "早餐" -> R.drawable.ico_breakfast
        "換衣服" -> R.drawable.ico_clothes; "整理包包" -> R.drawable.ico_bag; "餵寵物" -> R.drawable.ico_pet; else -> R.drawable.ico_prepare
    }
    fun mins(prep: String) = this.prep[prep] ?: 10

    /** 選交通工具，可以複選 */
    fun modes(c: Context, picked: Set<Mode>, click: (Mode) -> Unit): LinearLayout = Paper.grid(c, Mode.entries.map { m ->
        Paper.tile(c, icon(m), m.label) { click(m) }.also { Paper.mark(it, m.label, m in picked) }
    })

    /** 選準備事項，可以複選；最後一格是「自己加」 */
    fun prep(c: Context, picked: Set<String>, add: () -> Unit, click: (String) -> Unit): LinearLayout = Paper.grid(c, (prep.keys + picked).distinct().map<String, View> { n ->
        Paper.tile(c, icon(n), n) { click(n) }.also { Paper.mark(it, n, n in picked) }
    } + Paper.tile(c, R.drawable.ico_plus, "自己加") { add() })

    /** 「自己加」的輸入框 */
    fun addPrep(c: Context, done: (String) -> Unit) {
        val input = Paper.input(c, "例如：遛狗", "", 10) {}
        Paper.dialog(c, "加一件事", input, "加入") { input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(done) }
    }
}
