package com.example.myapplicationproject.wake

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.db.StorageFull
import org.json.JSONArray
import org.json.JSONObject

/** All callers use IO. JSON payload is versioned; indexed lifecycle columns support atomic claims. */
class WakeStore(context: Context, databaseName: String = "ontime.db") : AutoCloseable {
    private val helper = DatabaseHelper(context.applicationContext,databaseName)
    private val app = context.applicationContext.takeIf { databaseName == "ontime.db" }
    /** 幾點會響變了：另外記一份「還沒解鎖也讀得到」的時刻，半夜自動重新開機才知道幾點要響 */
    private fun mirror() { app?.let { c -> runCatching { LockedAlarms.remember(c,list()) } } }
    private val kept = KeptAlarms.of(context.applicationContext,databaseName)
    companion object {
        const val SELF = "local:self"
        const val DEMO_A = "demo:橙橙"
        const val DEMO_B = "demo:小葵"
        fun name(id: String) = if(id==SELF) "我自己" else id.substringAfterLast(':')
        fun schema(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS WakeAlarm (id TEXT PRIMARY KEY, status TEXT NOT NULL, triggerAt INTEGER NOT NULL, payload TEXT NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS WakeAlarm_due ON WakeAlarm(status,triggerAt)")
            db.execSQL("CREATE TABLE IF NOT EXISTS WakePermission (owner TEXT NOT NULL, peer TEXT NOT NULL, allowed INTEGER NOT NULL, share INTEGER NOT NULL, color INTEGER NOT NULL, PRIMARY KEY(owner,peer))")
        }
        fun quiz(array: JSONArray?) = (0 until (array?.length() ?: 0)).take(WakeRules.MAX_QUIZ).map { array!!.getJSONObject(it) }
            .map { WakeQuiz(it.getString("q").take(80),it.getString("a").take(20)) }
        fun encode(a: WakeAlarm): String = JSONObject().apply {
            put("schemaVersion",1)
            put("id",a.id);put("sender",a.sender);put("receiver",a.receiver);put("triggerAt",a.triggerAt)
            put("zone",a.zone);put("name",a.name);put("message",a.message);put("tone",a.tone)
            put("vibrate",a.vibrate);put("kind",a.kind.name);put("difficulty",a.difficulty.name)
            put("count",a.count);put("share",a.share);put("seed",a.seed);put("status",a.status.name)
            put("round",a.round);put("wrong",a.wrong);put("matched",JSONArray(a.matched.toList()))
            put("first",a.first);put("second",a.second);put("flipUntil",a.flipUntil)
            put("startedAt",a.startedAt);put("finishedAt",a.finishedAt);put("correct",a.correct)
            put("allowColor",a.allowColor)
            put("customMax",a.custom.max);put("customStyle",a.custom.style.name);put("customPairs",a.custom.pairs)
            put("quiz",JSONArray(a.quiz.map { JSONObject().put("q",it.q).put("a",it.a) }));put("fadeIn",a.fadeIn);put("quizWrong",a.quizWrong)
            put("repeat",a.repeat.name);put("renewed",a.renewed);put("reply",a.reply);put("replySent",a.replySent);put("wall",a.wall)
            put("buffer",a.buffer);put("snoozed",a.snoozed);put("origin",a.origin);put("owner",a.owner)
            a.own?.let { put("own",encode(it)) };put("told",a.told)
        }.toString()
        /** 自己選的鈴聲、小遊戲和留言。「算時間」和換鈴聲的頁面也用這個格式互相傳 */
        fun encode(o: WakeOwn): JSONObject = JSONObject().put("message",o.message).put("tone",o.tone).put("vibrate",o.vibrate).put("kind",o.kind.name)
            .put("difficulty",o.difficulty.name).put("count",o.count).put("customMax",o.custom.max).put("customStyle",o.custom.style.name)
            .put("customPairs",o.custom.pairs).put("quiz",JSONArray(o.quiz.map { JSONObject().put("q",it.q).put("a",it.a) }))
        fun own(o: JSONObject) = WakeOwn(o.optString("message"),o.getString("tone"),o.optBoolean("vibrate",true),
            WakeKind.valueOf(o.getString("kind")),WakeDifficulty.valueOf(o.getString("difficulty")),o.getInt("count"),
            WakeCustom(o.optInt("customMax",20),WakeDifficulty.valueOf(o.optString("customStyle","EASY")),o.optInt("customPairs",4)),
            quiz(o.optJSONArray("quiz")))
        fun decode(raw: String): WakeAlarm = JSONObject(raw).let { j ->
            val m = j.getJSONArray("matched")
            WakeAlarm(j.getString("id"),j.getString("sender"),j.getString("receiver"),j.getLong("triggerAt"),
                j.getString("zone"),j.getString("name"),j.getString("message"),j.getString("tone"),
                j.getBoolean("vibrate"),WakeKind.valueOf(j.getString("kind")),WakeDifficulty.valueOf(j.getString("difficulty")),
                j.getInt("count"),j.getBoolean("share"),j.getInt("seed"),WakeStatus.valueOf(j.getString("status")),
                j.getInt("round"),j.getInt("wrong"),(0 until m.length()).map { m.getInt(it) }.toSet(),
                j.getInt("first"),j.getInt("second"),j.getLong("flipUntil"),j.getLong("startedAt"),
                j.getLong("finishedAt"),j.getInt("correct"),j.optBoolean("allowColor",true),
                WakeCustom(j.optInt("customMax",20),WakeDifficulty.valueOf(j.optString("customStyle","EASY")),j.optInt("customPairs",4)),
                quiz(j.optJSONArray("quiz")),j.optBoolean("fadeIn",false),j.optInt("quizWrong",0),
                WakeRepeat.valueOf(j.optString("repeat","NONE")),j.optBoolean("renewed",false),j.optString("reply",""),j.optBoolean("replySent",false),j.optString("wall",""),
                j.optInt("buffer",0).coerceIn(0,60),j.optInt("snoozed",0),j.optLong("origin",0),j.optString("owner",""),
                j.optJSONObject("own")?.let { own(it) },j.optString("told",""))
        }
    }
    fun list(): List<WakeAlarm> {
        val saved = helper.readableDatabase.rawQuery("SELECT payload FROM WakeAlarm ORDER BY triggerAt DESC",null).use { c ->
            buildList { while(c.moveToNext()) add(decode(c.getString(0))) }
        }
        return if(kept.isEmpty()) saved else (saved.filterNot { it.id in kept } + kept.values()).sortedByDescending { it.triggerAt }
    }
    fun get(id: String): WakeAlarm? = kept[id] ?: helper.readableDatabase.rawQuery("SELECT payload FROM WakeAlarm WHERE id=?",arrayOf(id)).use { c ->
        if(c.moveToFirst()) decode(c.getString(0)) else null
    }
    /** keep：重複鬧鐘的下一次，存不進去也要先記著 */
    fun insert(a: WakeAlarm, keep: Boolean = false) {
        try { check(helper.write { it.insertWithOnConflict("WakeAlarm",null,values(a),SQLiteDatabase.CONFLICT_IGNORE) } != -1L) { "鬧鐘已存在，請勿重複送出" } }
        catch(e: StorageFull) { if(keep) kept[a.id] = a else throw e }
        mirror()
    }
    /**
     * 改一個鬧鐘。畫面、服務和廣播同時來改，也會一個一個排隊。
     * 存不進去（空間滿了）時：自己改的事要說沒有改成；keep 是響鈴中的事，一定要做成，先記在 [KeptAlarms]，存得進去時再補存。
     */
    fun change(id: String, keep: Boolean = false, action: (WakeAlarm) -> WakeAlarm): WakeAlarm? {
        var old: WakeAlarm? = null
        val next = try {
            helper.write { db ->
                db.beginTransaction()
                try {
                    val now = get(id) ?: return@write null
                    old = now
                    action(now).also {
                        if(db.update("WakeAlarm",values(it),"id=?",arrayOf(id)) == 0) db.insertOrThrow("WakeAlarm",null,values(it))
                        db.setTransactionSuccessful()
                    }
                } finally { db.endTransaction() }
            }?.also { kept.remove(id) } ?: return null
        } catch(e: StorageFull) {
            if(!keep) throw e
            synchronized(kept) {
                val now = get(id) ?: return null
                old = now
                action(now).also { kept[id] = it }
            }
        }
        if(old?.status != next.status || old?.triggerAt != next.triggerAt) mirror()
        return next
    }
    /** 清出空間了：先記著的補存進去 */
    fun saveKept() { for(a in kept.values()) if(runCatching { change(a.id) { it } }.isFailure) return }
    private fun values(a: WakeAlarm) = ContentValues().apply {
        put("id",a.id);put("status",a.status.name);put("triggerAt",a.triggerAt);put("payload",encode(a))
    }
    fun permission(owner: String, peer: String): WakePermission = helper.readableDatabase.rawQuery(
        "SELECT allowed,share,color FROM WakePermission WHERE owner=? AND peer=?",arrayOf(owner,peer)).use { c ->
        if(c.moveToFirst()) WakePermission(owner,peer,c.getInt(0)==1,c.getInt(1)==1,c.getInt(2)==1) else WakePermission(owner,peer)
    }
    fun permission(p: WakePermission) {
        helper.write { it.insertWithOnConflict("WakePermission",null,ContentValues().apply {
            put("owner",p.owner);put("peer",p.peer);put("allowed",if(p.allowed)1 else 0)
            put("share",if(p.share)1 else 0);put("color",if(p.color)1 else 0)
        },SQLiteDatabase.CONFLICT_REPLACE) }
    }
    /** 拿掉一筆不算數的紀錄（手機時間調走時留下的假「錯過」） */
    fun forget(id: String) { erase(id);mirror() }
    private fun erase(id: String) { helper.write { it.delete("WakeAlarm","id=?",arrayOf(id)) };kept.remove(id) }
    /** 刪除已結束的鬧鐘紀錄（含好友暱稱與留言）。 */
    fun deleteFinished(includeRemote: Boolean) {
        // 同步失敗時保留好友鬧鐘的紀錄，否則下次同步會把它當新邀請再響一次
        list().filter { it.status in WakeRules.terminals && (includeRemote || !it.id.startsWith("remote-")) }
            .forEach { erase(it.id) }
    }
    override fun close() = helper.close()
}

/** Transport boundary. A production implementation must authenticate identities on a server,
 * enforce recipient consent, and deliver idempotent versioned events; never trust client IDs. */
interface WakeSyncGateway { fun invite(alarm: WakeAlarm) }
class LocalDemoGateway(private val store: WakeStore) : WakeSyncGateway {
    override fun invite(alarm: WakeAlarm) {
        require(alarm.sender in setOf(WakeStore.SELF,WakeStore.DEMO_A,WakeStore.DEMO_B))
        require(alarm.receiver in setOf(WakeStore.SELF,WakeStore.DEMO_A,WakeStore.DEMO_B))
        store.insert(alarm)
    }
}
