package com.example.myapplicationproject

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplicationproject.utils.WallpaperStore
import com.example.myapplicationproject.utils.Wallpapers
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 「換桌布」用自己照片時的六項要求裡，能自動檢查的部分。
 * 系統照片選擇器本身、兩指縮放、真的相機照片要在手機上用手測。
 * 跑完會把原本的桌布設定和照片放回去。
 */
@RunWith(AndroidJUnit4::class)
class WallpaperDeviceTest {
    init { TestPhone.allow() }

    private val i get() = InstrumentationRegistry.getInstrumentation()
    private val c get() = i.targetContext
    private var prefsBefore: Map<String, Any?> = emptyMap()
    private var photoBefore: ByteArray? = null
    private val made = ArrayList<File>()

    @Before fun keepWhatTheOwnerHad() {
        prefsBefore = HashMap(c.getSharedPreferences("wallpaper_prefs", 0).all)
        photoBefore = WallpaperStore(c).photoFile.takeIf { it.isFile }?.readBytes()
    }

    @After fun putItBack() {
        val store = WallpaperStore(c)
        val photo = photoBefore
        if (photo != null) { store.photoFile.parentFile?.mkdirs(); store.photoFile.writeBytes(photo) } else store.photoFile.delete()
        val e = c.getSharedPreferences("wallpaper_prefs", 0).edit().clear()
        prefsBefore.forEach { (k, v) ->
            when (v) { is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is Long -> e.putLong(k, v); is Float -> e.putFloat(k, v); is String -> e.putString(k, v) }
        }
        e.commit()
        made.forEach { it.delete() }
    }

    /** 測試自己畫的圖（不是任何人的照片）：左半一個顏色、右半另一個 */
    private fun picture(name: String, w: Int, h: Int, left: Int, right: Int): File {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w) { if (it < w / 2) left else right }
        for (y in 0 until h) bitmap.setPixels(row, 0, w, 0, y, w, 1)
        val file = File(c.cacheDir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        made.add(file)
        return file
    }

    @Test fun pickedPhotoIsShrunkIntoPrivateStorageAndSurvivesDeletingTheOriginal() {
        val original = picture("wp-test-big.png", 3000, 1500, Color.rgb(18, 22, 60), Color.rgb(40, 60, 120))
        val store = WallpaperStore(c)
        assertTrue(store.import(Uri.fromFile(original)))
        assertEquals(WallpaperStore.Source.PHOTO, store.source)
        // 只存在 App 自己的資料夾（別的 App 和朋友都讀不到，也不在會被上傳的地方）
        assertTrue(store.photoFile.canonicalPath.startsWith(c.filesDir.canonicalPath))
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(store.photoFile.path, size)
        assertEquals(2048, size.outWidth)
        assertEquals(1024, size.outHeight)
        // 原照片刪掉，桌布還在
        assertTrue(original.delete())
        val shown = store.load(c.resources)
        assertNotNull(shown)
        assertTrue(shown!!.photo)
        // 換一張時，縮放、位置、手動遮罩都回到預設，不會沿用上一張的
        store.zoom = 3f; store.manualScrim = 70
        val second = picture("wp-test-second.png", 800, 1600, Color.rgb(250, 240, 200), Color.rgb(255, 255, 255))
        assertTrue(store.import(Uri.fromFile(second)))
        assertEquals(1f, store.zoom, 0.001f)
        assertNull(store.manualScrim)
    }

    @Test fun brokenOrMissingCopyFallsBackToBuiltIn() {
        val store = WallpaperStore(c)
        assertTrue(store.import(Uri.fromFile(picture("wp-test-a.png", 600, 900, Color.DKGRAY, Color.LTGRAY))))
        store.photoFile.writeText("this is not a picture")
        val broken = store.load(c.resources)
        assertNotNull(broken)
        assertFalse(broken!!.photo)
        assertEquals(WallpaperStore.Source.BUILT_IN, store.source)

        assertTrue(store.import(Uri.fromFile(picture("wp-test-b.png", 600, 900, Color.DKGRAY, Color.LTGRAY))))
        assertTrue(store.photoFile.delete())
        assertEquals(WallpaperStore.Source.BUILT_IN, store.effective())
        assertFalse(store.load(c.resources)!!.photo)
    }

    @Test fun somethingThatIsNotAPictureIsRefusedAndNothingChanges() {
        val store = WallpaperStore(c)
        store.deletePhoto()
        store.source = WallpaperStore.Source.DAILY
        val text = File(c.cacheDir, "wp-test.txt").apply { writeText("hello") }
        made.add(text)
        assertFalse(store.import(Uri.fromFile(text)))
        assertFalse(store.import(Uri.parse("content://com.example.nowhere/none")))
        assertEquals(WallpaperStore.Source.DAILY, store.source)
        assertFalse(store.hasPhoto())
    }

    @Test fun appNeverAsksForAccessToTheWholeGallery() {
        val asked = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        listOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
            "android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE", "android.permission.MANAGE_EXTERNAL_STORAGE")
            .forEach { assertFalse("$it should not be requested", it in asked) }
    }

    @Test fun pageOpensWithAPhotoAndCanGoBackToBuiltIn() {
        val store = WallpaperStore(c)
        assertTrue(store.import(Uri.fromFile(picture("wp-test-page.png", 900, 1600, Color.rgb(245, 235, 210), Color.rgb(255, 250, 235)))))
        Screen().use { s ->
            s.open(WallpaperFragment())
            s.waitFor("讓字看得清楚")
            s.tap("刪除這張照片，改回內建桌布")
            s.until("改回內建桌布") { !store.hasPhoto() && store.source == WallpaperStore.Source.BUILT_IN }
            s.until("照片專用的設定收起來") { !s.shows("讓字看得清楚") }
            assertTrue("頁面還在", s.shows("要用哪一張"))
        }
    }

    /** 「每天自動換」是一個開關：關掉就停在今天這一張，點任何一張就改用那張 */
    @Test fun dailyChangeIsASwitch() {
        val store = WallpaperStore(c)
        store.deletePhoto(); store.source = WallpaperStore.Source.BUILT_IN; store.builtIn = 0
        fun using(source: WallpaperStore.Source, index: Int) = store.source == source && store.builtInNow() == index
        Screen().use { s ->
            s.open(WallpaperFragment())
            s.tap("每天自動換一張"); s.until("每天換一張") { using(WallpaperStore.Source.DAILY, store.todayIndex()) }
            s.tap("每天自動換一張"); s.until("停在今天這一張") { using(WallpaperStore.Source.BUILT_IN, store.todayIndex()) }
            s.tap("每天自動換一張"); s.tap(Wallpapers.builtIn[1].name); s.until("改用點的那一張") { using(WallpaperStore.Source.BUILT_IN, 1) }
        }
    }

    /** 桌布只在首頁流動：換到別的分頁、打開內頁、系統關掉動畫時都要停，回來要繼續 */
    @Test fun wallpaperOnlyMovesOnTheHomePage() {
        WallpaperStore(c).source = WallpaperStore.Source.BUILT_IN
        fun shell(command: String) = i.uiAutomation.executeShellCommand(command).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        val before = String(shell("settings get global animator_duration_scale")).trim()
        shell("settings put global animator_duration_scale 1")
        val activity = i.startActivitySync(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            val wall = generateSequence(activity.findViewById<android.view.View>(R.id.main).parent as android.view.ViewGroup) { null }.first()
                .let { box -> (0 until box.childCount).map { box.getChildAt(it) }.filterIsInstance<WallpaperView>().single() }
            fun until(moving: Boolean, why: String) {
                val end = System.currentTimeMillis() + 6000
                while (wall.running != moving && System.currentTimeMillis() < end) Thread.sleep(100)
                assertEquals(why, moving, wall.running)
            }
            until(true, "停在首頁要會動")
            onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.nav_records)).perform(click())
            until(false, "換到紀錄要停")
            onView(androidx.test.espresso.matcher.ViewMatchers.withId(R.id.nav_home)).perform(click())
            until(true, "回到首頁要繼續")
            i.runOnMainSync { activity.openDetailFragment(WallpaperFragment()) }
            until(false, "打開內頁要停")
            i.runOnMainSync { activity.goBack() }
            until(true, "關掉內頁要繼續")
            shell("settings put global animator_duration_scale 0")
            Thread.sleep(800)
            i.runOnMainSync { wall.onWindowFocusChanged(false); wall.onWindowFocusChanged(true) }
            until(false, "系統關掉動畫要停")
        } finally {
            shell(if (before.isEmpty() || before == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $before")
            i.runOnMainSync { activity.finish() }
        }
    }
}
