package com.example.studytimer

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/**
 * One durable source of truth for Activity and foreground service.
 * Transitions are serialized; record keys prevent double counting on retries.
 */
object TimerSessionStore {
    private const val PREFS = "active_focus_session_v2"
    private const val KEY = "session"
    private val lock = Any()
    private var loaded = false
    private var cached: FocusSession? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun boot(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    private fun write(context: Context, session: FocusSession) {
        val json = JSONObject().apply {
            put("id", session.id); put("mode", session.mode.name)
            put("group", session.group); put("subject", session.subject)
            put("started", session.startedAt); put("target", session.targetMillis)
            put("work", session.workMillis); put("short", session.shortBreakMillis); put("long", session.longBreakMillis)
            put("rounds", session.rounds); put("boot", session.bootCount); put("round", session.round)
            put("phase", session.phase.name); put("accumulated", session.accumulatedMillis)
            put("since", session.runningSince); put("paused", session.paused)
            put("completed", session.completedWorkMillis); put("checkpoint", session.checkpointMillis)
        }
        check(prefs(context).edit().putString(KEY, json.toString()).commit()) { "Unable to persist timer session" }
        cached = session
        loaded = true
    }
    private fun read(context: Context): FocusSession? {
        if (loaded) return cached
        val raw = prefs(context).getString(KEY, null)
        if (raw == null) { loaded = true; return null }
        val j = JSONObject(raw)
        val s = FocusSession(
            j.getString("id"), TimerMode.valueOf(j.getString("mode")), j.getString("group"), j.getString("subject"),
            j.getLong("started"), j.getLong("target"), j.getLong("work"), j.getLong("short"), j.getLong("long"),
            j.getInt("rounds"), j.getInt("boot"), j.getInt("round"), TimerPhase.valueOf(j.getString("phase")),
            j.getLong("accumulated"), j.getLong("since"), j.getBoolean("paused"),
            j.getLong("completed"), j.getLong("checkpoint")
        )
        val now = SystemClock.elapsedRealtime()
        val currentBoot = boot(context)
        cached = s; loaded = true
        return if (s.phase != TimerPhase.FINISHED && (now < s.runningSince || (currentBoot >= 0 && s.bootCount >= 0 && currentBoot != s.bootCount))) {
            s.recoverAfterReboot(now, currentBoot).also { write(context, it) }
        } else s
    }

    fun current(context: Context): FocusSession? = synchronized(lock) { read(context) }

    fun startOrRestore(context: Context, mode: TimerMode, intent: Intent): FocusSession = synchronized(lock) {
        val current = read(context)
        if (current != null && current.phase != TimerPhase.FINISHED) return@synchronized current
        val now = SystemClock.elapsedRealtime()
        val work = intent.getIntExtra("work_minutes", 25).coerceIn(1, 180) * 60000L
        val target = when (mode) {
            TimerMode.STOPWATCH -> 0L
            TimerMode.COUNTDOWN -> intent.getIntExtra("total_minutes", 30).coerceIn(1, 1440) * 60000L
            TimerMode.POMODORO -> work
        }
        FocusSession(
            UUID.randomUUID().toString(), mode, intent.getStringExtra("subject_group") ?: "未分类",
            intent.getStringExtra("subject_name") ?: "未分类", now, target, work,
            intent.getIntExtra("break_minutes", 5).coerceIn(1, 180) * 60000L,
            intent.getIntExtra("long_break_minutes", 15).coerceIn(1, 180) * 60000L,
            intent.getIntExtra("total_rounds", 4).coerceIn(1, 32), boot(context)
        ).also { write(context, it) }
    }

    private fun saveWork(context: Context, s: FocusSession, millis: Long, complete: Boolean) {
        if (s.phase != TimerPhase.WORK || millis < 1000L) return
        val inserted = StorageHelper.saveRecord(context, TimerRecord(s.group, s.subject, LocalDate.now().toString(), millis / 1000), s.recordKey())
        if (inserted && s.mode == TimerMode.POMODORO && complete) AchievementStorage.addPomodoroCount(context, 1)
        TodoStorage.checkAndUpdateStudyGoal(context)
    }

    fun tick(context: Context): FocusSession? = synchronized(lock) {
        val s = read(context) ?: return@synchronized null
        val now = SystemClock.elapsedRealtime()
        if (s.phase == TimerPhase.FINISHED || s.paused) return@synchronized s
        if (s.mode != TimerMode.STOPWATCH && s.remaining(now) == 0L) {
            saveWork(context, s, s.targetMillis, true)
            val next = s.nextPhase(now)
            write(context, next)
            if (next.phase == TimerPhase.FINISHED) MottoStorage.moveToNext(context)
            next
        } else {
            if (s.elapsed(now) - s.checkpointMillis >= 15000L) write(context, s.checkpoint(now))
            s
        }
    }

    fun togglePause(context: Context): FocusSession? = synchronized(lock) {
        val s = tick(context) ?: return@synchronized null
        if (s.phase == TimerPhase.FINISHED) return@synchronized s
        val now = SystemClock.elapsedRealtime()
        (if (s.paused) s.resume(now) else s.pause(now)).also { write(context, it) }
    }

    fun finish(context: Context, save: Boolean): FocusSession? = synchronized(lock) {
        val s = tick(context) ?: return@synchronized null
        if (s.phase == TimerPhase.FINISHED) return@synchronized s
        val now = SystemClock.elapsedRealtime()
        if (save) saveWork(context, s, s.elapsed(now), false)
        s.finished(now).also {
            write(context, it)
            MottoStorage.moveToNext(context)
        }
    }

    fun clearFinished(context: Context, id: String) = synchronized(lock) {
        val s = read(context)
        if (s != null && s.id == id && s.phase == TimerPhase.FINISHED) {
            check(prefs(context).edit().remove(KEY).commit())
            cached = null
            loaded = true
        }
    }

    fun makeIntent(context: Context, session: FocusSession): Intent {
        val target = when (session.mode) {
            TimerMode.STOPWATCH -> TimerRunningActivity::class.java
            TimerMode.COUNTDOWN -> CountdownRunningActivity::class.java
            TimerMode.POMODORO -> PomodoroRunningActivity::class.java
        }
        return Intent(context, target).putExtra("restore_only", true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}


