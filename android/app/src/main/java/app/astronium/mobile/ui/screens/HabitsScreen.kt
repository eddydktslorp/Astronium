package app.astronium.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.Habit
import app.astronium.mobile.core.bestStreak
import app.astronium.mobile.core.daysLabel
import app.astronium.mobile.core.formatValue
import app.astronium.mobile.core.habitCompletionRate
import app.astronium.mobile.ui.components.AddHabitDialog
import app.astronium.mobile.ui.components.AstroCard
import app.astronium.mobile.ui.components.AstroEyebrow
import app.astronium.mobile.ui.components.HabitIconTile
import app.astronium.mobile.ui.components.HabitActionsDialog
import app.astronium.mobile.ui.components.ReminderDialog
import app.astronium.mobile.data.Reminder
import app.astronium.mobile.ui.components.PrimaryButton
import app.astronium.mobile.ui.components.RoundIconButton
import app.astronium.mobile.ui.components.entryModeHelper
import app.astronium.mobile.ui.theme.AstroColors
import app.astronium.mobile.ui.theme.AstroType
import app.astronium.mobile.ui.theme.FrauncesFamily
import kotlin.math.roundToInt

@Composable
fun HabitsScreen(
    state: AppState,
    onAddHabit: (name: String, mode: EntryMode, unit: String, target: Double?, step: Double, iconKey: String, colorKey: String, scheduleMask: Int, weeklyTarget: Int, goalDirection: GoalDirection) -> Unit,
    onUpdateHabit: (habitId: Long, name: String, mode: EntryMode, unit: String, target: Double?, step: Double, iconKey: String, colorKey: String, scheduleMask: Int, weeklyTarget: Int, goalDirection: GoalDirection) -> Unit,
    onSetHabitArchived: (habitId: Long, archived: Boolean) -> Unit,
    onSetHabitPaused: (habitId: Long, paused: Boolean) -> Unit,
    onMoveHabit: (habitId: Long, delta: Int) -> Unit,
    onDeleteHabit: (habitId: Long) -> Unit,
    reminders: List<Reminder>,
    onAddReminder: (habitId: Long, hour: Int, minute: Int) -> Unit,
    onRemoveReminder: (reminderId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var actionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var reminderHabitId by rememberSaveable { mutableStateOf<Long?>(null) }
    val habits = state.habits.filterNot { it.archived || it.paused }
    val pausedHabits = state.habits.filter { !it.archived && it.paused }
    val archivedHabits = state.habits.filter { it.archived }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 116.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                AstroEyebrow("Tus prácticas")
                Spacer(Modifier.height(5.dp))
                Text("Hábitos", style = AstroType.pageTitle)
            }
            RoundIconButton(
                onClick = { showAdd = true },
                contentDescription = "Añadir hábito",
                icon = Icons.Rounded.Add
            )
        }

        Text(
            "Lo que repites, florece. Elige pocas cosas y hazlas visibles.",
            style = AstroType.habitSub,
            modifier = Modifier.padding(top = 8.dp, bottom = 17.dp)
        )

        if (habits.isEmpty()) {
            AstroCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(21.dp)
            ) {
                Column {
                    Text("Aún no hay hábitos.", style = AstroType.sectionTitle)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "Crea el primero: puede ser un Sí/No o una cantidad, duración o escala.",
                        style = AstroType.habitSub
                    )
                    Spacer(Modifier.height(13.dp))
                    PrimaryButton("Crear mi primer hábito", onClick = { showAdd = true })
                }
            }
        } else {
            habits.forEachIndexed { index, habit ->
                // Cumplimiento del mes calendario en curso, desde el día 1 hasta hoy.
                val rate = state.habitCompletionRate(habit, state.today.dayOfMonth, state.today)
                val percent = (rate * 100).roundToInt()
                val best = state.bestStreak(habit)
                AstroCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (index == habits.lastIndex) 0.dp else 10.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HabitIconTile(habit.iconKey, habit.colorKey, size = 43.dp, radius = 14.dp, iconSize = 20.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    habit.name,
                                    style = AstroType.habitName.copy(fontSize = 15.sp, lineHeight = 21.sp),
                                    maxLines = 2
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    buildString {
                                        append(entryModeHelper(habit.entryMode).substringBefore(" · "))
                                        if (habit.target != null && habit.isNumeric) {
                                            append(if (habit.goalDirection == GoalDirection.AT_MOST) " · máx. " else " · meta ")
                                            append(formatValue(habit.target))
                                            append(" ")
                                            append(habit.unit)
                                        } else if (!habit.isNumeric) {
                                            append(" · cada día")
                                        }
                                    },
                                    style = AstroType.habitSub,
                                    maxLines = 2
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "$percent%",
                                    fontFamily = FrauncesFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 25.sp,
                                    lineHeight = 26.sp,
                                    color = AstroColors.Ink
                                )
                                Text("Este mes", style = AstroType.caption.copy(fontSize = 9.sp))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(AstroColors.SurfaceAlt)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(rate.toFloat().coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(AstroColors.Primary)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when {
                                    habit.isNumeric && habit.target != null -> "Objetivo diario: ${if (habit.goalDirection == GoalDirection.AT_MOST) "máximo" else "al menos"} ${formatValue(habit.target)} ${habit.unit}"
                                    habit.entryMode == EntryMode.SCALE -> "Se registra como escala"
                                    habit.isNumeric -> "Registro libre"
                                    else -> "Se marca una vez al día"
                                },
                                style = AstroType.caption.copy(fontSize = 10.sp),
                                modifier = Modifier.weight(1f)
                            )
                            if (best > 0) {
                                Text(
                                    "Mejor racha: ${daysLabel(best)}",
                                    style = AstroType.caption.copy(fontSize = 10.sp),
                                    color = AstroColors.InkSoft
                                )
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Editar o archivar",
                                style = AstroType.caption.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = AstroColors.Primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                    .clickable { actionId = habit.id }
                                    .padding(vertical = 6.dp)
                            )
                            if (index > 0) {
                                Text(
                                    "Subir",
                                    style = AstroType.caption.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        color = AstroColors.InkSoft
                                    ),
                                    modifier = Modifier
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                        .clickable { onMoveHabit(habit.id, -1) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                            if (index < habits.lastIndex) {
                                Text(
                                    "Bajar",
                                    style = AstroType.caption.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        color = AstroColors.InkSoft
                                    ),
                                    modifier = Modifier
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                        .clickable { onMoveHabit(habit.id, 1) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
            Text(
                "Toca un hábito en Hoy para registrar tu día. Las gráficas se actualizan al instante.",
                style = AstroType.caption.copy(fontSize = 10.5.sp, lineHeight = 15.sp),
                modifier = Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp)
            )
        }
        if (pausedHabits.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("En pausa", style = AstroType.sectionTitle)
            Text(
                "No cuentan para Hoy, Progreso ni recordatorios. Su historial se conserva; reanúdalos cuando quieras.",
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )
            pausedHabits.forEach { habit ->
                AstroCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HabitIconTile(habit.iconKey, habit.colorKey, size = 38.dp, radius = 12.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(11.dp))
                        Text(habit.name, style = AstroType.habitName, modifier = Modifier.weight(1f))
                        Text(
                            "Reanudar",
                            style = AstroType.caption.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = AstroColors.Primary
                            ),
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                .clickable { onSetHabitPaused(habit.id, false) }
                                .padding(vertical = 7.dp, horizontal = 4.dp)
                        )
                    }
                }
            }
        }
        if (archivedHabits.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Archivados", style = AstroType.sectionTitle)
            Text(
                "No cuentan para Hoy ni para Progreso. Puedes restaurarlos o eliminarlos.",
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )
            archivedHabits.forEach { habit ->
                AstroCard(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HabitIconTile(habit.iconKey, habit.colorKey, size = 38.dp, radius = 12.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(11.dp))
                        Text(
                            habit.name,
                            style = AstroType.habitName,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "Restaurar o eliminar",
                            style = AstroType.caption.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = AstroColors.Primary
                            ),
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                .clickable { actionId = habit.id }
                                .padding(vertical = 7.dp, horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddHabitDialog(
            onDismiss = { showAdd = false },
            onCreate = { name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection ->
                onAddHabit(name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection)
                showAdd = false
            }
        )
    }
    val editingHabit = editingId?.let { id -> state.habits.firstOrNull { it.id == id } }
    if (editingHabit != null) {
        AddHabitDialog(
            onDismiss = { editingId = null },
            initialHabit = editingHabit,
            onCreate = { name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection ->
                onUpdateHabit(editingHabit.id, name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection)
                editingId = null
            }
        )
    }
    val actionHabit = actionId?.let { id -> state.habits.firstOrNull { it.id == id } }
    if (actionHabit != null) {
        HabitActionsDialog(
            habit = actionHabit,
            onDismiss = { actionId = null },
            onEdit = { editingId = actionHabit.id },
            onReminders = { reminderHabitId = actionHabit.id },
            onSetArchived = { archived -> onSetHabitArchived(actionHabit.id, archived) },
            onSetPaused = { paused -> onSetHabitPaused(actionHabit.id, paused) },
            onDelete = { onDeleteHabit(actionHabit.id) }
        )
    }
    val reminderHabit = reminderHabitId?.let { id -> state.habits.firstOrNull { it.id == id } }
    if (reminderHabit != null) {
        ReminderDialog(
            habit = reminderHabit,
            reminders = reminders.filter { it.habitId == reminderHabit.id },
            onDismiss = { reminderHabitId = null },
            onAdd = { hour, minute -> onAddReminder(reminderHabit.id, hour, minute) },
            onRemove = onRemoveReminder
        )
    }
}
