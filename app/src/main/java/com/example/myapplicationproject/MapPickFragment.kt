package com.example.myapplicationproject

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.utils.GeofenceHelper
import com.example.myapplicationproject.utils.PlanStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.io.File
import java.util.Locale

/** 在地圖上選住處，或選「公司」這種目的地在哪裡。每個地點照名稱各記各的，換了目的地不會用到上一個地方的位置。 */
class MapPickFragment : Fragment() {

    companion object {
        private const val EXTRA_MODE = "extra_mode"
        private const val EXTRA_PLACE = "extra_place"
        const val MODE_HOME = "home"
        const val MODE_DESTINATION = "destination"
        /** 選好位置之後通知剛才那一頁 */
        const val SAVED = "map_pick_saved"

        // 什麼都不知道的時候，地圖先打開嘉義大學蘭潭校區這一帶；沒點過地圖不能存
        private const val DEFAULT_LAT = 23.4697
        private const val DEFAULT_LNG = 120.4855
        /** 圖釘的針尖在圖片高度的哪裡 */
        private const val PIN_TIP = 0.80f

        /** place：目的地的名稱；選住處時不用填 */
        fun newInstance(mode: String, place: String = "") = MapPickFragment().apply { arguments = bundleOf(EXTRA_MODE to mode, EXTRA_PLACE to place) }

        /** 看過的地圖暫存在 App 自己的資料夾，不用外部儲存權限 */
        private fun useCache(c: Context) = File(c.cacheDir, "osmdroid").also {
            Configuration.getInstance().apply {
                // OpenStreetMap 會封鎖 com.example.* 這類範例套件名稱，必須用能辨識本 App 的名稱（不含個人資料）
                userAgentValue = "OnTimeDepartureHelper/1.0 (Android course project; osmdroid)"
                osmdroidBasePath = it
                osmdroidTileCache = File(it, "tiles")
            }
        }

        /** 看過的地圖會透露住在哪一帶：刪除位置時一起清掉 */
        fun forgetMaps(c: Context) {
            val folder = useCache(c)
            runCatching { SqlTileWriter().refreshDb() } // 先關檔再刪，下次看地圖會重新建立
            folder.deleteRecursively()
        }
    }

    private val home get() = arguments?.getString(EXTRA_MODE) != MODE_DESTINATION
    private val place get() = arguments?.getString(EXTRA_PLACE).orEmpty()
    private lateinit var mapView: MapView
    private lateinit var told: TextView
    private lateinit var save: Button
    private lateinit var marker: Marker
    private lateinit var circle: Polygon
    /** 選到的位置；以前沒選過就是 null，點了地圖才有 */
    private var picked: GeoPoint? = null
    private var living: GeoPoint? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        useCache(requireContext())
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val c = requireContext()
        mapView = MapView(c).apply { id = R.id.mapPick; setTileSource(TileSourceFactory.MAPNIK); setMultiTouchControls(true); zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER); contentDescription = "地圖，點一下選位置" }
        told = Paper.text(c, "", 16f, R.color.wake_muted).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        save = Paper.button(c, "就選這裡", R.style.WakePrimary) { saveLocation() }
        // 上面一張紙寫要做什麼，中間是地圖，下面是固定的按鈕
        val top = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(c, R.drawable.paper_sheet)
            setPadding(Paper.dp(c, 22), Paper.dp(c, 18), Paper.dp(c, 22), Paper.dp(c, 18))
            addView(Paper.back(c) { (activity as? MainActivity)?.goBack() }, LinearLayout.LayoutParams(-2, -2))
            addView(Paper.title(c, if (home) "住處在哪裡" else "「$place」在哪裡"), Paper.lp(c, 0))
            addView(Paper.text(c, "點地圖放圖釘，兩指可以放大。\n" + if (home) "離開藍圈就算出門。" else "進到藍圈就算到了附近。", 16f, R.color.wake_muted), Paper.lp(c, 2))
        }
        val bottom = Paper.bar(c).apply { addView(told, Paper.lp(c)); addView(save, Paper.lp(c, 6)) }
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            // 紙的波浪邊要疊在地圖上面，所以上下兩張紙各往地圖裡伸一點
            addView(top, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = -Paper.dp(c, 12) })
            addView(FrameLayout(c).apply {
                addView(mapView, FrameLayout.LayoutParams(-1, -1))
                // 內建的放大縮小會蓋到左下角的地圖出處，換成右邊兩顆手畫的
                addView(LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Paper.sign(c, true, "放大地圖") { mapView.controller.zoomIn() }, LinearLayout.LayoutParams(Paper.dp(c, 48), Paper.dp(c, 48)))
                    addView(Paper.sign(c, false, "縮小地圖") { mapView.controller.zoomOut() }, LinearLayout.LayoutParams(Paper.dp(c, 48), Paper.dp(c, 48)).apply { topMargin = Paper.dp(c, 8) })
                }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { marginEnd = Paper.dp(c, 12); bottomMargin = Paper.dp(c, 28) })
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bottom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = -Paper.dp(c, 12) })
            top.elevation = 1f; bottom.elevation = 1f; top.outlineProvider = null; bottom.outlineProvider = null
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val c = requireContext()
        living = GeofenceHelper.getHome(c)?.let { GeoPoint(it.first, it.second) }
        if (picked == null) picked = if (home) living else PlanStore(c).place(place)?.let { GeoPoint(it.first, it.second) }

        mapView.controller.setZoom(16.0)
        // 沒選過就從住處附近開始找
        mapView.controller.setCenter(picked ?: living ?: GeoPoint(DEFAULT_LAT, DEFAULT_LNG))
        mapView.overlays.add(0, MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean { if (p != null) { picked = p; show() }; return true }
            override fun longPressHelper(p: GeoPoint?) = false
        }))
        // OpenStreetMap 使用規範：地圖上必須標示「© OpenStreetMap contributors」
        mapView.overlays.add(CopyrightOverlay(c).apply { setOffset(Paper.dp(c, 8), Paper.dp(c, 18)) }) // 往上移，不被下面那張紙蓋住
        // 先畫藍圈再放圖釘，圖釘才不會被圈蓋住
        circle = Polygon(mapView).apply {
            fillPaint.color = ColorUtils.setAlphaComponent(ContextCompat.getColor(c, R.color.ink_blue), 46)
            outlinePaint.color = ContextCompat.getColor(c, R.color.ink_blue)
            outlinePaint.strokeWidth = 2f * resources.displayMetrics.density
        }
        marker = Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, PIN_TIP)
            icon = pin()
            setInfoWindow(null) // 點圖釘不用跳出說明
            title = if (home) "住處" else place
        }
        show()
    }

    /** 手畫的圖釘 */
    private fun pin(): Drawable {
        val side = Paper.dp(requireContext(), 80)
        val art = ContextCompat.getDrawable(requireContext(), R.drawable.ico_pin)!!
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        art.setBounds(0, 0, side, side); art.draw(Canvas(bitmap))
        return bitmap.toDrawable(resources)
    }

    private fun show() {
        val p = picked
        save.isEnabled = p != null
        if (p == null) { told.text = "先在地圖上點一下。"; return }
        if (marker !in mapView.overlays) { mapView.overlays.add(circle); mapView.overlays.add(marker) }
        marker.position = p
        circle.points = Polygon.pointsAsCircle(p, (if (home) GeofenceHelper.HOME_RADIUS_M else GeofenceHelper.DESTINATION_RADIUS_M).toDouble())
        // 經緯度看不懂；離住處多遠，一眼就知道有沒有點錯城市
        val far = living?.takeIf { !home }?.distanceToAsDouble(p)
        told.text = Paper.air("圖釘放好了" + if (far == null) "。想換位置就再點一下。" else if (far < 1000) "，離住處直線大約 ${(far / 10).toInt() * 10} 公尺。" else "，離住處直線大約 ${String.format(Locale.US, "%.1f", far / 1000)} 公里。")
        mapView.invalidate()
    }

    private fun saveLocation() {
        val p = picked ?: return
        val app = requireContext().applicationContext
        if (home) GeofenceHelper.setHome(app, p.latitude, p.longitude) else PlanStore(app).setPlace(place, p.latitude, p.longitude)
        save.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) { runCatching { GeofenceHelper.syncFromDb(app) } }
            if (!isAdded) return@launch
            Toast.makeText(app, if (home) "記住住處的位置了" else "記住「$place」的位置了", Toast.LENGTH_SHORT).show()
            parentFragmentManager.setFragmentResult(SAVED, bundleOf())
            (activity as? MainActivity)?.goBack() // 選好了就回到剛才那一頁
        }
    }

    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { super.onPause(); mapView.onPause() }
    override fun onDestroyView() { super.onDestroyView(); mapView.onDetach() }
}
