package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Ask
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.PlanStore
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 自動記錄出門：離開住處、到目的地附近時用定位幫忙打卡。座標只存在這支手機。 */
class AutoCheckInFragment : PaperFragment("自動記錄出門") {
    private var trip: Trip? = null
    /** 拿到位置權限之後要接著做的事 */
    private var pending: (() -> Unit)? = null

    private val foreground = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val action = pending
        pending = null
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) action?.invoke() else { say("需要「精確位置」權限才能記錄出門與抵達"); render() }
    }
    private val background = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) turnOn() else { say("沒有選「一律允許」，App 關閉時無法自動記錄"); render() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        parentFragmentManager.setFragmentResultListener(MapPickFragment.SAVED, viewLifecycleOwner) { _, _ -> load() }
    }

    /** 從系統設定或地圖回來時，權限和位置都可能改變 */
    override fun onResume() { super.onResume(); load() }

    private fun load() {
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            trip = withContext(Dispatchers.IO) { runCatching { DatabaseHelper(app).use { it.getTrips().firstOrNull() } }.getOrNull()?.takeIf { it.repeat != TripRepeat.OFF } }
            if (isAdded) render()
        }
    }

    override fun draw(c: Context) {
        val home = GeofenceHelper.getHome(c)
        val on = GeofenceHelper.isEnabled(c)
        val trip = trip
        val placed = trip != null && PlanStore(c).place(trip.destinationName) != null
        put(Paper.switch(c, "用定位自動記錄", "離開住處記成「出門」，到目的地附近記成「停好車」。最後走到定點還是自己按「到了」。", on) { wanted ->
            if (wanted) start() else { GeofenceHelper.setEnabled(c, false); work("關掉了") { GeofenceHelper.syncFromDb(it) } }
        }, 10)
        val state = when {
            !on -> ""
            !GeofenceHelper.hasForegroundPermission(c) -> "開著，但缺少位置權限"
            !GeofenceHelper.hasBackgroundPermission(c) -> "開著，但位置權限不是「一律允許」，App 關閉時記不到"
            home == null || !placed -> "開著，但還缺${if (home == null) "住處" else "目的地"}的位置"
            else -> "開著，行程前後會自動記錄"
        }
        if (state.isNotEmpty()) put(Paper.text(c, state, 17f, if (state.contains("但")) R.color.wake_accent else R.color.wake_ink), 8)
        if (on && !GeofenceHelper.hasBackgroundPermission(c)) put(Paper.button(c, "去開權限", R.style.WakeSecondary) {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))) }
        }, 10)

        part(1, "住處") {
            addView(muted(if (home == null) "還沒設定" else "設定好了"), Paper.lp(c, 4))
            addView(Paper.button(c, "我現在在家，設為住處", R.style.WakeSecondary) {
                withLocation { here { lat, lng -> GeofenceHelper.setHome(c, lat, lng); work("記住住處的位置了") { GeofenceHelper.syncFromDb(it) } } }
            }, Paper.lp(c, 10))
            addView(Paper.button(c, "在地圖上選住處", R.style.WakeSecondary) { map(MapPickFragment.newInstance(MapPickFragment.MODE_HOME)) }, Paper.lp(c, 10))
        }
        part(2, if (trip == null) "目的地" else "目的地：${trip.destinationName}") {
            addView(muted(when { trip == null -> "還沒有行程，先到首頁點「算時間」"; placed -> "設定好了"; else -> "還沒設定" }), Paper.lp(c, 4))
            if (trip != null) {
                addView(Paper.button(c, "我現在在這裡，記住這個位置", R.style.WakeSecondary) {
                    withLocation { here { lat, lng -> PlanStore(c).setPlace(trip.destinationName, lat, lng); work("記住「${trip.destinationName}」的位置了") { GeofenceHelper.syncFromDb(it) } } }
                }, Paper.lp(c, 10))
                addView(Paper.button(c, "在地圖上選目的地", R.style.WakeSecondary) { map(MapPickFragment.newInstance(MapPickFragment.MODE_DESTINATION, trip.destinationName)) }, Paper.lp(c, 10))
            }
        }
        part(3, "位置會傳到哪裡") {
            addView(Paper.text(c, "自動記錄只在行程前後動作，用到的位置只留在這支手機，不會傳給我們或朋友。", 16f), Paper.lp(c, 6))
            addView(Paper.text(c, "在地圖上選位置時，會從 OpenStreetMap 下載地圖圖片。查路上要多久時，你答應過才會把住處和目的地的座標傳出去。", 16f), Paper.lp(c, 10))
        }
    }

    private fun map(page: MapPickFragment) { (activity as? MainActivity)?.openDetailFragment(page) }

    private fun withLocation(action: () -> Unit) {
        if (GeofenceHelper.hasForegroundPermission(requireContext())) { action(); return }
        pending = action
        foreground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    private fun start() {
        val c = requireContext()
        if (GeofenceHelper.getHome(c) == null) {
            render()
            Ask(c).setTitle("先設定住處").say("人在家裡時，按「我現在在家，設為住處」，再打開自動記錄。").setPositiveButton("好", null).show()
            return
        }
        withLocation {
            if (GeofenceHelper.hasBackgroundPermission(c)) turnOn()
            else Ask(c).setTitle("位置權限要選「一律允許」")
                .say("App 關著的時候也會用到你的位置，這樣才知道你「離開住處」或「到目的地附近」了，自動幫你記下時間。\n\n只在行程前後記錄。位置只留在這支手機，不會傳給我們或朋友。\n\n下一個畫面請選「一律允許」。")
                .setPositiveButton("去設定") { _, _ -> background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
                .setNegativeButton("取消") { _, _ -> render() }.setCancelable(false).show()
        }
    }

    private fun turnOn() { GeofenceHelper.setEnabled(requireContext(), true); work("打開了，出門和抵達會自動記錄") { GeofenceHelper.syncFromDb(it) } }

    @SuppressLint("MissingPermission") // 呼叫前已由 withLocation 確認權限
    private fun here(done: (Double, Double) -> Unit) {
        val c = requireContext()
        if (!GeofenceHelper.hasForegroundPermission(c)) return
        say("正在找目前位置…")
        LocationServices.getFusedLocationProviderClient(c).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { location ->
                if (!isAdded || view == null) return@addOnSuccessListener
                if (location == null) say("抓不到位置，請確認手機定位已開啟後再試一次") else done(location.latitude, location.longitude)
            }
            .addOnFailureListener { if (isAdded) say("取得位置失敗，請稍後再試") }
    }
}
