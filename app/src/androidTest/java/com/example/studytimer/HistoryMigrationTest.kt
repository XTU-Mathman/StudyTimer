package com.example.studytimer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryMigrationTest {
    @Test fun migrationAndDeduplicationUseIsolatedTestApplication() {
        // Use instrumentation APK context, never the user's actual application.
        val context = InstrumentationRegistry.getInstrumentation().context
        val prefs = context.getSharedPreferences("study_timer_data", 0)
        val snapshot = JSONArray().put(JSONObject()
            .put("subjectGroup", "数学").put("subject", "分析")
            .put("date", "2020-01-01").put("durationSeconds", 120L))
        prefs.edit().putString("timer_records", snapshot.toString()).commit()
        StorageHelper.initialize(context)
        assertTrue(StorageHelper.getAllRecords(context).any { it.date == "2020-01-01" })
        val record = TimerRecord("数学", "分析", "2026-06-08", 60)
        val key = java.util.UUID.randomUUID().toString()
        assertTrue(StorageHelper.saveRecord(context, record, key))
        assertFalse(StorageHelper.saveRecord(context, record, key))
        val before = StorageHelper.getAllRecords(context)
        try {
            StorageHelper.replaceRecords(context, JSONArray().put(JSONObject().put("date", "invalid")))
            fail("Invalid backup must be rejected")
        } catch (_: Exception) {}
        assertEquals(before, StorageHelper.getAllRecords(context))
    }
}
