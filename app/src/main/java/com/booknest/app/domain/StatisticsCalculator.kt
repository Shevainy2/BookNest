package com.booknest.app.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class StatsPeriod { DAY, WEEK, MONTH, YEAR, ALL }

data class SessionSlice(val startedAt: Long, val durationSeconds: Long)

data class ActivityDay(val date: LocalDate, val seconds: Long)

data class DailyTotals(
    val totalSeconds: Long,
    val averageSessionSeconds: Long,
    val sessionCount: Int,
    val days: Map<LocalDate, Long>
)

/**
 * Pure statistics logic. A session is attributed to the local calendar day on which it started;
 * only active reading seconds persisted by the reader are included.
 */
class StatisticsCalculator(private val zone: ZoneId = ZoneId.systemDefault()) {

    fun periodStart(period: StatsPeriod, nowMillis: Long = System.currentTimeMillis()): Long? {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val date = when (period) {
            StatsPeriod.DAY -> today
            StatsPeriod.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            StatsPeriod.MONTH -> today.withDayOfMonth(1)
            StatsPeriod.YEAR -> today.withDayOfYear(1)
            StatsPeriod.ALL -> return null
        }
        return date.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun compute(sessions: List<SessionSlice>, period: StatsPeriod, nowMillis: Long = System.currentTimeMillis()): DailyTotals {
        val start = periodStart(period, nowMillis)
        val filtered = if (start == null) sessions else sessions.filter { it.startedAt >= start }
        val days = mutableMapOf<LocalDate, Long>()
        var total = 0L
        for (session in filtered) {
            val d = session.durationSeconds.coerceAtLeast(0)
            if (d == 0L) continue
            total += d
            val day = Instant.ofEpochMilli(session.startedAt).atZone(zone).toLocalDate()
            days[day] = (days[day] ?: 0L) + d
        }
        return DailyTotals(
            totalSeconds = total,
            averageSessionSeconds = if (filtered.isEmpty()) 0 else total / filtered.size,
            sessionCount = filtered.size,
            days = days
        )
    }

    fun finishedCount(finishDates: List<Long?>, period: StatsPeriod, nowMillis: Long = System.currentTimeMillis()): Int {
        val start = periodStart(period, nowMillis)
        return finishDates.filterNotNull().count { start == null || it >= start }
    }

    /**
     * A day counts towards the streak when at least one active reading minute was recorded.
     * Today is optional so an unfinished current day does not reset a streak.
     */
    fun readingStreak(days: Map<LocalDate, Long>, today: LocalDate = LocalDate.now(zone)): Int {
        var cursor = if ((days[today] ?: 0L) >= 60L) today else today.minusDays(1)
        var streak = 0
        while ((days[cursor] ?: 0L) >= 60L) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun monthWeeks(today: LocalDate): List<LocalDate?> {
        val first = today.withDayOfMonth(1)
        val offset = (first.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
        val length = today.lengthOfMonth()
        val cells = MutableList<LocalDate?>(offset) { null }
        for (day in 1..length) cells += LocalDate.of(today.year, today.month, day)
        while (cells.size % 7 != 0) cells += null
        return cells
    }
}
