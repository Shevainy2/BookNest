package com.booknest.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class StatisticsCalculatorTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val calculator = StatisticsCalculator(zone)

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        LocalDateTime.of(year, month, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun `all period includes every session`() {
        val sessions = listOf(SessionSlice(at(2024, 1, 2), 120), SessionSlice(at(2025, 5, 10), 300))
        val result = calculator.compute(sessions, StatsPeriod.ALL, at(2026, 1, 1))
        assertEquals(420, result.totalSeconds)
        assertEquals(2, result.sessionCount)
        assertEquals(210, result.averageSessionSeconds)
    }

    @Test fun `month counts only sessions from the first day`() {
        val now = at(2026, 3, 15)
        val sessions = listOf(
            SessionSlice(at(2026, 2, 28), 1000),
            SessionSlice(at(2026, 3, 1, 0), 90),
            SessionSlice(at(2026, 3, 15), 30)
        )
        val result = calculator.compute(sessions, StatsPeriod.MONTH, now)
        assertEquals(120, result.totalSeconds)
        assertEquals(2, result.sessionCount)
        assertEquals(60, result.averageSessionSeconds)
        assertEquals(90L, result.days[LocalDate.of(2026, 3, 1)])
    }

    @Test fun `week starts on monday`() {
        val now = at(2026, 3, 19) // Thursday
        val start = calculator.periodStart(StatsPeriod.WEEK, now)
        assertEquals(at(2026, 3, 16, 0), start)
    }

    @Test fun `year and all boundaries`() {
        val now = at(2026, 3, 15)
        assertEquals(at(2026, 1, 1, 0), calculator.periodStart(StatsPeriod.YEAR, now))
        assertNull(calculator.periodStart(StatsPeriod.ALL, now))
    }

    @Test fun `day includes only today`() {
        val now = at(2026, 3, 15)
        val result = calculator.compute(
            listOf(SessionSlice(at(2026, 3, 14), 100), SessionSlice(at(2026, 3, 15, 1), 45)),
            StatsPeriod.DAY, now
        )
        assertEquals(45, result.totalSeconds)
        assertEquals(1, result.sessionCount)
    }

    @Test fun `zero and negative durations are ignored`() {
        val result = calculator.compute(listOf(SessionSlice(at(2026, 3, 15), 0), SessionSlice(at(2026, 3, 15), -20)), StatsPeriod.ALL)
        assertEquals(0, result.totalSeconds)
    }

    @Test fun `streak counts today and preceding active days`() {
        val today = LocalDate.of(2026, 3, 15)
        val days = mapOf(
            today to 600L,
            today.minusDays(1) to 120L,
            today.minusDays(2) to 60L,
            today.minusDays(3) to 30L, // under one minute does not count
            today.minusDays(4) to 500L
        )
        assertEquals(3, calculator.readingStreak(days, today))
    }

    @Test fun `streak survives an inactive current day but not two`() {
        val today = LocalDate.of(2026, 3, 15)
        val days = mapOf(today.minusDays(1) to 300L, today.minusDays(2) to 300L)
        assertEquals(2, calculator.readingStreak(days, today))
        assertEquals(0, calculator.readingStreak(mapOf(today.minusDays(2) to 300L), today))
    }

    @Test fun `finished count respects the selected period`() {
        val now = at(2026, 3, 15)
        val finishes = listOf<Long?>(null, at(2025, 12, 1), at(2026, 3, 2), at(2026, 3, 14))
        assertEquals(2, calculator.finishedCount(finishes, StatsPeriod.MONTH, now))
        assertEquals(1, calculator.finishedCount(finishes, StatsPeriod.DAY, at(2026, 3, 3)))
        assertEquals(3, calculator.finishedCount(finishes, StatsPeriod.ALL, now))
    }

    @Test fun `month grid is padded to full weeks`() {
        val cells = calculator.monthWeeks(LocalDate.of(2026, 3, 15))
        assertEquals(0, cells.size % 7)
        assertEquals(6, cells.indexOf(LocalDate.of(2026, 3, 1))) // Sunday in a Monday-first grid
        assertEquals(31, cells.filterNotNull().size)
    }
}
