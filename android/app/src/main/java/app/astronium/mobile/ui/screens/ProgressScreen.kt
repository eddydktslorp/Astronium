package app.astronium.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.Habit
import app.astronium.mobile.core.activeDays
import app.astronium.mobile.core.bestStreak
import app.astronium.mobile.core.consistency
import app.astronium.mobile.core.currentStreak
import app.astronium.mobile.core.dayRatio
import app.astronium.mobile.core.dayRatioSeries
import app.astronium.mobile.core.daysWithAnyRecord
import app.astronium.mobile.core.daysLabel
import app.astronium.mobile.core.formatValue
import app.astronium.mobile.core.habitCompletionRate
import app.astronium.mobile.core.habitRatioHistogram
import app.astronium.mobile.core.habitScatterPoints
import app.astronium.mobile.core.habitSeries
import app.astronium.mobile.core.habitTimeBands
import app.astronium.mobile.core.heatmapDays
import app.astronium.mobile.core.heatLevel
import app.astronium.mobile.core.localInsights
import app.astronium.mobile.core.previousConsistency
import app.astronium.mobile.core.shortSpanishDate
import app.astronium.mobile.core.streakLabel
import app.astronium.mobile.core.weekdayConsistency
import app.astronium.mobile.ui.components.AstroCard
import app.astronium.mobile.ui.components.AstroDivider
import app.astronium.mobile.ui.components.AstroEyebrow
import app.astronium.mobile.ui.components.AstroSectionHeader
import app.astronium.mobile.ui.components.HabitIconTile
import app.astronium.mobile.ui.components.SegmentedPicker
import app.astronium.mobile.ui.components.SelectableChip
import app.astronium.mobile.ui.components.Sparkline
import app.astronium.mobile.ui.components.TrendChart
import app.astronium.mobile.ui.components.heatColor
import app.astronium.mobile.ui.theme.AstroColors
import app.astronium.mobile.ui.theme.AstroType
import app.astronium.mobile.ui.theme.FrauncesFamily
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ProgressScreen(state: AppState, modifier: Modifier = Modifier) {
    val periods = listOf(7, 30, 90)
    var selectedIndex by rememberSaveable { mutableStateOf(1) }
    val days = periods[selectedIndex]
    val active = state.habits.filterNot { it.archived }
    val consistency = state.consistency(days, state.today)
    val previous = state.previousConsistency(days, state.today)
    val score = (consistency * 100).roundToInt()
    val delta = ((consistency - previous) * 100).roundToInt()
    val deltaUnit = if (abs(delta) == 1) "pt" else "pts"
    val series = state.dayRatioSeries(state.today, days)
    val activeCount = state.activeDays(days, state.today)
    val best = active.maxOfOrNull { state.bestStreak(it) } ?: 0
    val withRecord = state.daysWithAnyRecord(35, state.today)
    val colors = listOf(
        Color(0xFFEAA789),
        Color(0xFF8CB8D3),
        Color(0xFF7EC8AB),
        Color(0xFFC5A8DC),
        Color(0xFFE5C46F),
        Color(0xFFE4A0B4)
    )
    val numericHabits = active.filter { it.entryMode != EntryMode.CHECK }
    var selectedNumericId by rememberSaveable { mutableStateOf(-1L) }
    val selectedNumeric = numericHabits.firstOrNull { it.id == selectedNumericId } ?: numericHabits.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 116.dp)
    ) {
        AstroEyebrow("Tu ritmo")
        Spacer(Modifier.height(5.dp))
        Text("Progreso", style = AstroType.pageTitle)
        Spacer(Modifier.height(10.dp))

        SegmentedPicker(
            labels = periods.map { "$it días" },
            selectedIndex = selectedIndex,
            onSelect = { selectedIndex = it },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(13.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .height(185.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(AstroColors.HeroStart, AstroColors.HeroMid, AstroColors.HeroEnd),
                        start = androidx.compose.ui.geometry.Offset.Zero,
                        end = androidx.compose.ui.geometry.Offset(900f, 600f)
                    )
                )
        ) {
            if (series.isNotEmpty()) {
                TrendChart(
                    points = series,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(158.dp)
                        .height(98.dp)
                        .padding(end = 6.dp, bottom = 5.dp)
                )
            }
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                AstroEyebrow("Constancia", color = Color(0xFFF1D18B))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "$score",
                        fontFamily = FrauncesFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 67.sp,
                        lineHeight = 60.sp,
                        letterSpacing = (-1.8).sp,
                        color = AstroColors.HeroCream
                    )
                    Text(
                        "%",
                        fontFamily = FrauncesFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 29.sp,
                        color = Color(0xFFF1D18B),
                        modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
                    )
                }
                Spacer(Modifier.height(13.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0x267DC8B0))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (previous > 0.0) {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = null,
                            tint = Color(0xFFA8DFCE),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "${abs(delta)} $deltaUnit frente al anterior",
                            color = Color(0xFFA8DFCE),
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    } else {
                        Text(
                            "Aún sin periodo anterior",
                            color = Color(0xFFA8DFCE),
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            StatCard("Días activos", "$activeCount/$days", Modifier.weight(1f))
            StatCard("Mejor racha", daysLabel(best), Modifier.weight(1f))
            StatCard("Hábitos", "${active.size}", Modifier.weight(1f))
        }

        AstroSectionHeader(
            title = "Lecturas locales",
            modifier = Modifier.padding(top = 18.dp)
        )
        Spacer(Modifier.height(8.dp))
        LocalInsightsCard(state, days)

        AstroSectionHeader(
            title = "Patrón semanal",
            modifier = Modifier.padding(top = 18.dp)
        )
        Spacer(Modifier.height(8.dp))
        WeekdayPatternCard(state, days)

        AstroSectionHeader(
            title = "Mapa de constancia",
            modifier = Modifier.padding(top = 18.dp)
        )
        Spacer(Modifier.height(8.dp))
        AstroCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (active.isEmpty()) "Aún no hay datos" else "Cinco semanas de pequeños pasos",
                        style = AstroType.habitName.copy(fontSize = 12.sp),
                        modifier = Modifier.weight(1f)
                    )
                    Text("$withRecord/35 días", style = AstroType.caption.copy(fontSize = 10.sp))
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("L", "M", "M", "J", "V", "S", "D").forEach { label ->
                        Text(
                            label,
                            fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 8.5.sp,
                            color = AstroColors.InkMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                val cells = state.heatmapDays(state.today)
                for (row in 0 until 5) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = if (row == 4) 0.dp else 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        for (col in 0 until 7) {
                            val day = cells.getOrNull(row * 7 + col)
                            val level = if (day == null) 0 else heatLevel(state.dayRatio(day))
                            var cellModifier = Modifier
                                .weight(1f)
                                .height(19.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (day == null) Color.Transparent else heatColor(level))
                            if (day == state.today) {
                                cellModifier = cellModifier.border(1.5.dp, AstroColors.Gold, RoundedCornerShape(6.dp))
                            }
                            if (day != null) {
                                val percent = (state.dayRatio(day) * 100).roundToInt()
                                cellModifier = cellModifier.semantics {
                                    contentDescription = "${day.shortSpanishDate()}: $percent% de cumplimiento"
                                }
                            }
                            Box(cellModifier)
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Menos", style = AstroType.caption.copy(fontSize = 8.5.sp))
                    Row(
                        Modifier.padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        for (level in 0..4) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(heatColor(level))
                            )
                        }
                    }
                    Text("Más", style = AstroType.caption.copy(fontSize = 8.5.sp))
                    Spacer(Modifier.weight(1f))
                    Text("Hoy", style = AstroType.caption.copy(fontSize = 8.5.sp, color = AstroColors.GoldText))
                }
            }
        }

        if (numericHabits.isNotEmpty()) {
            AstroSectionHeader(
                title = "Distribución de tus días",
                modifier = Modifier.padding(top = 18.dp)
            )
            Spacer(Modifier.height(8.dp))
            HabitDistributionSection(
                state = state,
                days = days,
                habits = numericHabits,
                selected = selectedNumeric,
                onSelect = { selectedNumericId = it.id }
            )
        }

        AstroSectionHeader(
            title = "Tus hábitos",
            modifier = Modifier.padding(top = 18.dp)
        )
        Spacer(Modifier.height(8.dp))
        if (active.isEmpty()) {
            AstroCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(19.dp)) {
                Text(
                    "Cuando registres tu primer hábito, aquí aparecerán su tendencia y su constancia.",
                    style = AstroType.habitSub
                )
            }
        } else {
            AstroCard(Modifier.fillMaxWidth()) {
                Column {
                    active.forEachIndexed { index, habit ->
                        if (index > 0) AstroDivider(Modifier.padding(start = 54.dp))
                        ProgressHabitRow(
                            state = state,
                            habit = habit,
                            days = days,
                            sparkColor = colors[index % colors.size]
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalInsightsCard(state: AppState, days: Int) {
    val insights = state.localInsights(days)
    AstroCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            AstroEyebrow("Lo que dicen tus datos")
            insights.forEach { insight ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        "•",
                        color = AstroColors.GoldText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        insight,
                        style = AstroType.body.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                "Frases derivadas de tus registros con reglas locales.",
                style = AstroType.caption.copy(fontSize = 9.5.sp),
                color = AstroColors.InkMuted
            )
        }
    }
}

@Composable
private fun WeekdayPatternCard(state: AppState, days: Int) {
    val values = state.weekdayConsistency(days, state.today)
    val percents = values.map { (it * 100).roundToInt() }
    val bestIndex = values.indices.maxByOrNull { values[it] } ?: 0
    val best = values[bestIndex]
    val abbreviations = listOf("L", "M", "M", "J", "V", "S", "D")
    val names = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

    AstroCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Tu ritmo en cada día de la semana",
                    style = AstroType.habitName.copy(fontSize = 12.sp),
                    modifier = Modifier.weight(1f)
                )
                Text("$days días", style = AstroType.caption.copy(fontSize = 10.sp))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().height(132.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                values.forEachIndexed { index, value ->
                    val isBest = best > 0.0 && index == bestIndex
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "${percents[index]}%",
                            fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 8.sp,
                            color = if (isBest) AstroColors.GoldText else AstroColors.InkMuted,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            if (value > 0.0) {
                                Box(
                                    Modifier
                                        .width(20.dp)
                                        .fillMaxHeight(value.toFloat().coerceIn(0.06f, 1f))
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = 8.dp,
                                                topEnd = 8.dp,
                                                bottomStart = 3.dp,
                                                bottomEnd = 3.dp
                                            )
                                        )
                                        .background(if (isBest) AstroColors.Gold else AstroColors.Primary)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            abbreviations[index],
                            fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 9.sp,
                            color = AstroColors.InkMuted
                        )
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                if (best > 0.0) "Tu día más fuerte: ${names[bestIndex]} · ${percents[bestIndex]}%"
                else "Todavía no hay registros suficientes para comparar tus días.",
                style = AstroType.caption.copy(fontSize = 10.sp),
                color = if (best > 0.0) AstroColors.Ink else AstroColors.InkMuted
            )
        }
    }
}

@Composable
private fun HabitDistributionSection(
    state: AppState,
    days: Int,
    habits: List<Habit>,
    selected: Habit?,
    onSelect: (Habit) -> Unit
) {
    Column {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            habits.forEach { habit ->
                SelectableChip(
                    label = habit.name,
                    selected = habit.id == selected?.id,
                    onClick = { onSelect(habit) }
                )
            }
        }
        if (selected != null) {
            Spacer(Modifier.height(8.dp))
            HabitHistogramCard(state, selected, days)
            Spacer(Modifier.height(10.dp))
            HabitScatterCard(state, selected, days)
            Spacer(Modifier.height(10.dp))
            HabitTimePatternCard(state, selected, days)
        }
    }
}

@Composable
private fun HabitTimePatternCard(state: AppState, habit: Habit, days: Int) {
    val bands = state.habitTimeBands(habit.id, days, state.today)
    val labels = listOf("00–03", "04–07", "08–11", "12–15", "16–19", "20–23")
    val total = bands.sum()
    val maxCount = bands.maxOrNull() ?: 0
    val dominant = bands.indices.maxByOrNull { bands[it] } ?: 0

    AstroCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Patrones por hora",
                    style = AstroType.habitName.copy(fontSize = 12.sp),
                    modifier = Modifier.weight(1f)
                )
                Text("$total con hora", style = AstroType.caption.copy(fontSize = 10.sp))
            }
            Spacer(Modifier.height(9.dp))
            if (total == 0) {
                Text(
                    "Añade la hora a tus registros de ${habit.name} para descubrir en qué momento del día sueles hacerlo.",
                    style = AstroType.caption.copy(fontSize = 10.sp),
                    color = AstroColors.InkMuted
                )
            } else {
                val description = buildString {
                    append("Gráfica de patrones por hora de ${habit.name}. ")
                    labels.indices.forEach { index ->
                        append("${labels[index]} h: ${bands[index]} registros. ")
                    }
                    append("Lo más habitual: de ${labels[dominant]}.")
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .semantics { contentDescription = description },
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    bands.forEachIndexed { index, count ->
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "$count",
                                fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 9.sp,
                                color = AstroColors.InkMuted
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                if (count > 0 && maxCount > 0) {
                                    Box(
                                        Modifier
                                            .width(18.dp)
                                            .fillMaxHeight((count.toFloat() / maxCount).coerceIn(0.05f, 1f))
                                            .clip(
                                                RoundedCornerShape(
                                                    topStart = 7.dp,
                                                    topEnd = 7.dp,
                                                    bottomStart = 3.dp,
                                                    bottomEnd = 3.dp
                                                )
                                            )
                                            .background(if (index == dominant) AstroColors.Gold else AstroColors.Primary)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                labels[index],
                                fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 7.6.sp,
                                color = AstroColors.InkMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    "Lo más habitual: de ${labels[dominant]} · ${bands[dominant]} registros. " +
                        "Solo cuentan los registros con hora.",
                    style = AstroType.caption.copy(fontSize = 10.sp),
                    color = AstroColors.Ink
                )
            }
        }
    }
}

@Composable
private fun HabitScatterCard(state: AppState, habit: Habit, days: Int) {
    val points = state.habitScatterPoints(habit, days, state.today)
    val target = habit.target?.takeIf { it > 0.0 }
    val maxValue = maxOf(target ?: 0.0, points.maxOfOrNull { it.second } ?: 0.0, 1.0) * 1.12

    AstroCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Dispersión de registros",
                    style = AstroType.habitName.copy(fontSize = 12.sp),
                    modifier = Modifier.weight(1f)
                )
                Text("${points.size} registros", style = AstroType.caption.copy(fontSize = 10.sp))
            }
            Spacer(Modifier.height(9.dp))
            if (points.isEmpty()) {
                Text(
                    "Aún no hay valores registrados de ${habit.name} en este periodo.",
                    style = AstroType.caption.copy(fontSize = 10.sp),
                    color = AstroColors.InkMuted
                )
            } else {
                val highest = points.maxOf { it.second }
                val scatterDescription = buildString {
                    append("Gráfica de dispersión con ${points.size} registros. ")
                    append("Valor máximo: ${formatValue(highest)}.")
                    if (target != null) append(" Objetivo: ${formatValue(target)}.")
                }
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .semantics { contentDescription = scatterDescription }
                ) {
                    val left = 7.dp.toPx()
                    val right = size.width - 7.dp.toPx()
                    val top = 7.dp.toPx()
                    val bottom = size.height - 7.dp.toPx()
                    val span = (right - left).coerceAtLeast(1f)
                    val height = (bottom - top).coerceAtLeast(1f)
                    drawLine(
                        color = AstroColors.InkMuted.copy(alpha = 0.28f),
                        start = Offset(left, bottom),
                        end = Offset(right, bottom),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    if (target != null) {
                        val targetY = bottom - (target / maxValue).toFloat() * height
                        drawLine(
                            color = AstroColors.GoldText.copy(alpha = 0.65f),
                            start = Offset(left, targetY),
                            end = Offset(right, targetY),
                            strokeWidth = 1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    points.forEach { (index, value) ->
                        val fx = if (days <= 1) 0.5f else index.toFloat() / (days - 1).toFloat()
                        val x = left + span * fx
                        val y = bottom - (value / maxValue).toFloat() * height
                        drawCircle(
                            color = AstroColors.Primary.copy(alpha = 0.90f),
                            radius = 3.2.dp.toPx(),
                            center = Offset(x, y)
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    "Cada punto es un día con registro. " +
                        if (target != null) "La línea dorada marca el objetivo de ${formatValue(target)}."
                        else "Cuanto más arriba, mayor cantidad.",
                    style = AstroType.caption.copy(fontSize = 10.sp),
                    color = AstroColors.Ink
                )
            }
        }
    }
}

@Composable
private fun HabitHistogramCard(state: AppState, habit: Habit, days: Int) {
    val bins = state.habitRatioHistogram(habit, days, state.today)
    val labels = listOf("0–24%", "25–49%", "50–74%", "75–99%", "100%")
    val total = bins.sum()
    val maxCount = bins.maxOrNull() ?: 0
    val dominant = bins.indices.maxByOrNull { bins[it] } ?: 0

    AstroCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Días por nivel de cumplimiento",
                    style = AstroType.habitName.copy(fontSize = 12.sp),
                    modifier = Modifier.weight(1f)
                )
                Text("$total días", style = AstroType.caption.copy(fontSize = 10.sp))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().height(104.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                bins.forEachIndexed { index, count ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "$count",
                            fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 9.sp,
                            color = AstroColors.InkMuted
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            if (count > 0 && maxCount > 0) {
                                Box(
                                    Modifier
                                        .width(30.dp)
                                        .fillMaxHeight((count.toFloat() / maxCount).coerceIn(0.05f, 1f))
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = 8.dp,
                                                topEnd = 8.dp,
                                                bottomStart = 3.dp,
                                                bottomEnd = 3.dp
                                            )
                                        )
                                        .background(if (index == 4) AstroColors.Gold else AstroColors.Primary)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            labels[index],
                            fontFamily = app.astronium.mobile.ui.theme.ManropeFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.3.sp,
                            color = AstroColors.InkMuted,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                "Lo más habitual: ${labels[dominant]} del objetivo · ${bins[dominant]} días. " +
                    "Cada día del periodo cuenta, también los vacíos.",
                style = AstroType.caption.copy(fontSize = 10.sp),
                color = AstroColors.Ink
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    AstroCard(
        modifier = modifier.height(76.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Column(verticalArrangement = Arrangement.Center) {
            Text(
                label,
                style = AstroType.caption.copy(fontSize = 8.8.sp, lineHeight = 11.sp),
                maxLines = 1
            )
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                fontFamily = FrauncesFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 21.sp,
                lineHeight = 23.sp,
                color = AstroColors.Ink,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ProgressHabitRow(
    state: AppState,
    habit: Habit,
    days: Int,
    sparkColor: Color
) {
    val percent = (state.habitCompletionRate(habit, days, state.today) * 100).roundToInt()
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HabitIconTile(habit.iconKey, habit.colorKey, size = 33.dp, radius = 12.dp, iconSize = 16.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                habit.name,
                style = AstroType.habitName.copy(fontSize = 12.8.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                streakLabel(state.currentStreak(habit, state.today)),
                style = AstroType.habitSub.copy(fontSize = 10.6.sp),
                maxLines = 1
            )
        }
        Sparkline(
            points = state.habitSeries(habit, days, state.today),
            color = sparkColor,
            modifier = Modifier.width(58.dp).height(26.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "$percent%",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 11.8.sp,
            color = AstroColors.InkSoft,
            textAlign = TextAlign.End,
            modifier = Modifier.width(38.dp)
        )
    }
}
