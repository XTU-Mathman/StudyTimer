package com.example.studytimer

import java.time.LocalDate

data class StudyOverview(
    val todaySeconds: Long,
    val weekSeconds: Long,
    val previousWeekSeconds: Long,
    val streakDays: Int,
    val goalSeconds: Long,
    val dailySeconds: List<Long>
) {
    val goalProgress: Int get() = if (goalSeconds <= 0) 0 else ((todaySeconds.toDouble() / goalSeconds * 100).coerceIn(0.0, 100.0)).toInt()

    companion object {
        fun calculate(totals: Map<String, Long>, today: LocalDate, goalHours: Float): StudyOverview {
            fun at(date: LocalDate) = totals[date.toString()]?.coerceAtLeast(0L) ?: 0L
            val lastSeven = (6 downTo 0).map { at(today.minusDays(it.toLong())) }
            val priorSeven = (13 downTo 7).sumOf { at(today.minusDays(it.toLong())) }
            var cursor = if (at(today) == 0L) today.minusDays(1) else today
            var streak = 0
            while (at(cursor) > 0L) { streak++; cursor = cursor.minusDays(1) }
            return StudyOverview(at(today), lastSeven.sum(), priorSeven, streak, (goalHours.coerceAtLeast(0f) * 3600).toLong(), lastSeven)
        }
    }
}
