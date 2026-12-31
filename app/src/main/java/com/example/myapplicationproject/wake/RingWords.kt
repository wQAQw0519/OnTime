package com.example.myapplicationproject.wake

/** 響鈴頁寫的字：現在第幾個、還要做幾個鬧鐘才會停。隨機混搭每次玩的不一樣，叫「個」不叫「題」。 */
object RingWords {
    /** 最上面那一句。手機鎖著時不寫要去哪裡（「算時間」取的名字）；自己取的名字照寫，例如吃藥 */
    fun title(a: WakeAlarm, locked: Boolean) = when {
        a.sender.startsWith("remote:") -> "${WakeStore.name(a.sender)} 叫你起床"
        a.owner.isNotEmpty() -> "今日鬧鐘主人：${a.owner}"
        locked && a.name.startsWith("去") -> "起床時間到了"
        else -> a.name
    }

    fun goal(a: WakeAlarm) = when {
        a.kind == WakeKind.MIXED -> "玩完 ${a.target} 個小遊戲，鬧鐘就會停"
        WakeRules.kind(a) == WakeKind.MEMORY -> "全部配對，鬧鐘就會停"
        else -> "答對 ${a.target} 題，鬧鐘就會停"
    }

    /** 貪睡過的，最後一次（正在貪睡就是下一次）幾點響。還沒響就說不用再叫的，那一次不算；沒有貪睡過是 null */
    fun lastRing(a: WakeAlarm): Long? = a.triggerAt.takeIf { a.snoozed > 0 && a.finishedAt !in 1 until it }

    /** 沒做完就停掉的那一次，做到哪裡 */
    fun reached(a: WakeAlarm) = when (a.kind) {
        WakeKind.MIXED -> "玩完 ${a.round} 個小遊戲，一共 ${a.target} 個"
        WakeKind.MEMORY -> "配對 ${a.matched.size / 2} 組，一共 ${a.pairs} 組"
        else -> "答對 ${a.round} 題，一共 ${a.target} 題"
    }

    fun step(a: WakeAlarm): String {
        val now = (a.round + 1).coerceAtMost(a.target)
        val pairs = if (WakeRules.kind(a) == WakeKind.MEMORY) "配對 ${a.matched.size / 2}/${a.pairs}" else ""
        return if (a.kind == WakeKind.MIXED) "第 $now 個，共 ${a.target} 個" + (if (pairs.isEmpty()) "" else "　$pairs") else pairs.ifEmpty { "第 $now 題，共 ${a.target} 題" }
    }

    /** 剛過了一個。只鼓勵，順便說剩多少 */
    fun cheer(a: WakeAlarm): String {
        val mixed = a.kind == WakeKind.MIXED
        val good = if (mixed) "過了！" else "答對了！"
        return if (a.target - a.round == 1) good + (if (mixed) "剩最後一個" else "剩最後一題") else good + listOf("", "腦袋開機中", "棉被快輸了")[a.round % 3]
    }
}
