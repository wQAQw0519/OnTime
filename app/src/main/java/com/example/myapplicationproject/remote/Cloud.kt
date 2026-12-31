package com.example.myapplicationproject.remote

import android.content.Context
import android.util.Log
import com.example.myapplicationproject.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * 正式的朋友伺服器：Firebase 即時資料庫（免費的 Spark 方案）。
 * 它只放資料、看權限（firebase/database.rules.json），不會算；要算的在被叫的人自己的手機裡（CloudBook）。
 * 對 App 其他地方來說和 relay/relay.py 一樣：同樣的路徑、同樣的內容、同樣的回答。資料怎麼放見 docs/設計/Firebase做法.md。
 *
 * 一次要改好幾格時放在同一個請求裡，要嘛全部成功、要嘛全部不動。所有方法都會等網路，請在背景執行緒呼叫。
 * store：這個身分的資料存在哪個設定檔（測試用另一個身分扮演朋友）。
 */
class Cloud(context: Context, address: String, private val store: String = "cloud") {
    private val c = context.applicationContext
    private val base = address.removePrefix(PREFIX)
    private val prefs get() = c.getSharedPreferences(store, Context.MODE_PRIVATE)
    private val me get() = prefs.getString("id", "").orEmpty()
    private val gate = gates.getOrPut(store) { Any() }

    fun call(path: String, b: JSONObject): JSONObject {
        when (path) {
            "/register" -> return register(b.getString("name"))
            "/sync" -> return sync()
            "/code" -> return code()
            "/pair" -> return pair(b.getString("code"))
            "/pack" -> return pack(b.getString("peer"), b.getJSONObject("payload"), b.optBoolean("remind"))
            "/unpack" -> takeBack(b.getString("peer"))
            "/note" -> note(b.getString("peer"), b)
            "/ack" -> ack(items(b.optJSONArray("packs")), b.optJSONArray("notes") ?: JSONArray())
            "/permission" -> permission(b.getString("peer"), b.optBoolean("allowed"), b.optBoolean("blocked"))
            "/unfriend" -> unfriend(b.getString("peer"))
            "/share" -> mine { it.share(b.getString("peer"), b.optBoolean("stats")) }
            "/stats" -> mine { book -> book.stats(b.optJSONObject("data")?.let { d -> plain(d).asMap().mapValues { (it.value as Number).toLong() } }) }
            "/tz" -> mine { it.copy(tz = b.getString("tz").takeIf(ZONE::matches).orEmpty()) }
            "/target" -> mine { it.target(CloudRound(b.getLong("at"), b.optString("wall"), b.optString("tz").takeIf(ZONE::matches).orEmpty(), b.optBoolean("ready"), b.optString("maxLevel", "HARD"),
                b.optBoolean("voice", true), b.optBoolean("quiet")), strings(b.optJSONArray("keep")).toSet(), b.optBoolean("same")) }
            "/snooze" -> mine { it.snooze(b.getInt("n"), if (b.has("at")) b.getLong("at") else null) }
            "/woke" -> mine { it.woke(b.getString("state"), if (b.has("at")) b.getLong("at") else null, b.optString("reply")) }
            "/draw" -> {
                lateinit var said: Triple<String, String, Boolean>
                mine { book -> book.draw(b.getLong("at"), items(b.getJSONArray("packs")).associate { it.getString("from") to it.getLong("ver") }, b.getString("winner"), b.getString("nick"), System.currentTimeMillis())
                    .let { said = it.second; it.first } }
                return JSONObject().put("winner", said.first).put("winnerNick", said.second).put("first", said.third)
            }
            "/delete" -> delete()
            else -> throw Refused(404, "找不到")
        }
        return JSONObject().put("ok", true)
    }

    // ---- 我是被叫的人 ----

    private fun book() = CloudBook.load(plain(JSONObject(prefs.getString("book", "{}")!!)).asMap())

    /** 改手機裡的帳本，再把每位朋友看得到的那一份放上去。放好了才算數；沒有網路就當作沒做，App 之後會再來一次 */
    private fun mine(more: Map<String, Any?> = emptyMap(), change: (CloudBook) -> CloudBook): CloudBook = synchronized(gate) {
        val next = change(book())
        val before = JSONObject(prefs.getString("shown", "{}")!!)
        val views = next.links.keys.associateWith { JSONObject(next.shown(it)).toString() }
        val news = views.filter { (id, v) -> v != before.optString(id, NOTHING) }.map { (id, v) -> "box/$id/view/$me" to JSONObject(v) }.toMap()
        if (more.isNotEmpty() || news.isNotEmpty()) try { write(more + news) } catch (e: Refused) {
            // 有一位剛好刪除帳號，他的信箱不見了，整包都會被退回來：一格一格放，放不進去的就是他
            if (e.code != NOT_ALLOWED || news.isEmpty()) throw e
            if (more.isNotEmpty()) write(more)
            for ((path, v) in news) try { write(mapOf(path to v)) } catch (e: Refused) { if (e.code != NOT_ALLOWED) throw e }
        }
        val saved = JSONObject(next.save()).toString()
        if (saved != prefs.getString("book", "") || news.isNotEmpty()) prefs.edit().putString("book", saved).putString("shown", JSONObject(views).toString()).commit()
        next
    }

    private fun permission(id: String, allowed: Boolean, blocked: Boolean) = synchronized(gate) {
        val old = book()
        val next = old.permission(id, allowed, blocked)
        val link = next.links.getValue(id)
        val writes = linkedMapOf<String, Any?>("box/$me/links/$id" to mapOf("name" to link.name, "allow" to link.allow, "block" to link.block))
        var late: Long? = null
        if (!link.allow) {   // 撤回或封鎖：他放的驚喜包和留言一起刪
            for (path in listOf("box/$me/packs/$id", "box/$me/notes/$id", "big/$me/$id")) writes[path] = null
            late = read("box/$me/packs/$id").long("ver").takeIf { it != 0L }   // 我的手機還沒看到的那一包也算
        }
        try { mine(writes) { late?.let { v -> next.copy(used = next.used + (id to v)) } ?: next } }
        catch (e: Refused) { throw if (e.code == NOT_ALLOWED) Refused(404, CloudBook.NOT_FRIENDS) else e }   // 他剛好移除我了
        Unit
    }

    /** 移除好友：兩邊信箱裡的名單、看得到的資料、驚喜包和留言，一個請求全部刪掉。誰按都一樣，再送一次也沒關係 */
    private fun unfriend(id: String) = synchronized(gate) {
        mine((traces(me, id) + traces(id, me)).associateWith { null }) { it.without(id) }
        note("sent", id, null); note("vers", id, null)
    }
    /** 這個人的信箱裡，另一個人留下的全部 */
    private fun traces(box: String, of: String) = listOf("box/$box/links/$of", "box/$box/view/$of", "box/$box/packs/$of", "box/$box/notes/$of", "big/$box/$of")

    private fun sync(): JSONObject {
        val now = System.currentTimeMillis()
        lateinit var box: Map<String, Any?>
        val b = synchronized(gate) {
            box = read("box/$me")
            mine { old ->
                old.meet(box.map("links").mapValues { (_, l) -> l.asMap().let { CloudLink(it.text("name"), it.yes("allow"), it.yes("block"), code = it.text("code")) } })
                    .arrived(box.map("packs").mapValues { (_, p) -> p.asMap().let { it.long("ver") to it.yes("remind") } }).tidy(now)
            }
        }
        // 朋友很久沒開 App，他的手機沒辦法自己清：過了 7 天的起床時間和結果不給看，由我這邊拿掉
        val old = box.map("view").flatMap { (id, v) -> listOf("target", "last").filter { v.asMap().map(it).run { isNotEmpty() && long("at") < now - CloudBook.KEEP_DONE } }.map { id to it } }
        if (old.isNotEmpty()) runCatching { write(old.associate { (id, part) -> "box/$me/view/$id/$part" to null }) }
        val views = box.map("view").mapValues { (id, v) -> v.asMap().filterKeys { (id to it) !in old } }
        dropOldCode(now)
        val sent = lookAfter(views, now)
        for ((id, p) in box.map("packs")) if (b.used[id] == p.asMap().long("ver")) runCatching { clear("box/$me/packs/$id", p.asMap().long("ver")) }

        // 還沒收下的才附內容（含錄音）。一次最多大約 3 MB，其餘下次再拿；拿不到也先往下，下次再試
        var size = 0
        val tried = HashMap<String, Long>()
        val packs = b.offers.map { (id, o) ->
            val out = linkedMapOf<String, Any?>("from" to id, "ver" to o.ver, "state" to o.state, "remind" to o.remind)
            if (!o.got && o.tried < CloudBook.TRIES && size < MAX_AT_ONCE) runCatching { ask("GET", "big/$me/$id/pack", tag = true) }.getOrNull()?.let { a ->
                val p = a.json as? JSONObject
                if (p == null || p.optLong("ver") == o.ver) taken["$store/$id"] = Triple(o.ver, a.tag.orEmpty(), p == null)
                if (p != null && p.optLong("ver") == o.ver) { size += a.size; tried[id] = o.ver; p.remove("ver"); out["payload"] = p }
            }
            out
        }
        if (tried.isNotEmpty()) mine { it.tried(tried) }
        val (fresh, stale) = box.map("notes").flatMap { (id, all) -> all.asMap().map { (slot, n) -> Triple(id, slot, n.asMap()) } }.partition { it.third.long("at") > now - CloudBook.KEEP_DONE }
        runCatching { drop(stale.map { it.first to it.second }) }   // 放了 7 天沒人收的留言：不給看，直接刪
        val notes = fresh.filter { b.links[it.first]?.allow == true }.sortedBy { it.third.long("at") }.mapNotNull { (id, slot, n) ->
            val number = CloudBook.noteId(id, slot, n.long("at"))
            val voice = if (!n.yes("voice")) "" else if (size > MAX_AT_ONCE) return@mapNotNull null else
                runCatching { ask("GET", "big/$me/$id/$slot") }.getOrNull()?.also { size += it.size }.let { it ?: return@mapNotNull null }.json as? String ?: ""
            letters["$store/$number"] = id to slot
            mapOf("id" to number, "from" to id, "nick" to n.text("nick"), "text" to n.text("text"), "sticker" to n.text("sticker"), "audio" to voice, "at" to n.long("at"), "wake" to b.wake(n.long("wake")))
        }

        // ---- 我是朋友：從對方給我看的那一份算 ----
        val sees = b.links.filterValues { !it.block }.keys.associateWith { FriendSees(views.map(it), sent.optLong(it)) }
        return JSONObject(mapOf(
            "friends" to b.links.map { (id, l) ->
                val v = if (l.block) emptyMap() else views.map(id)
                mapOf("id" to id, "name" to l.name, "iAllow" to l.allow, "iBlock" to l.block, "allowsMe" to views.map(id).yes("allow"), "tz" to v.text("tz"), "iShare" to l.share, "stats" to v["stats"])
            },
            "packs" to packs, "notes" to notes,
            "targets" to sees.mapNotNull { (id, s) -> s.target?.let { mapOf("owner" to id) + it } },
            "finished" to sees.mapNotNull { (id, s) -> s.finished?.let { mapOf("owner" to id) + it } },
            "early" to sees.filterValues { it.early }.keys.map { mapOf("owner" to it) },
            "target" to b.round?.let { mapOf("at" to it.at, "closed" to it.closed, "winner" to it.winner) }))
    }

    /** 手機存好了。內容從伺服器刪掉，留一行「還在」等抽籤；留言整則刪掉 */
    private fun ack(packs: List<JSONObject>, notes: JSONArray) {
        val done = HashMap<String, Long>()
        for (p in packs) {
            val id = p.getString("from"); val ver = p.getLong("ver")
            val known = taken["$store/$id"]?.takeIf { it.first == ver }
            if (known != null) { if (!known.third) delete("big/$me/$id/pack", known.second) }   // 他剛好換了新的一包就不會刪到
            else if (book().offers[id]?.let { it.ver == ver && it.tried >= CloudBook.TRIES } == true) clear("big/$me/$id/pack", ver)
            else continue   // 這次還沒看過內容（例如 App 剛重開）：下次同步再說
            done[id] = ver
        }
        if (done.isNotEmpty()) mine { it.got(done) }
        drop((0 until notes.length()).mapNotNull { letters.remove("$store/${notes.getLong(it)}") })
    }
    /** 刪掉這幾則留言（朋友、第幾格） */
    private fun drop(notes: List<Pair<String, String>>) {
        if (notes.isNotEmpty()) write(notes.flatMap { (id, slot) -> listOf("box/$me/notes/$id/$slot" to null, "big/$me/$id/$slot" to null) }.toMap())
    }

    // ---- 我是朋友 ----

    /** 放驚喜包：信箱放一行，內容放在 big，兩格一起寫。同一位只留最新的一包 */
    private fun pack(to: String, payload: JSONObject, remind: Boolean): JSONObject {
        val view = mayWake(to)
        val target = view.map("target")
        val ver = synchronized(gate) { maxOf(System.currentTimeMillis(), JSONObject(prefs.getString("vers", "{}")!!).optLong(to) + 1).also { note("vers", to, it) } }
        write(mapOf("box/$to/packs/$me" to mapOf("ver" to ver, "nick" to payload.getString("nick"), "remind" to (remind && target.isEmpty())), "big/$to/$me/pack" to payload.put("ver", ver)))
        note("sent", to, ver)
        return JSONObject().put("state", if (target.isEmpty()) "no_time" else if (target.yes("closed")) "late" else if (target.yes("quiet")) "quiet" else "open")
    }

    private fun takeBack(to: String) {
        write(mapOf("box/$to/packs/$me" to null, "big/$to/$me/pack" to null))
        note("sent", to, null)
    }

    /** 留言：一位朋友最多 10 則還沒被收走的（n0 到 n9） */
    private fun note(to: String, b: JSONObject): Unit = synchronized(letters) {
        val wake = mayWake(to).map("target").long("at")
        val slot = (0..9).map { "n$it" }.firstOrNull { it !in read("box/$to/notes/$me", "&shallow=true") } ?: throw Refused(429, "留言太多了，等對方看過再傳")
        val audio = b.optString("audio")
        val note = mapOf("nick" to b.getString("nick"), "text" to b.optString("text"), "sticker" to b.optString("sticker"), "voice" to audio.isNotEmpty(), "at" to SERVER_TIME, "wake" to wake)
        write(mapOf("box/$to/notes/$me/$slot" to note) + if (audio.isEmpty()) emptyMap() else mapOf("big/$to/$me/$slot" to audio))
    }

    /** 他現在讓不讓我叫。回傳他給我看的那一份 */
    private fun mayWake(id: String) = read("box/$me/view/$id").also { if (!it.yes("allow")) throw Refused(403, NO_CONSENT) }

    /** 我放出去的還算不算數：對方撤回同意的已經刪了；放了 30 天還沒用到的收回來，不讓錄音一直留在伺服器 */
    private fun lookAfter(views: Map<String, Any?>, now: Long): JSONObject {
        val sent = JSONObject(prefs.getString("sent", "{}")!!)
        for (id in sent.keys().asSequence().toList()) {
            val old = sent.getLong(id) < now - CloudBook.KEEP_PACK
            if (old) runCatching { takeBack(id) } else if (!views.map(id).yes("allow") && sent.getLong(id) < now) note("sent", id, null) else continue
            sent.remove(id)
        }
        return sent
    }

    private fun note(book: String, id: String, value: Long?) = synchronized(notes) {
        val all = JSONObject(prefs.getString(book, "{}")!!)
        if (value == null) all.remove(id) else all.put(id, value)
        prefs.edit().putString(book, all.toString()).commit()
    }

    // ---- 加好友 ----

    private fun code(): JSONObject {
        val old = prefs.getString("code", null)
        repeat(3) { n ->
            val code = (1..8).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("")
            val writes = linkedMapOf<String, Any?>("codes/$code" to mapOf("owner" to me, "name" to prefs.getString("name", ""), "made" to SERVER_TIME))
            if (old != null && n == 0) writes["codes/$old"] = null   // 舊的那組可能已經被別人拿去用，刪不掉就算了
            try { write(writes) } catch (e: Refused) { if (e.code == NOT_ALLOWED && n < 2) return@repeat; throw e }   // 剛好和別人的一樣：換一組
            prefs.edit().putString("code", code).putLong("codeAt", System.currentTimeMillis()).commit()
            return JSONObject().put("code", code).put("expiresIn", 600)
        }
        throw IOException("配對碼產生失敗，請再試一次")
    }

    /** 配對碼 10 分鐘就沒用了，上面有我的暱稱：過期就收掉。已經被別人拿去用的不是我的，不用再試 */
    private fun dropOldCode(now: Long) {
        val code = prefs.getString("code", null) ?: return
        if (now - prefs.getLong("codeAt", 0) in 0 until CODE_LIFE) return
        try { write(mapOf("codes/$code" to null)) } catch (e: IOException) { if ((e as? Refused)?.code != NOT_ALLOWED) return }
        prefs.edit().remove("code").remove("codeAt").commit()
    }

    private fun pair(raw: String): JSONObject {
        val code = raw.filterNot { it.isWhitespace() || it == '-' }.uppercase()
        val who = if (code.length == 8 && code.all { it in LETTERS }) read("codes/$code") else emptyMap()
        val friend = who.text("owner")
        if (friend.isEmpty() || friend == me) throw Refused(404, BAD_CODE)
        val link = read("box/$me/links/$friend")
        if (link.yes("block")) throw Refused(403, "無法加為好友")
        if (link.isEmpty()) mine { it.without(friend) }   // 他移除過我、我的手機還不知道：之前同意的都不算，重新開始
        try {
            write(if (link.isNotEmpty()) mapOf("codes/$code" to null) else mapOf(
                "box/$me/links/$friend" to mapOf("name" to who.text("name"), "allow" to false, "block" to false),
                "box/$friend/links/$me" to mapOf("name" to prefs.getString("name", ""), "allow" to false, "block" to false, "code" to code),
                "codes/$code" to null))
        } catch (e: Refused) { throw if (e.code == NOT_ALLOWED) Refused(404, BAD_CODE) else e }   // 過期了
        return JSONObject().put("peer", friend)
    }

    // ---- 帳號：匿名，只有一個代號 ----

    private fun register(name: String): JSONObject {
        val r = google("$sign/accounts:signUp", JSONObject().put("returnSecureToken", true).toString())
        prefs.edit().clear().putString("id", r.getString("localId")).putString("name", name).commit()
        keep(r.getString("idToken"), r.getString("refreshToken"), r.getString("expiresIn"))
        return JSONObject().put("id", me).put("token", "firebase")
    }

    /** 刪除我的帳號，和我在每一位朋友那裡留下的東西 */
    private fun delete() {
        val friends = read("box/$me/links").keys + book().links.keys
        val writes = linkedMapOf<String, Any?>("box/$me" to null, "big/$me" to null)
        val code = prefs.getString("code", null)
        for (f in friends) for (path in traces(f, me)) writes[path] = null
        try { write(if (code == null) writes else writes + ("codes/$code" to null)) }
        catch (e: Refused) { if (e.code != NOT_ALLOWED || code == null) throw e; write(writes) }   // 那組配對碼已經是別人的了
        google("$sign/accounts:delete", JSONObject().put("idToken", token()).toString())
        forget()
    }

    fun forget() { prefs.edit().clear().commit() }

    /** 把這個身分抄一份到另一個設定檔：現在連不到伺服器，等有網路再用它刪（Remote.finishLeaving） */
    fun copyTo(other: String) {
        val copy = c.getSharedPreferences(other, Context.MODE_PRIVATE).edit()
        for ((k, v) in prefs.all) if (v is Long) copy.putLong(k, v) else copy.putString(k, v.toString())
        copy.commit()
    }

    private val sign = if (base.startsWith("https")) "https://identitytoolkit.googleapis.com/v1" else "$base/v1"
    private val renew = if (base.startsWith("https")) "https://securetoken.googleapis.com/v1/token" else "$base/v1/token"

    private fun keep(token: String, refresh: String, seconds: String) =
        prefs.edit().putString("token", token).putString("refresh", refresh).putLong("until", System.currentTimeMillis() + (seconds.toLong() - 60) * 1000).commit()

    /** 通行證一小時換一張。old：這一張剛被說過期了 */
    private fun token(old: String? = null): String = synchronized(tokens) {
        val now = prefs.getString("token", null) ?: throw IOException("尚未連線")
        if (now != old && System.currentTimeMillis() < prefs.getLong("until", 0)) return now
        val r = google(renew, "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(prefs.getString("refresh", ""), "UTF-8"), "application/x-www-form-urlencoded")
        keep(r.getString("id_token"), r.getString("refresh_token"), r.getString("expires_in"))
        r.getString("id_token")
    }

    private fun google(url: String, body: String, type: String = JSON): JSONObject {
        val a = Remote.http("$url?key=${BuildConfig.CLOUD_KEY}", "POST", mapOf("Content-Type" to type), body.toByteArray())
        if (a.code in 200..299) return JSONObject(a.text)
        val why = runCatching { JSONObject(a.text).getJSONObject("error").getString("message") }.getOrDefault("")
        throw when {
            a.code >= 500 || why.startsWith("TOO_MANY") || why.startsWith("QUOTA") -> Refused(503, BUSY)
            GONE.any { why.startsWith(it) } -> Refused(401, NO_ONE)
            else -> Refused(503, "朋友服務還沒設定好（$why）")
        }
    }

    // ---- 資料庫 ----

    private class Answer(text: String, val tag: String?) { val size = text.length; val json: Any? = JSONTokener(text).nextValue().takeIf { it != JSONObject.NULL } }

    private fun read(path: String, more: String = ""): Map<String, Any?> = plain(ask("GET", path, more = more).json).asMap()
    private fun write(paths: Map<String, Any?>) { ask("PATCH", "", JSONObject(paths).toString(), "&print=silent") }
    /** 讀的時候是這個樣子才刪；中間有人換過就不動。照記號刪的時候網址不能再加 print=silent，不然 Firebase 整個請求都不理（R-166） */
    private fun delete(path: String, tag: String) {
        try { ask("DELETE", path, match = tag) } catch (e: Refused) { if (e.code != CHANGED) throw e }
    }
    /** 用過的那一行：還是同一版才清掉 */
    private fun clear(path: String, ver: Long) {
        val a = ask("GET", path, tag = true)
        if (plain(a.json).asMap().long("ver") == ver) delete(path, a.tag.orEmpty())
    }

    private fun ask(method: String, path: String, body: String? = null, more: String = "", tag: Boolean = false, match: String? = null): Answer {
        val headers = HashMap<String, String>()
        if (body != null) headers["Content-Type"] = JSON
        if (tag) headers["X-Firebase-ETag"] = "true"
        if (match != null) headers["if-match"] = match
        fun go(pass: String) = Remote.http("$base/$path.json?auth=$pass$more", method, headers, body?.toByteArray())
        val pass = token()
        var a = go(pass)
        if (a.code == 401 && DENIED !in a.text) a = go(token(pass))   // 通行證過期了：換一張再試一次
        if (a.code in 200..299) return Answer(a.text.ifEmpty { "null" }, a.tag)
        if (a.code != CHANGED) Log.w("OnTime", "朋友伺服器 ${a.code}：$method ${path.substringBefore('/')}，${a.text.take(120)}")   // 只寫哪一區，不寫是誰的
        throw when (a.code) {
            401 -> if (DENIED in a.text) Refused(NOT_ALLOWED, "伺服器說不行") else Refused(401, NO_ONE)
            CHANGED -> Refused(CHANGED, "資料剛剛變了")
            402 -> Refused(503, BUSY)   // 這個月的免費用量用完了。不是永遠不行，還沒送出的決定要留著
            else -> Refused(a.code, "伺服器回應 ${a.code}")
        }
    }

    companion object {
        /** 網址前面加這個，代表是 Firebase，不是 relay.py */
        const val PREFIX = "firebase+"
        fun speaks(address: String) = address.startsWith(PREFIX)

        private const val NOT_ALLOWED = 403
        private const val CHANGED = 412
        private const val MAX_AT_ONCE = 3_000_000
        private const val CODE_LIFE = 600_000L
        private const val JSON = "application/json; charset=utf-8"
        private const val NOTHING = "{\"allow\":false}"
        private const val NO_CONSENT = "對方尚未同意讓你叫醒"
        private const val BAD_CODE = "配對碼無效或已過期"
        private const val NO_ONE = "朋友服務裡找不到你的帳號了。到「設定」的「資料與隱私」按「中斷連線並刪除伺服器上的資料」，就能重新取名字、加朋友"
        private const val DENIED = "Permission denied"
        private const val BUSY = "朋友伺服器現在太忙，等一下再試"
        /** 不用容易看錯的 0、1、I、L、O */
        private const val LETTERS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        private val ZONE = Regex("[A-Za-z0-9_+\\-/]{1,64}")
        private val GONE = listOf("TOKEN_EXPIRED", "USER_NOT_FOUND", "USER_DISABLED", "INVALID_REFRESH_TOKEN", "INVALID_ID_TOKEN", "MISSING_REFRESH_TOKEN")
        private val SERVER_TIME = mapOf(".sv" to "timestamp")
        private val random = SecureRandom()

        private val gates = ConcurrentHashMap<String, Any>()
        private val tokens = Any()
        private val notes = Any()
        /** 這次同步看過的內容：哪一版、伺服器給的記號、是不是已經沒有內容。收下以後照這個刪 */
        private val taken = ConcurrentHashMap<String, Triple<Long, String, Boolean>>()
        /** 留言的編號 → 是誰的哪一格 */
        private val letters = ConcurrentHashMap<String, Pair<String, String>>()

        private fun items(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }
        private fun strings(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getString(it) }
        /** org.json → 一般的 Map 和 List。CloudBook 不碰 org.json，才能在電腦上測 */
        private fun plain(v: Any?): Any? = when (v) {
            is JSONObject -> v.keys().asSequence().associateWith { plain(v.get(it)) }
            is JSONArray -> (0 until v.length()).map { plain(v.get(it)) }
            JSONObject.NULL -> null
            else -> v
        }
    }
}
