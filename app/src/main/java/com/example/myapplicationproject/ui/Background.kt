package com.example.myapplicationproject.ui

import android.content.Context
import android.view.View
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 在背景做一件事（存檔、連線）。做不成就跳出原因，頁面照常能用；做成了才叫 done。after 不管成不成功都會叫。
 * 超過兩秒會講一聲還在處理。button：按下去的那一顆，做完之前變淡、不能再按
 */
internal fun <T> Fragment.inBackground(block: (Context) -> T, after: () -> Unit = {}, button: View? = null, done: (T) -> Unit = {}) {
    val app = requireContext().applicationContext
    fun rest(on: Boolean) { button?.isEnabled = !on; button?.alpha = if (on) 0.5f else 1f }
    viewLifecycleOwner.lifecycleScope.launch {
        rest(true)
        var wait: Toast? = null
        val slow = launch { delay(2_000); wait = Toast.makeText(app, "還在處理，請等一下", Toast.LENGTH_LONG).also { it.show() } }
        val result = withContext(Dispatchers.IO) { runCatching { block(app) } }
        slow.cancel(); wait?.cancel()
        rest(false)
        if (!isAdded) return@launch
        result.onSuccess { done(it) }.onFailure { toast(it.reason()) }
        after()
    }
}

/**
 * 停在這一頁時，每兩秒看一次手機裡存的資料（同步、貪睡、收單都會改到）。一打開先叫一次（first），之後和上次不一樣才叫。
 * 跳出視窗時先不動，免得正在打字的畫面被換掉。
 */
internal fun <T> Fragment.follow(look: (Context) -> T, show: (now: T, first: Boolean) -> Unit) {
    val app = requireContext().applicationContext
    viewLifecycleOwner.lifecycleScope.launch {
        var last: T? = null; var first = true
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                val now = withContext(Dispatchers.IO) { look(app) }
                if (first || (now != last && view?.hasWindowFocus() == true)) { show(now, first); last = now; first = false }
                delay(2_000)
            }
        }
    }
}

internal fun Fragment.toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()

/** 給使用者看的原因。自己寫的都是中文，照講；系統丟出來的英文看不懂，不講 */
internal fun Throwable.reason(otherwise: String = "沒有成功，請再試一次") = message?.takeIf { words -> words.any { it in '\u4E00'..'\u9FFF' } } ?: otherwise
