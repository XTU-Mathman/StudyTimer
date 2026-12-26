package com.example.studytimer

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Portable backup 2.0. Device-local media paths, active timer sessions and
 * stale legacy record data are intentionally excluded.
 */
object BackupManager {
    private val namespaces = listOf("study_timer_data", "study_timer_profile", "white_noise_prefs", "pure_mode_prefs")
    private val excluded = setOf("timer_records", "timer_bg_path", "notification_permission_requested")

    fun create(context: Context): JSONObject {
        val preferences = JSONObject()
        namespaces.forEach { name ->
            val entries = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                if (key !in excluded) {
                    val entry = when (value) {
                        is Boolean -> JSONObject().put("type", "boolean").put("value", value)
                        is Int -> JSONObject().put("type", "int").put("value", value)
                        is Long -> JSONObject().put("type", "long").put("value", value)
                        is Float -> JSONObject().put("type", "float").put("value", value.toDouble())
                        is String -> JSONObject().put("type", "string").put("value", value)
                        is Set<*> -> JSONObject().put("type", "set").put("value", JSONArray(value.filterIsInstance<String>()))
                        else -> null
                    }
                    if (entry != null) entries.put(key, entry)
                }
            }
            preferences.put(name, entries)
        }
        val records = JSONArray()
        StorageHelper.getAllRecordsJson(context).forEach { (_, record) -> records.put(record) }
        return JSONObject().put("format", "StudyTimer").put("schema", 2)
            .put("version", "2.0.0").put("exportDate", Instant.now().toString())
            .put("records", records).put("preferences", preferences)
    }

    private fun validatedPreferences(json: JSONObject): Map<String, Map<String, Any>> {
        val raw = json.getJSONObject("preferences")
        val result = linkedMapOf<String, Map<String, Any>>()
        for (name in namespaces) {
            val entries = raw.getJSONObject(name)
            val values = linkedMapOf<String, Any>()
            entries.keys().forEach { key ->
                if (key !in excluded) {
                    val item = entries.getJSONObject(key)
                    val value: Any = when (item.getString("type")) {
                        "boolean" -> item.getBoolean("value")
                        "int" -> item.getInt("value")
                        "long" -> item.getLong("value")
                        "float" -> item.getDouble("value").toFloat().also { require(it.isFinite()) }
                        "string" -> item.getString("value")
                        "set" -> item.getJSONArray("value").let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() }
                        else -> error("Unsupported preference type")
                    }
                    values[key] = value
                }
            }
            result[name] = values
        }
        return result
    }

    private fun put(editor: SharedPreferences.Editor, key: String, value: Any) {
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is String -> editor.putString(key, value)
            is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            else -> error("Unsupported preference value")
        }
    }

    fun restore(context: Context, json: JSONObject) {
        require(json.getString("format") == "StudyTimer" && json.getInt("schema") == 2)
        val active = TimerSessionStore.current(context)
        require(active == null || active.phase == TimerPhase.FINISHED) { "请先结束当前计时" }
        val preferences = validatedPreferences(json)
        val records = json.getJSONArray("records")
        // Emergency rollback snapshot is atomically staged before storage replacement.
        val before = create(context)
        val recovery = java.io.File(context.filesDir, "pre_restore_backup.json")
        val atomic = android.util.AtomicFile(recovery)
        val output = atomic.startWrite()
        try {
            output.write(before.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output); throw e
        }
        try {
            applySnapshot(context, records, preferences)
        } catch (e: Exception) {
            try {
                applySnapshot(context, before.getJSONArray("records"), validatedPreferences(before))
            } catch (rollback: Exception) {
                e.addSuppressed(rollback)
            }
            throw e
        }
    }

    private fun applySnapshot(context: Context, records: JSONArray, preferences: Map<String, Map<String, Any>>) {
        StorageHelper.replaceRecords(context, records)
        for ((name, values) in preferences) {
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            prefs.all.keys.filter { it !in excluded }.forEach { editor.remove(it) }
            values.forEach { (key, value) -> put(editor, key, value) }
            check(editor.commit()) { "Failed to restore $name; recovery backup retained" }
        }
        SubjectData.init(context)
    }
}

