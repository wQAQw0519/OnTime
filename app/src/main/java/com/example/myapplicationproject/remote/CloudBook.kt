package com.example.myapplicationproject.remote

/**
 * 正式的朋友伺服器（Firebase）只會放資料，不會算。
 * 所以 relay/relay.py 在伺服器上算的那些（收單、誰抽中、貪睡幾次、上一次的結果、哪位朋友看得到什麼），改由被叫的人自己的手機算，
 * 算好再把每位朋友看得到的那一份放上去（見 Cloud.kt）。這個檔案就是手機裡的那本帳：純 Kotlin，沒有網路。規則和 relay.py 一樣，改的時候兩邊要一起改。
 */

/** 我的一位好友。share：讓他看我的起床統計；code：他用哪一組配對碼加我的（我加他的、或我按過同意之後就沒有寫） */
data class CloudLink(val name: String, val allow: Boolean = false, val block: Boolean = false, val share: Boolean = false, val code: String = "")

/** 朋友放給我的一包。ver：他放的時候定的版本；state：open（這一次）、waiting（留到下一次）、in（抽過了）；got：內容已經在我的手機裡；tried：下載過幾次還沒收好 */
data class CloudOffer(val ver: Long, val state: String, val got: Boolean = false, val remind: Boolean = false, val tried: Int = 0)

/** 我公布的一次起床時間，和它的結果 */
data class CloudRound(
    val at: Long, val wall: String = "", val tz: String = "", val ready: Boolean = false,
    val maxLevel: String = "HARD", val voice: Boolean = true, val quiet: Boolean = false,
    val closed: Boolean = false, val winner: String = "", val winnerNick: String = "", val members: List<String> = emptyList(),
    val snoozed: Int = 0, val result: String = "", val reply: String = "",
    /** 同一次改過時間：之前公布過的。朋友照舊的時間寫的留言，也算這一次的 */
    val was: List<Long> = emptyList()
) {
    /** 已經不是好友了：結果留著，但不再寫是他 */
    fun without(id: String) = copy(members = members - id, winner = if (winner == id) "" else winner, winnerNick = if (winner == id) "" else winnerNick)
}

data class CloudBook(
    val tz: String = "",
    val links: Map<String, CloudLink> = emptyMap(),
    val round: CloudRound? = null,
    /** 上一次的結果：換了新的起床時間後，參加的朋友還看得到 */
    val last: CloudRound? = null,
    val offers: Map<String, CloudOffer> = emptyMap(),
    /** 每位朋友已經用掉的是哪一包。信箱裡那一行還在，不能再算一次 */
    val used: Map<String, Long> = emptyMap(),
    val stats: Map<String, Long> = emptyMap()
) {
    private fun friend(id: String) = links[id] ?: throw Refused(404, NOT_FRIENDS)
    private fun CloudLink.open() = allow && !block

    /** 已經不是好友了（我移除他、他移除我，或他刪除帳號）：他的東西都拿掉。還沒響、抽中的是他，就讓其他人重抽；響過的留著結果，但不再寫是他 */
    fun without(id: String): CloudBook = copy(links = links - id, offers = offers - id, used = used - id).undraw(id).let { it.copy(round = it.round?.without(id), last = it.last?.without(id)) }

    /** 信箱裡現在的好友名單。多出來的是剛配對的，不見的是已經不是好友的。配對碼換了一組，就是移除之後又加回來的：之前同意的都不算 */
    fun meet(now: Map<String, CloudLink>): CloudBook {
        val b = links.filter { (id, old) -> now[id].let { it == null || it.code !in listOf("", old.code) } }.keys.fold(this) { b, id -> b.without(id) }
        // 伺服器照代號排：舊朋友維持原來的先後，新的排後面
        return b.copy(links = (links.keys.filter { it in now } + now.keys).distinct().associateWith { id ->
            val old = b.links[id]
            now.getValue(id).let { it.copy(share = old?.share == true && !it.block, code = it.code.ifEmpty { old?.code.orEmpty() }) }
        })
    }

    /** 信箱裡現在的驚喜包（朋友 → 版本、要不要提醒我設時間）。新的一包看現在收單了沒；不見的是他收回了 */
    fun arrived(now: Map<String, Pair<Long, Boolean>>): CloudBook = copy(offers = now.filter { (id, p) -> links[id]?.open() == true && used[id] != p.first }
        .mapValues { (id, p) -> offers[id]?.takeIf { it.ver == p.first } ?: CloudOffer(p.first, if (round != null && (round.closed || round.quiet)) "waiting" else "open", remind = p.second && round == null) })

    /** 這些已經存進我的手機了 */
    fun got(packs: Map<String, Long>) = copy(offers = offers.mapValues { (id, o) -> if (packs[id] == o.ver) o.copy(got = true) else o })
    /** 這些剛下載過。下載三次還存不進來的（例如他用比較新的版本，有我沒有的遊戲）就不再載，不然每 15 分鐘白載一次錄音 */
    fun tried(packs: Map<String, Long>) = copy(offers = offers.mapValues { (id, o) -> if (packs[id] == o.ver) o.copy(tried = o.tried + 1) else o })

    fun permission(id: String, allowed: Boolean, blocked: Boolean): CloudBook {
        val link = friend(id).let { it.copy(allow = allowed && !blocked, block = blocked, share = it.share && !blocked) }
        val b = copy(links = links + (id to link))
        // 撤回：他放的刪掉。記成用掉了，之後又同意時，他那邊才不會還寫「等待對方手機收到」
        return if (link.allow) b else b.spend { who, _ -> who == id }.undraw(id)
    }

    /** 這位朋友不能叫我了，但他已經在還沒響的這次抽籤裡：抽中的是他就讓其他人重抽，不是他就只把他拿掉 */
    private fun undraw(id: String): CloudBook {
        val r = round?.takeIf { it.closed && it.result.isEmpty() && id in it.members } ?: return this
        if (r.winner != id) return copy(round = r.copy(members = r.members - id))
        // 抽完才放的本來要等下一次，現在重抽就一起算；勿擾時段一樣留到下一次
        return copy(round = r.copy(closed = false, winner = "", winnerNick = "", members = emptyList()), offers = offers.mapValues { it.value.copy(state = if (r.quiet) "waiting" else "open") })
    }

    fun share(id: String, on: Boolean): CloudBook {
        val link = friend(id)
        if (on && link.block) throw Refused(403, "已封鎖的好友不能分享")
        return copy(links = links + (id to link.copy(share = on))).let { b -> if (b.links.values.none { it.share }) b.copy(stats = emptyMap()) else b }
    }

    fun stats(data: Map<String, Long>?): CloudBook {
        if (data == null) return copy(stats = emptyMap())
        if (links.values.none { it.share }) throw Refused(403, "還沒有同意分享給任何好友")
        return copy(stats = data)
    }

    /** 不再列出來的包：記成用掉了 */
    private fun spend(gone: (String, CloudOffer) -> Boolean): CloudBook = offers.filter { gone(it.key, it.value) }.let { out -> copy(offers = offers - out.keys, used = used + out.mapValues { it.value.ver }) }

    /**
     * 公布（或取消，at＝0）我的起床時間。只有我的手機會呼叫。
     * keep：抽完又取消、還沒響過，我的手機還留著誰的驚喜包。same：同一個鬧鐘只是改了時間，抽好的結果留著。
     */
    fun target(next: CloudRound, keep: Set<String> = emptySet(), same: Boolean = false): CloudBook {
        var b = this
        val old = round
        if (old != null && (next.at == 0L || (old.closed && keep.isNotEmpty()) || (old.at != next.at && old.closed && !same))) {
            // 上一次結束了：結果留一份給參加的朋友看，沒趕上的驚喜包輪到這一次。還沒響就取消的不算一次，沒有結果可以留
            b = b.copy(round = null, last = if (keep.isEmpty() && old.closed) old else last,
                offers = offers.mapValues { (id, o) -> if (o.state == "in" && id in keep) o.copy(state = "open") else o }).spend { _, o -> o.state == "in" }
            b = b.copy(offers = b.offers.mapValues { if (it.value.state == "waiting") it.value.copy(state = "open") else it.value })
        }
        if (next.at == 0L) return b
        val now = b.round
        val round = if (now == null) next else now.copy(at = next.at, wall = next.wall, tz = next.tz, ready = next.ready, maxLevel = next.maxLevel, voice = next.voice, quiet = next.quiet,
            snoozed = if (now.at == next.at) now.snoozed else 0,   // 換到下一次了：昨天的貪睡次數不能算到今天頭上
            was = if (now.at == next.at || !now.closed) now.was else (now.was + now.at).takeLast(9))   // 收單後才能留言
        // 還沒收單：勿擾時段裡的鬧鐘不收驚喜包（留到下一次），離開勿擾就放回來
        return b.copy(round = round, offers = b.offers.mapValues { (_, o) -> o.copy(remind = false, state = if (now?.closed == true) o.state else if (next.quiet) "waiting" else "open") })
    }

    /**
     * 我的手機抽完了。抽籤在手機裡做，沒有網路也會抽，所以以手機說的為準；同一個起床時間只收第一次。
     * packs：抽的是哪幾包（朋友 → 版本）。回傳新的帳本和「誰抽中、是不是第一次報」
     */
    fun draw(at: Long, packs: Map<String, Long>, winner: String, nick: String, now: Long): Pair<CloudBook, Triple<String, String, Boolean>> {
        val used = packs.filterKeys { it in links }
        if (winner !in used) throw Refused(400, "抽籤結果不正確")
        (round?.takeIf { it.closed && it.at == at } ?: last?.takeIf { it.at == at })?.let { return this to Triple(it.winner, it.winnerNick, false) }
        if (round?.at != at && at > now) throw Refused(409, "起床時間已經變了")
        // 不是現在公布的那一次、又已經響過：手機整晚沒有網路，改時間、抽籤、響鈴都在手機裡做完，現在才連上
        val r = (round?.takeIf { it.at == at } ?: CloudRound(at)).copy(closed = true, winner = winner, winnerNick = nick, members = used.keys.toList())
        return copy(round = r, offers = offers.mapValues { (id, o) -> when {
            used[id] == o.ver -> o.copy(state = "in", got = true, remind = false)
            o.state == "open" -> o.copy(state = "waiting")   // 晚一步，或抽完才換的：留到下一次
            else -> o
        } }) to Triple(winner, nick, true)
    }

    /** 貪睡了第幾次。有寫是哪一次的就只改那一次 */
    fun snooze(n: Int, at: Long?): CloudBook = if (round == null || (at != null && at != round.at)) this else copy(round = round.copy(snoozed = n))

    /** 起床了（或沒起來）。真的起床了才能附上一句話，寫了就不能改 */
    fun woke(state: String, at: Long?, reply: String): CloudBook {
        if (reply.isNotEmpty() && state != "done") throw Refused(403, "完成挑戰後才能回覆")
        fun said(r: CloudRound) = if (reply.isNotEmpty() && r.reply.isEmpty() && r.at == at) r.copy(reply = reply) else r
        val hit = round != null && round.closed && (at == null || at == round.at)
        val b = copy(round = if (hit) said(round!!).copy(result = state) else round, last = last?.let { if (it.at == at) said(it).copy(result = state) else it })
        return if (hit) b.spend { _, o -> o.state == "in" } else b   // 響過了：這次的驚喜包用掉了，不會再回來
    }

    /** 這則留言是寫給哪一次的。寫的時候對方看到的可能是改之前的時間 */
    fun wake(at: Long): Long = listOfNotNull(round, last).firstOrNull { at in it.was }?.at ?: at

    /** 太舊的不留：起床時間過了 7 天的，和一直等不到時間、放了 30 天的驚喜包（ver 是他放的時間） */
    fun tidy(now: Long): CloudBook {
        val b = if (round != null && round.at < now - KEEP_DONE) copy(round = null).spend { _, _ -> true } else spend { _, o -> o.ver < now - KEEP_PACK }
        return if (b.last != null && b.last.at < now - KEEP_DONE) b.copy(last = null) else b
    }

    /** 這位朋友看得到的我。別人的內容、別人是誰都不在裡面 */
    fun shown(id: String): Map<String, Any> {
        val link = links.getValue(id)
        val out = linkedMapOf<String, Any>("allow" to link.open())
        if (link.share && !link.block && stats.isNotEmpty()) out["stats"] = stats
        if (!link.open()) return out
        out["tz"] = tz
        round?.let { r ->
            val joined = r.closed && id in r.members
            val t = linkedMapOf<String, Any>("at" to r.at, "wall" to r.wall, "tz" to r.tz, "closed" to r.closed, "ready" to r.ready, "maxLevel" to r.maxLevel, "voice" to r.voice,
                "people" to if (r.closed) r.members.size else offers.values.count { it.state == "open" }, "quiet" to (r.quiet && !r.closed), "joined" to joined)
            if (joined) t += results(r, id)
            out["target"] = t
        }
        last?.takeIf { id in it.members }?.let { out["last"] = mapOf("at" to it.at) + results(it, id) }
        offers[id]?.let { out["pack"] = mapOf("ver" to it.ver, "state" to it.state, "got" to it.got) }
        used[id]?.let { out["used"] = it }
        return out
    }
    private fun results(r: CloudRound, id: String) = mapOf("winnerNick" to r.winnerNick, "iWon" to (r.winner == id), "snoozed" to r.snoozed, "result" to r.result, "reply" to r.reply)

    // ---- 存在手機裡的樣子 ----
    fun save(): Map<String, Any?> = mapOf("tz" to tz, "round" to round?.let(::write), "last" to last?.let(::write), "used" to used, "stats" to stats,
        "links" to links.mapValues { (_, l) -> mapOf("name" to l.name, "allow" to l.allow, "block" to l.block, "share" to l.share, "code" to l.code) },
        "offers" to offers.mapValues { (_, o) -> mapOf("ver" to o.ver, "state" to o.state, "got" to o.got, "remind" to o.remind, "tried" to o.tried) })
    private fun write(r: CloudRound): Map<String, Any?> = mapOf("at" to r.at, "wall" to r.wall, "tz" to r.tz, "ready" to r.ready, "maxLevel" to r.maxLevel, "voice" to r.voice, "quiet" to r.quiet, "closed" to r.closed,
        "winner" to r.winner, "winnerNick" to r.winnerNick, "members" to r.members, "snoozed" to r.snoozed, "result" to r.result, "reply" to r.reply, "was" to r.was)

    companion object {
        const val TRIES = 3
        const val NOT_FRIENDS = "已經不是好友了"
        /** 過了起床時間、沒人收的留言，留幾天；等不到時間的驚喜包，留幾天。隱私權政策寫的就是這兩個數字 */
        const val KEEP_DONE = 7 * 86_400_000L
        const val KEEP_PACK = 30 * 86_400_000L
        /** 留言的編號：同一則每次算都一樣，不同朋友、不同格的不會撞號 */
        fun noteId(friend: String, slot: String, at: Long) = at * 10_000 + Math.floorMod(friend.hashCode(), 1000) * 10 + slot.last().digitToInt()

        fun load(m: Map<String, Any?>) = CloudBook(m.text("tz"), m.map("links").mapValues { (_, v) -> v.asMap().let { CloudLink(it.text("name"), it.yes("allow"), it.yes("block"), it.yes("share"), it.text("code")) } },
            m["round"]?.let { read(it.asMap()) }, m["last"]?.let { read(it.asMap()) },
            m.map("offers").mapValues { (_, v) -> v.asMap().let { CloudOffer(it.long("ver"), it.text("state"), it.yes("got"), it.yes("remind"), it.long("tried").toInt()) } },
            m.map("used").mapValues { (it.value as Number).toLong() }, m.map("stats").mapValues { (it.value as Number).toLong() })
        private fun read(m: Map<String, Any?>) = CloudRound(m.long("at"), m.text("wall"), m.text("tz"), m.yes("ready"), m.text("maxLevel"), m.yes("voice"), m.yes("quiet"), m.yes("closed"), m.text("winner"), m.text("winnerNick"),
            m.list("members").map { it.toString() }, m.long("snoozed").toInt(), m.text("result"), m.text("reply"), m.list("was").map { (it as Number).toLong() })
    }
}

/** 我是朋友：從對方給我看的那一份（CloudBook.shown）算出畫面要的。sent：我放給他的是哪一版，0＝沒放 */
class FriendSees(private val view: Map<String, Any?>, private val sent: Long) {
    private val t = view.map("target")
    private val pack = view.map("pack")
    /** 我放的還在：沒有被用掉、收回 */
    private val left = sent != 0L && view.long("used") != sent
    /** 他的手機已經看到我這一版 */
    private val known = left && pack.long("ver") == sent
    private val open = view.yes("allow")

    val target: Map<String, Any?>? get() {
        if (!open || t.isEmpty()) return null
        val joined = t.yes("joined"); val closed = t.yes("closed"); val quiet = t.yes("quiet")
        val mine = if (joined) "in" else if (!left) "" else if (known) pack.text("state") else if (closed || quiet) "waiting" else "open"
        // 他的手機還沒連上，還沒算到我：先把自己算進去
        val me = if (mine == "open" && pack.text("state") != "open") 1 else 0
        return mapOf("at" to t.long("at"), "wall" to t.text("wall"), "tz" to t.text("tz"), "closed" to closed, "people" to t.long("people").toInt() + me, "mine" to mine,
            "ready" to (t.yes("ready") && (joined || (known && pack.yes("got")))), "maxLevel" to t.text("maxLevel"), "voice" to t.yes("voice"), "quiet" to quiet) + result(t)
    }
    /** 上一次的結果。沒參加就沒有 */
    val finished: Map<String, Any?>? get() = view.map("last").takeIf { open && it.isNotEmpty() }?.let { mapOf("at" to it.long("at")) + result(it) }
    /** 他還沒公布時間，我放的先留著 */
    val early: Boolean get() = open && t.isEmpty() && left
    private fun result(m: Map<String, Any?>) = mapOf("winnerNick" to m.text("winnerNick"), "iWon" to m.yes("iWon"), "snoozed" to m.long("snoozed").toInt(), "result" to m.text("result"), "reply" to m.text("reply"))
}

// ---- 從一般的 Map 拿東西：型別不對就當作沒有 ----
@Suppress("UNCHECKED_CAST")
internal fun Any?.asMap(): Map<String, Any?> = this as? Map<String, Any?> ?: emptyMap()
internal fun Map<String, Any?>.map(key: String) = this[key].asMap()
internal fun Map<String, Any?>.list(key: String) = this[key] as? List<*> ?: emptyList<Any?>()
internal fun Map<String, Any?>.text(key: String) = this[key] as? String ?: ""
internal fun Map<String, Any?>.long(key: String) = (this[key] as? Number)?.toLong() ?: 0L
internal fun Map<String, Any?>.yes(key: String) = this[key] == true
