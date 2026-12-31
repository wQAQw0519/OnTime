package com.example.myapplicationproject

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.example.myapplicationproject.pet.PetIntroFragment
import com.example.myapplicationproject.pet.PetStore
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.PlanStore

/** 「設定」分頁：每一項是一個圖標和名稱，點進去才看到內容 */
class ProfileFragment : Fragment(R.layout.fragment_profile) {
    override fun onResume() { super.onResume(); draw() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // 從內頁回來時分頁沒有重新開始，所以內頁一開一關就重畫
        requireActivity().supportFragmentManager.addOnBackStackChangedListener(back)
    }

    private val back = androidx.fragment.app.FragmentManager.OnBackStackChangedListener { if (view != null) draw() }
    override fun onDestroyView() { requireActivity().supportFragmentManager.removeOnBackStackChangedListener(back); super.onDestroyView() }

    private fun draw() {
        val v = view ?: return
        val c = requireContext()
        val pet = PetStore(c)
        val list = v.findViewById<LinearLayout>(R.id.settingsList)
        list.removeAllViews()
        val habit = PlanStore(c).start
        val missing = RingCheckFragment.missing(c)
        fun row(icon: Int, title: String, detail: String, page: () -> Fragment) =
            list.addView(Paper.row(c, icon, title, detail) { (activity as? MainActivity)?.openDetailFragment(page()) }.also { Paper.tint(it, list.childCount) }, Paper.lp(c, 4))
        row(R.drawable.ico_bell, "鬧鐘會不會響", if (missing == 0) "都設定好了" else "還有 $missing 項要改") { RingCheckFragment() }
        row(R.drawable.ico_prepare, "我的習慣", listOf(habit.legs.joinToString("、") { it.mode.label }, habit.prep.joinToString("、") { it.name }).filter { it.isNotEmpty() }.joinToString("，").ifEmpty { "平常怎麼去、出門前做什麼" }) { HabitFragment() }
        row(R.drawable.ico_volume, "朋友叫我的範圍", Paper.words(listOf("音量", "小遊戲難度", "勿擾時段"), "、")) { BoundaryFragment() }
        row(R.drawable.ico_pin, "自動記錄出門", if (GeofenceHelper.isEnabled(c)) "開著" else "沒開") { AutoCheckInFragment() }
        row(R.drawable.ico_cat, pet.name, "改名字") { PetIntroFragment() }
        row(R.drawable.ico_shield, "資料與隱私", Paper.words(listOf("資料放在哪裡", "隱私權政策", "刪除"), "、")) { DataFragment() }
    }
}
