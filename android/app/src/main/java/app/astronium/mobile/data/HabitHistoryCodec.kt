package app.astronium.mobile.data

import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.HabitChange
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

private const val MAX_HABIT_HISTORY = 30

fun normalizeHabitHistory(history: List<HabitChange>): List<HabitChange> {
    val sorted = history.sortedBy { it.changedOn }
    val clean = mutableListOf<HabitChange>()
    sorted.forEach { raw ->
        val mask = (raw.scheduleMask and 0x7f).let { if (it == 0x7f) 0 else it }
        val weekly = raw.weeklyTarget.coerceIn(0, 7)
        val target = raw.target?.takeIf { it.isFinite() && it > 0.0 }
        val entry = raw.copy(scheduleMask = mask, weeklyTarget = weekly, target = target)
        if (clean.lastOrNull()?.changedOn == entry.changedOn) clean[clean.lastIndex] = entry
        else clean += entry
    }
    return clean.takeLast(MAX_HABIT_HISTORY)
}

fun appendHabitHistory(
    history: List<HabitChange>,
    day: LocalDate,
    scheduleMask: Int,
    weeklyTarget: Int,
    target: Double?,
    goalDirection: GoalDirection
): List<HabitChange> = normalizeHabitHistory(
    history + HabitChange(day, scheduleMask, weeklyTarget, target, goalDirection)
)

fun habitHistoryToJson(history: List<HabitChange>): JSONArray = JSONArray().apply {
    normalizeHabitHistory(history).forEach { entry ->
        put(JSONObject().apply {
            put("changed_on", entry.changedOn.toString())
            put("schedule_mask", entry.scheduleMask)
            put("weekly_target", entry.weeklyTarget)
            if (entry.target == null) put("target", JSONObject.NULL) else put("target", entry.target)
            put("goal_direction", entry.goalDirection.wire())
        })
    }
}

fun habitHistoryFromJson(array: JSONArray?): List<HabitChange> {
    if (array == null) return emptyList()
    val parsed = (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val day = runCatching { LocalDate.parse(item.optString("changed_on")) }.getOrNull()
            ?: return@mapNotNull null
        val rawTarget = if (item.isNull("target")) null else item.optDouble("target")
        HabitChange(
            changedOn = day,
            scheduleMask = item.optInt("schedule_mask", 0),
            weeklyTarget = item.optInt("weekly_target", 0).coerceIn(0, 7),
            target = rawTarget,
            goalDirection = GoalDirection.fromWire(item.optString("goal_direction"))
        )
    }
    return normalizeHabitHistory(parsed)
}
