package com.example.myapplicationproject.wake

import com.example.myapplicationproject.ui.Ask
import android.widget.LinearLayout
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplicationproject.pet.CatView
import com.example.myapplicationproject.R
import com.example.myapplicationproject.ui.InkFrame
import com.example.myapplicationproject.ui.Paper
import com.example.myapplicationproject.ui.say
import com.example.myapplicationproject.utils.Motion
import com.example.myapplicationproject.utils.onLockScreen
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.*

class WakeRingFragment : Fragment(R.layout.fragment_wake_ring) {
    private var mathText=""
    /** 把目前按的數字放進算式的問號位置，例如「12 - 6 = 6」。 */
    private fun showMath() {
        val v=view ?: return;val a=rendered ?: return
        if(mathText.isEmpty() || WakeRules.kind(a)!=WakeKind.MATH || a.done || a.startedAt==0L || a.status!=WakeStatus.RINGING) return
        val typed=v.findViewById<EditText>(R.id.wakeAnswer).text.toString();val prompt=v.findViewById<TextView>(R.id.wakePrompt)
        if(typed.isEmpty()) { prompt.text=Nine.fix(mathText);return }
        val cut=mathText.lastIndexOf('?');if(cut<0) { prompt.text=Nine.fix("$mathText $typed");return }
        prompt.text=Nine.fix(android.text.SpannableString(mathText.substring(0,cut)+typed).apply { setSpan(android.text.style.UnderlineSpan(),cut,length,0) })
    }
    private var wobble: android.animation.ObjectAnimator?=null
    private val mutex=Mutex()
    private var rendered: WakeAlarm?=null
    /** 這一頁給使用者看過的是哪一次 */
    val seen get()=rendered?.let(::which)
    private var routed=false
    private var typing=false
    private val short get()=Paper.short(requireContext())
    companion object {
        fun newInstance(id: String)=WakeRingFragment().apply { arguments=Bundle().apply { putString("id",id) } }
        /** 是哪一個鬧鐘的哪一次：貪睡後再響算新的一次 */
        fun which(a: WakeAlarm)="${a.id}#${a.snoozed}"
        private val FRUITS=listOf("蘋果" to R.drawable.ico_fruit_apple,"檸檬" to R.drawable.ico_fruit_lemon,"葡萄" to R.drawable.ico_fruit_grape,
            "櫻桃" to R.drawable.ico_fruit_cherry,"草莓" to R.drawable.ico_fruit_strawberry,"西瓜" to R.drawable.ico_fruit_melon)
    }
    override fun onViewCreated(v: View,s: Bundle?) {
        tight=0 // 按鍵的高度跟著畫面重做，要重新量
        // 進場時小寵物左右晃幾下，像鬧鐘在抖；省電模式或系統關掉動畫時不晃
        if(Motion.on(requireContext())) v.findViewById<View>(R.id.wakeFace).let { t ->
            wobble=android.animation.ObjectAnimator.ofFloat(t,View.ROTATION,-5f,5f).apply { duration=300;repeatMode=android.animation.ValueAnimator.REVERSE;repeatCount=9
                addListener(object: android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { t.rotation=0f } });start() } }
        val id=requireArguments().getString("id") ?: return
        val c=requireContext().applicationContext
        requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if(Build.VERSION.SDK_INT>=27) { requireActivity().setShowWhenLocked(true);requireActivity().setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        fun change(action: (WakeAlarm)->WakeAlarm) {
            if(view==null) return
            viewLifecycleOwner.lifecycleScope.launch {
                mutex.withLock {
                    try {
                        val next=withContext(Dispatchers.IO) { WakeStore(c).use { store -> store.change(id,keep=true) { old ->
                            if(old.status!=WakeStatus.RINGING || old.startedAt==0L) old else {
                                val changed=action(old)
                                if(WakeRules.canFinish(changed))changed.copy(status=WakeStatus.COMPLETED,finishedAt=System.currentTimeMillis()) else changed
                            }
                        } } }
                        if(next!=null) render(v,next)
                    } catch(e: CancellationException) { throw e }
                    catch(_: Exception) { v.findViewById<TextView>(R.id.wakeFeedback).text="無法保存進度，請重試；需要時可用緊急停止。" }
                }
            }
        }
        v.findViewById<Button>(R.id.wakeSubmit).setOnClickListener {
            val input=v.findViewById<EditText>(R.id.wakeAnswer)
            val text=input.text.toString().trim()
            val quiz=rendered?.let { WakeRules.kind(it)==WakeKind.QUIZ }==true
            if(if(quiz) text.isEmpty() else text.toIntOrNull()==null) v.findViewById<TextView>(R.id.wakeFeedback).text=if(quiz)"先寫答案" else "請輸入數字"
            else { change { WakeRules.answerText(it,text) };input.text.clear() }
        }
        // 畫面上的數字鍵：直接改答案框的內容
        val answer=v.findViewById<EditText>(R.id.wakeAnswer)
        fun keys(group: ViewGroup) { for(i in 0 until group.childCount) when(val child=group.getChildAt(i)) {
            is Button -> (child.tag as? String)?.let { key -> child.setOnClickListener {
                val now=answer.text.toString()
                answer.setText(if(key=="del") now.dropLast(1) else if(now.length>=6) now else now+key)
            } }
            is ViewGroup -> keys(child)
        } }
        keys(v.findViewById(R.id.wakeKeys))
        v.findViewById<View>(R.id.wakeKeys).findViewWithTag<Button>("9")?.let { it.isAllCaps=false;it.text=Nine.fix("9") }
        answer.addTextChangedListener(object: android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { showMath() }
            override fun beforeTextChanged(s: CharSequence?,a: Int,b: Int,c: Int) {}
            override fun onTextChanged(s: CharSequence?,a: Int,b: Int,c: Int) {}
        })
        v.findViewById<View>(R.id.wakeKeySubmit).setOnClickListener { v.findViewById<View>(R.id.wakeSubmit).performClick() }
        listOf(R.id.wakeRingTitle,R.id.wakeRingMessage).map { v.findViewById<TextView>(it) }.forEach { t ->
            t.ellipsize=android.text.TextUtils.TruncateAt.END
            t.setOnClickListener { whole=!whole;fold(v) }
            // 排好版才知道佔了幾行
            t.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> t.post { if(view!=null) fold(v) } }
        }
        fold(v)
        v.findViewById<View>(R.id.wakeRingScroll).let { s -> s.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> s.post { if(view!=null) { squeeze(v);reveal(v) } } } }
        // 打字時收起時鐘和留言，題目、答案和「緊急停止」才能一起看到
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(v) { _,insets ->
            typing=insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());head(v);insets
        }
        // 小螢幕或放大字體時改用精簡排版：時鐘不換行，題目、數字鍵和「送出」都留在第一屏
        if(short) {
            val dip=android.util.TypedValue.COMPLEX_UNIT_DIP;val d=resources.displayMetrics.density
            v.findViewById<View>(R.id.wakeRingScroll).let { it.setPadding(it.paddingLeft,(10*d).toInt(),it.paddingRight,it.paddingBottom) }
            v.findViewById<TextView>(R.id.wakeNow).setTextSize(dip,50f)
            // 標題至少跟留言一樣大
            v.findViewById<TextView>(R.id.wakeRingTitle).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,maxOf(21*d,v.findViewById<TextView>(R.id.wakeRingMessage).textSize))
            v.findViewById<View>(R.id.wakeFace).layoutParams.apply { width=(68*d).toInt();height=(80*d).toInt() }
            v.findViewById<View>(R.id.wakeRingPaper).let { it.setPadding(it.paddingLeft,(18*d).toInt(),it.paddingRight,(22*d).toInt()) }
            v.findViewById<TextView>(R.id.wakePrompt).apply { setTextSize(dip,36f);setPadding(0,0,0,(4*d).toInt()) }
            answer.apply { minHeight=(46*d).toInt();minimumHeight=(46*d).toInt();setTextSize(dip,24f) }
            fun shrink(group: ViewGroup) { for(i in 0 until group.childCount) when(val child=group.getChildAt(i)) {
                is Button -> { child.minHeight=(48*d).toInt();child.minimumHeight=(48*d).toInt();child.setTextSize(dip,if(child.id==R.id.wakeKeySubmit) 20f else 22f)
                    (child.layoutParams as ViewGroup.MarginLayoutParams).topMargin=(4*d).toInt() }
                is ViewGroup -> shrink(child)
            } }
            shrink(v.findViewById(R.id.wakeKeys))
            v.findViewById<View>(R.id.wakeKeyGap).isVisible=false;v.findViewById<View>(R.id.wakeKeySubmit).isVisible=true
            v.findViewById<View>(R.id.wakeKeyDelete).let { del -> (del.parent as ViewGroup).let { row -> row.removeView(del);row.addView(del,0) } }
            val small=17f*resources.configuration.fontScale.coerceAtMost(1.2f)
            listOf(R.id.wakeRingBack,R.id.wakeEmergency).forEach { v.findViewById<TextView>(it).apply { setTextSize(dip,small);maxLines=1 } }
            v.findViewById<Button>(R.id.wakeSnooze).let { it.minHeight=(50*d).toInt();it.minimumHeight=(50*d).toInt() }
            v.findViewById<TextView>(R.id.wakeFeedback).let { (it.layoutParams as ViewGroup.MarginLayoutParams).topMargin=(4*d).toInt() }
            v.findViewById<Button>(R.id.wakeSubmit).let { it.minHeight=(56*d).toInt();it.minimumHeight=(56*d).toInt();(it.layoutParams as ViewGroup.MarginLayoutParams).topMargin=(8*d).toInt() }
            (v.findViewById<View>(R.id.wakeProgressLabel).layoutParams as ViewGroup.MarginLayoutParams).topMargin=(8*d).toInt()
        }
        v.findViewById<EditText>(R.id.wakeAnswer).setOnEditorActionListener { _,_,_ -> v.findViewById<Button>(R.id.wakeSubmit).performClick();true }
        v.findViewById<Button>(R.id.wakeDisableColor).let { it.text=Paper.words(listOf("分不清顏色？","換一種小遊戲"),"");it.setOnClickListener { change { a -> a.copy(allowColor=false) } } }
        v.findViewById<Button>(R.id.wakeEmergency).setOnClickListener {
            Ask(requireContext()).setTitle("緊急停止鬧鐘？").say("鈴聲和震動會馬上停。這次會記成「緊急停止」，不算準時起床。")
                .setNegativeButton("繼續玩",null).setPositiveButton("馬上停止") { _,_ ->
                    // Service action stops audible effects first, then commits the emergency outcome.
                    requireContext().startService(Intent(requireContext(),WakeService::class.java).setAction("EMERGENCY").putExtra("id",id))
                }.show()
        }
        v.findViewById<Button>(R.id.wakeRingBack).setOnClickListener { home() }
        v.findViewById<Button>(R.id.wakeSnooze).setOnClickListener {
            // 由服務先停鈴聲，再把鬧鐘往後排 5 分鐘
            requireContext().startService(Intent(requireContext(),WakeService::class.java).setAction("SNOOZE").putExtra("id",id))
        }
        v.setTag(R.id.wakeGame, { index: Int -> change { a -> if(WakeRules.kind(a)==WakeKind.MEMORY)WakeRules.flip(a,index,System.currentTimeMillis()) else WakeRules.answer(a,index) } })
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while(isActive) {
                    v.findViewById<TextView>(R.id.wakeNow).text=Nine.fix(SimpleDateFormat("HH:mm",Locale.TAIWAN).format(Date()))
                    try {
                        val a=withContext(Dispatchers.IO) { WakeStore(c).use { it.get(id) } }
                        if(a==null) { v.findViewById<TextView>(R.id.wakeFeedback).text="找不到鬧鐘，請返回紀錄" }
                        else if(a.status in WakeRules.terminals) {
                            if(!routed) { routed=true;open(WakeDetailFragment.newInstance(id,a.receiver),instead=true) }
                        } else if(a.status==WakeStatus.SCHEDULED && a.snoozed>0) {
                            // 貪睡成功：回首頁等 5 分鐘後再響
                            if(!routed) { routed=true
                                val left=SnoozeRules.left(a.copy(status=WakeStatus.RINGING),a.triggerAt)
                                android.widget.Toast.makeText(c,"好，${SimpleDateFormat("HH:mm",Locale.TAIWAN).format(Date(a.triggerAt))} 再叫你。"+if(left>0)"還可以貪睡 $left 次" else "這是最後一次了",android.widget.Toast.LENGTH_LONG).show()
                                home() }
                        } else {
                            snooze(v,a);title(v,a)
                            if(a.second>=0 && System.currentTimeMillis()>=a.flipUntil) {
                                change { if(it.second>=0 && System.currentTimeMillis()>=it.flipUntil)it.copy(first=-1,second=-1,flipUntil=0) else it }
                            }
                            if(rendered!=a)render(v,a)
                        }
                    } catch(e: CancellationException) { throw e }
                    catch(_: Exception) { v.findViewById<TextView>(R.id.wakeFeedback).text="讀取鬧鐘失敗，可從通知緊急停止。" }
                    delay(300)
                }
            }
        }
    }
    /** 解鎖時系統不一定會通知，所以跟時鐘一起每次都看一眼 */
    private fun title(v: View,a: WakeAlarm) {
        val words=RingWords.title(a,onLockScreen(v.context))
        v.findViewById<TextView>(R.id.wakeRingTitle).let { if(Paper.spoken(it.text)!=Paper.spoken(words)) it.text=words }
    }
    /** 名稱和留言太長時先收短，小遊戲才不會被擠到畫面外；點一下看整句，再點一下收回去 */
    private var whole=false
    private fun fold(v: View) {
        val title=v.findViewById<TextView>(R.id.wakeRingTitle);val message=v.findViewById<TextView>(R.id.wakeRingMessage)
        fun TextView.upTo(lines: Int) { if(maxLines!=lines) maxLines=lines }
        fun TextView.cut()=layout?.let { it.lineCount>0 && it.getEllipsisCount(it.lineCount-1)>0 }==true
        title.upTo(if(whole) Int.MAX_VALUE else 2)
        message.upTo(if(whole) Int.MAX_VALUE else (if(short) 3 else 4)-title.lineCount.coerceIn(1,2))
        val more=whole || title.cut() || message.cut()
        listOf(title,message).forEach { if(it.isClickable!=more) it.isClickable=more }
    }
    /** 留言寫滿三行，「再睡 5 分鐘」被擠到畫面外時，數字鍵和「送出」一步一步變矮（最矮 48dp），不用捲就全部看得到 */
    private var tight=0
    private fun squeeze(v: View) {
        val keys=v.findViewById<ViewGroup>(R.id.wakeKeys);val scroll=v.findViewById<View>(R.id.wakeRingScroll)
        if(tight==2 || short || whole || !keys.isVisible) return
        if(v.findViewById<View>(R.id.wakeRingPaper).height<=scroll.height-scroll.paddingTop-scroll.paddingBottom) return
        tight++
        val small=tight==2 // 手機下面有三顆按鍵時更矮，還要再收一次
        val d=resources.displayMetrics.density
        fun Button.low(height: Int,gap: Int) { minHeight=(height*d).toInt();minimumHeight=minHeight;layoutParams=(layoutParams as ViewGroup.MarginLayoutParams).apply { topMargin=(gap*d).toInt() } }
        for(i in 0 until keys.childCount) (keys.getChildAt(i) as ViewGroup).let { row -> for(j in 0 until row.childCount) (row.getChildAt(j) as? Button)?.low(if(small) 48 else 50,if(small) 4 else 6) }
        v.findViewById<Button>(R.id.wakeSubmit).low(if(small) 54 else 58,if(small) 6 else 10)
    }
    /** 打字時要寫答案的那一格要整個看得到：鍵盤打開或上面的字變多就捲過去；自己往上捲去看題目時不搶 */
    private var placed=0 to 0
    private fun reveal(v: View) {
        val answer=v.findViewById<View>(R.id.wakeAnswer)
        val place=if(typing && answer.isShown) v.findViewById<View>(R.id.wakeRingScroll).height to answer.top else 0 to 0
        if(place==placed) return
        placed=place
        if(place.first>0) answer.requestRectangleOnScreen(android.graphics.Rect(0,0,answer.width,answer.height+(8*resources.displayMetrics.density).toInt()),true)
    }
    /** 上半部的時鐘、誰叫你、留言：打字時先收起來 */
    private fun head(v: View) {
        v.findViewById<View>(R.id.wakeRingHead).isVisible=!typing
        v.findViewById<TextView>(R.id.wakeRingMessage).let { it.isVisible=!typing && it.text.isNotEmpty() }
    }
    /** 貪睡鈕：有留賴床時間才出現；用完或再睡會超過緩衝時，改成不能按的「再睡就會遲到囉」 */
    private fun snooze(v: View,a: WakeAlarm) {
        val button=v.findViewById<Button>(R.id.wakeSnooze)
        val ringing=a.status==WakeStatus.RINGING && a.startedAt>0 && !a.done
        button.isVisible=ringing && a.buffer>=5
        if(!button.isVisible) return
        val left=SnoozeRules.left(a,System.currentTimeMillis())
        val label=if(left>0) Paper.hold("再睡 5 分鐘")+Paper.hold("（剩 $left 次）") else SnoozeRules.NO_MORE
        if(Paper.spoken(button.text)!=Paper.spoken(label)) { button.text=label;button.contentDescription=Paper.spoken(label) }
        // 不能再睡時拿掉框，只剩一句話，字不變淡
        if(button.isEnabled!=(left>0)) { button.isEnabled=left>0;button.background=if(left>0) ContextCompat.getDrawable(requireContext(),R.drawable.btn_secondary) else null }
    }
    @Suppress("UNCHECKED_CAST")
    private fun render(v: View,a: WakeAlarm) {
        val old=rendered;rendered=a
        val waiting=a.startedAt==0L || a.status!=WakeStatus.RINGING
        title(v,a)
        v.findViewById<TextView>(R.id.wakeRingMessage).text=if(a.said.isBlank()) "" else "「${a.said}」"
        head(v)
        val kind=WakeRules.kind(a)
        val pairs=a.matched.size/2
        v.findViewById<TextView>(R.id.wakeProgressLabel).text=if(waiting)"前一個鬧鐘停了，就換這一個" else RingWords.step(a)
        v.findViewById<ProgressBar>(R.id.wakeProgress).apply { max=a.target*100;progress=a.round*100+if(kind==WakeKind.MEMORY)pairs*100/a.pairs else 0 }
        // 一題一格：過了的塗滿，正在做的描邊，剛睡醒也看得懂還剩幾格
        val byPairs=kind==WakeKind.MEMORY && a.target==1
        val total=if(byPairs) a.pairs else a.target;val filled=if(byPairs) pairs else a.round
        val steps=v.findViewById<LinearLayout>(R.id.wakeSteps);val few=total in 1..10
        steps.isVisible=few;v.findViewById<View>(R.id.wakeProgress).isVisible=!few
        // 矮螢幕：格子已經看得出第幾題，不再多寫一行字
        v.findViewById<TextView>(R.id.wakeProgressLabel).let { label ->
            label.isVisible=waiting || !few || !short
            steps.contentDescription=label.text;steps.importantForAccessibility=if(label.isVisible) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        if(few) {
            val d=resources.displayMetrics.density
            if(steps.childCount!=total) { steps.removeAllViews();repeat(total) { i -> steps.addView(View(requireContext()),LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.MATCH_PARENT,1f).apply { if(i>0) marginStart=(6*d).toInt() }) } }
            for(i in 0 until total) {
                val look=if(i<filled) 2 else if(i==filled && !waiting) 1 else 0
                val box=steps.getChildAt(i)
                if(box.tag==look) continue
                box.tag=look
                box.background=when(look) {
                    2 -> InkFrame.of(requireContext(),InkFrame.Kind.BOX,R.color.ink_mint,R.color.ink_mint,R.color.ink_teal) { radius=8*d;lineWidth=1.4f*d;hatch=0.9f;seed=i+1 }
                    1 -> InkFrame.of(requireContext(),InkFrame.Kind.BOX,R.color.wake_pick_soft,R.color.ink_gold,R.color.ink_coral) { radius=8*d;lineWidth=2f*d;hatch=0f;seed=i+1 }
                    else -> InkFrame.of(requireContext(),InkFrame.Kind.BOX,R.color.wake_button,R.color.wake_outline) { radius=8*d;lineWidth=1.1f*d;hatch=0f;seed=i+1 }
                }
            }
        }
        val math=(kind==WakeKind.MATH || kind==WakeKind.QUIZ) && !waiting && !a.done
        val type=if(kind==WakeKind.QUIZ) android.text.InputType.TYPE_CLASS_TEXT else android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
        // 算術題：答案框只顯示數字，用下面的數字鍵輸入；文字題才用系統鍵盤
        val pad=kind==WakeKind.MATH
        v.findViewById<EditText>(R.id.wakeAnswer).let {
            if(it.inputType!=type) it.inputType=type
            it.showSoftInputOnFocus=!pad;it.isCursorVisible=!pad;it.isFocusable=!pad;it.isFocusableInTouchMode=!pad
            it.hint=if(pad)"按下面的數字" else "寫答案"
        }
        v.findViewById<View>(R.id.wakeKeys).isVisible=math && pad
        // 算術題的答案直接寫在算式的問號位置，不另外放一個像按鈕的框
        v.findViewById<View>(R.id.wakeAnswer).isVisible=math && !pad
        v.findViewById<View>(R.id.wakeSubmit).isVisible=math && !(pad && short) // 矮螢幕的「送出」在數字鍵那一排
        v.findViewById<View>(R.id.wakeDisableColor).isVisible=kind==WakeKind.COLOR && !waiting
        v.findViewById<CatView>(R.id.wakeFace).let { f -> if(old!=null && a.wrong>old.wrong) f.shake() else if(old!=null && a.round>old.round) f.cheer() }
        v.findViewById<TextView>(R.id.wakeFeedback).text=when {
            old!=null && a.wrong>old.wrong -> if(kind==WakeKind.MEMORY)"不一樣，再試一次" else listOf("不對喔，再試一次","手指還沒醒？再試一次","差一點，再想一下")[a.wrong%3]
            old!=null && a.round>old.round -> RingWords.cheer(a)
            else -> RingWords.goal(a)
        }
        val prompt=v.findViewById<TextView>(R.id.wakePrompt)
        prompt.textSize=if(kind==WakeKind.MATH) 48f else 26f  // 算式要大，文字題要放得下
        prompt.paint.isFakeBoldText=kind==WakeKind.MATH
        prompt.setTextColor(ContextCompat.getColor(requireContext(),R.color.wake_ink))
        val game=v.findViewById<LinearLayout>(R.id.wakeGame);game.removeAllViews()
        val act=v.getTag(R.id.wakeGame) as? (Int)->Unit ?: return
        if(waiting || a.done) { prompt.text=if(a.done)"起床成功！" else "先把前一個關掉";return }
        when(kind) {
            WakeKind.MATH -> { mathText=WakeRules.math(a).text;showMath() }
            WakeKind.QUIZ -> {
                // 提示比題目小一點、換個顏色，不會看成下一題
                val question=Paper.flow(a.quiz[a.round].q);val hint=WakeRules.hint(a)?.let(Paper::flow)
                prompt.text=if(hint==null) question else android.text.SpannableString("$question\n$hint").apply {
                    setSpan(android.text.style.RelativeSizeSpan(0.77f),question.length,length,0)
                    setSpan(android.text.style.ForegroundColorSpan(ContextCompat.getColor(requireContext(),R.color.wake_accent)),question.length,length,0)
                }
            }
            WakeKind.COLOR -> {
                val q=WakeRules.color(a.seed,a.round,a.style)
                val names=listOf("紅色","藍色","綠色","紫色")
                val colors=listOf(R.color.quiz_red,R.color.quiz_blue,R.color.quiz_green,R.color.quiz_purple)
                // 題目用平常的字色，只有要辨認的那個字上色、放大
                val word=names[q.word]
                prompt.text=android.text.SpannableString("${if(q.askWord)"字寫的是什麼顏色？" else "字是什麼顏色？"}\n$word").apply {
                    setSpan(android.text.style.RelativeSizeSpan(2f),length-word.length,length,0)
                    setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD),length-word.length,length,0)
                    setSpan(android.text.style.ForegroundColorSpan(ContextCompat.getColor(requireContext(),colors[q.ink])),length-word.length,length,0)
                }
                // 四個顏色排成兩排：題目、答案和「緊急停止」在同一個畫面裡
                names.indices.chunked(2).forEach { pair ->
                    val line=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL }
                    pair.forEach { index -> line.addView(Paper.button(requireContext(),names[index],R.style.WakeSecondary) { act(index) }.apply { textSize=24f;minHeight=(76*resources.displayMetrics.density).toInt() },
                        LinearLayout.LayoutParams(0,-2,1f).apply { if(index!=pair.first()) marginStart=(12*resources.displayMetrics.density).toInt() }) }
                    game.addView(line,Paper.lp(requireContext(),12))
                }
            }
            WakeKind.MEMORY -> {
                prompt.text="找出一樣的水果"
                val board=WakeRules.board(a)
                val d=resources.displayMetrics.density
                board.indices.chunked(3).forEach { row ->
                    val line=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL }
                    row.forEach { index ->
                        val paired=index in a.matched
                        val shown=paired || index==a.first || index==a.second
                        val fruit=FRUITS[board[index]]
                        val b=MaterialButton(requireContext()).apply {
                            text=if(shown)"" else "?";textSize=36f;paint.isFakeBoldText=true;minimumHeight=(100*d).toInt();minHeight=minimumHeight
                            backgroundTintList=null;stateListAnimator=null;insetTop=0;insetBottom=0
                            // 牌背塗滿顏色，翻開是白紙，配對成功的塗成黃色
                            background=when {
                                paired -> ContextCompat.getDrawable(context,R.drawable.pick_on)
                                shown -> ContextCompat.getDrawable(context,R.drawable.btn_secondary)
                                else -> InkFrame.of(context,InkFrame.Kind.BOX,R.color.tint_lilac,R.color.ink_violet,R.color.ink_blue) { radius=20*d;depth=1.5f*d;lineWidth=1.6f*d;hatch=0.8f;seed=index+2 }
                            }
                            if(shown) { icon=ContextCompat.getDrawable(context,fruit.second);iconTint=null;iconSize=(76*d).toInt();iconPadding=0;iconGravity=MaterialButton.ICON_GRAVITY_TEXT_START }
                            setTextColor(ContextCompat.getColor(context,R.color.wake_accent))
                            contentDescription=if(paired)"第 ${index+1} 張，${fruit.first}，已配對" else if(shown)"第 ${index+1} 張，${fruit.first}" else "翻開第 ${index+1} 張卡片"
                            // 不用 isEnabled：關掉會整排變灰。能不能翻由規則那邊再擋一次
                            isClickable=!shown && a.second<0
                            if(isClickable) setOnClickListener {
                                isClickable=false
                                if(!Motion.on(context)) return@setOnClickListener act(index)
                                animate().rotationY(90f).setDuration((resources.getInteger(android.R.integer.config_shortAnimTime)/2).toLong()).withEndAction { act(index) }.start()
                            }
                        }
                        line.addView(b,LinearLayout.LayoutParams(0,-2,1f).apply { val gap=(5*d).toInt();setMargins(gap,gap,gap,gap) })
                    }
                    game.addView(line)
                }
            }
            WakeKind.MIXED -> error("Mixed resolves to a concrete challenge")
        }
    }
    override fun onResume() {
        super.onResume()
        // 畫面已經打開了，請服務把浮動通知收起來，免得蓋住時間
        val id=arguments?.getString("id") ?: return
        if(rendered?.status==WakeStatus.RINGING || rendered==null) runCatching { requireContext().startService(Intent(requireContext(),WakeService::class.java).setAction("SEEN").putExtra("id",id)) }
    }
    override fun onDestroyView() {
        wobble?.cancel();wobble=null
        requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if(Build.VERSION.SDK_INT>=27) { requireActivity().setShowWhenLocked(false);requireActivity().setTurnScreenOn(false) }
        else @Suppress("DEPRECATION") requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        rendered=null;super.onDestroyView()
    }
}
