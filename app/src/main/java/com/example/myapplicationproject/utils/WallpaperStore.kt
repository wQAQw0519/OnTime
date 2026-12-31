package com.example.myapplicationproject.utils

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.myapplicationproject.R
import com.example.myapplicationproject.ui.InkTiles
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 內建桌布。加在這裡就會出現在「換桌布」和每天輪替裡。 */
object Wallpapers {
    class Item(val image: Int, val name: String, val scene: WallpaperScene)

    /** 設定裡存的是第幾張，所以只能往後面加，不要插隊或刪掉 */
    val builtIn = listOf(
        Item(R.drawable.wall_time_stream, "時間的水流", WallpaperScenes.timeStream),
        Item(R.drawable.wall_wave_window, "浪的窗口", WallpaperScenes.waveWindow),
        Item(R.drawable.wall_town_whale, "鯨魚小鎮", WallpaperScenes.townWhale),
        Item(R.drawable.wall_moon_field, "月亮花海", WallpaperScenes.moonField),
        Item(R.drawable.wall_water_town, "水上小城", WallpaperScenes.waterTown),
        Item(R.drawable.wall_balloon_garden, "氣球花園", WallpaperScenes.balloonGarden),
        Item(R.drawable.wall_flower_cottage, "藍花小屋", WallpaperScenes.flowerCottage),
        Item(R.drawable.wall_wave_skirt, "浪花裙擺", WallpaperScenes.waveSkirt))
}

/**
 * 桌布的設定和自己的照片，全部只存在這支手機（App 自己的資料夾和設定檔），不會上傳。
 * 選照片時只讀使用者選的那一張，縮小後另存一份，所以原照片之後刪掉也不影響。
 */
class WallpaperStore(context: Context) {
    enum class Source { BUILT_IN, DAILY, PHOTO }

    /** 要畫的圖。photo＝是不是使用者自己的照片（才有縮放、遮罩這些設定）；scene、sprites＝內建桌布上會漂的東西；grain＝鉛筆線的顆粒 */
    class Shown(val bitmap: Bitmap, val photo: Boolean, val scene: WallpaperScene? = null, val sprites: Map<Int, Bitmap> = emptyMap(), val grain: Bitmap? = null)

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE)

    var source: Source
        get() = runCatching { Source.valueOf(prefs.getString("source", null) ?: Source.BUILT_IN.name) }.getOrDefault(Source.BUILT_IN)
        set(value) { prefs.edit().putString("source", value.name).apply() }

    var builtIn: Int
        get() = prefs.getInt("builtIn", 0).coerceIn(0, Wallpapers.builtIn.lastIndex)
        set(value) { prefs.edit().putInt("builtIn", value).apply() }

    var zoom: Float
        get() = prefs.getFloat("zoom", 1f).coerceIn(1f, WallpaperLook.MAX_ZOOM)
        set(value) { prefs.edit().putFloat("zoom", value.coerceIn(1f, WallpaperLook.MAX_ZOOM)).apply() }

    var cx: Float
        get() = prefs.getFloat("cx", 0.5f).coerceIn(0f, 1f)
        set(value) { prefs.edit().putFloat("cx", value).apply() }

    var cy: Float
        get() = prefs.getFloat("cy", 0.5f).coerceIn(0f, 1f)
        set(value) { prefs.edit().putFloat("cy", value).apply() }

    /** 自己調的遮罩深淺（0 到 100）；null 表示自動 */
    var manualScrim: Int?
        get() = prefs.getInt("scrim", -1).takeIf { it >= 0 }
        set(value) { prefs.edit().putInt("scrim", value ?: -1).apply() }

    var text: WallpaperLook.TextChoice
        get() = runCatching { WallpaperLook.TextChoice.valueOf(prefs.getString("text", null) ?: "AUTO") }.getOrDefault(WallpaperLook.TextChoice.AUTO)
        set(value) { prefs.edit().putString("text", value.name).apply() }

    /** 要不要在照片上疊淡淡的流動線條 */
    var lines: Boolean
        get() = prefs.getBoolean("lines", false)
        set(value) { prefs.edit().putBoolean("lines", value).apply() }

    /** 存下來的照片的平均亮度、最暗和最亮的一塊（選照片時算一次）。沒算過就當成最不利的情況 */
    val mean: Int get() = prefs.getInt("mean", 128)
    val lo: Int get() = prefs.getInt("lo", 0)
    val hi: Int get() = prefs.getInt("hi", 255)

    val photoFile: File get() = File(File(app.filesDir, "wallpaper"), "photo.jpg")

    fun hasPhoto() = photoFile.isFile && photoFile.length() > 0

    /** 實際會用的來源：選了照片但檔案不在了（被清掉或壞了），就退回內建桌布 */
    fun effective(): Source = if (source == Source.PHOTO && !hasPhoto()) Source.BUILT_IN else source

    fun todayIndex(now: Calendar = Calendar.getInstance()) =
        WallpaperLook.dailyIndex(now.get(Calendar.YEAR), now.get(Calendar.DAY_OF_YEAR), Wallpapers.builtIn.size)

    /** 現在要顯示的內建桌布是第幾張 */
    fun builtInNow() = if (effective() == Source.DAILY) todayIndex() else builtIn

    /**
     * 讀出現在要畫的圖。要在背景執行緒呼叫。res 請給畫面自己的 resources，深色畫面才會讀到夜晚版的圖。
     * 照片讀不出來時改回內建桌布並把設定改回去；連內建的都讀不出來（記憶體不足）回傳 null，畫面只會是底色，不會當掉。
     */
    fun load(res: Resources): Shown? {
        if (effective() == Source.PHOTO) {
            val photo = try { BitmapFactory.decodeFile(photoFile.path) } catch (_: Throwable) { null }
            if (photo != null) return Shown(photo, true, grain = grain(res))
            source = Source.BUILT_IN
        }
        return try {
            val item = Wallpapers.builtIn[builtInNow()]
            BitmapFactory.decodeResource(res, item.image)?.let { Shown(it, false, item.scene, sprites(res, item.scene), grain(res)) }
        } catch (_: Throwable) { null }
    }

    /** 小圖讀不出來就少畫那一個，桌布本身照樣顯示 */
    private fun sprites(res: Resources, scene: WallpaperScene): Map<Int, Bitmap> = scene.movers.map { it.image }.distinct().mapNotNull { id ->
        try { BitmapFactory.decodeResource(res, id)?.let { id to it } } catch (_: Throwable) { null }
    }.toMap()

    private fun grain(res: Resources): Bitmap? = InkTiles.grain(res)

    /**
     * 把使用者選的那一張縮小後存進 App 自己的資料夾。要在背景執行緒呼叫。
     * 成功才會換成這張照片；失敗（讀不到、不是圖片、記憶體不足）回傳 false，原本的桌布不動。
     */
    fun import(uri: Uri): Boolean {
        val bitmap = try { decode(uri) } catch (_: Throwable) { null } ?: return false
        return try {
            val dir = photoFile.parentFile ?: return false
            dir.mkdirs()
            val temp = File(dir, "photo.tmp")
            val written = FileOutputStream(temp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (!written) { temp.delete(); return false }
            // 直接蓋過去：先刪再改名的話，中間失敗會連原本那張都沒了
            if (!temp.renameTo(photoFile)) { temp.delete(); return false }
            val stats = analyse(bitmap)
            prefs.edit().putString("source", Source.PHOTO.name).putInt("mean", stats.mean).putInt("lo", stats.lo).putInt("hi", stats.hi)
                .putFloat("zoom", 1f).putFloat("cx", 0.5f).putFloat("cy", 0.5f).putInt("scrim", -1).putString("text", "AUTO").apply()
            true
        } catch (_: Throwable) { false } finally { bitmap.recycle() }
    }

    /** 刪掉存在手機裡的那份照片，改回內建桌布 */
    fun deletePhoto() {
        photoFile.delete()
        File(photoFile.parentFile, "photo.tmp").delete()
        if (source == Source.PHOTO) source = Source.BUILT_IN
    }

    private fun analyse(bitmap: Bitmap): WallpaperLook.Stats {
        val w = 32
        val h = (32f * bitmap.height / bitmap.width).roundToInt().coerceIn(1, 96)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()
        return WallpaperLook.analyse(IntArray(pixels.size) { i ->
            val c = pixels[i]
            (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }, w)
    }

    /** 讀圖並縮到長邊不超過 [MAX_EDGE]，直拍的照片會轉正 */
    private fun decode(uri: Uri): Bitmap? {
        val resolver = app.contentResolver
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val long = max(info.size.width, info.size.height)
                if (long > MAX_EDGE) {
                    val k = MAX_EDGE / long.toFloat()
                    decoder.setTargetSize(max(1, (info.size.width * k).roundToInt()), max(1, (info.size.height * k).roundToInt()))
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val raw = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val degrees = try {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) { 0f }
        val k = min(1f, MAX_EDGE / max(raw.width, raw.height).toFloat())
        if (k == 1f && degrees == 0f) return raw
        val turned = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(k, k); postRotate(degrees) }, true)
        if (turned !== raw) raw.recycle()
        return turned
    }

    companion object {
        /** 存下來的照片長邊最多這麼多像素：夠手機螢幕放大看，又不會吃太多記憶體 */
        const val MAX_EDGE = 2048
    }
}
