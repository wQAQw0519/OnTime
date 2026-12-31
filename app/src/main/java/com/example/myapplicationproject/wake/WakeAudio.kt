package com.example.myapplicationproject.wake

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import com.example.myapplicationproject.R

class WakeAudio(private val context: Context) {
    private var player: MediaPlayer? = null
    companion object {
        val ids = listOf("morning","duck","slide","frog","ufo","energy","classic","gentle","funny","electronic","system")
        val labels = listOf("晨光音樂盒","鴨子抗議","滑哨墜落","青蛙合唱","外星人降落","活力起床","經典鬧鐘","輕柔喚醒","逗趣音效","電子節奏","系統預設鬧鐘")
        const val MY_RECORDING = "rec:mine"
        const val MY_MUSIC = "rec:music"
        const val MAX_IMPORT = 30_000_000L
        private val REC = Regex("rec:[A-Za-z0-9_-]{1,80}")
        /** 放不出來時依序換成：手機的預設鬧鐘聲、App 內建的。預設鬧鐘聲可能被設成「無」，所以一定要有內建的 */
        fun order(id: String) = listOf(id, "system", "classic").distinct()
        fun valid(id: String) = id in ids || REC.matches(id)
        fun label(id: String) = when {
            id == MY_RECORDING -> "自己錄的鈴聲"
            id == MY_MUSIC -> "匯入的音樂"
            id.startsWith("rec:") -> "好友傳來的鈴聲"
            else -> labels[ids.indexOf(id).coerceAtLeast(0)]
        }
        fun recording(c: Context, id: String) = java.io.File(java.io.File(c.filesDir,"recordings").apply { mkdirs() }, id.removePrefix("rec:")+".m4a")
    }
    private var level = 1f
    /** 回傳有沒有聲音。fallback：放不出來就換別的，響鈴不能安靜；朋友的語音留言放不出來時就不放 */
    fun play(id: String, loop: Boolean, volume: Float = 1f, fallback: Boolean = true): Boolean {
        stop();level=volume
        return start(if(fallback) order(id) else listOf(id),loop)
    }
    private fun start(ids: List<String>, loop: Boolean): Boolean {
        for((i,id) in ids.withIndex()) {
            val uri=source(id) ?: continue
            val p=MediaPlayer()
            try {
                p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                p.setDataSource(context,uri);p.isLooping=loop;p.setVolume(level,level)
                // 播到一半才壞掉（檔案不完整、手機的媒體服務重開）：接著放下一個
                p.setOnErrorListener { _,_,_ -> if(player===p) { stop();start(ids.drop(i+1),loop) };true }
                p.prepare();p.start();player=p
                return true
            } catch(_: Exception) { p.release() }
        }
        return false
    }
    /** 這個鈴聲的檔案；錄音不見了、或代號是以前的版本才有的，就回傳 null */
    private fun source(id: String): Uri? {
        if(id=="system") return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if(REC.matches(id)) return recording(context,id).takeIf { it.length()>0 }?.let { Uri.fromFile(it) }
        val resource = when(id) {
            "morning" -> R.raw.wake_morning
            "duck" -> R.raw.wake_duck
            "slide" -> R.raw.wake_slide
            "frog" -> R.raw.wake_frog
            "ufo" -> R.raw.wake_ufo
            "energy" -> R.raw.wake_energy
            "classic" -> R.raw.wake_classic
            "gentle" -> R.raw.wake_gentle
            "funny" -> R.raw.wake_funny
            "electronic" -> R.raw.wake_electronic
            else -> return null
        }
        return Uri.parse("android.resource://${context.packageName}/$resource")
    }
    fun volume(v: Float) { level=v;runCatching { player?.setVolume(v,v) } }
    /** 目前這段聲音的長度（毫秒）；讀不到回傳 0 */
    fun duration(): Int = runCatching { player?.duration ?: 0 }.getOrDefault(0).coerceAtLeast(0)
    fun stop() { player?.let { runCatching { it.stop() };it.release() };player=null }
}
