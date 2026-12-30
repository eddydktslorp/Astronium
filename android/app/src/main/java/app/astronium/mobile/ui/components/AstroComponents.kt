package app.astronium.mobile.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.Habit
import app.astronium.mobile.core.formatValue
import app.astronium.mobile.core.isComplete
import app.astronium.mobile.core.streakLabel
import app.astronium.mobile.ui.theme.AstroColors
import app.astronium.mobile.ui.theme.AstroType
import app.astronium.mobile.ui.theme.FrauncesFamily
import app.astronium.mobile.ui.theme.ManropeFamily

data class HabitTone(val bg: Color, val fg: Color)

fun habitTone(key: String): HabitTone = when (key) {
    "peach" -> HabitTone(Color(0xFFF7E3D8), Color(0xFFB55F40))
    "sky" -> HabitTone(Color(0xFFDEEDF0), Color(0xFF397B96))
    "sage" -> HabitTone(Color(0xFFE1EBDD), Color(0xFF4D7A65))
    "gold" -> HabitTone(Color(0xFFF5EBCD), Color(0xFF927023))
    "lilac" -> HabitTone(Color(0xFFEAE2F0), Color(0xFF785993))
    "rose" -> HabitTone(Color(0xFFF4E0E4), Color(0xFF9D5668))
    else -> HabitTone(Color(0xFFE1EBDD), Color(0xFF4D7A65))
}

fun habitIcon(key: String): ImageVector = when (key) {
    "book" -> Icons.Rounded.MenuBook
    "drop" -> Icons.Rounded.WaterDrop
    "walk" -> Icons.Rounded.DirectionsWalk
    "moon" -> Icons.Rounded.Bedtime
    "leaf" -> Icons.Rounded.Spa
    "pen" -> Icons.Rounded.Edit
    else -> Icons.Rounded.Spa
}

@Composable
fun AstroCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(26.dp),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier
            .shadow(5.dp, shape, clip = false)
            .clip(shape)
            .border(1.dp, AstroColors.Border, shape),
        shape = shape,
        color = AstroColors.Surface,
        contentColor = AstroColors.Ink,
        content = { Box(Modifier.padding(contentPadding)) { content() } }
    )
}

@Composable
fun HabitIconTile(
    iconKey: String,
    colorKey: String,
    size: Dp = 38.dp,
    radius: Dp = 13.dp,
    iconSize: Dp = 19.dp
) {
    val tone = habitTone(colorKey)
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(tone.bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = habitIcon(iconKey),
            contentDescription = null,
            tint = tone.fg,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun AstroEyebrow(text: String, color: Color = AstroColors.InkMuted, modifier: Modifier = Modifier) {
    Text(text = text.uppercase(), style = AstroType.eyebrow, color = color, modifier = modifier)
}

@Composable
fun AstroSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = AstroType.sectionTitle, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.AccentText),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    diameter: Dp,
    stroke: Dp,
    color: Color,
    trackColor: Color,
    content: @Composable () -> Unit
) {
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = stroke.toPx()
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

@Composable
fun RoundIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    icon: ImageVector,
    showDot: Boolean = false,
    iconSize: Dp = 19.dp
) {
    Box(
        modifier = modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(AstroColors.Surface)
                .border(1.dp, AstroColors.Border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = contentDescription, tint = AstroColors.Ink, modifier = Modifier.size(iconSize))
            if (showDot) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF44A47F))
                        .border(1.dp, AstroColors.Surface, CircleShape)
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(49.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AstroColors.Primary,
            contentColor = AstroColors.OnPrimary,
            disabledContainerColor = AstroColors.SurfaceAlt,
            disabledContentColor = AstroColors.InkMuted
        ),
        contentPadding = PaddingValues(horizontal = 18.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = AstroType.habitName.copy(fontWeight = FontWeight.ExtraBold, fontSize = 13.sp), color = AstroColors.OnPrimary)
    }
}

@Composable
fun AstroActionCircle(
    habit: Habit,
    value: Double?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val complete = habit.isComplete(value)
    val actionDescription = when {
        habit.isNumeric -> "Sumar a ${habit.name}"
        complete -> "Marcar ${habit.name} como no hecho"
        else -> "Marcar ${habit.name} como hecho"
    }
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = actionDescription
                role = Role.Button
            },
        contentAlignment = Alignment.Center
    ) {
        val shape = CircleShape
        val innerModifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(
                when {
                    habit.isNumeric && complete -> AstroColors.Primary
                    !habit.isNumeric && complete -> AstroColors.Primary
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (complete) 0.dp else 1.4.dp,
                color = if (complete) AstroColors.Primary else AstroColors.BorderStrong,
                shape = shape
            )
        Box(innerModifier, contentAlignment = Alignment.Center) {
            when {
                habit.isNumeric -> Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (complete) AstroColors.OnPrimary else AstroColors.Primary,
                    modifier = Modifier.size(16.dp)
                )
                complete -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = AstroColors.OnPrimary,
                    modifier = Modifier.size(16.dp)
                )
                else -> Box(Modifier.size(6.dp))
            }
        }
    }
}

@Composable
fun HabitRow(
    habit: Habit,
    value: Double?,
    streak: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    weeklyDone: Int? = null
) {
    val subtitle = if (habit.weeklyTarget > 0) {
        "${weeklyDone ?: 0} de ${habit.weeklyTarget} días esta semana"
    } else when {
        habit.isNumeric -> {
            val current = value
            val goal = habit.target
            val unit = habit.unit
            when {
                current == null && goal != null && habit.goalDirection == GoalDirection.AT_MOST -> "Sin registro · máx. ${formatValue(goal)} $unit"
                current == null && goal != null -> "Sin registro · meta ${formatValue(goal)} $unit"
                current == null -> "Sin registro"
                goal != null && habit.goalDirection == GoalDirection.AT_MOST -> "${formatValue(current)} · máx. ${formatValue(goal)} $unit"
                goal != null -> "${formatValue(current)} de ${formatValue(goal)} $unit"
                else -> "${formatValue(current)} $unit"
            }
        }
        streak > 0 -> streakLabel(streak)
        else -> "Toca para registrar"
    }
    Row(
        modifier = modifier.fillMaxWidth().height(if (compact) 59.dp else 62.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HabitIconTile(
            iconKey = habit.iconKey,
            colorKey = habit.colorKey,
            size = if (compact) 34.dp else 37.dp,
            iconSize = if (compact) 17.dp else 18.dp
        )
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = habit.name,
                style = if (compact) AstroType.habitName.copy(fontSize = 13.sp) else AstroType.habitName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!habit.isNumeric && streak > 0) {
                    Icon(
                        Icons.Rounded.Star,
                        contentDescription = null,
                        tint = Color(0xFFC18F32),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(subtitle, style = AstroType.habitSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        AstroActionCircle(habit, value, onClick)
    }
}

@Composable
fun AstroDivider(modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(1.dp)
            .background(AstroColors.Border)
    )
}

@Composable
fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) AstroColors.Primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = AstroType.habitSub.copy(fontWeight = FontWeight.Bold, fontSize = 11.5.sp),
            color = if (selected) AstroColors.OnPrimary else AstroColors.InkMuted,
            maxLines = 1
        )
    }
}

@Composable
fun SegmentedPicker(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AstroColors.Surface)
            .border(1.dp, AstroColors.Border, RoundedCornerShape(16.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        labels.forEachIndexed { index, label ->
            SelectableChip(
                label = label,
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun HeroBotanicalArt(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val unit = size.minDimension
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x78F9DC94), Color(0x22F9DC94), Color.Transparent),
                center = Offset(w * 0.74f, h * 0.23f),
                radius = unit * 0.62f
            ),
            radius = unit * 0.62f,
            center = Offset(w * 0.74f, h * 0.23f)
        )
        val stem = Path().apply {
            moveTo(w * 0.79f, h * 1.06f)
            cubicTo(w * 0.75f, h * 0.72f, w * 0.77f, h * 0.44f, w * 0.85f, h * 0.11f)
        }
        drawPath(
            stem,
            color = Color(0x80D7E5CC),
            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
        )

        fun leaf(base: Offset, length: Float, width: Float, angle: Float, color: Color, alpha: Float) {
            rotate(degrees = angle, pivot = base) {
                val path = Path().apply {
                    moveTo(base.x, base.y)
                    cubicTo(
                        base.x + length * 0.22f, base.y - width,
                        base.x + length * 0.76f, base.y - width,
                        base.x + length, base.y
                    )
                    cubicTo(
                        base.x + length * 0.76f, base.y + width,
                        base.x + length * 0.22f, base.y + width,
                        base.x, base.y
                    )
                }
                drawPath(path, color = color.copy(alpha = alpha))
            }
        }

        leaf(Offset(w * 0.77f, h * 0.57f), w * 0.23f, w * 0.085f, -20f, Color(0xFFBBD0A8), 0.40f)
        leaf(Offset(w * 0.77f, h * 0.75f), w * 0.20f, w * 0.08f, 153f, Color(0xFFA9C4A3), 0.28f)
        leaf(Offset(w * 0.80f, h * 0.90f), w * 0.23f, w * 0.075f, -30f, Color(0xFF8DB49A), 0.22f)

        val cx = w * 0.84f
        val cy = h * 0.16f
        val r = w * 0.06f
        val star = Path().apply {
            moveTo(cx, cy - r)
            quadraticBezierTo(cx + r * 0.18f, cy - r * 0.18f, cx + r, cy)
            quadraticBezierTo(cx + r * 0.18f, cy + r * 0.18f, cx, cy + r)
            quadraticBezierTo(cx - r * 0.18f, cy + r * 0.18f, cx - r, cy)
            quadraticBezierTo(cx - r * 0.18f, cy - r * 0.18f, cx, cy - r)
            close()
        }
        drawPath(star, Color(0xFFF6D486))
        drawCircle(Color(0xFFF6D486).copy(alpha = 0.8f), radius = 1.8.dp.toPx(), center = Offset(w * 0.61f, h * 0.31f))
        drawCircle(Color(0xFFF6D486).copy(alpha = 0.5f), radius = 1.1.dp.toPx(), center = Offset(w * 0.92f, h * 0.40f))
        drawCircle(Color(0xFFF6D486).copy(alpha = 0.55f), radius = 1.2.dp.toPx(), center = Offset(w * 0.71f, h * 0.49f))
    }
}

@Composable
fun DiaryLandscape(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFF8DFB9), Color(0xFFE6B48D), Color(0xFF567C6D)),
                start = Offset.Zero,
                end = Offset(w, h)
            )
        )
        drawCircle(Color(0xFFF7D68F), radius = h * 0.19f, center = Offset(w * 0.68f, h * 0.34f))
        val backHill = Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * 0.82f)
            cubicTo(w * 0.25f, h * 0.62f, w * 0.46f, h * 0.78f, w * 0.65f, h * 0.72f)
            cubicTo(w * 0.83f, h * 0.60f, w * 0.94f, h * 0.72f, w, h * 0.69f)
            lineTo(w, h)
            close()
        }
        drawPath(backHill, Color(0x99557C6B))
        val frontHill = Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * 0.90f)
            cubicTo(w * 0.22f, h * 0.70f, w * 0.45f, h * 0.82f, w * 0.63f, h * 0.79f)
            cubicTo(w * 0.82f, h * 0.70f, w * 0.92f, h * 0.64f, w, h * 0.75f)
            lineTo(w, h)
            close()
        }
        drawPath(frontHill, Color(0xE61D5144))
        val strokes = listOf(
            Triple(0.07f, 0.92f, 0.30f),
            Triple(0.10f, 0.61f, 0.71f),
            Triple(0.91f, 0.98f, 0.32f),
            Triple(0.88f, 0.65f, 0.45f)
        )
        strokes.forEach { (x, y, bend) ->
            val stem = Path().apply {
                moveTo(w * x, h * y)
                cubicTo(w * (x + 0.05f), h * (y - 0.22f), w * (x - bend * 0.04f), h * 0.40f, w * (x + 0.03f), h * 0.19f)
            }
            drawPath(stem, Color(0xDDE6E7CF), style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawCircle(Color(0xFFF5D58D).copy(alpha = 0.85f), radius = 1.4.dp.toPx(), center = Offset(w * 0.30f, h * 0.23f))
        drawCircle(Color(0xFFF5D58D).copy(alpha = 0.65f), radius = 1.dp.toPx(), center = Offset(w * 0.54f, h * 0.19f))
    }
}

@Composable
fun LeafSprig(modifier: Modifier = Modifier, color: Color = Color(0xFF7EA78D), glow: Color = Color(0xFFF3C887)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(glow.copy(alpha = 0.55f), radius = w * 0.34f, center = Offset(w * 0.55f, h * 0.55f))
        val stem = Path().apply {
            moveTo(w * 0.10f, h * 0.95f)
            cubicTo(w * 0.35f, h * 0.55f, w * 0.55f, h * 0.35f, w * 0.85f, h * 0.22f)
        }
        drawPath(stem, color = color.copy(alpha = 0.55f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        fun leaf(base: Offset, length: Float, width: Float, angle: Float, alpha: Float) {
            rotate(angle, base) {
                val path = Path().apply {
                    moveTo(base.x, base.y)
                    cubicTo(base.x + length * 0.25f, base.y - width, base.x + length * 0.75f, base.y - width, base.x + length, base.y)
                    cubicTo(base.x + length * 0.75f, base.y + width, base.x + length * 0.25f, base.y + width, base.x, base.y)
                }
                drawPath(path, color.copy(alpha = alpha))
            }
        }
        leaf(Offset(w * 0.43f, h * 0.60f), w * 0.34f, w * 0.12f, -25f, 0.6f)
        leaf(Offset(w * 0.64f, h * 0.38f), w * 0.34f, w * 0.12f, -70f, 0.85f)
        leaf(Offset(w * 0.28f, h * 0.74f), w * 0.25f, w * 0.10f, 155f, 0.45f)
    }
}

@Composable
fun WeekBars(values: List<Double>, labels: List<String>, activeTodayIndex: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.height(47.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        values.forEachIndexed { index, ratio ->
            val isToday = index == activeTodayIndex
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                val color = when {
                    isToday -> AstroColors.Gold
                    ratio >= 0.5 -> AstroColors.Primary
                    else -> Color(0xFFDCE5DC)
                }
                Box(
                    Modifier
                        .width(11.dp)
                        .height((5f + 30f * ratio.coerceIn(0.0, 1.0)).dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(color)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = labels.getOrElse(index) { "" },
                    fontFamily = ManropeFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 7.5.sp,
                    color = if (isToday) AstroColors.AccentText else AstroColors.InkMuted
                )
            }
        }
    }
}

@Composable
fun TrendChart(
    points: List<Double>,
    modifier: Modifier = Modifier,
    lineColor: Color = Color(0xFF90D6BA),
    fillStart: Color = Color(0xFF82CBB0).copy(alpha = 0.36f),
    showEndDot: Boolean = true
) {
    val description = if (points.size < 2) {
        "Gráfica de tendencia sin datos suficientes."
    } else {
        "Gráfica de tendencia de ${points.size} días. Mínimo ${formatValue(points.min())}, " +
            "máximo ${formatValue(points.max())}, último ${formatValue(points.last())}."
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        if (points.size < 2) return@Canvas
        val minV = points.minOrNull()?.toFloat() ?: 0f
        val maxV = points.maxOrNull()?.toFloat() ?: 1f
        val span = maxV - minV
        val pad = 8.dp.toPx()
        fun pointAt(index: Int): Offset {
            val x = pad + (size.width - pad * 2) * index / (points.size - 1).toFloat()
            val normalized = if (span > 0.0001f) ((points[index].toFloat() - minV) / span).coerceIn(0f, 1f) else 0.5f
            val y = size.height - pad - normalized * (size.height - pad * 2)
            return Offset(x, y)
        }
        fun Path.curveThroughPoints() {
            for (i in 1 until points.size) {
                val previous = pointAt(i - 1)
                val current = pointAt(i)
                val middleX = (previous.x + current.x) / 2f
                cubicTo(middleX, previous.y, middleX, current.y, current.x, current.y)
            }
        }
        val line = Path().apply {
            val first = pointAt(0)
            moveTo(first.x, first.y)
            curveThroughPoints()
        }
        val area = Path().apply {
            val first = pointAt(0)
            val last = pointAt(points.lastIndex)
            moveTo(first.x, size.height)
            lineTo(first.x, first.y)
            curveThroughPoints()
            lineTo(last.x, size.height)
            close()
        }
        drawPath(
            area,
            brush = Brush.verticalGradient(listOf(fillStart, Color.Transparent), startY = pad, endY = size.height)
        )
        drawPath(line, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        if (showEndDot) {
            val end = pointAt(points.lastIndex)
            drawCircle(AstroColors.Gold, radius = 3.5.dp.toPx(), center = end)
            drawCircle(AstroColors.HeroMid, radius = 1.7.dp.toPx(), center = end)
        }
    }
}

@Composable
fun Sparkline(points: List<Double>, color: Color, modifier: Modifier = Modifier) {
    val description = if (points.size < 2) {
        "Pequeña gráfica de tendencia sin datos suficientes."
    } else {
        val min = (points.min() * 100).toInt()
        val max = (points.max() * 100).toInt()
        val last = (points.last() * 100).toInt()
        "Gráfica de los últimos ${points.size} días. Mínimo $min%, máximo $max%, último $last%."
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        if (points.size < 2) return@Canvas
        val path = Path()
        points.forEachIndexed { index, value ->
            val x = size.width * index / (points.size - 1).toFloat()
            val y = size.height - (value.coerceIn(0.0, 1.0).toFloat() * (size.height - 2.dp.toPx())) - 1.dp.toPx()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

fun heatColor(level: Int): Color = when (level) {
    1 -> Color(0xFFD9E8DF)
    2 -> Color(0xFFB1D1C1)
    3 -> Color(0xFF7BB09B)
    4 -> Color(0xFF2F7763)
    else -> Color(0xFFEEF2EA)
}

fun entryModeHelper(mode: EntryMode): String = when (mode) {
    EntryMode.CHECK -> "Sí / No · cada día"
    EntryMode.QUANTITY -> "Cantidad · cada día"
    EntryMode.DURATION -> "Duración · cada día"
    EntryMode.SCALE -> "Escala · cada día"
}
