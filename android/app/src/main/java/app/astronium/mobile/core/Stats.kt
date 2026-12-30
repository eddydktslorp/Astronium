package app.astronium.mobile.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.max
import kotlin.math.roundToInt

fun Habit.isComplete(value: Double?): Boolean {
    if (value == null) return false
    return when (entryMode) {
        EntryMode.CHECK -> value >= 1.0
        else -> {
            val goal = target
            if (goal != null && goal > 0.0) {
                if (goalDirection == GoalDirection.AT_MOST) value <= goal + 0.000001
                else value >= goal - 0.000001
            } else value > 0.0
        }
    }
}

fun Habit.completionRatio(value: Double?): Double {
    if (value == null) return 0.0
    return when (entryMode) {
        EntryMode.CHECK -> if (value >= 1.0) 1.0 else 0.0
        else -> {
            val goal = target
            if (goal != null && goal > 0.0) {
                if (goalDirection == GoalDirection.AT_MOST) {
                    if (value <= goal) 1.0 else (goal / value).coerceIn(0.0, 1.0)
                } else (value / goal).coerceIn(0.0, 1.0)
            } else if (value > 0.0) 1.0 else 0.0
        }
    }
}

private fun AppState.activeHabits(): List<Habit> = habits.filterNot { it.archived || it.paused }

fun AppState.valueOn(habitId: Long, date: LocalDate): Double? = logs[habitId]?.get(date)

fun AppState.noteOn(habitId: Long, date: LocalDate): String? =
    logNotes[habitId]?.get(date)?.takeIf { it.isNotBlank() }

fun AppState.timeOn(habitId: Long, date: LocalDate): Int? =
    logTimes[habitId]?.get(date)?.takeIf { it in 0 until 24 * 60 }

fun AppState.tagsOn(habitId: Long, date: LocalDate): List<String> =
    logTags[habitId]?.get(date).orEmpty()

fun AppState.weeklyCompletions(habit: Habit, date: LocalDate): Int {
    val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return (0..6).count { offset ->
        val day = monday.plusDays(offset.toLong())
        habit.isComplete(valueOn(habit.id, day))
    }
}

fun AppState.weeklyQuotaMet(habit: Habit, date: LocalDate): Boolean =
    habit.weeklyTarget > 0 && weeklyCompletions(habit, date) >= habit.weeklyTarget

fun AppState.habitProgress(habit: Habit, date: LocalDate): Double {
    if (habit.weeklyTarget > 0) {
        return (weeklyCompletions(habit, date).toDouble() / habit.weeklyTarget).coerceIn(0.0, 1.0)
    }
    return habit.completionRatio(valueOn(habit.id, date))
}

fun AppState.dayRatio(date: LocalDate): Double {
    val active = activeHabits().filter { it.runsOn(date) }
    if (active.isEmpty()) return 0.0
    return active.sumOf { habitProgress(it, date) } / active.size
}

fun AppState.dayRatioSeries(endDate: LocalDate, days: Int): List<Double> {
    if (days <= 0) return emptyList()
    return (days - 1 downTo 0).map { offset -> dayRatio(endDate.minusDays(offset.toLong())) }
}

fun AppState.consistency(days: Int, endDate: LocalDate = today): Double {
    if (days <= 0 || activeHabits().isEmpty()) return 0.0
    var total = 0.0
    var counted = 0
    for (offset in 0 until days) {
        val date = endDate.minusDays(offset.toLong())
        if (activeHabits().any { it.runsOn(date) }) {
            total += dayRatio(date)
            counted += 1
        }
    }
    return if (counted == 0) 0.0 else total / counted
}

fun AppState.previousConsistency(days: Int, endDate: LocalDate = today): Double {
    if (days <= 0 || activeHabits().isEmpty()) return 0.0
    return consistency(days, endDate.minusDays(days.toLong()))
}

fun AppState.completedOn(date: LocalDate): Int =
    activeHabits().filter { it.runsOn(date) }.count { habitProgress(it, date) >= 1.0 - 0.000001 }

fun AppState.currentStreak(habit: Habit, endDate: LocalDate = today): Int {
    if (habit.weeklyTarget > 0) {
        var week = endDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        if (habitProgress(habit, week) < 1.0 - 0.000001) week = week.minusWeeks(1)
        var streak = 0
        repeat(800) {
            if (habitProgress(habit, week) < 1.0 - 0.000001) return streak
            streak += 1
            week = week.minusWeeks(1)
        }
        return streak
    }
    var cursor = endDate
    var guard = 0
    while (!habit.runsOn(cursor) && guard < 4000) {
        cursor = cursor.minusDays(1)
        guard += 1
    }
    if (!habit.isComplete(valueOn(habit.id, cursor))) {
        cursor = cursor.minusDays(1)
    }
    var streak = 0
    guard = 0
    while (guard < 4000) {
        if (!habit.runsOn(cursor)) {
            cursor = cursor.minusDays(1)
            guard += 1
            continue
        }
        if (!habit.isComplete(valueOn(habit.id, cursor))) break
        streak += 1
        cursor = cursor.minusDays(1)
        guard += 1
    }
    return streak
}

fun AppState.bestStreak(habit: Habit): Int {
    val entries = logs[habit.id] ?: return 0
    val first = entries.keys.minOrNull() ?: return 0
    val last = maxOf(today, entries.keys.maxOrNull() ?: today)
    if (habit.weeklyTarget > 0) {
        var week = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val lastWeek = last.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        var best = 0
        var current = 0
        while (!week.isAfter(lastWeek)) {
            if (habitProgress(habit, week) >= 1.0 - 0.000001) {
                current += 1
                best = max(best, current)
            } else {
                current = 0
            }
            week = week.plusWeeks(1)
        }
        return best
    }
    var cursor = first
    var best = 0
    var current = 0
    while (!cursor.isAfter(last)) {
        if (!habit.runsOn(cursor)) {
            cursor = cursor.plusDays(1)
            continue
        }
        if (habit.isComplete(entries[cursor])) {
            current += 1
            best = max(best, current)
        } else {
            current = 0
        }
        cursor = cursor.plusDays(1)
    }
    return best
}

fun AppState.habitCompletionRate(habit: Habit, days: Int, endDate: LocalDate = today): Double {
    if (days <= 0) return 0.0
    var sum = 0.0
    var counted = 0
    for (offset in 0 until days) {
        val date = endDate.minusDays(offset.toLong())
        if (!habit.runsOn(date)) continue
        sum += habitProgress(habit, date)
        counted += 1
    }
    return if (counted == 0) 0.0 else sum / counted
}

fun AppState.habitSeries(habit: Habit, days: Int, endDate: LocalDate = today): List<Double> {
    if (days <= 0) return emptyList()
    return (days - 1 downTo 0).map { offset ->
        habitProgress(habit, endDate.minusDays(offset.toLong()))
    }
}

/** Registered numeric values in the window, as (day index from the start, value). */
fun AppState.habitScatterPoints(habit: Habit, days: Int, endDate: LocalDate = today): List<Pair<Int, Double>> {
    if (days <= 0) return emptyList()
    return (days - 1 downTo 0).mapNotNull { offset ->
        valueOn(habit.id, endDate.minusDays(offset.toLong()))?.let { value ->
            (days - 1 - offset) to value
        }
    }
}

/** Registered records with a local time, grouped into six four-hour bands. */
fun AppState.habitTimeBands(habitId: Long, days: Int, endDate: LocalDate = today): List<Int> {
    val bands = IntArray(6)
    if (days <= 0) return bands.toList()
    for (offset in 0 until days) {
        val minutes = timeOn(habitId, endDate.minusDays(offset.toLong())) ?: continue
        if (minutes < 24 * 60) bands[minutes / 240] += 1
    }
    return bands.toList()
}

/** Average daily completion for each Monday-to-Sunday weekday in the window. */
fun AppState.weekdayConsistency(days: Int, endDate: LocalDate = today): List<Double> {
    val totals = DoubleArray(7)
    val counts = IntArray(7)
    if (days > 0) {
        for (offset in 0 until days) {
            val date = endDate.minusDays(offset.toLong())
            val weekday = date.dayOfWeek.value - 1
            if (activeHabits().none { it.runsOn(date) }) continue
            totals[weekday] += dayRatio(date)
            counts[weekday] += 1
        }
    }
    return List(7) { weekday ->
        if (counts[weekday] > 0) totals[weekday] / counts[weekday] else 0.0
    }
}

/**
 * Dates in the window grouped by completion ratio: 0–24 %, 25–49 %, 50–74 %,
 * 75–99 %, and 100 % or more.
 */
fun AppState.habitRatioHistogram(habit: Habit, days: Int, endDate: LocalDate = today): List<Int> {
    val bins = IntArray(5)
    if (days > 0) {
        for (offset in 0 until days) {
            val date = endDate.minusDays(offset.toLong())
            if (!habit.runsOn(date)) continue
            val ratio = habitProgress(habit, date)
            val index = when {
                ratio < 0.25 -> 0
                ratio < 0.5 -> 1
                ratio < 0.75 -> 2
                ratio < 1.0 -> 3
                else -> 4
            }
            bins[index] += 1
        }
    }
    return bins.toList()
}

fun AppState.activeDays(days: Int, endDate: LocalDate = today, threshold: Double = 0.5): Int {
    return dayRatioSeries(endDate, days).count { it >= threshold }
}

fun AppState.daysWithAnyRecord(days: Int, endDate: LocalDate = today): Int {
    if (days <= 0) return 0
    return (days - 1 downTo 0).count { offset ->
        logs.values.any { it.containsKey(endDate.minusDays(offset.toLong())) }
    }
}

/**
 * Local, deterministic readings of the selected period. No model, network or
 * prediction is involved: every phrase is a rule over the values above.
 */
fun AppState.localInsights(days: Int, endDate: LocalDate = today): List<String> {
    val weekdayNames = listOf(
        "lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"
    )
    val active = activeHabits()
    if (days <= 0 || active.isEmpty() || daysWithAnyRecord(days, endDate) == 0) {
        return listOf(
            "Aún no hay registros en este periodo. Cuando empieces a registrar, aquí verás lecturas de tu ritmo."
        )
    }
    val percent: (Double) -> Int = { value -> (value * 100.0).roundToInt() }
    val insights = mutableListOf<String>()

    // Compare the last seven days with the seven days before them.
    if (daysWithAnyRecord(7, endDate.minusDays(7)) > 0) {
        val delta = ((consistency(7, endDate) - previousConsistency(7, endDate)) * 100.0).roundToInt()
        if (delta >= 5) {
            insights += "En los últimos 7 días mejoraste $delta puntos frente a los 7 anteriores."
        } else if (delta <= -5) {
            insights += "En los últimos 7 días bajaste ${-delta} puntos frente a los 7 anteriores."
        }
    }

    // Average each weekday only over the dates that actually fall in the window.
    val totals = DoubleArray(7)
    val counts = IntArray(7)
    for (offset in 0 until days) {
        val date = endDate.minusDays(offset.toLong())
        val weekday = date.dayOfWeek.value - 1
        if (active.none { it.runsOn(date) }) continue
        totals[weekday] += dayRatio(date)
        counts[weekday] += 1
    }
    val present = (0..6)
        .filter { counts[it] > 0 }
        .map { it to totals[it] / counts[it] }
    if (present.size >= 2) {
        var best = present[0]
        var worst = present[0]
        for (entry in present.drop(1)) {
            if (entry.second > best.second + 0.000001) best = entry
            if (entry.second < worst.second - 0.000001) worst = entry
        }
        if (best.second - worst.second >= 0.05) {
            insights += "Tu día más fuerte es el ${weekdayNames[best.first]}: ${percent(best.second)}%. " +
                "El que más te cuesta, el ${weekdayNames[worst.first]}: ${percent(worst.second)}%."
        }
    }

    // Keep ties deterministic: the first weekday in Monday-to-Sunday order wins.
    var strongest: Pair<Habit, Double>? = null
    for (habit in active) {
        val rate = habitCompletionRate(habit, days, endDate)
        if (strongest == null || rate > strongest.second + 0.000001) {
            strongest = habit to rate
        }
    }
    if (strongest != null && strongest.second > 0.0) {
        insights += "Tu hábito más constante es «${strongest.first.name}»: ${percent(strongest.second)}% en el periodo."
    }
    return insights.take(3)
}

fun AppState.monthEntryCount(date: LocalDate = today): Int =
    diary.keys.count { it.year == date.year && it.month == date.month }

fun AppState.totalTagCount(): Int = diary.values.sumOf { it.tags.size }

/**
 * Five complete Monday-to-Sunday weeks ending in the week that contains [today].
 * Future cells are returned as null so the UI can leave them empty.
 */
fun AppState.heatmapDays(today: LocalDate): List<LocalDate?> {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val start = monday.minusWeeks(4)
    return (0 until 35).map { index ->
        val day = start.plusDays(index.toLong())
        if (day.isAfter(today)) null else day
    }
}

fun heatLevel(ratio: Double): Int = when {
    ratio <= 0.001 -> 0
    ratio < 0.25 -> 1
    ratio < 0.50 -> 2
    ratio < 0.75 -> 3
    else -> 4
}
