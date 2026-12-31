package com.example.myapplicationproject.utils

import android.content.Context
import com.example.myapplicationproject.db.DatabaseHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.remote.Remote
import com.example.myapplicationproject.wake.WakeAlarm
import com.example.myapplicationproject.wake.WakeOwn
import com.example.myapplicationproject.wake.WakeRepeat
import com.example.myapplicationproject.wake.WakeRules
import com.example.myapplicationproject.wake.WakeScheduler
import com.example.myapplicationproject.wake.WakeStatus
import com.example.myapplicationproject.wake.WakeStore
import com.example.myapplicationproject.wake.WakeTime
import java.util.TimeZone
import java.util.UUID

/** 「算時間」最後確認的全部內容 */
data class PlanChoice(
    val routine: Routine,
    /** 第一次要到的時刻 */
    val arriveAt: Long,
    /** 每週固定去哪幾天（bit0＝週日）；0＝只去這一次 */
    val days: Int,
    val adjust: Int = 0,
    val rainMins: Int = 0,
    /** 必帶物品，逗號分隔 */
    val bring: String = "",
    /** 自己選的鈴聲、小遊戲和留言 */
    val style: WakeOwn,
    /** 上次「算時間」設的鬧鐘留著，這次另外設一個 */
    val keepOld: Boolean = false
) {
    fun plan(now: Long): Plan = WakePlan.plan(arriveAt, routine.legs, routine.prep, routine.snoozeMins, routine.walk, adjust, now, rainMins = rainMins, busyAt = PlanTrip.busiest(arriveAt, days), fixed = routine.fixed)
}

/**
 * 路上或準備的時間變了：起床鬧鐘、首頁的行程、出門提醒一定要一起改，不能只改其中一個。
 * 會改到起床時間時，呼叫的畫面要先問過本人。會存取資料庫，請在背景執行緒呼叫。
 */
object PlanSync {
    private fun movable(a: WakeAlarm) = a.status in WakeRules.pending && a.snoozed == 0

    /** 「算時間」設的鬧鐘接下來要響的那一次。每週固定的每一次編號不同，今天響完了就是明天那一個 */
    fun alarm(c: Context, now: Long = System.currentTimeMillis()): WakeAlarm? = WakeStore(c).use { WakeRules.upcoming(it.list(), PlanStore(c).alarmId, now) }

    /** 這個鬧鐘是不是「算時間」設的（重複的每一次都算） */
    fun planned(store: PlanStore, alarm: WakeAlarm) = store.alarmId.isNotEmpty() && WakeRules.series(store.alarmId) == WakeRules.series(alarm.id)

    /** 這個鬧鐘是為了幾點要到。重複鬧鐘每一次的日子不同，認那一次的；沒有鬧鐘就是上次確認的那一次。還沒算過就是 0 */
    fun arrival(store: PlanStore, alarm: WakeAlarm?): Long = store.arriveAt.let { at -> if (alarm == null || at <= 0L) at else PlanTrip.arriveAfter(alarm.firstAt, minute(at)) }

    /** 這個鬧鐘是為了一天中的第幾分鐘要到；不是「算時間」設的就是 null */
    fun arriveMinute(store: PlanStore, alarm: WakeAlarm): Int? = store.arriveAt.takeIf { it > 0L && planned(store, alarm) }?.let(::minute)

    private fun minute(at: Long) = WakeTime.wall(at, TimeZone.getDefault()).takeLast(5).let { it.take(2).toInt() * 60 + it.takeLast(2).toInt() }

    /** 用記住的抵達時間、微調和雨天設定重算一次；還沒算過起床時間就是 null */
    fun plan(store: PlanStore, routine: Routine = store.last, alarm: WakeAlarm? = null): Plan? = arrival(store, alarm).let { at ->
        if (at <= 0L || routine.legs.isEmpty()) null
        else WakePlan.plan(at, routine.legs, routine.prep, routine.snoozeMins, routine.walk, store.adjust, rainMins = store.rainMins, busyAt = PlanTrip.busiest(at, store.days), fixed = routine.fixed)
    }

    /**
     * 「算時間」按了確認：設鬧鐘、記住內容、寫行程、排提醒一次做完，四個地方才是同一套時間。
     * 上次「算時間」設的鬧鐘還沒響，就直接改那一個。編號不變，朋友的驚喜包和抽籤結果才不會不見。
     * 不能設的時候丟出 IllegalStateException（訊息直接給使用者看），而且什麼都不改。
     */
    fun confirm(c: Context, choice: PlanChoice, now: Long = System.currentTimeMillis()): WakeAlarm {
        val store = PlanStore(c)
        val zone = TimeZone.getDefault()
        val r = choice.routine
        val plan = choice.plan(now)
        check(plan.wakeAt > now) { "起床時間已經過了，改晚一點抵達或減少項目" }
        val repeat = PlanTrip.wakeRepeat(choice.days, plan.wakeAt, choice.arriveAt) ?: WakeRepeat.NONE
        val name = "去${r.destination}"
        val previous = if (choice.keepOld) "" else store.alarmId
        val alarm = WakeStore(c).use { s ->
            val all = s.list()
            fun change(a: WakeAlarm) = WakeRules.styled(WakeRules.moved(a, plan.wakeAt, zone, repeat, plan.snoozeMins.coerceIn(0, 60), name, WakeTime.before(choice.arriveAt, plan.wakeAt, zone)), choice.style)
            val fresh = s.permission(WakeStore.SELF, WakeStore.SELF).let { p ->
                change(WakeAlarm(UUID.randomUUID().toString(), WakeStore.SELF, WakeStore.SELF, plan.wakeAt, zone.id, name, "", choice.style.tone, true, choice.style.kind,
                    choice.style.difficulty, choice.style.count, p.share, UUID.randomUUID().hashCode(), allowColor = p.color, fadeIn = true))
            }
            WakeRules.validate(fresh, now)?.let { error(it) }
            var kept: WakeAlarm? = null
            WakeRules.upcoming(all, previous, now)?.let { old -> s.change(old.id) { if (movable(it)) change(it).also { next -> kept = next } else it } }
            val next = kept ?: fresh.also { s.insert(it) }
            WakeRules.replaced(all, previous, next.id, next.triggerAt, zone).forEach { old ->
                s.change(old.id) { WakeRules.stopped(it, now) }
                WakeScheduler.cancel(c, old.id)
            }
            store.alarmId = next.id
            book(c, s, next)
        }
        remember(c, store, choice, plan, now)
        return alarm
    }

    /**
     * 人已經起床、該起床的時間也過了：不設鬧鐘，其他都和 [confirm] 一樣記住，照樣提醒出門。
     * 上次「算時間」設的鬧鐘停掉；keepOld 就留著，變成一個普通的鬧鐘。
     */
    fun leaveOnly(c: Context, choice: PlanChoice, now: Long = System.currentTimeMillis()): Plan {
        val store = PlanStore(c)
        val plan = choice.plan(now)
        check(plan.leaveAt > now) { "出門時間已經過了，換一天或改晚一點" }
        if (!choice.keepOld) cancelAlarm(c, store)
        store.alarmId = ""
        remember(c, store, choice, plan, now)
        return plan
    }

    /** 記住這次算的內容，首頁的行程和出門提醒一起換 */
    private fun remember(c: Context, store: PlanStore, choice: PlanChoice, plan: Plan, now: Long) {
        val r = choice.routine
        store.last = r; store.next = null
        store.arriveAt = choice.arriveAt; store.days = choice.days; store.adjust = choice.adjust; store.rainMins = choice.rainMins; store.tripFixed = true
        val trip = DatabaseHelper(c).use { db ->
            val old = db.getTrips().firstOrNull() ?: Trip(id = UUID.randomUUID().toString())
            PlanTrip.from(old, r, plan, choice.arriveAt).copy(createdAt = now, mustBringItems = PlanTrip.items(choice.bring), weekdays = PlanTrip.days(choice.days),
                repeat = if (choice.days == 0) TripRepeat.ONCE else TripRepeat.WEEKLY).also { db.insertTrip(it) }
        }
        // 能算新的一趟，表示還沒為它出門：打卡還停在「已經出門」的，是上一趟忘了按「到了」
        CheckInStore.update(c, now) { if (it.gone) CheckInProgress() else null }
        TripScheduler.cancelTripReminders(c)
        TripScheduler.scheduleTripReminders(c, trip)
        GeofenceHelper.sync(c, trip)
        Remote.syncSoon(c) // 讓已配對的好友馬上知道新的起床時間
    }

    /** 排進手機，並記下有沒有排成功 */
    private fun book(c: Context, s: WakeStore, a: WakeAlarm): WakeAlarm {
        val ok = WakeScheduler.schedule(c, a)
        return s.change(a.id, keep = true) { if (it.status == WakeStatus.ACCEPTED && ok) it.copy(status = WakeStatus.SCHEDULED) else it } ?: a
    }

    /** 鈴聲和遊戲都不動。鬧鐘剛好響了、改不了，就全部不改並回傳 false */
    fun apply(c: Context, alarm: WakeAlarm?, routine: Routine): Boolean {
        val store = PlanStore(c)
        val plan = plan(store, routine, alarm) ?: return false
        val arriveAt = arrival(store, alarm)
        val zone = TimeZone.getDefault()
        if (alarm != null) WakeStore(c).use { s ->
            // 起床改到前一天時，重複的日子也要跟著前移；鬧鐘沒有那種重複就只響這一次
            val repeat = if (alarm.repeat == WakeRepeat.NONE) WakeRepeat.NONE else PlanTrip.wakeRepeat(store.days, plan.wakeAt, arriveAt) ?: WakeRepeat.NONE
            var moved: WakeAlarm? = null
            s.change(alarm.id) { if (movable(it)) WakeRules.moved(it, plan.wakeAt, zone, repeat, wall = WakeTime.before(arriveAt, plan.wakeAt, zone)).also { next -> moved = next } else it }
            book(c, s, moved ?: return false)
        }
        store.last = routine
        DatabaseHelper(c).use { db ->
            db.getTrips().firstOrNull()?.let { old ->
                val trip = PlanTrip.retime(old, routine, plan, arriveAt)
                db.insertTrip(trip); TripScheduler.scheduleTripReminders(c, trip)
            }
        }
        return true
    }

    /** 首頁的行程和這個鬧鐘是不是同一套時間。是就回傳 0；行程被單獨改過，回傳算這個鬧鐘時的出門時間，讓首頁講清楚 */
    fun strayLeave(store: PlanStore, alarm: WakeAlarm, trip: Trip): Long {
        val plan = if (planned(store, alarm)) plan(store, alarm = alarm) else null
        return if (plan == null || PlanTrip.agrees(trip, store.last, plan, arrival(store, alarm))) 0L else plan.leaveAt
    }

    /**
     * 不用這個行程了：時間線和提醒都停，打卡紀錄留著。alarmToo：「算時間」設的鬧鐘也一起取消（正在貪睡的不動）。
     * 鬧鐘留著的話，它就變成一個普通的鬧鐘，之後再算別的行程不會把它改掉。
     */
    fun stop(c: Context, alarmToo: Boolean) {
        DatabaseHelper(c).use { db -> db.getTrips().firstOrNull()?.let { db.insertTrip(it.copy(repeat = TripRepeat.OFF)) } }
        TripScheduler.cancelTripReminders(c)
        GeofenceHelper.sync(c, null)
        val store = PlanStore(c)
        if (alarmToo) cancelAlarm(c, store)
        store.alarmId = ""
        Remote.syncSoon(c)
    }

    /** 取消「算時間」設的鬧鐘，正在貪睡的不動 */
    private fun cancelAlarm(c: Context, store: PlanStore) = WakeStore(c).use { s ->
        s.list().filter { planned(store, it) && movable(it) }.forEach { a ->
            s.change(a.id) { if (movable(it)) WakeRules.stopped(it, System.currentTimeMillis()) else it }
            WakeScheduler.cancel(c, a.id)
        }
    }

    /** 這一趟該起床的時間是不是過了。行程不是「算時間」算的，就看開始準備的時間 */
    fun wakePassed(store: PlanStore, prepAt: Long, arriveBy: Long, now: Long): Boolean =
        (plan(store)?.let { arriveBy - (store.arriveAt - it.wakeAt) } ?: prepAt) <= now

    /**
     * 舊版存過的行程修一次，並重排提醒：
     * 賴床緩衝被存成出門緩衝，首頁的「出門」會比算起床時間那裡早；走路被算在路上、停車算在下車之後，停好車時就少算還要走的路。
     */
    fun repairTrip(c: Context) {
        val store = PlanStore(c)
        if (store.tripFixed) return
        DatabaseHelper(c).use { db ->
            val old = db.getTrips().firstOrNull() ?: return@use
            val trip = if (PlanTrip.needsRepair(old.bufferMins, store.last.snoozeMins, store.arriveAt > 0L || store.alarmId.isNotEmpty())) old.copy(bufferMins = 0) else old
            // 每一段加起來和「算時間」算的一樣，才知道該怎麼分；單獨改過的照原樣
            val plan = plan(store)?.takeIf { PlanTrip.agrees(trip, store.last, it, store.arriveAt) }
            val right = if (plan == null) trip else PlanTrip.retime(trip, store.last, plan, store.arriveAt)
            if (right != old) { db.insertTrip(right); TripScheduler.scheduleTripReminders(c, right) }
        }
        store.tripFixed = true
    }

    /** 舊版把目的地的座標存在行程裡，換了目的地還是上一個地方的。搬進「每個地點各記自己的位置」一次，行程裡的清掉 */
    fun movePlace(c: Context) = DatabaseHelper(c).use { db ->
        val none = Trip()
        val trip = db.getTrips().firstOrNull() ?: return
        if (trip.latitude == none.latitude && trip.longitude == none.longitude) return
        PlanStore(c).let { if (it.place(trip.destinationName) == null) it.setPlace(trip.destinationName, trip.latitude, trip.longitude) }
        db.updateTripLocation(trip.id, none.latitude, none.longitude)
        Unit
    }
}
