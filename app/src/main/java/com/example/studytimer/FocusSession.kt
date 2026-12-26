package com.example.studytimer

enum class TimerMode { STOPWATCH, COUNTDOWN, POMODORO }
enum class TimerPhase { WORK, BREAK, FINISHED }

/** Pure, deterministic timer state; monotonic time is supplied by its owner. */
data class FocusSession(
    val id: String,
    val mode: TimerMode,
    val group: String,
    val subject: String,
    val startedAt: Long,
    val targetMillis: Long,
    val workMillis: Long,
    val shortBreakMillis: Long,
    val longBreakMillis: Long,
    val rounds: Int,
    val bootCount: Int,
    val round: Int = 1,
    val phase: TimerPhase = TimerPhase.WORK,
    val accumulatedMillis: Long = 0,
    val runningSince: Long = startedAt,
    val paused: Boolean = false,
    val completedWorkMillis: Long = 0,
    val checkpointMillis: Long = 0
) {
    fun elapsed(now: Long): Long {
        val delta = if (paused || phase == TimerPhase.FINISHED) 0 else (now - runningSince).coerceAtLeast(0)
        val total = accumulatedMillis + delta
        return if (mode == TimerMode.STOPWATCH) total else total.coerceAtMost(targetMillis)
    }

    fun remaining(now: Long): Long = (targetMillis - elapsed(now)).coerceAtLeast(0)
    fun pause(now: Long): FocusSession = if (paused) this else copy(accumulatedMillis = elapsed(now), paused = true, checkpointMillis = elapsed(now))
    fun resume(now: Long): FocusSession = if (!paused || phase == TimerPhase.FINISHED) this else copy(runningSince = now, paused = false)
    fun recoverAfterReboot(now: Long, currentBoot: Int): FocusSession =
        copy(bootCount = currentBoot, accumulatedMillis = checkpointMillis, runningSince = now, paused = true)
    fun checkpoint(now: Long): FocusSession = copy(checkpointMillis = elapsed(now))

    fun nextPhase(now: Long): FocusSession {
        if (mode != TimerMode.POMODORO || phase == TimerPhase.FINISHED) return finished(now)
        return when (phase) {
            TimerPhase.WORK -> {
                val total = completedWorkMillis + targetMillis
                if (round >= rounds) finished(now).copy(completedWorkMillis = total)
                else copy(
                    phase = TimerPhase.BREAK,
                    targetMillis = if (round % 4 == 0) longBreakMillis else shortBreakMillis,
                    completedWorkMillis = total,
                    accumulatedMillis = 0,
                    checkpointMillis = 0,
                    runningSince = now
                )
            }
            TimerPhase.BREAK -> copy(
                phase = TimerPhase.WORK, round = round + 1, targetMillis = workMillis,
                accumulatedMillis = 0, checkpointMillis = 0, runningSince = now
            )
            TimerPhase.FINISHED -> this
        }
    }
    fun finished(now: Long): FocusSession = copy(
        accumulatedMillis = elapsed(now), checkpointMillis = elapsed(now),
        phase = TimerPhase.FINISHED, paused = true
    )
    fun recordKey(): String = "$id:$round"
}
