package com.example.myapplicationproject

import com.example.myapplicationproject.ui.Ask
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.content.Intent
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.wake.*
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import androidx.lifecycle.lifecycleScope
import com.example.myapplicationproject.utils.DayNight
import com.example.myapplicationproject.utils.TripScheduler
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.repeatOnLifecycle

// 【準時出門助手】主 Activity - 承載四個分頁（今天、朋友、紀錄、設定）和從分頁點進去的內頁
class MainActivity : AppCompatActivity() {

    private lateinit var viewPager: ViewPager2
    private var backdrop: WallpaperView? = null
    private lateinit var bottomNavigation: BottomNavigationView
    private lateinit var detailContainer: View

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (!isGranted) {
            showNotificationPermissionDeniedDialog()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        DayNight.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        repairPlannedTrip()
        backdrop = WallpaperView(this).also { findViewById<android.view.ViewGroup>(android.R.id.content).addView(it, 0) }
        WakeService.channels(this)
        com.example.myapplicationproject.receiver.ReminderReceiver.createNotificationChannels(this)
        // 第一次進 App：小寵物先打招呼。自動測試執行時不跳出來，以免擋住測試畫面
        val met = com.example.myapplicationproject.pet.PetStore(this).met || runCatching { Class.forName("androidx.test.espresso.Espresso") }.isSuccess
        if (savedInstanceState == null && !met && intent.getStringExtra("wake_id").isNullOrBlank()) window.decorView.post {
            if (!isFinishing && supportFragmentManager.findFragmentById(R.id.detailContainer) == null) openDetailFragment(com.example.myapplicationproject.pet.PetIntroFragment())
        }

        // 每次開啟 App 都重排行程提醒：從 Android Studio 重新安裝或強制停止 App 會清掉所有鬧鐘
        val appContext = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            try { TripScheduler.rescheduleCurrentTrip(appContext) } catch (_: Exception) { }
            // M3：定位圍欄也會在重新安裝、重開機後消失，一併重新註冊
            try { com.example.myapplicationproject.utils.GeofenceHelper.syncFromDb(appContext) } catch (_: Exception) { }
            // 起床鬧鐘也一樣：重新安裝或強制停止之後，打開 App 就補排
            try { WakeScheduler.restore(appContext) } catch (_: Exception) { }
        }

        supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) { if (f.id == R.id.detailContainer) keepClear(v) }
        }, false)
        viewPager = findViewById(R.id.viewPager)
        watchRinging()
        bottomNavigation = findViewById(R.id.bottomNavigation)
        bottomNavigation.itemIconTintList = null // 圖標是彩色插畫，不要被染成單色（XML 裡寫 @null 沒有用）
        bottomNavigation.setLayerType(View.LAYER_TYPE_HARDWARE, null) // 和首頁一樣：桌布在流動時不用跟著重畫
        detailContainer = findViewById(R.id.detailContainer)

        // 邊到邊顯示：上方避開狀態列；下方的導覽列一路鋪到底，內容不會跑到它後面。鍵盤出現時內容往上讓，導覽列先收起來
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            typing = ime.bottom > 0
            v.setPadding(bars.left, bars.top, bars.right, ime.bottom)
            below = if (typing) 0 else bars.bottom
            supportFragmentManager.findFragmentById(R.id.detailContainer)?.view?.let(::keepClear)
            bottomNavigation.updatePadding(bottom = bars.bottom)
            showTabs()
            insets
        }
        // 留白由上面統一算，不要讓它自己再加一次
        ViewCompat.setOnApplyWindowInsetsListener(bottomNavigation) { _, insets -> insets }

        viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = 4
            override fun createFragment(position: Int): Fragment {
                return when (position) {
                    0 -> HomeFragment()
                    1 -> FriendsFragment()
                    2 -> RecordsFragment()
                    3 -> ProfileFragment()
                    else -> HomeFragment()
                }
            }
        }

        // ViewPager2 滑動切換 BottomNavigationView 狀態
        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                bottomNavigation.menu.getItem(position).isChecked = true
                backdrop?.flowing(position == 0 && !detailContainer.isVisible)
            }
        })

        // BottomNavigationView 點擊切換 ViewPager2 頁面
        bottomNavigation.setOnItemSelectedListener { item ->
            if (detailContainer.visibility == View.VISIBLE) {
                closeDetailFragment()
            }

            // 點底部分頁直接切換、不播滑動動畫：反應較快，也避免連續點擊時停在中途的分頁
            val target = when (item.itemId) {
                R.id.nav_home -> 0
                R.id.nav_wake -> 1
                R.id.nav_records -> 2
                R.id.nav_profile -> 3
                else -> viewPager.currentItem
            }
            viewPager.setCurrentItem(target, false)
            true
        }

        onBackPressedDispatcher.addCallback(this, backKey)

        if (met) askNotifications() // 還沒見過面的，等小寵物打完招呼再問（PetIntroFragment）
        // 從「最近使用」再打開時，系統會把當初那個響鈴通知又送來一次：那次早就結束了，不用再帶去看
        if (savedInstanceState == null) { if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) openWakeIntent(intent) }
        else if (supportFragmentManager.findFragmentById(R.id.detailContainer) != null) {
            detailContainer.visibility = View.VISIBLE
            showTabs()
        }
    }

    /** 手勢條的高度。內頁的桌布一路鋪到螢幕最下面，只把內容往上讓 */
    private var below = 0
    private fun keepClear(view: View) {
        val page = view.findViewWithTag<View>(com.example.myapplicationproject.ui.Paper.BAR) ?: view // 有固定在底部的那一條時，由它往上讓
        val own = page.getTag(R.id.detailContainer) as? Int ?: page.paddingBottom.also { page.setTag(R.id.detailContainer, it) }
        page.updatePadding(bottom = own + below)
    }

    /** 返回鍵：內頁開著才由我們回上一頁，在首頁交給系統離開 App。在首頁攔下來再放手的話，回到 App 之後就不會再攔，內頁按返回會剩一片空白 */
    private val backKey = object : OnBackPressedCallback(false) { override fun handleOnBackPressed() = goBack() }

    private var typing = false
    /** 內頁打開時藏起分頁（位置照留，「換桌布」要用它畫預覽）；打字時收起導覽列 */
    private fun showTabs() {
        val inner = detailContainer.isVisible
        backKey.isEnabled = inner
        viewPager.visibility = if (inner) View.INVISIBLE else View.VISIBLE
        bottomNavigation.visibility = if (typing) View.GONE else if (inner) View.INVISIBLE else View.VISIBLE
        backdrop?.flowing(!inner && viewPager.currentItem == 0)
    }

    /** 「換桌布」的預覽：把真的首頁和導覽列照位置縮成 width 這麼寬畫出來。首頁還沒排好版時回傳 false */
    fun drawHome(canvas: android.graphics.Canvas, width: Int): Boolean {
        val home = supportFragmentManager.fragments.firstOrNull { it is HomeFragment }?.view ?: return false
        val full = window.decorView.width
        if (full == 0 || home.width == 0 || home.height == 0) return false
        val save = canvas.save()
        canvas.scale(width / full.toFloat(), width / full.toFloat())
        val at = IntArray(2)
        viewPager.getLocationInWindow(at)
        canvas.translate(at[0].toFloat(), at[1].toFloat())
        // 首頁捲動過的話，上緣的淡出會畫在錯的位置，先關掉再畫
        val fade = home.isVerticalFadingEdgeEnabled
        home.isVerticalFadingEdgeEnabled = false
        home.draw(canvas)
        home.isVerticalFadingEdgeEnabled = fade
        canvas.translate((bottomNavigation.left - viewPager.left).toFloat(), (bottomNavigation.top - viewPager.top).toFloat())
        if (bottomNavigation.height > 0) bottomNavigation.draw(canvas)
        canvas.restoreToCount(save)
        return true
    }

    override fun onUserInteraction() { super.onUserInteraction(); backdrop?.touched(); findViewById<com.example.myapplicationproject.pet.CatView>(R.id.homePet)?.touched() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openWakeIntent(intent)
    }

    /** 回到 App 時如果已經入夜（或天亮了），換成對應的深淺色 */
    override fun onStart() {
        super.onStart()
        DayNight.apply(this)
    }

    override fun onResume() {
        super.onResume()
        // 手機空間滿的時候只記在 App 裡的鬧鐘，再存一次
        lifecycleScope.launch(Dispatchers.IO) { WakeStore(applicationContext).use { it.saveKept() } }
        com.example.myapplicationproject.remote.Remote.scheduleSync(this)
        com.example.myapplicationproject.remote.Remote.syncSoon(this)
    }

    /** App 開著的時候鬧鐘響了：直接跳到響鈴畫面，不用再去點通知。這次響鈴只自動帶一次，使用者按「先離開」後不再拉回來。 */
    private var ringShown: String? = null
    private fun watchRinging() = lifecycleScope.launch {
        repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                val ringing = runCatching { withContext(Dispatchers.IO) { WakeStore(applicationContext).use { store ->
                    store.list().firstOrNull { it.status == WakeStatus.RINGING && it.startedAt > 0 } } } }.getOrNull()
                val key = ringing?.let(WakeRingFragment::which)
                if (ringing != null && key != ringShown) {
                    ringShown = key
                    if (supportFragmentManager.findFragmentById(R.id.detailContainer) !is WakeRingFragment) openDetailFragment(WakeRingFragment.newInstance(ringing.id))
                }
                kotlinx.coroutines.delay(2000)
            }
        }
    }

    fun showFriendsTab() { bottomNavigation.selectedItemId = R.id.nav_wake }

    private fun openWakeIntent(intent: Intent) {
        intent.getStringExtra("wake_id")?.takeIf { it.isNotBlank() }?.let {
            openDetailFragment(WakeRingFragment.newInstance(it))
        }
        // 點了朋友的通知（Remote.notify）：那一則看過了，再到它說的那一頁
        intent.getIntExtra("news", 0).let { if (it != 0) com.example.myapplicationproject.remote.Remote.forget(this, it) }
        intent.getStringExtra("friend")?.let { openDetailFragment(FriendFragment.newInstance(it)) }
        intent.getStringExtra("gifts")?.let { openDetailFragment(GiftFragment.newInstance(it)) }
    }

    /** 系統會不會跳出來問「能不能通知」。只問一次：不給的話，首頁的對話框和「鬧鐘會不會響」會一直寫著沒開，不用每次打開都擋住畫面 */
    val willAskNotifications: Boolean
        get() = Build.VERSION.SDK_INT >= 33 && !asked.getBoolean("asked_notifications", false) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    private val asked get() = getSharedPreferences("app_prefs", MODE_PRIVATE)

    fun askNotifications() {
        if (!willAskNotifications) return
        asked.edit().putBoolean("asked_notifications", true).apply()
        requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun showNotificationPermissionDeniedDialog() {
        Ask(this)
            .setTitle("需要通知權限")
            .say("沒有通知權限，鬧鐘畫面和出門提醒都跳不出來。要開啟的話，到「設定」的「鬧鐘會不會響」。")
            .setPositiveButton("確定", null)
            .show()
    }

    /** 桌布設定改了，背景跟著換。image＝圖片本身換了（要重讀），否則只是遮罩、位置這類設定 */
    fun refreshWallpaper(image: Boolean) { backdrop?.let { if (image) it.reload() else it.restyle() } }

    /** 打開一個內頁。開著的視窗問的是原本那一頁的事，頁面換了就一起收掉：留著會蓋住新的頁面（鬧鐘的題目），一回答還會閃退。instead＝取代現在這一頁（例如設好鬧鐘後看結果，返回時不該回到填寫頁） */
    fun openDetailFragment(fragment: Fragment, instead: Boolean = false) {
        if (supportFragmentManager.isStateSaved) return
        if (samePage(current(), fragment)) return
        if (instead && current() != null) return leave { Ask.closeAll(); supportFragmentManager.popBackStackImmediate(); openDetailFragment(fragment) } // 底下剛好就是要看的那一頁，就不會再疊一張
        Ask.closeAll()
        detailContainer.visibility = View.VISIBLE
        showTabs()
        supportFragmentManager.beginTransaction()
            .replace(R.id.detailContainer, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    private fun current() = supportFragmentManager.findFragmentById(R.id.detailContainer)

    /**
     * 離開現在這一頁。這一頁可能還在打開的途中就發現自己該走了（例如鬧鐘已經響完，資料又剛好瞬間讀到），
     * 這時系統不准換頁，會丟例外：等它開好再換。等的時候別的頁面先開了（例如鬧鐘響了）就算了，不能收掉人家的。
     */
    private fun leave(change: () -> Unit) {
        val page = current()
        fun go(waited: Boolean) {
            if (supportFragmentManager.isStateSaved) return
            try { supportFragmentManager.executePendingTransactions() }
            catch (e: IllegalStateException) {
                if ("already executing" !in e.message.orEmpty()) throw e // 別種問題不能吞掉
                detailContainer.post { go(waited = true) }
                return
            }
            if (!waited || current() === page) change()
        }
        go(waited = false)
    }

    /** 同一種頁面、帶的資料也一樣（例如響鈴頁開著又點了通知）：不要疊第二張。Bundle 的 == 只認同一個物件，要一項一項比 */
    @Suppress("DEPRECATION")
    private fun samePage(now: Fragment?, next: Fragment): Boolean {
        val a = now?.arguments; val b = next.arguments
        return now != null && now::class == next::class && a?.keySet().orEmpty() == b?.keySet().orEmpty() && a?.keySet().orEmpty().all { a?.get(it) == b?.get(it) }
    }

    /** 返回上一頁；已經是最外面的內頁就回到分頁。響鈴畫面離開後一律回分頁，不回到中途那一頁 */
    fun goBack() = leave {
        Ask.closeAll()
        if (supportFragmentManager.backStackEntryCount > 1 && current() !is WakeRingFragment) supportFragmentManager.popBackStackImmediate()
        else closeDetailFragment()
    }

    /** 事情做完了，直接回到分頁 */
    fun closeDetailFragment() = leave {
        Ask.closeAll()
        // 從通知打開響鈴頁又馬上離開：watchRinging 可能還沒輪到看，先記下來，不然會再被拉回去一次
        (current() as? WakeRingFragment)?.seen?.let { ringShown = it }
        detailContainer.visibility = View.GONE
        showTabs()
        supportFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        // 回到分頁時讓清單重讀（例如剛貪睡，鬧鐘時間變了）
        supportFragmentManager.setFragmentResult("detail_closed", Bundle())
    }

    /** 舊版存錯的行程修一次，見 [com.example.myapplicationproject.utils.PlanSync.repairTrip] */
    private fun repairPlannedTrip() {
        val app = applicationContext
        Thread { runCatching { com.example.myapplicationproject.utils.PlanSync.repairTrip(app) } }.start()
    }
}
