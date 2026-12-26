package com.example.studytimer

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

/** The three existing activities now use one implementation and one data model. */
abstract class FocusRunningActivity : BaseTimerActivity() {
    protected abstract val mode: TimerMode
    private lateinit var timer: CircularTimerView
    private lateinit var pauseButton: Button
    private lateinit var finishButton: Button
    private var sessionId: String? = null
    private var lastPhase: TimerPhase? = null
    private var lastPaused = true
    private var closing = false
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            if (!closing) {
                render()
                if (!closing) handler.postDelayed(this, 250)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val existing = TimerSessionStore.current(this)
        val session = if (intent.getBooleanExtra("restore_only", false)) existing
            else TimerSessionStore.startOrRestore(this, mode, intent)
        if (session == null || session.phase == TimerPhase.FINISHED) {
            session?.let { TimerSessionStore.clearFinished(this, it.id) }
            closing = true
            finish()
            return
        }
        if (session.mode != mode) {
            closing = true
            startActivity(TimerSessionStore.makeIntent(this, session))
            finish()
            return
        }
        sessionId = session.id
        setContentView(if (mode == TimerMode.STOPWATCH) R.layout.activity_timer_running else R.layout.activity_countdown_running)
        timer = findViewById(R.id.circular_timer)
        pauseButton = findViewById(R.id.btn_pause_resume)
        finishButton = findViewById(R.id.btn_end)
        loadCustomBackground(findViewById<ImageView>(R.id.iv_background))
        loadMotto(findViewById<TextView>(R.id.tv_motto))
        if (mode == TimerMode.POMODORO) findViewById<TextView>(R.id.tv_motto).visibility = View.GONE
        pauseButton.setOnClickListener {
            TimerSessionStore.togglePause(this)
            render()
            timer.pulse()
        }
        finishButton.setOnClickListener { confirmEnd() }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmEnd()
        })
        render()
        if (!closing) playEnterAnimation(timer, findViewById(R.id.layout_content))
    }

    override fun onResume() {
        super.onResume()
        if (closing || sessionId == null) return
        TimerService.start(this)
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    private fun render() {
        val s = TimerSessionStore.current(this)
        if (s == null || s.id != sessionId) {
            closing = true; finish(); return
        }
        if (s.phase == TimerPhase.FINISHED) {
            closing = true
            Toast.makeText(this, "学习记录已保存", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val elapsed = s.elapsed(now)
        val remaining = s.remaining(now)
        timer.isCountdown = s.mode != TimerMode.STOPWATCH
        timer.timeText = formatMillis(if (timer.isCountdown) remaining else elapsed)
        timer.progress = if (timer.isCountdown) (remaining.toFloat() / s.targetMillis.coerceAtLeast(1)).coerceIn(0f, 1f)
            else (elapsed / 3600000f).coerceIn(0f, 1f)
        val title = when (s.mode) {
            TimerMode.STOPWATCH -> "正计时"
            TimerMode.COUNTDOWN -> "倒计时"
            TimerMode.POMODORO -> if (s.phase == TimerPhase.BREAK) "番茄钟 · 休息" else "番茄钟 · 专注"
        }
        timer.subjectText = "$title · ${s.group} / ${s.subject}"
        timer.statusText = if (s.paused) "已暂停" else if (s.mode == TimerMode.POMODORO) "第 ${s.round} / ${s.rounds} 轮"
            else if (timer.isCountdown) "剩余 ${formatDuration(remaining / 1000)}" else "专注中"
        pauseButton.text = if (s.paused) "继续" else "暂停"
        if (s.phase != lastPhase || s.paused != lastPaused) {
            if (s.mode == TimerMode.POMODORO) timer.arcColors = if (s.phase == TimerPhase.WORK)
                intArrayOf(0xFFD4726A.toInt(), 0xFFC496A8.toInt(), 0xFFA088B8.toInt())
            else intArrayOf(0xFF6DB89A.toInt(), 0xFF6BA8A8.toInt(), 0xFF8B82B8.toInt())
            lastPhase = s.phase
            lastPaused = s.paused
        }
    }

    private fun confirmEnd() {
        if (closing) return
        AlertDialog.Builder(this)
            .setTitle("结束本次学习？")
            .setMessage("可以保存已经完成的专注时间，或直接放弃当前阶段。已保存的番茄钟轮次会保留。")
            .setPositiveButton("保存并结束") { _, _ -> end(true) }
            .setNeutralButton("放弃当前阶段") { _, _ -> end(false) }
            .setNegativeButton("继续学习", null)
            .show()
    }

    private fun end(save: Boolean) {
        if (closing) return
        closing = true
        handler.removeCallbacks(refresh)
        val s = TimerSessionStore.finish(this, save)
        s?.let { TimerSessionStore.clearFinished(this, it.id) }
        stopService(android.content.Intent(this, TimerService::class.java))
        if (save) Toast.makeText(this, "学习记录已保存", Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(refresh)
        val active = TimerSessionStore.current(this)
        if (!closing && !isChangingConfigurations && active?.id == sessionId && active?.paused == false && PureModeStorage.isEnabled(this)) end(true)
    }

    override fun onDestroy() {
        handler.removeCallbacks(refresh)
        super.onDestroy()
    }
}




