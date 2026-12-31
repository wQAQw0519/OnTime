package com.example.myapplicationproject.wake

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * 手機空間滿了、存不進資料庫的鬧鐘，先記在這裡（見 [WakeStore.change]）。
 * 除了記憶體裡的一份，還寫進一個平常就占好位置的小檔案：在占好的位置上改寫不用新的空間，
 * App 被關掉再打開，也不會忘記「這個已經關掉了」。
 */
internal class KeptAlarms private constructor(private val file: File) {
    private val all = ConcurrentHashMap<String, WakeAlarm>()

    init {
        runCatching {
            val text = RandomAccessFile(file, "r").use { f -> ByteArray(f.readInt()).also(f::readFully).decodeToString() }
            JSONArray(text).let { list -> for (i in 0 until list.length()) WakeStore.decode(list.getString(i)).let { all[it.id] = it } }
        }
    }

    fun isEmpty() = all.isEmpty()
    /** 不能用 toList()：它先數有幾個、再去拿，別的執行緒剛好存回最後一個時會閃退 */
    fun values(): List<WakeAlarm> = ArrayList(all.values)
    operator fun contains(id: String) = all.containsKey(id)
    operator fun get(id: String) = all[id]
    operator fun set(id: String, a: WakeAlarm) { all[id] = a; write() }
    fun remove(id: String) { if (all.remove(id) != null) write() }

    /** 每次都把整塊寫滿：檔案一直占著一樣大的位置，舊的內容也不會留在後面 */
    @Synchronized private fun write() {
        val text = JSONArray(all.values.map(WakeStore::encode)).toString().encodeToByteArray()
        val block = ByteBuffer.allocate(maxOf(BYTES, 4 + text.size)).putInt(text.size).put(text).array()
        runCatching { RandomAccessFile(file, "rwd").use { it.write(block) } }
    }

    companion object {
        private const val BYTES = 64 * 1024
        private const val ENOUGH = 10L * 1024 * 1024
        /** 每個資料庫一份。App 被關掉再打開時是空的，內容從檔案讀回來 */
        internal val open = ConcurrentHashMap<String, KeptAlarms>()
        fun of(c: Context, databaseName: String): KeptAlarms = open.getOrPut(databaseName) { KeptAlarms(File(c.noBackupFilesDir, "$databaseName.kept")) }
            .also { if (it.file.length() < BYTES && c.noBackupFilesDir.usableSpace > ENOUGH) it.write() }
    }
}
