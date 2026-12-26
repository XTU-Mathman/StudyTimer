package com.example.studytimer

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Study history is durable and indexed. The migration marker and imported
 * rows share a transaction, so interrupted upgrades cannot duplicate data.
 * The legacy JSON is deliberately retained as an emergency recovery copy.
 */
object StorageHelper {
    private const val LEGACY_PREFS = "study_timer_data"
    private const val LEGACY_KEY = "timer_records"
    private val lock = Any()
    private var helper: HistoryDatabase? = null
    private var initialized = false

    private class HistoryDatabase(context: Context) :
        SQLiteOpenHelper(context.applicationContext, "study_history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                subject_group TEXT NOT NULL,
                subject TEXT NOT NULL,
                date TEXT NOT NULL,
                duration_seconds INTEGER NOT NULL CHECK(duration_seconds > 0),
                event_key TEXT UNIQUE
            )""")
            db.execSQL("CREATE INDEX record_date ON records(date)")
            db.execSQL("CREATE INDEX record_subject_date ON records(subject_group, subject, date)")
            db.execSQL("CREATE TABLE metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            error("Unexpected database upgrade: $oldVersion -> $newVersion")
        }
    }

    private fun database(context: Context): SQLiteDatabase {
        val h = helper ?: HistoryDatabase(context).also { helper = it }
        val db = h.writableDatabase
        if (initialized) return db
        db.beginTransaction()
        try {
            val migrated = db.rawQuery("SELECT value FROM metadata WHERE key = 'legacy_migrated'", null).use { it.moveToFirst() }
            if (!migrated) {
                val raw = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
                    .getString(LEGACY_KEY, "[]") ?: "[]"
                val rejected = JSONArray()
                val records = try { JSONArray(raw) } catch (_: Exception) {
                    rejected.put(JSONObject().put("reason", "legacy_json_invalid"))
                    JSONArray()
                }
                for (i in 0 until records.length()) {
                    try {
                        val record = parse(records.getJSONObject(i))
                        require(record.durationSeconds > 0)
                        insert(db, record, null)
                    } catch (_: org.json.JSONException) {
                        rejected.put(i)
                    } catch (_: java.time.format.DateTimeParseException) {
                        rejected.put(i)
                    } catch (_: IllegalArgumentException) {
                        rejected.put(i)
                    }
                }
                if (rejected.length() > 0) {
                    val values = ContentValues().apply {
                        put("key", "migration_rejected")
                        put("value", rejected.toString())
                    }
                    db.insertOrThrow("metadata", null, values)
                }
                db.execSQL("INSERT INTO metadata(key,value) VALUES ('legacy_migrated','1')")
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        initialized = true
        return db
    }

    private fun parse(json: JSONObject): TimerRecord {
        val date = json.getString("date")
        LocalDate.parse(date)
        return TimerRecord(json.getString("subjectGroup"), json.getString("subject"), date, json.getLong("durationSeconds"))
    }

    private fun insert(db: SQLiteDatabase, record: TimerRecord, eventKey: String?): Long {
        if (record.durationSeconds <= 0) return -1
        LocalDate.parse(record.date)
        val values = ContentValues().apply {
            put("subject_group", record.subjectGroup)
            put("subject", record.subject)
            put("date", record.date)
            put("duration_seconds", record.durationSeconds)
            if (eventKey != null) put("event_key", eventKey)
        }
        return if (eventKey == null) db.insertOrThrow("records", null, values)
        else db.insertWithOnConflict("records", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun initialize(context: Context) = synchronized(lock) { database(context); Unit }

    fun hasMigrationWarning(context: Context): Boolean = synchronized(lock) {
        database(context).rawQuery("SELECT value FROM metadata WHERE key = 'migration_rejected'", null).use { it.moveToFirst() }
    }
    fun saveRecord(context: Context, record: TimerRecord, eventKey: String? = null): Boolean =
        synchronized(lock) { insert(database(context), record, eventKey) >= 0 }

    private fun row(cursor: Cursor) = TimerRecord(cursor.getString(1), cursor.getString(2), cursor.getString(3), cursor.getLong(4))

    fun getAllRecords(context: Context): List<TimerRecord> = synchronized(lock) {
        database(context).rawQuery("SELECT id,subject_group,subject,date,duration_seconds FROM records ORDER BY id", null).use { c ->
            buildList { while(c.moveToNext()) add(row(c)) }
        }
    }

    fun getAllRecordsJson(context: Context): List<Pair<Long, JSONObject>> = synchronized(lock) {
        database(context).rawQuery("SELECT id,subject_group,subject,date,duration_seconds FROM records ORDER BY id", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val record = row(c)
                    add(c.getLong(0) to JSONObject().apply {
                        put("subjectGroup", record.subjectGroup)
                        put("subject", record.subject)
                        put("date", record.date)
                        put("durationSeconds", record.durationSeconds)
                    })
                }
            }
        }
    }

    fun deleteRecord(context: Context, id: Long) = synchronized(lock) {
        database(context).delete("records", "id = ?", arrayOf(id.toString()))
    }

    /** Validate the entire backup before replacing any history. */
    fun replaceRecords(context: Context, records: JSONArray) = synchronized(lock) {
        val validated = (0 until records.length()).map { parse(records.getJSONObject(it)).also { r -> require(r.durationSeconds > 0) } }
        val db = database(context)
        db.beginTransaction()
        try {
            db.delete("records", null, null)
            validated.forEach { insert(db, it, null) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun getDailyTotals(context: Context, since: String): Map<String, Long> = synchronized(lock) {
        database(context).rawQuery("SELECT date,SUM(duration_seconds) FROM records WHERE date >= ? GROUP BY date ORDER BY date", arrayOf(since)).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) }
        }
    }
}





