package com.example.myapplicationproject.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import com.example.myapplicationproject.models.Trip
import com.example.myapplicationproject.models.TripLog
import com.example.myapplicationproject.models.TripRepeat
import com.example.myapplicationproject.wake.WakeTime
import java.util.TimeZone

/** 存不進手機。訊息可以直接給使用者看 */
class StorageFull(cause: Throwable) : IllegalStateException("存不進手機，可能是空間滿了。清出一點空間，再試一次。", cause)

class DatabaseHelper(context: Context, databaseName: String = DATABASE_NAME) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "ontime.db"
        private const val DATABASE_VERSION = 9

        // Table Names
        const val TABLE_USER = "User"
        const val TABLE_EVENT = "Event"
        const val TABLE_TRIP = "Trip"
        const val TABLE_TRIP_LOG = "TripLog"

        // Common Column
        const val COLUMN_ID = "id"

        // User Columns
        const val COLUMN_EMAIL = "email"
        const val COLUMN_NICKNAME = "nickname"
        const val COLUMN_DEFAULT_PREP_TIME = "defaultPrepTime"
        const val COLUMN_DEFAULT_BUFFER_TIME = "defaultBufferTime"
        const val COLUMN_DEFAULT_TRANSPORT = "defaultTransportMode"

        // Event Columns
        const val COLUMN_EVENT_GROUP_ID = "groupId"
        const val COLUMN_EVENT_NAME = "name"
        const val COLUMN_EVENT_DESC = "description"
        const val COLUMN_LOCATION_NAME = "locationName"
        const val COLUMN_LATITUDE = "latitude"
        const val COLUMN_LONGITUDE = "longitude"
        const val COLUMN_MEETING_TIME = "meetingTime"
        const val COLUMN_GRACE_PERIOD = "gracePeriodMins"
        const val COLUMN_IS_CANCELLED = "isCancelled"

        // Trip Columns
        const val COLUMN_TRIP_TITLE = "title"
        const val COLUMN_DESTINATION_NAME = "destinationName"
        const val COLUMN_DESTINATION_ADDRESS = "destinationAddress"
        const val COLUMN_ARRIVAL_DEADLINE = "arrivalDeadline"
        const val COLUMN_TRANSPORT_MODE = "transportMode"
        const val COLUMN_PREP_MINS = "prepMins"
        const val COLUMN_EST_TRAVEL_MINS = "estTravelMins"
        const val COLUMN_LAST_MILE_MINS = "lastMileMins"
        const val COLUMN_BUFFER_MINS = "bufferMins"
        const val COLUMN_RAIN_BUFFER_MINS = "rainBufferMins"
        const val COLUMN_IS_RAINY_DAY = "isRainyDay"
        const val COLUMN_MUST_BRING_ITEMS = "mustBringItems"
        const val COLUMN_REMIND_EVENING = "remindEveningBefore"
        const val COLUMN_REMIND_START_PREP = "remindStartPrep"
        const val COLUMN_REMIND_DEPARTURE = "remindDeparture"
        const val COLUMN_IS_MULTI_STOP = "isMultiStop"
        const val COLUMN_STOPS_SUMMARY = "stopsSummary"
        const val COLUMN_CREATED_AT = "createdAt"
        const val COLUMN_WEEKDAYS = "weekdays"
        // v8：幾點要到存成當地鐘面的時間；每週固定去（0）、只去一次（1）、不用了（2）
        const val COLUMN_ARRIVE_WALL = "arriveWall"
        const val COLUMN_REPEAT_MODE = "repeatMode"

        // TripLog Columns
        const val COLUMN_LOG_TRIP_ID = "tripId"
        const val COLUMN_LOG_TRIP_TITLE = "tripTitle"
        const val COLUMN_LOG_DATE_TEXT = "dateText"
        const val COLUMN_START_PREP_TIME = "startPrepTime"
        const val COLUMN_LEFT_HOME_TIME = "leftHomeTime"
        const val COLUMN_PARKED_TIME = "parkedTime"
        const val COLUMN_ARRIVED_TIME = "arrivedTime"
        const val COLUMN_ACTUAL_PREP_MINS = "actualPrepMins"
        const val COLUMN_ACTUAL_TRAVEL_MINS = "actualTravelMins"
        const val COLUMN_ACTUAL_LAST_MILE_MINS = "actualLastMileMins"
        const val COLUMN_ACTUAL_TOTAL_MINS = "actualTotalMins"
        const val COLUMN_IS_COMPLETE = "isComplete"
        // v6：M3 定位圍欄自動記錄的來源（1 = 自動、0 = 手動）
        const val COLUMN_LEFT_HOME_AUTO = "leftHomeAuto"
        const val COLUMN_PARKED_AUTO = "parkedAuto"
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createUserTable = """
            CREATE TABLE $TABLE_USER (
                $COLUMN_ID TEXT PRIMARY KEY,
                $COLUMN_EMAIL TEXT,
                $COLUMN_NICKNAME TEXT,
                $COLUMN_DEFAULT_PREP_TIME INTEGER,
                $COLUMN_DEFAULT_BUFFER_TIME INTEGER,
                $COLUMN_DEFAULT_TRANSPORT TEXT
            )
        """.trimIndent()

        val createEventTable = """
            CREATE TABLE $TABLE_EVENT (
                $COLUMN_ID TEXT PRIMARY KEY,
                $COLUMN_EVENT_GROUP_ID TEXT,
                $COLUMN_EVENT_NAME TEXT,
                $COLUMN_EVENT_DESC TEXT,
                $COLUMN_LOCATION_NAME TEXT,
                $COLUMN_LATITUDE REAL,
                $COLUMN_LONGITUDE REAL,
                $COLUMN_MEETING_TIME INTEGER,
                $COLUMN_GRACE_PERIOD INTEGER,
                $COLUMN_IS_CANCELLED INTEGER
            )
        """.trimIndent()

        val createTripTable = """
            CREATE TABLE $TABLE_TRIP (
                $COLUMN_ID TEXT PRIMARY KEY,
                $COLUMN_TRIP_TITLE TEXT,
                $COLUMN_DESTINATION_NAME TEXT,
                $COLUMN_DESTINATION_ADDRESS TEXT,
                $COLUMN_LATITUDE REAL,
                $COLUMN_LONGITUDE REAL,
                $COLUMN_ARRIVAL_DEADLINE INTEGER,
                $COLUMN_TRANSPORT_MODE TEXT,
                $COLUMN_PREP_MINS INTEGER,
                $COLUMN_EST_TRAVEL_MINS INTEGER,
                $COLUMN_LAST_MILE_MINS INTEGER,
                $COLUMN_BUFFER_MINS INTEGER,
                $COLUMN_RAIN_BUFFER_MINS INTEGER,
                $COLUMN_IS_RAINY_DAY INTEGER,
                $COLUMN_MUST_BRING_ITEMS TEXT,
                $COLUMN_REMIND_EVENING INTEGER,
                $COLUMN_REMIND_START_PREP INTEGER,
                $COLUMN_REMIND_DEPARTURE INTEGER,
                $COLUMN_IS_MULTI_STOP INTEGER,
                $COLUMN_STOPS_SUMMARY TEXT,
                $COLUMN_CREATED_AT INTEGER,
                $COLUMN_WEEKDAYS INTEGER NOT NULL DEFAULT 127,
                $COLUMN_ARRIVE_WALL TEXT NOT NULL DEFAULT '',
                $COLUMN_REPEAT_MODE INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()

        val createTripLogTable = """
            CREATE TABLE $TABLE_TRIP_LOG (
                $COLUMN_ID TEXT PRIMARY KEY,
                $COLUMN_LOG_TRIP_ID TEXT,
                $COLUMN_LOG_TRIP_TITLE TEXT,
                $COLUMN_LOG_DATE_TEXT TEXT,
                $COLUMN_START_PREP_TIME INTEGER,
                $COLUMN_LEFT_HOME_TIME INTEGER,
                $COLUMN_PARKED_TIME INTEGER,
                $COLUMN_ARRIVED_TIME INTEGER,
                $COLUMN_ACTUAL_PREP_MINS INTEGER,
                $COLUMN_ACTUAL_TRAVEL_MINS INTEGER,
                $COLUMN_ACTUAL_LAST_MILE_MINS INTEGER,
                $COLUMN_ACTUAL_TOTAL_MINS INTEGER,
                $COLUMN_IS_COMPLETE INTEGER,
                $COLUMN_LEFT_HOME_AUTO INTEGER NOT NULL DEFAULT 0,
                $COLUMN_PARKED_AUTO INTEGER NOT NULL DEFAULT 0,
                $COLUMN_TRANSPORT_MODE TEXT NOT NULL DEFAULT ''
            )
        """.trimIndent()

        db.execSQL(createUserTable)
        db.execSQL(createEventTable)
        db.execSQL(createTripTable)
        db.execSQL(createTripLogTable)
        com.example.myapplicationproject.wake.WakeStore.schema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 4 is the supplied baseline. Earlier schemas are unavailable: fail safely
        // rather than silently destroy user data. The 4→5 migration only adds tables.
        check(oldVersion >= 4) { "舊版資料庫格式未知，請先備份並由組員提供舊版 schema；不會清除資料。" }
        if (oldVersion < 5) com.example.myapplicationproject.wake.WakeStore.schema(db)
        // 5→6 只新增欄位（預設 0 = 手動），既有紀錄全部保留
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE $TABLE_TRIP_LOG ADD COLUMN $COLUMN_LEFT_HOME_AUTO INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $TABLE_TRIP_LOG ADD COLUMN $COLUMN_PARKED_AUTO INTEGER NOT NULL DEFAULT 0")
        }
        // 6→7：每週固定日，舊行程預設每天
        if (oldVersion < 7) db.execSQL("ALTER TABLE $TABLE_TRIP ADD COLUMN $COLUMN_WEEKDAYS INTEGER NOT NULL DEFAULT 127")
        // 7→8：舊行程照原本的樣子——每週固定去。以前只存「哪一個瞬間要到」，趁現在記下當地是幾點，之後換時區才不會跑掉
        if (oldVersion < 8) {
            db.execSQL("ALTER TABLE $TABLE_TRIP ADD COLUMN $COLUMN_ARRIVE_WALL TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE_TRIP ADD COLUMN $COLUMN_REPEAT_MODE INTEGER NOT NULL DEFAULT 0")
            val due = db.query(TABLE_TRIP, arrayOf(COLUMN_ID, COLUMN_ARRIVAL_DEADLINE), "$COLUMN_ARRIVAL_DEADLINE > 0", null, null, null, null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) }
            }
            for ((id, at) in due) db.update(TABLE_TRIP, ContentValues().apply { put(COLUMN_ARRIVE_WALL, WakeTime.wall(at, TimeZone.getDefault())) }, "$COLUMN_ID = ?", arrayOf(id))
        }
        // 8→9：打卡紀錄多記那一次怎麼去，換了交通工具才不會拿以前的時間來建議。舊紀錄不知道，留空
        if (oldVersion < 9) db.execSQL("ALTER TABLE $TABLE_TRIP_LOG ADD COLUMN $COLUMN_TRANSPORT_MODE TEXT NOT NULL DEFAULT ''")
    }

    /** 所有寫入都從這裡走：存不進去（通常是手機空間滿了）就丟出 [StorageFull] */
    fun <T> write(action: (SQLiteDatabase) -> T): T = try { action(writableDatabase) } catch (e: SQLiteException) { throw StorageFull(e) }

    fun deleteTripLogs() = write { it.delete(TABLE_TRIP_LOG, null, null) }
    fun deleteTripLog(id: String) = write { it.delete(TABLE_TRIP_LOG, "$COLUMN_ID = ?", arrayOf(id)) }

    // ==========================================
    // CRUD Operations for Trips & Logs
    // ==========================================

    fun insertTrip(trip: Trip): Long {
        val values = ContentValues().apply {
            put(COLUMN_ID, trip.id)
            put(COLUMN_TRIP_TITLE, trip.title)
            put(COLUMN_DESTINATION_NAME, trip.destinationName)
            put(COLUMN_DESTINATION_ADDRESS, trip.destinationAddress)
            put(COLUMN_LATITUDE, trip.latitude)
            put(COLUMN_LONGITUDE, trip.longitude)
            put(COLUMN_ARRIVAL_DEADLINE, trip.arrivalDeadline)
            put(COLUMN_TRANSPORT_MODE, trip.transportMode)
            put(COLUMN_PREP_MINS, trip.prepMins)
            put(COLUMN_EST_TRAVEL_MINS, trip.travelMins)
            put(COLUMN_LAST_MILE_MINS, trip.lastMileMins)
            put(COLUMN_BUFFER_MINS, trip.bufferMins)
            put(COLUMN_RAIN_BUFFER_MINS, trip.rainBufferMins)
            put(COLUMN_IS_RAINY_DAY, if (trip.isRainyDay) 1 else 0)
            put(COLUMN_MUST_BRING_ITEMS, trip.mustBringItems)
            put(COLUMN_REMIND_EVENING, if (trip.remindEveningBefore) 1 else 0)
            put(COLUMN_REMIND_START_PREP, if (trip.remindStartPrep) 1 else 0)
            put(COLUMN_REMIND_DEPARTURE, if (trip.remindDeparture) 1 else 0)
            put(COLUMN_IS_MULTI_STOP, if (trip.isMultiStop) 1 else 0)
            put(COLUMN_STOPS_SUMMARY, trip.stopsSummary)
            put(COLUMN_CREATED_AT, trip.createdAt)
            put(COLUMN_WEEKDAYS, trip.weekdays)
            put(COLUMN_ARRIVE_WALL, trip.wall)
            put(COLUMN_REPEAT_MODE, trip.repeat.ordinal)
        }
        return write { it.insertWithOnConflict(TABLE_TRIP, null, values, SQLiteDatabase.CONFLICT_REPLACE) }
    }

    fun getTrips(): List<Trip> {
        val list = mutableListOf<Trip>()
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT * FROM $TABLE_TRIP ORDER BY $COLUMN_ARRIVAL_DEADLINE ASC", null)
        if (cursor.moveToFirst()) {
            do {
                val trip = Trip(
                    id = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ID)),
                    title = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TRIP_TITLE)),
                    destinationName = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_DESTINATION_NAME)),
                    destinationAddress = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_DESTINATION_ADDRESS)),
                    latitude = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_LATITUDE)),
                    longitude = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_LONGITUDE)),
                    arrivalDeadline = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ARRIVAL_DEADLINE)),
                    transportMode = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TRANSPORT_MODE)),
                    prepMins = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_PREP_MINS)),
                    travelMins = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_EST_TRAVEL_MINS)),
                    lastMileMins = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_LAST_MILE_MINS)),
                    bufferMins = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_BUFFER_MINS)),
                    rainBufferMins = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_RAIN_BUFFER_MINS)),
                    isRainyDay = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_IS_RAINY_DAY)) == 1,
                    mustBringItems = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_MUST_BRING_ITEMS)) ?: "安全帽,鑰匙,學生證",
                    remindEveningBefore = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_REMIND_EVENING)) == 1,
                    remindStartPrep = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_REMIND_START_PREP)) == 1,
                    remindDeparture = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_REMIND_DEPARTURE)) == 1,
                    isMultiStop = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_IS_MULTI_STOP)) == 1,
                    stopsSummary = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_STOPS_SUMMARY)) ?: "",
                    createdAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_CREATED_AT)),
                    weekdays = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_WEEKDAYS)),
                    wall = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ARRIVE_WALL)),
                    repeat = TripRepeat.entries.getOrElse(cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_REPEAT_MODE))) { TripRepeat.WEEKLY }
                )
                list.add(trip)
            } while (cursor.moveToNext())
        }
        cursor.close()
        return list
    }

    fun updateTripTimeSettings(id: String, prepMins: Int, travelMins: Int, lastMileMins: Int): Int {
        val values = ContentValues().apply {
            put(COLUMN_PREP_MINS, prepMins)
            put(COLUMN_EST_TRAVEL_MINS, travelMins)
            put(COLUMN_LAST_MILE_MINS, lastMileMins)
        }
        return write { it.update(TABLE_TRIP, values, "$COLUMN_ID = ?", arrayOf(id)) }
    }

    /** M3：把目前位置設為目的地時，只更新目的地座標 */
    fun updateTripLocation(id: String, latitude: Double, longitude: Double): Int {
        val values = ContentValues().apply {
            put(COLUMN_LATITUDE, latitude)
            put(COLUMN_LONGITUDE, longitude)
        }
        return write { it.update(TABLE_TRIP, values, "$COLUMN_ID = ?", arrayOf(id)) }
    }

    fun insertTripLog(log: TripLog): Long {
        val values = ContentValues().apply {
            put(COLUMN_ID, log.id)
            put(COLUMN_LOG_TRIP_ID, log.tripId)
            put(COLUMN_LOG_TRIP_TITLE, log.tripTitle)
            put(COLUMN_LOG_DATE_TEXT, log.dateText)
            put(COLUMN_START_PREP_TIME, log.startPrepTime)
            put(COLUMN_LEFT_HOME_TIME, log.leftHomeTime)
            put(COLUMN_PARKED_TIME, log.parkedTime)
            put(COLUMN_ARRIVED_TIME, log.arrivedTime)
            put(COLUMN_ACTUAL_PREP_MINS, log.actualPrepMins)
            put(COLUMN_ACTUAL_TRAVEL_MINS, log.actualTravelMins)
            put(COLUMN_ACTUAL_LAST_MILE_MINS, log.actualLastMileMins)
            put(COLUMN_ACTUAL_TOTAL_MINS, log.actualTotalMins)
            put(COLUMN_IS_COMPLETE, if (log.isComplete) 1 else 0)
            put(COLUMN_LEFT_HOME_AUTO, if (log.leftHomeAuto) 1 else 0)
            put(COLUMN_PARKED_AUTO, if (log.parkedAuto) 1 else 0)
            put(COLUMN_TRANSPORT_MODE, log.transportMode)
        }
        return write { it.insertWithOnConflict(TABLE_TRIP_LOG, null, values, SQLiteDatabase.CONFLICT_REPLACE) }
    }

    fun getTripLogs(): List<TripLog> = logs(null, null)

    fun getTripLogsByTripId(tripId: String): List<TripLog> = logs("$COLUMN_LOG_TRIP_ID = ?", arrayOf(tripId))

    /** 最近到的排前面；沒有按「到了」的排最後 */
    private fun logs(where: String?, args: Array<String>?): List<TripLog> =
        readableDatabase.query(TABLE_TRIP_LOG, null, where, args, null, null, "CASE WHEN $COLUMN_ARRIVED_TIME IS NULL THEN 1 ELSE 0 END, $COLUMN_ARRIVED_TIME DESC").use { c ->
            fun at(column: String) = c.getColumnIndexOrThrow(column)
            fun time(column: String) = if (c.isNull(at(column))) null else c.getLong(at(column))
            buildList {
                while (c.moveToNext()) add(TripLog(
                    id = c.getString(at(COLUMN_ID)),
                    tripId = c.getString(at(COLUMN_LOG_TRIP_ID)),
                    tripTitle = c.getString(at(COLUMN_LOG_TRIP_TITLE)),
                    dateText = c.getString(at(COLUMN_LOG_DATE_TEXT)),
                    startPrepTime = time(COLUMN_START_PREP_TIME),
                    leftHomeTime = time(COLUMN_LEFT_HOME_TIME),
                    parkedTime = time(COLUMN_PARKED_TIME),
                    arrivedTime = time(COLUMN_ARRIVED_TIME),
                    actualPrepMins = c.getInt(at(COLUMN_ACTUAL_PREP_MINS)),
                    actualTravelMins = c.getInt(at(COLUMN_ACTUAL_TRAVEL_MINS)),
                    actualLastMileMins = c.getInt(at(COLUMN_ACTUAL_LAST_MILE_MINS)),
                    actualTotalMins = c.getInt(at(COLUMN_ACTUAL_TOTAL_MINS)),
                    isComplete = c.getInt(at(COLUMN_IS_COMPLETE)) == 1,
                    leftHomeAuto = c.getInt(at(COLUMN_LEFT_HOME_AUTO)) == 1,
                    parkedAuto = c.getInt(at(COLUMN_PARKED_AUTO)) == 1,
                    transportMode = c.getString(at(COLUMN_TRANSPORT_MODE))
                ))
            }
        }
}
