package app.astronium.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.astronium.mobile.LogUndo
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.Habit
import app.astronium.mobile.core.completedOn
import app.astronium.mobile.core.currentStreak
import app.astronium.mobile.core.dayRatio
import app.astronium.mobile.core.formatValue
import app.astronium.mobile.core.formatMinutes
import app.astronium.mobile.core.greetingForNow
import app.astronium.mobile.core.noteOn
import app.astronium.mobile.core.tagsOn
import app.astronium.mobile.core.timeOn
import app.astronium.mobile.core.upperSpanishDate
import app.astronium.mobile.core.valueOn
import app.astronium.mobile.core.weekDayLetter
import app.astronium.mobile.core.weekDaysMondayToSunday
import app.astronium.mobile.core.weeklyCompletions
import app.astronium.mobile.ui.components.AstroCard
import app.astronium.mobile.ui.components.AstroDivider
import app.astronium.mobile.ui.components.AstroEyebrow
import app.astronium.mobile.ui.components.AstroSectionHeader
import app.astronium.mobile.ui.components.HabitRow
import app.astronium.mobile.ui.components.HeroBotanicalArt
import app.astronium.mobile.ui.components.LogNoteDialog
import app.astronium.mobile.ui.components.LeafSprig
import app.astronium.mobile.ui.components.PrimaryButton
import app.astronium.mobile.ui.components.ProgressRing
import app.astronium.mobile.ui.components.RoundIconButton
import app.astronium.mobile.ui.components.WeekBars
import app.astronium.mobile.ui.theme.AstroColors
import app.astronium.mobile.ui.theme.AstroType
import app.astronium.mobile.ui.theme.FrauncesFamily
import java.time.LocalDate

@Composable
fun TodayScreen(
    state: AppState,
    lastUndo: LogUndo? = null,
    onUndo: () -> Unit = {},
    onHabitClick: (Habit) -> Unit,
    onOpenHabits: () -> Unit,
    onOpenDiary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSync: () -> Unit,
    onSaveLogDetails: (Habit, LocalDate, String?, Int?, List<String>) -> Unit = { _, _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val active = state.habits.filterNot { it.archived || it.paused }.filter { it.runsOn(state.today) }
    val total = active.size
    val done = state.completedOn(state.today)
    val heroProgress = if (total == 0) 0f else done.toFloat() / total
    val remaining = (total - done).coerceAtLeast(0)
    val hasDiaryToday = state.diary.containsKey(state.today)
    val weekDays = remember(state.today) { weekDaysMondayToSunday(state.today) }
    var noteEditor by remember { mutableStateOf<HabitNoteEditor?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 116.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                AstroEyebrow(state.today.upperSpanishDate())
                Spacer(Modifier.height(5.dp))
                Text(greetingForNow(), style = AstroType.greeting)
            }
            Row(verticalAlignment = Alignment.Top) {
                RoundIconButton(
                    onClick = onOpenSync,
                    contentDescription = "Sincronización con el portátil",
                    icon = Icons.Rounded.Sync
                )
                Spacer(Modifier.width(2.dp))
                RoundIconButton(
                    onClick = onOpenSettings,
                    contentDescription = "Ajustes",
                    icon = Icons.Rounded.Settings
                )
            }
        }

        Box(
            modifier = Modifier
                .padding(top = 13.dp)
                .fillMaxWidth()
                .height(208.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(AstroColors.HeroStart, AstroColors.HeroMid, AstroColors.HeroEnd),
                        start = androidx.compose.ui.geometry.Offset.Zero,
                        end = androidx.compose.ui.geometry.Offset(1000f, 650f)
                    )
                )
        ) {
            HeroBotanicalArt(Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().padding(start = 20.dp, top = 19.dp, end = 20.dp, bottom = 17.dp)) {
                AstroEyebrow("Tu día", color = Color(0xFFF1D18B))
                Spacer(Modifier.height(6.dp))
                Text(
                    text = buildAnnotatedString {
                        append("Un día\n")
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append("a la vez.") }
                    },
                    style = AstroType.heroTitle
                )
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(
                        progress = heroProgress,
                        diameter = 64.dp,
                        stroke = 4.dp,
                        color = Color(0xFFF1D18B),
                        trackColor = AstroColors.HeroCream.copy(alpha = 0.18f)
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "$done",
                                fontFamily = FrauncesFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 23.sp,
                                lineHeight = 24.sp,
                                color = AstroColors.HeroCream
                            )
                            Text(
                                "/$total",
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = AstroColors.HeroCream.copy(alpha = 0.76f),
                                modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            when {
                                total == 0 -> "Empieza hoy"
                                remaining == 0 -> "Día redondo"
                                done == 0 -> "Un primer paso"
                                else -> "Muy buen ritmo"
                            },
                            color = AstroColors.HeroCream,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.4.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            when {
                                total == 0 -> "Crea tu primer hábito."
                                remaining == 0 -> "Todo hecho por hoy."
                                remaining == 1 -> "Te queda 1 hábito por disfrutar."
                                else -> "Te quedan $remaining hábitos por disfrutar."
                            },
                            color = AstroColors.HeroCream.copy(alpha = 0.76f),
                            fontSize = 11.2.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(156.dp),
                            maxLines = 2
                        )
                    }
                }
            }
        }

        lastUndo?.let { undo ->
            AstroCard(
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 15.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        AstroEyebrow("Último cambio")
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${undo.habitName} · " + if (undo.previousValue == null) {
                                "quedó sin registro"
                            } else {
                                "volverá a ${formatValue(undo.previousValue)}"
                            },
                            style = AstroType.habitSub,
                            color = AstroColors.Ink,
                            maxLines = 2
                        )
                    }
                    Text(
                        text = "Deshacer",
                        color = AstroColors.Primary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable(onClick = onUndo).padding(8.dp)
                    )
                }
            }
        }

        AstroSectionHeader(
            title = "Tus hábitos",
            modifier = Modifier.padding(top = 18.dp),
            actionLabel = "Ver todos",
            onAction = onOpenHabits
        )
        Spacer(Modifier.height(8.dp))

        if (active.isEmpty()) {
            AstroCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
                Column {
                    Text("Tu primer hábito cabe aquí.", style = AstroType.sectionTitle)
                    Spacer(Modifier.height(4.dp))
                    Text("Empieza con algo pequeño y fácil de repetir.", style = AstroType.habitSub)
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(text = "Ir a Hábitos", onClick = onOpenHabits)
                }
            }
        } else {
            AstroCard(Modifier.fillMaxWidth()) {
                Column {
                    active.forEachIndexed { index, habit ->
                        if (index > 0) AstroDivider(Modifier.padding(start = 57.dp))
                        HabitRow(
                            habit = habit,
                            value = state.valueOn(habit.id, state.today),
                            streak = state.currentStreak(habit, state.today),
                            weeklyDone = state.weeklyCompletions(habit, state.today),
                            onClick = { onHabitClick(habit) }
                        )
                    }
                }
            }
        }

        val notedHabits = active.filter { state.valueOn(it.id, state.today) != null }
        if (notedHabits.isNotEmpty()) {
            AstroSectionHeader(
                title = "Notas de hoy",
                modifier = Modifier.padding(top = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            AstroCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(horizontal = 15.dp, vertical = 4.dp)) {
                    notedHabits.forEachIndexed { index, habit ->
                        if (index > 0) AstroDivider()
                        val saved = state.noteOn(habit.id, state.today)
                        val time = state.timeOn(habit.id, state.today)
                        val tags = state.tagsOn(habit.id, state.today)
                        val meta = listOfNotNull(
                            time?.let { formatMinutes(it) },
                            tags.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" }
                        ).joinToString(" · ")
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(habit.name, style = AstroType.habitName)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    saved ?: "Sin nota. Añade una línea para recordar este registro.",
                                    style = AstroType.habitSub.copy(fontSize = 12.sp, lineHeight = 17.sp),
                                    color = if (saved == null) AstroColors.InkMuted else AstroColors.InkSoft,
                                    maxLines = 3
                                )
                                if (meta.isNotEmpty()) {
                                    Text(
                                        meta,
                                        color = AstroColors.Primary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 3.dp)
                                    )
                                }
                            }
                            Text(
                                if (saved == null && time == null && tags.isEmpty()) "Añadir" else "Editar",
                                color = AstroColors.Primary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        noteEditor = HabitNoteEditor(
                                            habitId = habit.id,
                                            habitName = habit.name,
                                            note = saved.orEmpty(),
                                            time = time,
                                            tags = tags
                                        )
                                    }
                                    .padding(8.dp)
                            )
                        }
                    }
                }
            }
        }

        val weekLabels = weekDays.map { it.weekDayLetter() }
        val weekValues = weekDays.map { state.dayRatio(it) }
        val activeThisWeek = weekValues.count { it >= 0.5 }
        AstroCard(
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
            shape = RoundedCornerShape(23.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().height(66.dp).padding(start = 17.dp, end = 15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.width(112.dp)) {
                    AstroEyebrow("Tu semana")
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "$activeThisWeek de 7",
                            fontFamily = FrauncesFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 19.sp,
                            lineHeight = 20.sp,
                            color = AstroColors.Ink
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "días activos",
                            fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp,
                            color = AstroColors.InkMuted,
                            modifier = Modifier.padding(bottom = 1.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                WeekBars(
                    values = weekValues,
                    labels = weekLabels,
                    activeTodayIndex = weekDays.indexOf(state.today).coerceAtLeast(0),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Box(
            modifier = Modifier
                .padding(top = 9.dp)
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFE8F0E5), Color(0xFFF7EBDE))))
                .border(1.dp, Color(0x1A3A5D4B), RoundedCornerShape(25.dp))
                .clickable(onClick = onOpenDiary)
        ) {
            Row(
                Modifier.fillMaxSize().padding(start = 17.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    AstroEyebrow("Diario · 2 min", color = AstroColors.AccentText)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (hasDiaryToday) "Tu página de hoy ya está escrita" else "¿Qué quieres recordar de hoy?",
                        fontFamily = FrauncesFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 17.5.sp,
                        lineHeight = 20.sp,
                        letterSpacing = (-0.2).sp,
                        color = AstroColors.Ink,
                        maxLines = 2
                    )
                }
                LeafSprig(Modifier.size(102.dp))
            }
        }
    }
    val editor = noteEditor
    if (editor != null) {
        LogNoteDialog(
            habitName = editor.habitName,
            initialNote = editor.note,
            initialTime = editor.time,
            initialTags = editor.tags,
            onDismiss = { noteEditor = null },
            onSave = { text, minutes, tags ->
                active.firstOrNull { it.id == editor.habitId }?.let { habit ->
                    onSaveLogDetails(habit, state.today, text, minutes, tags)
                }
                noteEditor = null
            }
        )
    }
}

private data class HabitNoteEditor(
    val habitId: Long,
    val habitName: String,
    val note: String,
    val time: Int?,
    val tags: List<String>
)
