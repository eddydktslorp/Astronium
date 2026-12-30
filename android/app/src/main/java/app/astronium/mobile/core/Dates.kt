package app.astronium.mobile.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val spanish = Locale.forLanguageTag("es-ES")
private val upperDate = DateTimeFormatter.ofPattern("EEEE · d 'de' MMMM", spanish)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", spanish)
private val monthOnly = DateTimeFormatter.ofPattern("MMMM", spanish)
private val weekdayOnly = DateTimeFormatter.ofPattern("EEEE", spanish)

fun LocalDate.upperSpanishDate(): String =
    upperDate.format(this).replaceFirstChar { it.titlecase(spanish) }.uppercase(spanish)

fun LocalDate.shortSpanishDate(): String =
    shortDate.format(this).replace(".", "")

fun LocalDate.spanishMonth(): String =
    monthOnly.format(this).replaceFirstChar { it.titlecase(spanish) }

fun LocalDate.monthWeekdaySpanish(): String =
    "${spanishMonth().uppercase(spanish)} · ${weekdayOnly.format(this).uppercase(spanish)}"

fun LocalDate.weekDayLetter(): String = when (dayOfWeek.value) {
    1 -> "L"
    2 -> "M"
    3 -> "M"
    4 -> "J"
    5 -> "V"
    6 -> "S"
    else -> "D"
}

/** Lunes a domingo de la semana calendario que contiene esta fecha. */
fun weekDaysMondayToSunday(date: LocalDate): List<LocalDate> {
    val monday = date.minusDays((date.dayOfWeek.value - 1).toLong())
    return (0..6).map { monday.plusDays(it.toLong()) }
}

fun greetingForNow(now: LocalTime = LocalTime.now()): String = when (now.hour) {
    in 5..11 -> "Buenos días"
    in 12..18 -> "Buenas tardes"
    else -> "Buenas noches"
}

fun formatValue(value: Double): String {
    return if (value % 1.0 == 0.0) value.toInt().toString() else "%.1f".format(spanish, value)
}

fun daysLabel(days: Int): String = if (days == 1) "1 día" else "$days días"

fun streakLabel(days: Int): String = "${daysLabel(days)} de racha"

fun weeklyTargetLabel(weeklyTarget: Int): String =
    if (weeklyTarget == 1) "1 día por semana" else "$weeklyTarget días por semana"

fun formatMinutes(minutes: Int): String = "%02d:%02d".format(spanish, minutes / 60, minutes % 60)

/** Convierte "calma, noche" en etiquetas normalizadas, sin duplicados. */
fun splitLogTags(input: String): List<String> =
    input.split(',', ' ', '\n', '\t', '|')
        .map { it.trim().trimStart('#').lowercase().replace("|", "") }
        .filter { it.isNotEmpty() }
        .map { it.take(24) }
        .sorted()
        .distinct()
        .take(5)

fun logTagsLabel(tags: List<String>): String = tags.joinToString(" ") { "#$it" }
