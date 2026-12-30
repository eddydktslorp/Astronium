package app.astronium.mobile.core

import java.time.LocalDate

enum class EntryMode {
    CHECK,
    QUANTITY,
    DURATION,
    SCALE
}

enum class GoalDirection {
    AT_LEAST,
    AT_MOST;

    fun wire(): String = if (this == AT_MOST) "at_most" else "at_least"

    companion object {
        fun fromWire(value: String?): GoalDirection =
            if (value == "at_most") AT_MOST else AT_LEAST
    }

    fun label(): String = if (this == AT_MOST) "como máximo" else "al menos"
}

data class Habit(
    val id: Long,
    val uuid: String,
    val name: String,
    val entryMode: EntryMode,
    val unit: String = "",
    val target: Double? = null,
    val step: Double = 1.0,
    val iconKey: String = "leaf",
    val colorKey: String = "sage",
    val position: Int = 0,
    val archived: Boolean = false,
    val paused: Boolean = false,
    val scheduleMask: Int = 0,
    val weeklyTarget: Int = 0,
    val goalDirection: GoalDirection = GoalDirection.AT_LEAST,
    val history: List<HabitChange> = emptyList()
) {
    val isNumeric: Boolean get() = entryMode != EntryMode.CHECK
    fun runsOn(date: LocalDate): Boolean =
        weeklyTarget > 0 ||
            scheduleMask == 0 ||
            (scheduleMask and (1 shl (date.dayOfWeek.value - 1))) != 0
}

data class HabitChange(
    val changedOn: LocalDate,
    val scheduleMask: Int,
    val weeklyTarget: Int = 0,
    val target: Double?,
    val goalDirection: GoalDirection = GoalDirection.AT_LEAST
)

fun scheduleMaskLabel(mask: Int): String {
    val clean = mask and 0x7f
    if (clean == 0 || clean == 0x7f) return "Todos los días"
    val days = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
    return days.filterIndexed { index, _ -> (clean and (1 shl index)) != 0 }.joinToString(", ")
}

data class DiaryEntry(
    val date: LocalDate,
    val body: String,
    val tags: List<String> = emptyList(),
    val photos: List<String> = emptyList()
)

data class AppState(
    val habits: List<Habit> = emptyList(),
    val logs: Map<Long, Map<LocalDate, Double>> = emptyMap(),
    val logNotes: Map<Long, Map<LocalDate, String>> = emptyMap(),
    val logTimes: Map<Long, Map<LocalDate, Int>> = emptyMap(),
    val logTags: Map<Long, Map<LocalDate, List<String>>> = emptyMap(),
    val diary: Map<LocalDate, DiaryEntry> = emptyMap(),
    val today: LocalDate = LocalDate.now()
)

fun EntryMode.label(): String = when (this) {
    EntryMode.CHECK -> "Sí / No"
    EntryMode.QUANTITY -> "Cantidad"
    EntryMode.DURATION -> "Duración"
    EntryMode.SCALE -> "Escala"
}
