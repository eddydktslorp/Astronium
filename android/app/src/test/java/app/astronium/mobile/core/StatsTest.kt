package app.astronium.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class StatsTest {
    private val today = LocalDate.of(2026, 12, 30)
    private val walk = Habit(
        id = 1,
        uuid = "00000000-0000-4000-8000-000000000001",
        name = "Caminar",
        entryMode = EntryMode.CHECK,
        iconKey = "walk",
        colorKey = "sage"
    )
    private val water = Habit(
        id = 2,
        uuid = "00000000-0000-4000-8000-000000000002",
        name = "Beber agua",
        entryMode = EntryMode.QUANTITY,
        unit = "vasos",
        target = 8.0,
        step = 1.0,
        iconKey = "drop",
        colorKey = "sky",
        position = 1
    )

    private fun state(
        logs: Map<Long, Map<LocalDate, Double>>,
        habits: List<Habit> = listOf(walk, water)
    ) = AppState(habits = habits, logs = logs, diary = emptyMap(), today = today)

    @Test
    fun checkAndNumericCompletionRulesAreDifferent() {
        assertTrue(walk.isComplete(1.0))
        assertFalse(walk.isComplete(0.0))
        assertTrue(water.isComplete(8.0))
        assertTrue(water.isComplete(9.0))
        assertFalse(water.isComplete(7.9))
        assertEquals(0.5, water.completionRatio(4.0), 0.0001)
        assertEquals(1.0, water.completionRatio(12.0), 0.0001)
        val limit = water.copy(goalDirection = GoalDirection.AT_MOST)
        assertTrue(limit.isComplete(7.9))
        assertTrue(limit.isComplete(8.0))
        assertFalse(limit.isComplete(8.1))
        assertEquals(1.0, limit.completionRatio(4.0), 0.0001)
        assertEquals(0.8, limit.completionRatio(10.0), 0.0001)
    }

    @Test
    fun dailyRatioAveragesCheckAndNumericRatios() {
        val s = state(
            mapOf(
                1L to mapOf(today to 1.0),
                2L to mapOf(today to 4.0)
            )
        )
        assertEquals(0.75, s.dayRatio(today), 0.0001)
        assertEquals(1, s.completedOn(today))
    }

    @Test
    fun consistencyCountsMissingDaysAsZeroAndUsesWholeWindow() {
        val s = state(
            mapOf(
                1L to mapOf(today to 1.0, today.minusDays(1) to 1.0),
                2L to mapOf(today to 8.0, today.minusDays(1) to 8.0)
            )
        )
        assertEquals(1.0, s.consistency(2), 0.0001)
        assertEquals(2.0 / 3.0, s.consistency(3), 0.0001)
    }

    @Test
    fun weekdayPatternAveragesOnlyMatchingDays() {
        val s = state(
            mapOf(
                1L to mapOf(today to 1.0, today.minusDays(1) to 1.0),
                2L to mapOf(today to 8.0)
            )
        )
        val pattern = s.weekdayConsistency(7)
        // 2026-12-30 is Wednesday (index 2), yesterday is Tuesday (index 1).
        assertEquals(1.0, pattern[2], 0.0001)
        assertEquals(0.5, pattern[1], 0.0001)
        assertEquals("M", today.weekDayLetter())
        assertEquals("M", today.minusDays(1).weekDayLetter())
        assertEquals("L", today.minusDays(2).weekDayLetter())
        assertEquals(listOf("L", "M", "M", "J", "V", "S", "D"), weekDaysMondayToSunday(today).map { it.weekDayLetter() })
        listOf(0, 3, 4, 5, 6).forEach { index -> assertEquals(0.0, pattern[index], 0.0001) }
        assertEquals(List(7) { 0.0 }, s.weekdayConsistency(0))
    }

    @Test
    fun ratioHistogramBinsRoundDownAndCountMissingDays() {
        val s = state(
            mapOf(
                2L to mapOf(
                    today to 8.0,
                    today.minusDays(1) to 4.0,
                    today.minusDays(2) to 2.0,
                    today.minusDays(3) to 0.0
                )
            )
        )
        assertEquals(listOf(2, 1, 1, 0, 1), s.habitRatioHistogram(water, 5))
        assertEquals(List(5) { 0 }, s.habitRatioHistogram(water, 0))
        assertEquals(listOf(1 to 0.0, 2 to 2.0, 3 to 4.0, 4 to 8.0), s.habitScatterPoints(water, 5))
        assertEquals(emptyList<Pair<Int, Double>>(), s.habitScatterPoints(water, 0))
        val timed = s.copy(
            logTimes = mapOf(
                2L to mapOf(
                    today to 1290,
                    today.minusDays(1) to 60,
                    today.minusDays(2) to 480,
                    today.minusDays(3) to 1440,
                    today.minusDays(4) to 1100,
                    today.minusDays(5) to 1290
                )
            )
        )
        assertEquals(listOf(1, 0, 1, 0, 1, 1), timed.habitTimeBands(2L, 5))
        assertEquals(List(6) { 0 }, timed.habitTimeBands(2L, 0))
    }

    @Test
    fun currentStreakStillCountsYesterdayWhenTodayIsOpen() {
        val s = state(
            mapOf(
                1L to mapOf(today.minusDays(1) to 1.0, today.minusDays(2) to 1.0)
            )
        )
        assertEquals(2, s.currentStreak(walk))
    }

    @Test
    fun bestStreakFindsLongestRun() {
        val s = state(
            mapOf(
                1L to mapOf(
                    today.minusDays(10) to 1.0,
                    today.minusDays(9) to 1.0,
                    today.minusDays(8) to 1.0,
                    today.minusDays(7) to 1.0,
                    today.minusDays(5) to 1.0,
                    today.minusDays(4) to 1.0,
                    today to 1.0
                )
            )
        )
        assertEquals(4, s.bestStreak(walk))
        assertEquals(1, s.currentStreak(walk))

        val weekdays = walk.copy(scheduleMask = 0b0010101)
        val monday = LocalDate.of(2026, 12, 28)
        val scheduled = state(
            mapOf(1L to mapOf(monday to 1.0, monday.plusDays(2) to 1.0)),
            listOf(weekdays)
        )
        assertEquals(2, scheduled.bestStreak(weekdays))
        assertEquals(2, scheduled.currentStreak(weekdays, monday.plusDays(2)))
        assertTrue(weekdays.runsOn(monday))
        assertFalse(weekdays.runsOn(monday.plusDays(1)))

        val weekly = walk.copy(weeklyTarget = 2)
        val weeklyLogs = mapOf(
            1L to mapOf(
                monday.minusDays(13) to 1.0,
                monday.minusDays(11) to 1.0,
                monday.minusDays(6) to 1.0,
                monday.minusDays(5) to 1.0,
                monday to 1.0,
                monday.plusDays(1) to 1.0
            )
        )
        val weeklyState = state(weeklyLogs, listOf(weekly))
        assertEquals(2, weeklyState.weeklyCompletions(weekly, monday))
        assertEquals(3, weeklyState.bestStreak(weekly))
        assertEquals(3, weeklyState.currentStreak(weekly, monday.plusDays(1)))
        assertEquals(1.0, weeklyState.habitProgress(weekly, monday), 0.0001)
        assertTrue(weeklyState.weeklyQuotaMet(weekly, monday))
        assertFalse(weeklyState.weeklyQuotaMet(weekly.copy(weeklyTarget = 3), monday))
    }

    @Test
    fun heatmapIsFiveMondayBasedWeeksEndingThisWeek() {
        val cells = state(emptyMap()).heatmapDays(today)
        assertEquals(35, cells.size)
        assertEquals(DayOfWeek.MONDAY, cells.first()?.dayOfWeek)
        assertEquals(today, cells[30])
        assertNull(cells[31])
        assertNull(cells.last())
    }

    @Test
    fun activeDaysUsesThresholdNotAnyTinyRecord() {
        val s = state(mapOf(2L to mapOf(today to 3.0)))
        assertEquals(0, s.activeDays(7))
        val better = state(mapOf(1L to mapOf(today to 1.0), 2L to mapOf(today to 8.0)))
        assertEquals(1, better.activeDays(7))
    }

    @Test
    fun localInsightsReportWeekdayGapAndStrongestHabit() {
        // Water's target is 8: these produce ratios of 1, 1, 1, 0, 1, 0.8
        // and 0.8 for the seven days ending today (Wednesday).
        val values = listOf(8.0, 8.0, 8.0, 0.0, 8.0, 6.4, 6.4)
        val logs = values.mapIndexed { offset, value ->
            today.minusDays(offset.toLong()) to value
        }.toMap()
        val s = state(mapOf(2L to logs), habits = listOf(water))
        assertEquals(
            listOf(
                "Tu día más fuerte es el lunes: 100%. El que más te cuesta, el domingo: 0%.",
                "Tu hábito más constante es «Beber agua»: 80% en el periodo."
            ),
            s.localInsights(7)
        )
    }

    @Test
    fun localInsightsCompareLastWeekWithThePreviousOne() {
        val logs = (0 until 14).associate { offset ->
            today.minusDays(offset.toLong()) to if (offset < 7) 8.0 else 4.0
        }
        val s = state(mapOf(2L to logs), habits = listOf(water))
        val insights = s.localInsights(7)
        assertEquals(
            "En los últimos 7 días mejoraste 50 puntos frente a los 7 anteriores.",
            insights[0]
        )
        assertTrue(insights.any { it == "Tu hábito más constante es «Beber agua»: 100% en el periodo." })
        assertFalse(insights.any { it.contains("día más fuerte") })
    }

    @Test
    fun localInsightsHaveAKindEmptyState() {
        val s = state(emptyMap())
        val insights = s.localInsights(7)
        assertEquals(1, insights.size)
        assertTrue(insights[0].startsWith("Aún no hay registros en este periodo."))
        assertEquals(1, s.localInsights(0).size)
    }
}
