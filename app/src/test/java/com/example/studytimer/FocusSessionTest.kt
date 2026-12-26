package com.example.studytimer

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FocusSessionTest {
    private fun session(mode: TimerMode = TimerMode.POMODORO, rounds: Int = 5) = FocusSession(
        "test-session", mode, "数学", "数值分析", 1000L, 60000L,
        60000L, 5000L, 15000L, rounds, 3
    )

    @Test fun stopwatchUsesMonotonicClock() {
        val s = session(TimerMode.STOPWATCH)
        assertEquals(5000L, s.elapsed(6000L))
        assertEquals(0L, s.elapsed(0L))
    }

    @Test fun pauseAndResumeAccumulateWithoutDoubleCounting() {
        val s = session(TimerMode.STOPWATCH).pause(11000L)
        assertEquals(10000L, s.elapsed(45000L))
        assertEquals(10000L, s.pause(50000L).elapsed(60000L))
        val resumed = s.resume(50000L)
        assertEquals(15000L, resumed.elapsed(55000L))
    }

    @Test fun countdownNeverExceedsTarget() {
        val s = session(TimerMode.COUNTDOWN)
        assertEquals(60000L, s.elapsed(999000L))
        assertEquals(0L, s.remaining(999000L))
        assertEquals(TimerPhase.FINISHED, s.nextPhase(61000L).phase)
    }

    @Test fun pomodoroAdvancesThroughBreakAndNextRound() {
        val s = session().nextPhase(61000)
        assertEquals(TimerPhase.BREAK, s.phase)
        assertEquals(5000L, s.targetMillis)
        assertEquals(60000L, s.completedWorkMillis)
        val next = s.nextPhase(66000L)
        assertEquals(TimerPhase.WORK, next.phase)
        assertEquals(2, next.round)
        assertEquals(60000L, next.targetMillis)
        assertNotEquals(session().recordKey(), next.recordKey())
    }

    @Test fun fourthRoundUsesLongBreak() {
        val s = session().copy(round = 4).nextPhase(61000)
        assertEquals(TimerPhase.BREAK, s.phase)
        assertEquals(15000L, s.targetMillis)
    }

    @Test fun finalRoundFinishesWithoutExtraBreak() {
        val s = session(rounds = 1).nextPhase(61000)
        assertEquals(TimerPhase.FINISHED, s.phase)
        assertEquals(60000L, s.completedWorkMillis)
        assertTrue(s.paused)
    }

    @Test fun rebootDoesNotInventElapsedTime() {
        val s = session().checkpoint(12000).recoverAfterReboot(100L, 4)
        assertTrue(s.paused)
        assertEquals(11000L, s.elapsed(30000L))
        assertEquals(4, s.bootCount)
    }

    @Test fun dailyOverviewIncludesZeroDaysAndPreviousWeek() {
        val day = LocalDate.parse("2026-06-08")
        val result = StudyOverview.calculate(mapOf(
            "2026-06-08" to 3600L, "2026-06-07" to 1800L,
            "2026-06-01" to 7200L, "2026-06-06" to 600L
        ), day, 2f)
        assertEquals(3600L, result.todaySeconds)
        assertEquals(6000L, result.weekSeconds)
        assertEquals(7200L, result.previousWeekSeconds)
        assertEquals(3, result.streakDays)
        assertEquals(50, result.goalProgress)
        assertEquals(7, result.dailySeconds.size)
    }

    @Test fun missingTodayRetainsYesterdayStreak() {
        val result = StudyOverview.calculate(mapOf("2026-06-07" to 1200L), LocalDate.parse("2026-06-08"), 0f)
        assertEquals(1, result.streakDays)
        assertEquals(0, result.goalProgress)
    }
}
