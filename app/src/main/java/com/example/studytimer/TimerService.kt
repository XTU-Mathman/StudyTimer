package com.example.studytimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import java.util.Locale

/** Foreground notification and background progression share the durable engine. */
class TimerService : Service() {
    companion object {
        private const val CHANNEL = "focus_session_v2"
        private const val NOTIFICATION = 1001
        private const val ACTION_TOGGLE = "com.example.studytimer.TOGGLE_FOCUS"
        private const val ACTION_FINISH = "com.example.studytimer.FINISH_FOCUS"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, TimerService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var audio: FocusAudioController
    private var previousPhase: TimerPhase? = null
    private var previousRound = 0
    private val ticker = object : Runnable {
        override fun run() {
            val current = TimerSessionStore.tick(this@TimerService)
            audio.update(current)
            if (current == null || current.phase == TimerPhase.FINISHED) {
                if (current != null && previousPhase != null && previousPhase != TimerPhase.FINISHED) EndSoundPlayer.play(this@TimerService)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            if (previousPhase != null && (previousPhase != current.phase || previousRound != current.round)) {
                EndSoundPlayer.play(this@TimerService)
            }
            previousPhase = current.phase
            previousRound = current.round
            requireNotNull(getSystemService(NotificationManager::class.java)).notify(NOTIFICATION, notification(current))
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        audio = FocusAudioController(this)
        requireNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(
            NotificationChannel(CHANNEL, "学习专注计时", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = TimerSessionStore.current(this)
        if (session == null || session.phase == TimerPhase.FINISHED) {
            // Satisfy the foreground-start contract before stopping.
            startForeground(NOTIFICATION, Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("学习计时已结束").build())
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION, notification(session))
        when (intent?.action) {
            ACTION_TOGGLE -> TimerSessionStore.togglePause(this)
            ACTION_FINISH -> TimerSessionStore.finish(this, true)
        }
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        return START_STICKY
    }

    private fun notification(s: FocusSession): Notification {
        val now = SystemClock.elapsedRealtime()
        val millis = if (s.mode == TimerMode.STOPWATCH) s.elapsed(now) else s.remaining(now)
        val seconds = millis / 1000
        val time = String.format(Locale.getDefault(), "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
        val status = if (s.paused) "已暂停" else if (s.phase == TimerPhase.BREAK) "休息中" else "专注中"
        val reopen = PendingIntent.getActivity(this, 100, TimerSessionStore.makeIntent(this, s),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(name: String, code: Int) = PendingIntent.getService(this, code,
            Intent(this, TimerService::class.java).setAction(name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val countdown = s.mode != TimerMode.STOPWATCH
        val wallBase = System.currentTimeMillis() + if (countdown) millis else -millis
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("${s.subject} · $status")
            .setContentText("$time  |  ${if (s.mode == TimerMode.POMODORO) "${s.round}/${s.rounds} 轮" else s.group}")
            .setContentIntent(reopen)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setWhen(wallBase).setShowWhen(!s.paused).setUsesChronometer(!s.paused).setChronometerCountDown(countdown)
            .addAction(Notification.Action.Builder(null, if (s.paused) "继续" else "暂停", action(ACTION_TOGGLE, 101)).build())
            .addAction(Notification.Action.Builder(null, "保存并结束", action(ACTION_FINISH, 102)).build())
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        if (::audio.isInitialized) audio.release()
        super.onDestroy()
    }
}



