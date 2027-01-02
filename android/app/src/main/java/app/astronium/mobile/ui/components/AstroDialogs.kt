package app.astronium.mobile.ui.components

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import app.astronium.mobile.R
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.Habit
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.formatValue
import app.astronium.mobile.core.formatMinutes
import app.astronium.mobile.core.logTagsLabel
import app.astronium.mobile.core.scheduleMaskLabel
import app.astronium.mobile.core.splitLogTags
import app.astronium.mobile.core.weeklyTargetLabel
import app.astronium.mobile.core.upperSpanishDate
import app.astronium.mobile.BuildConfig
import app.astronium.mobile.UpdateUiState
import app.astronium.mobile.SyncUiState
import app.astronium.mobile.AppController
import app.astronium.mobile.data.BackupCodec
import app.astronium.mobile.data.BackupCrypto
import app.astronium.mobile.data.Reminder
import app.astronium.mobile.data.SyncApi
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import app.astronium.mobile.ui.theme.AstroColors
import app.astronium.mobile.ui.theme.AstroType
import app.astronium.mobile.ui.theme.AstroThemeChoice
import app.astronium.mobile.ui.theme.FrauncesFamily
import app.astronium.mobile.ui.settings.SUPPORT_AUTHOR_URL
import app.astronium.mobile.ui.settings.SUPPORT_AUTHOR_LABEL
import app.astronium.mobile.ui.settings.SUPPORT_KO_FI_URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AstroTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    minHeight: Dp = 48.dp,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        textStyle = AstroType.body.copy(color = AstroColors.Ink, lineHeight = 20.sp),
        cursorBrush = SolidColor(AstroColors.Primary),
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Color(0xFFF8F4EB))
                    .border(1.dp, AstroColors.Border, RoundedCornerShape(15.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, style = AstroType.body.copy(color = AstroColors.InkMuted))
                }
                innerTextField()
            }
        }
    )
}

@Composable
private fun AstroDialog(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier.fillMaxSize().imePadding().padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)),
                shape = RoundedCornerShape(28.dp),
                color = AstroColors.Surface,
                shadowElevation = 18.dp,
                content = content
            )
        }
    }
}

@Composable
private fun DialogHeader(title: String, onDismiss: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = AstroType.pageTitle.copy(fontSize = 27.sp, lineHeight = 30.sp),
            modifier = Modifier.weight(1f)
        )
        RoundIconButton(onClick = onDismiss, contentDescription = "Cerrar", icon = Icons.Rounded.Close)
    }
}

@Composable
private fun DialogCancel(onClick: () -> Unit) {
    Text(
        text = "Cancelar",
        style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.InkMuted),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 13.dp)
    )
}

private val HABIT_ICON_KEYS = listOf("book", "drop", "walk", "moon", "leaf", "pen")
private val HABIT_COLOR_KEYS = listOf("peach", "sky", "sage", "gold", "lilac", "rose")
private val HABIT_COLOR_LABELS = listOf("Melocotón", "Cielo", "Salvia", "Oro", "Lila", "Rosa")

private fun defaultHabitIconKey(mode: EntryMode): String = when (mode) {
    EntryMode.CHECK -> "leaf"
    EntryMode.QUANTITY -> "drop"
    EntryMode.DURATION -> "book"
    EntryMode.SCALE -> "moon"
}

private fun defaultHabitColorKey(mode: EntryMode): String = when (mode) {
    EntryMode.CHECK -> "sage"
    EntryMode.QUANTITY -> "sky"
    EntryMode.DURATION -> "peach"
    EntryMode.SCALE -> "lilac"
}

@Composable
fun AddHabitDialog(
    onDismiss: () -> Unit,
    initialHabit: Habit? = null,
    onCreate: (name: String, mode: EntryMode, unit: String, target: Double?, step: Double, iconKey: String, colorKey: String, scheduleMask: Int, weeklyTarget: Int, goalDirection: GoalDirection) -> Unit
) {
    val editing = initialHabit != null
    var name by rememberSaveable(initialHabit?.id) { mutableStateOf(initialHabit?.name ?: "") }
    var modeName by rememberSaveable(initialHabit?.id) {
        mutableStateOf((initialHabit?.entryMode ?: EntryMode.CHECK).name)
    }
    var unit by rememberSaveable(initialHabit?.id) { mutableStateOf(initialHabit?.unit ?: "") }
    var target by rememberSaveable(initialHabit?.id) {
        mutableStateOf(initialHabit?.target?.let { formatValue(it) } ?: "")
    }
    var iconKey by rememberSaveable(initialHabit?.id) {
        mutableStateOf(initialHabit?.iconKey ?: defaultHabitIconKey(EntryMode.CHECK))
    }
    var colorKey by rememberSaveable(initialHabit?.id) {
        mutableStateOf(initialHabit?.colorKey ?: defaultHabitColorKey(EntryMode.CHECK))
    }
    var scheduleMask by rememberSaveable(initialHabit?.id) {
        mutableStateOf(initialHabit?.scheduleMask?.takeIf { it != 0 } ?: 0x7f)
    }
    var weeklyTarget by rememberSaveable(initialHabit?.id) {
        mutableStateOf(initialHabit?.weeklyTarget ?: 0)
    }
    var directionName by rememberSaveable(initialHabit?.id) {
        mutableStateOf((initialHabit?.goalDirection ?: GoalDirection.AT_LEAST).name)
    }
    var iconTouched by rememberSaveable(initialHabit?.id) { mutableStateOf(initialHabit != null) }
    var colorTouched by rememberSaveable(initialHabit?.id) { mutableStateOf(initialHabit != null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val mode = EntryMode.valueOf(modeName)

    fun chooseMode(next: EntryMode) {
        if (!iconTouched) iconKey = defaultHabitIconKey(next)
        if (!colorTouched) colorKey = defaultHabitColorKey(next)
        modeName = next.name
        error = null
        if (next != EntryMode.CHECK && unit.isBlank()) {
            unit = when (next) {
                EntryMode.QUANTITY -> "veces"
                EntryMode.DURATION -> "min"
                EntryMode.SCALE -> "nivel"
                else -> ""
            }
        }
        if (next == EntryMode.CHECK) {
            unit = ""
            target = ""
            directionName = GoalDirection.AT_LEAST.name
        }
    }

    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 21.dp, vertical = 17.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DialogHeader(if (editing) "Editar hábito" else "Nuevo hábito", onDismiss)
            Text(
                if (editing) "Ajusta su nombre, su tipo o su objetivo. El historial se conserva." else "Elige algo pequeño, concreto y fácil de repetir.",
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 5.dp, bottom = 16.dp)
            )
            AstroTextField(
                value = name,
                onValueChange = { name = it; error = null },
                placeholder = "Nombre del hábito",
                singleLine = true
            )

            Text(
                "Tipo",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 16.dp, bottom = 7.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectableChip("Sí / No", selected = mode == EntryMode.CHECK, onClick = { chooseMode(EntryMode.CHECK) })
                SelectableChip("Numérico", selected = mode != EntryMode.CHECK, onClick = {
                    if (mode == EntryMode.CHECK) chooseMode(EntryMode.QUANTITY)
                })
            }

            if (mode != EntryMode.CHECK) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    SelectableChip("Cantidad", selected = mode == EntryMode.QUANTITY, onClick = { chooseMode(EntryMode.QUANTITY) }, modifier = Modifier.weight(1f))
                    SelectableChip("Duración", selected = mode == EntryMode.DURATION, onClick = { chooseMode(EntryMode.DURATION) }, modifier = Modifier.weight(1f))
                    SelectableChip("Escala", selected = mode == EntryMode.SCALE, onClick = { chooseMode(EntryMode.SCALE) }, modifier = Modifier.weight(1f))
                }
                Text(
                    "Dirección del objetivo",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 13.dp, bottom = 6.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChip(
                        "Al menos",
                        selected = directionName == GoalDirection.AT_LEAST.name,
                        onClick = { directionName = GoalDirection.AT_LEAST.name }
                    )
                    SelectableChip(
                        "Como máximo",
                        selected = directionName == GoalDirection.AT_MOST.name,
                        onClick = { directionName = GoalDirection.AT_MOST.name }
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Unidad", style = AstroType.eyebrow.copy(color = AstroColors.InkMuted))
                        Spacer(Modifier.height(6.dp))
                        AstroTextField(unit, { unit = it; error = null }, "vasos, min…", singleLine = true)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Meta (opcional)", style = AstroType.eyebrow.copy(color = AstroColors.InkMuted))
                        Spacer(Modifier.height(6.dp))
                        AstroTextField(target, { target = it; error = null }, "8", singleLine = true, keyboardType = KeyboardType.Decimal)
                    }
                }
            }

            Text(
                "Icono y color",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 15.dp, bottom = 6.dp)
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HABIT_ICON_KEYS.forEach { key ->
                    val selected = iconKey == key
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(15.dp))
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) AstroColors.Primary else Color.Transparent,
                                shape = RoundedCornerShape(15.dp)
                            )
                            .semantics { contentDescription = "Icono $key" }
                            .clickable {
                                iconKey = key
                                iconTouched = true
                            }
                            .padding(3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        HabitIconTile(
                            iconKey = key,
                            colorKey = colorKey,
                            size = 40.dp,
                            radius = 12.dp,
                            iconSize = 19.dp
                        )
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HABIT_COLOR_KEYS.forEachIndexed { index, key ->
                    val selected = colorKey == key
                    val tone = habitTone(key)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(tone.bg)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) tone.fg else AstroColors.Border,
                                shape = RoundedCornerShape(11.dp)
                            )
                            .semantics { contentDescription = "Color ${HABIT_COLOR_LABELS[index]}" }
                            .clickable {
                                colorKey = key
                                colorTouched = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = tone.fg,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(tone.fg)
                            )
                        }
                    }
                }
            }
            Text(
                "El icono y el tono te ayudan a reconocerlo de un vistazo.",
                style = AstroType.caption.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(
                "Frecuencia",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 15.dp, bottom = 6.dp)
            )
            val frequencyLabels = listOf("Fijo", "1", "2", "3", "4", "5", "6", "7")
            frequencyLabels.chunked(4).forEachIndexed { rowIndex, labels ->
                Row(
                    Modifier.fillMaxWidth().padding(top = if (rowIndex == 0) 0.dp else 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    labels.forEach { label ->
                        val value = label.toIntOrNull() ?: 0
                        SelectableChip(
                            label = label,
                            selected = weeklyTarget == value,
                            onClick = { weeklyTarget = value },
                            modifier = Modifier.weight(1f).semantics {
                                contentDescription = if (value == 0) "Días fijos" else "$value días por semana"
                            }
                        )
                    }
                }
            }
            if (weeklyTarget == 0) {
                Text(
                    "Días de la semana",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val dayLabels = listOf("L", "M", "M", "J", "V", "S", "D")
                    val dayNames = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
                    dayLabels.forEachIndexed { index, label ->
                        val bit = 1 shl index
                        SelectableChip(
                            label = label,
                            selected = (scheduleMask and bit) != 0,
                            onClick = {
                                if ((scheduleMask and bit) != 0 && scheduleMask == bit) return@SelectableChip
                                scheduleMask = scheduleMask xor bit
                            },
                            modifier = Modifier.weight(1f).semantics { contentDescription = "Día ${dayNames[index]}" }
                        )
                    }
                }
                Text(
                    if (scheduleMask == 0x7f) "Todos los días. Elige días si no necesitas practicarlo a diario."
                    else "Solo cuenta para Hoy, rachas y Progreso en los días marcados.",
                    style = AstroType.caption.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 6.dp)
                )
            } else {
                Text(
                    "Cupo semanal: ${weeklyTargetLabel(weeklyTarget)} entre lunes y domingo. Puedes repartirlos como quieras.",
                    style = AstroType.caption.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            val history = initialHabit?.history.orEmpty()
            if (history.isNotEmpty()) {
                Text(
                    "Historial de frecuencia y objetivo",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 15.dp, bottom = 2.dp)
                )
                history.asReversed().forEach { change ->
                    val targetText = when {
                        change.target != null ->
                            "${formatValue(change.target)} ${initialHabit?.unit.orEmpty()}".trim() +
                                " · ${change.goalDirection.label()}"
                        else -> "sin meta numérica"
                    }
                    val frequencyText = if (change.weeklyTarget > 0) weeklyTargetLabel(change.weeklyTarget)
                    else scheduleMaskLabel(change.scheduleMask)
                    Text(
                        "${change.changedOn.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-ES")))}" +
                            " · $frequencyText · $targetText",
                        style = AstroType.caption.copy(color = AstroColors.InkMuted),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Text(
                    "Se conservan los últimos 30 cambios.",
                    style = AstroType.caption.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            if (error != null) {
                Text(
                    error.orEmpty(),
                    style = AstroType.habitSub.copy(color = AstroColors.Error, fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogCancel(onDismiss)
                Spacer(Modifier.weight(1f))
                PrimaryButton(
                    text = if (editing) "Guardar cambios" else "Crear hábito",
                    onClick = {
                        val cleanName = name.trim()
                        if (cleanName.isEmpty()) {
                            error = "Ponle un nombre al hábito."
                            return@PrimaryButton
                        }
                        val parsedTarget = if (target.isBlank()) null else target.trim().replace(',', '.').toDoubleOrNull()
                        if (target.isNotBlank() && (parsedTarget == null || parsedTarget <= 0.0)) {
                            error = "La meta debe ser un número mayor que cero."
                            return@PrimaryButton
                        }
                        val cleanUnit = if (mode == EntryMode.CHECK) "" else unit.trim().ifBlank {
                            when (mode) {
                                EntryMode.QUANTITY -> "veces"
                                EntryMode.DURATION -> "min"
                                EntryMode.SCALE -> "nivel"
                                else -> ""
                            }
                        }
                        val sameMode = initialHabit != null && mode == initialHabit.entryMode
                        val step = if (sameMode) initialHabit!!.step else if (mode == EntryMode.DURATION) 5.0 else 1.0
                        val cleanSchedule = if (weeklyTarget > 0) 0 else if (scheduleMask == 0x7f) 0 else scheduleMask
                        val direction = if (mode == EntryMode.CHECK) GoalDirection.AT_LEAST else GoalDirection.valueOf(directionName)
                        onCreate(cleanName, mode, cleanUnit, parsedTarget, step, iconKey, colorKey, cleanSchedule, weeklyTarget.coerceIn(0, 7), direction)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@Composable
fun DiaryEditorDialog(
    day: LocalDate,
    initialBody: String,
    initialTags: List<String>,
    onDismiss: () -> Unit,
    onSave: (body: String, tags: List<String>) -> Unit
) {
    var body by rememberSaveable(day.toString()) { mutableStateOf(initialBody) }
    var tags by rememberSaveable(day.toString()) { mutableStateOf(initialTags.joinToString(", ")) }

    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 21.dp, vertical = 17.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DialogHeader("Una página para el día", onDismiss)
            Text(
                day.upperSpanishDate(),
                style = AstroType.eyebrow.copy(color = AstroColors.AccentText),
                modifier = Modifier.padding(top = 4.dp, bottom = 15.dp)
            )
            AstroTextField(
                value = body,
                onValueChange = { body = it },
                placeholder = "Hoy me quedó…",
                minHeight = 160.dp
            )
            Text(
                "Etiquetas",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
            )
            AstroTextField(
                value = tags,
                onValueChange = { tags = it },
                placeholder = "calma, caminar, familia",
                singleLine = true
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogCancel(onDismiss)
                Spacer(Modifier.weight(1f))
                PrimaryButton(
                    text = "Guardar página",
                    onClick = {
                        val cleanTags = tags.split(',', '#')
                            .map { it.trim().lowercase() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                        onSave(body, cleanTags)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@Composable
fun SettingsDialog(
    debugDemo: Boolean,
    themeChoice: AstroThemeChoice,
    onSelectTheme: (AstroThemeChoice) -> Unit,
    reduceMotion: Boolean,
    onToggleReduceMotion: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onOpenBackup: () -> Unit,
    onResetDemo: () -> Unit,
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var qrSaveMessage by remember { mutableStateOf<String?>(null) }
    val qrSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val saved = uri != null && runCatching {
            val bitmap = android.graphics.BitmapFactory.decodeResource(
                context.resources,
                R.drawable.yape_qr
            )
            context.contentResolver.openOutputStream(uri)?.use { output ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
            } ?: false
        }.getOrDefault(false)
        qrSaveMessage = if (saved) "QR guardado." else "No se pudo guardar el QR."
    }
    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 21.dp, vertical = 17.dp)
        ) {
            DialogHeader("Ajustes", onDismiss)
            Text(
                "Primer corte local de Astronium",
                style = AstroType.sectionTitle,
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(
                "Tus hábitos, tu diario y tus gráficas viven en este dispositivo. La sincronización con el portátil está en el botón de sincronización de Hoy; las copias de seguridad, los recordatorios y las fotos del diario ya están disponibles.",
                style = AstroType.body.copy(color = AstroColors.InkSoft),
                modifier = Modifier.padding(top = 7.dp)
            )
            Spacer(Modifier.height(11.dp))
            Text(
                "Atmósfera",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                "Cuatro maneras de sentir tu cuaderno. Se guarda solo en este dispositivo.",
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
            )
            val firstThemes = listOf(AstroThemeChoice.SELVA, AstroThemeChoice.AMANECER)
            val secondThemes = listOf(AstroThemeChoice.RIO, AstroThemeChoice.NOCHE)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                firstThemes.forEach { option ->
                    SelectableChip(
                        option.label,
                        selected = themeChoice == option,
                        onClick = { onSelectTheme(option) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                secondThemes.forEach { option ->
                    SelectableChip(
                        option.label,
                        selected = themeChoice == option,
                        onClick = { onSelectTheme(option) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                when (themeChoice) {
                    AstroThemeChoice.SELVA -> "Verde bosque y papel cálido. La atmósfera original."
                    AstroThemeChoice.AMANECER -> "Terracota y crema: una mañana lenta, sin prisa."
                    AstroThemeChoice.RIO -> "Agua fría y niebla: calma azul verde para mirar lejos."
                    AstroThemeChoice.NOCHE -> "Verdes profundos y luz de luna para cuando baja el día."
                },
                style = AstroType.caption.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 7.dp)
            )
            Spacer(Modifier.height(9.dp))
            Text(
                "Movimiento",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                "Si las animaciones te distraen, reduce el movimiento de la interfaz.",
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SelectableChip(
                    "Normal",
                    selected = !reduceMotion,
                    onClick = { onToggleReduceMotion(false) },
                    modifier = Modifier.weight(1f)
                )
                SelectableChip(
                    "Reducir movimiento",
                    selected = reduceMotion,
                    onClick = { onToggleReduceMotion(true) },
                    modifier = Modifier.weight(1.6f)
                )
            }
            Text(
                if (reduceMotion) {
                    "Movimiento reducido: sin transiciones ni destellos al pulsar."
                } else {
                    "Movimiento normal: los pulsadores y las transiciones tienen animación."
                },
                style = AstroType.caption.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 7.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Copias de seguridad",
                style = AstroType.habitSub.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = AstroColors.Primary
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenBackup)
                    .padding(vertical = 8.dp, horizontal = 2.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Actualizaciones",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                when {
                    updateState.checking -> "Buscando la última versión en GitHub…"
                    updateState.downloading -> "Descargando el APK y comprobando su SHA-256…"
                    updateState.apkPath != null -> "La actualización está lista para instalar."
                    updateState.available != null -> "Hay una versión nueva publicada. Puedes descargarla y verificarla desde aquí."
                    else -> "Comprueba si hay una versión nueva en GitHub. La descarga se verifica con su SHA-256."
                },
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 3.dp, bottom = 5.dp)
            )
            when {
                updateState.apkPath != null -> PrimaryButton(
                    text = "Instalar actualización",
                    onClick = onInstallUpdate,
                    modifier = Modifier.fillMaxWidth()
                )
                updateState.available != null && !updateState.downloading -> PrimaryButton(
                    text = "Descargar actualización",
                    onClick = onDownloadUpdate,
                    modifier = Modifier.fillMaxWidth()
                )
                !updateState.checking && !updateState.downloading -> Text(
                    "Comprobar actualización",
                    style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Primary),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onCheckUpdate)
                        .padding(vertical = 8.dp, horizontal = 2.dp)
                )
            }
            updateState.error?.let {
                Text(
                    it,
                    style = AstroType.caption.copy(color = AstroColors.Error),
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
            updateState.message?.let {
                Text(
                    it,
                    style = AstroType.caption.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Diseño Studio",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                "StudioTheme · studio-ui · el sistema que ordena tipografía, color y componentes de Astronium.",
                style = AstroType.caption.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 3.dp)
            )
            Spacer(Modifier.height(9.dp))
            Text(
                "APOYO",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                "Ko-fi · ${SUPPORT_KO_FI_URL.removePrefix("https://")}",
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.AccentText),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { uriHandler.openUri(SUPPORT_KO_FI_URL) }
                    .padding(vertical = 7.dp, horizontal = 2.dp)
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Yape",
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Ink)
            )
            Text(
                "Escanea el QR de Yape.",
                style = AstroType.caption.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 2.dp)
            )
            Image(
                painter = painterResource(R.drawable.yape_qr),
                contentDescription = "Código QR de Yape para apoyar el proyecto.",
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(156.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, AstroColors.Border, RoundedCornerShape(14.dp))
            )
            Text(
                "Descargar QR",
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Primary),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { qrSaveLauncher.launch("astronium-apoyo-qr.png") }
                    .padding(vertical = 7.dp, horizontal = 2.dp)
            )
            qrSaveMessage?.let {
                Text(
                    it,
                    style = AstroType.caption.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                SUPPORT_AUTHOR_LABEL,
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Primary),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { uriHandler.openUri(SUPPORT_AUTHOR_URL) }
                    .padding(vertical = 7.dp, horizontal = 2.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "Astronium ${BuildConfig.VERSION_NAME} · sin anuncios ni compras",
                style = AstroType.caption
            )
            if (debugDemo) {
                Spacer(Modifier.height(17.dp))
                Text(
                    "Datos de ejemplo",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
                )
                Text(
                    "Esta compilación de prueba incluye un mes de ejemplos para ver las gráficas con vida.",
                    style = AstroType.habitSub,
                    modifier = Modifier.padding(top = 5.dp, bottom = 5.dp)
                )
                Text(
                    "Restablecer demostración",
                    style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.AccentText),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onResetDemo()
                            onDismiss()
                        }
                        .padding(vertical = 10.dp, horizontal = 2.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = "Cerrar",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun LogNoteDialog(
    habitName: String,
    initialNote: String,
    initialTime: Int? = null,
    initialTags: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (String?, Int?, List<String>) -> Unit
) {
    var note by remember(habitName, initialNote) { mutableStateOf(initialNote) }
    var timeText by remember(habitName, initialTime) {
        mutableStateOf(initialTime?.let { formatMinutes(it) }.orEmpty())
    }
    var tagsText by remember(habitName, initialTags) { mutableStateOf(initialTags.joinToString(" ")) }
    var error by remember(habitName) { mutableStateOf<String?>(null) }
    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 21.dp, vertical = 17.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DialogHeader("Detalles del registro", onDismiss)
            Text(
                habitName,
                style = AstroType.sectionTitle,
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(
                "Una línea, la hora y algunas etiquetas para recordar cómo fue. Todo viaja con el registro y queda en las copias de seguridad.",
                style = AstroType.body.copy(color = AstroColors.InkSoft),
                modifier = Modifier.padding(top = 7.dp)
            )
            Spacer(Modifier.height(10.dp))
            AstroTextField(
                value = note,
                onValueChange = { if (it.length <= 280) note = it },
                placeholder = "¿Cómo fue? ¿Qué ayudó?",
                minHeight = 96.dp
            )
            Text(
                "${note.length}/280",
                style = AstroType.caption.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 5.dp)
            )
            Text(
                "Hora y etiquetas",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 10.dp)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AstroTextField(
                    value = timeText,
                    onValueChange = { if (it.length <= 5) { timeText = it; error = null } },
                    placeholder = "HH:MM",
                    modifier = Modifier.weight(0.4f),
                    singleLine = true
                )
                AstroTextField(
                    value = tagsText,
                    onValueChange = { if (it.length <= 180) tagsText = it },
                    placeholder = "calma, noche…",
                    modifier = Modifier.weight(0.6f),
                    singleLine = true
                )
            }
            Text(
                "Opcionales. Hasta 5 etiquetas, separadas por comas o espacios.",
                style = AstroType.caption.copy(color = AstroColors.InkMuted),
                modifier = Modifier.padding(top = 5.dp)
            )
            val previewTags = splitLogTags(tagsText)
            if (previewTags.isNotEmpty()) {
                Text(
                    "Se guardarán como: ${logTagsLabel(previewTags)}",
                    style = AstroType.caption.copy(color = AstroColors.InkSoft),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            error?.let { message ->
                Text(
                    message,
                    style = AstroType.caption.copy(color = AstroColors.Error),
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogCancel(onDismiss)
                Spacer(Modifier.weight(1f))
                PrimaryButton(
                    text = "Guardar detalles",
                    onClick = {
                        val minutes = parseLogTime(timeText)
                        if (minutes == INVALID_LOG_TIME) {
                            error = "Usa una hora entre 00:00 y 23:59, por ejemplo 09:30."
                        } else {
                            onSave(note.trim().takeIf { it.isNotEmpty() }, minutes, splitLogTags(tagsText))
                        }
                    }
                )
            }
        }
    }
}

private const val INVALID_LOG_TIME = -1

private fun parseLogTime(text: String): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val match = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$").matchEntire(trimmed) ?: return INVALID_LOG_TIME
    return match.groupValues[1].toInt() * 60 + match.groupValues[2].toInt()
}

@Composable
fun SyncDialog(
    state: SyncUiState,
    onDismiss: () -> Unit,
    onPair: (String, String, String) -> Unit,
    onSync: () -> Unit,
    onForget: () -> Unit
) {
    var url by rememberSaveable {
        mutableStateOf(state.baseUrl.ifBlank { "https://10.0.2.2:39731" })
    }
    var code by rememberSaveable { mutableStateOf("") }
    var securityCode by rememberSaveable { mutableStateOf("") }
    var scanError by rememberSaveable { mutableStateOf<String?>(null) }
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents != null) {
            try {
                val parsed = SyncApi.parsePairingQr(contents)
                url = parsed.baseUrl
                code = parsed.code
                securityCode = parsed.securityCode
                scanError = null
            } catch (error: Exception) {
                scanError = error.message ?: "No se pudo leer el QR de emparejamiento."
            }
        }
    }
    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 21.dp, vertical = 17.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DialogHeader("Dispositivos", onDismiss)
            Text(
                "Sincronización local",
                style = AstroType.sectionTitle,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (state.paired) {
                Text(
                    "Portátil vinculado",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 12.dp)
                )
                Text(
                    state.baseUrl,
                    style = AstroType.habitName,
                    modifier = Modifier.padding(top = 3.dp)
                )
                if (state.securityCode != null) {
                    Text(
                        "Conexión HTTPS cifrada · certificado fijado",
                        style = AstroType.habitSub.copy(fontWeight = FontWeight.Bold, color = AstroColors.Primary),
                        modifier = Modifier.padding(top = 7.dp)
                    )
                    Text(
                        "Código de seguridad TLS: ${state.securityCode}",
                        style = AstroType.caption,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                Text(
                    "Hábitos, registros y diario se reconcilian con el registro de operaciones del portátil. Tus datos no salen de tu red.",
                    style = AstroType.body.copy(color = AstroColors.InkSoft),
                    modifier = Modifier.padding(top = 7.dp)
                )
                if (state.busy || state.status != null) {
                    Text(
                        state.status ?: "Sincronizando…",
                        style = AstroType.habitSub.copy(fontWeight = FontWeight.Bold, color = AstroColors.Primary),
                        modifier = Modifier.padding(top = 11.dp)
                    )
                }
                if (state.error != null) {
                    Text(
                        state.error,
                        style = AstroType.habitSub.copy(color = AstroColors.AccentText),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                Text(
                    "Operaciones locales pendientes: ${state.pending}",
                    style = AstroType.caption,
                    modifier = Modifier.padding(top = 9.dp)
                )
                Spacer(Modifier.height(13.dp))
                PrimaryButton(
                    text = if (state.busy) "Sincronizando…" else "Sincronizar ahora",
                    onClick = onSync,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Desvincular este Android",
                    style = AstroType.habitSub.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = AstroColors.AccentText
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onForget()
                            onDismiss()
                        }
                        .padding(vertical = 10.dp, horizontal = 2.dp)
                )
            } else {
                Text(
                    "En el portátil, abre Dispositivos y anota la dirección HTTPS, el código de 6 dígitos y el código de seguridad TLS. Este Android y el portátil deben estar en la misma red.",
                    style = AstroType.body.copy(color = AstroColors.InkSoft),
                    modifier = Modifier.padding(top = 7.dp)
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = "Escanear QR del portátil",
                    onClick = {
                        scanError = null
                        val options = ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("Apunta al QR de Dispositivos en el portátil")
                            .setBeepEnabled(false)
                            .setOrientationLocked(true)
                            .setBarcodeImageEnabled(false)
                        scanLauncher.launch(options)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy
                )
                if (scanError != null) {
                    Text(
                        scanError!!,
                        style = AstroType.habitSub.copy(color = AstroColors.AccentText),
                        modifier = Modifier.padding(top = 7.dp)
                    )
                }
                Text(
                    "O escribe los datos a mano:",
                    style = AstroType.caption,
                    modifier = Modifier.padding(top = 10.dp)
                )
                Text(
                    "DIRECCIÓN DEL PORTÁTIL",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 9.dp, bottom = 6.dp)
                )
                AstroTextField(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = "https://10.0.2.2:39731",
                    singleLine = true
                )
                Text(
                    "CÓDIGO DE EMPAREJAMIENTO",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                )
                AstroTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    placeholder = "000000",
                    singleLine = true,
                    keyboardType = KeyboardType.Number
                )
                Text(
                    "CÓDIGO DE SEGURIDAD TLS",
                    style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                )
                AstroTextField(
                    value = securityCode,
                    onValueChange = { securityCode = it.uppercase().take(19) },
                    placeholder = "A1B2 C3D4 E5F6 G7H8",
                    singleLine = true
                )
                Text(
                    "Compara este código con el que muestra el portátil. Solo se envía el código de emparejamiento si coinciden.",
                    style = AstroType.caption,
                    modifier = Modifier.padding(top = 6.dp)
                )
                if (state.error != null) {
                    Text(
                        state.error,
                        style = AstroType.habitSub.copy(color = AstroColors.AccentText),
                        modifier = Modifier.padding(top = 9.dp)
                    )
                }
                Spacer(Modifier.height(13.dp))
                PrimaryButton(
                    text = if (state.busy) "Conectando…" else "Vincular y sincronizar",
                    onClick = { onPair(url, code, securityCode) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy
                )
                Text(
                    "En el emulador de Android, la dirección es https://10.0.2.2:39731. En un teléfono, usa la dirección que muestra el portátil.",
                    style = AstroType.caption,
                    modifier = Modifier.padding(top = 9.dp)
                )
            }
            Text(
                "La conexión usa HTTPS con un certificado propio de este portátil. El certificado queda fijado al vincular y solo se acepta si su código de seguridad coincide.",
                style = AstroType.caption,
                modifier = Modifier.padding(top = 14.dp)
            )
        }
    }
}

@Composable
fun BackupDialog(
    controller: AppController,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<app.astronium.mobile.data.BackupBundle?>(null) }
    var password by remember { mutableStateOf("") }

    val jsonExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = controller.exportBackupJson()
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(text.toByteArray(Charsets.UTF_8))
                } ?: error("No se pudo abrir el archivo de destino.")
            }.onSuccess {
                message = "Copia JSON guardada."
                error = null
            }.onFailure {
                error = it.message ?: "No se pudo guardar la copia."
                message = null
            }
        }
    }
    val encryptedJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = controller.exportBackupJson(password)
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(text.toByteArray(Charsets.UTF_8))
                } ?: error("No se pudo abrir el archivo de destino.")
            }.onSuccess {
                message = "Copia cifrada guardada. Sin la contraseña no se puede recuperar."
                error = null
            }.onFailure {
                error = it.message ?: "No se pudo guardar la copia cifrada."
                message = null
            }
        }
    }
    val csvZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = controller.exportBackupCsvZip()
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("No se pudo abrir el archivo de destino.")
            }.onSuccess {
                message = "Tablas CSV exportadas en un ZIP."
                error = null
            }.onFailure {
                error = it.message ?: "No se pudo exportar el ZIP."
                message = null
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: error("No se pudo leer el archivo elegido.")
                pending = controller.parseBackupText(text, password)
                error = null
                message = null
            }.onFailure {
                pending = null
                error = it.message ?: "El archivo no es una copia válida."
                message = null
            }
        }
    }
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching { controller.chooseBackupFolder(uri) }
                .onFailure {
                    error = it.message ?: "No se pudo usar esa carpeta."
                    message = null
                }
        }
    }
    val backup = controller.backupState

    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 21.dp, vertical = 17.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DialogHeader("Copias de seguridad", onDismiss)
            Text(
                "Tus datos, en un archivo que puedes guardar donde quieras.",
                style = AstroType.body.copy(color = AstroColors.InkSoft),
                modifier = Modifier.padding(top = 7.dp)
            )
            Spacer(Modifier.height(13.dp))
            Text(
                "COPIA AUTOMÁTICA",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                "Carpeta: ${backup.folderLabel}",
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold),
                modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                "Elegir carpeta en el teléfono",
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Primary),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { folderLauncher.launch(null) }
                    .padding(vertical = 8.dp, horizontal = 2.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AstroColors.SurfaceAlt)
                    .clickable { controller.setBackupEnabled(!backup.enabled) }
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (backup.enabled) "● " else "○ ",
                    style = AstroType.habitName.copy(color = AstroColors.Primary)
                )
                Text(
                    "Copia automática mientras la app esté abierta",
                    style = AstroType.habitSub.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(6 to "6 h", 24 to "Día", 168 to "Semana").forEach { (hours, label) ->
                    BackupChip(label, backup.frequencyHours == hours) {
                        controller.setBackupFrequency(hours)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5 to "5 copias", 10 to "10 copias", 20 to "20 copias").forEach { (count, label) ->
                    BackupChip(label, backup.retention == count) {
                        controller.setBackupRetention(count)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                text = if (backup.busy) "Creando copia…" else "Copiar ahora",
                onClick = { controller.backupNow() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !backup.busy
            )
            if (backup.message != null) {
                Text(
                    backup.message,
                    style = AstroType.caption.copy(fontWeight = FontWeight.Bold, color = AstroColors.Primary),
                    modifier = Modifier.padding(top = 7.dp)
                )
            }
            if (backup.error != null) {
                Text(
                    backup.error,
                    style = AstroType.caption.copy(fontWeight = FontWeight.Bold, color = AstroColors.AccentText),
                    modifier = Modifier.padding(top = 7.dp)
                )
            }
            if (backup.lastBackupAt != null) {
                val formatted = SimpleDateFormat("dd/MM · HH:mm", Locale.getDefault())
                    .format(Date(backup.lastBackupAt))
                Text(
                    "Última copia: $formatted",
                    style = AstroType.caption,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Text(
                "Las copias automáticas son JSON en la carpeta elegida. Se conservan sólo las últimas ${backup.retention} copias creadas por Astronium. La app debe estar abierta para hacerlas.",
                style = AstroType.caption,
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(Modifier.height(15.dp))
            PrimaryButton(
                text = "Exportar copia JSON completa",
                onClick = { jsonExportLauncher.launch(BackupCodec.suggestedJsonName()) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(7.dp))
            Text(
                "Exportar las tres tablas CSV (ZIP)",
                style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AstroColors.SurfaceAlt)
                    .clickable { csvZipLauncher.launch(BackupCodec.suggestedZipName()) }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "CONTRASEÑA PARA CIFRAR O ABRIR UNA COPIA",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                "Opcional. No se guarda. La copia cifrada usa AES-256-GCM con PBKDF2-SHA256; las copias automáticas siguen siendo JSON legibles.",
                style = AstroType.caption,
                modifier = Modifier.padding(top = 4.dp, bottom = 7.dp)
            )
            AstroTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = "Contraseña (mín. 8 caracteres para cifrar)",
                singleLine = true,
                keyboardType = KeyboardType.Password,
                password = true
            )
            Spacer(Modifier.height(7.dp))
            PrimaryButton(
                text = "Exportar copia cifrada",
                onClick = { encryptedJsonLauncher.launch(BackupCodec.suggestedEncryptedJsonName()) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "RESTAURAR DESDE UNA COPIA JSON",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Text(
                "Primero se muestra un resumen. Nada se reemplaza hasta que confirmes.",
                style = AstroType.caption,
                modifier = Modifier.padding(top = 4.dp, bottom = 7.dp)
            )
            PrimaryButton(
                text = "Elegir archivo de copia",
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                modifier = Modifier.fillMaxWidth()
            )
            if (pending != null) {
                val bundle = pending!!
                FrameCard {
                    Text(
                        "Vista previa antes de importar",
                        style = AstroType.habitName.copy(fontWeight = FontWeight.ExtraBold)
                    )
                    Text(
            "${bundle.habits.size} hábitos · ${bundle.logs.size} registros · ${bundle.diary.count { it.body.isNotBlank() }} páginas de diario · ${bundle.photos.size} fotos",
                        style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Primary),
                        modifier = Modifier.padding(top = 5.dp)
                    )
                    Text(
                        "Copia exportada: ${bundle.exportedAt.replace("T", " ").take(16)}",
                        style = AstroType.caption,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Text(
                        "Al confirmar se reemplazan los datos locales de este Android. Si está vinculado al portátil, la nueva cola se enviará en la próxima sincronización.",
                        style = AstroType.habitSub,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    Text(
                        "Reemplazar mis datos locales",
                        style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.AccentText),
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                runCatching { controller.importBackup(bundle) }
                                    .onSuccess {
                                        pending = null
                                        message = "Copia importada: ${it.habits} hábitos, ${it.logs} registros, ${it.diary} páginas, ${it.photos} fotos."
                                        error = null
                                    }
                                    .onFailure {
                                        error = it.message ?: "No se pudo importar la copia."
                                        message = null
                                    }
                            }
                            .padding(vertical = 8.dp, horizontal = 2.dp)
                    )
                }
            }
            if (message != null) {
                Text(
                    message!!,
                    style = AstroType.habitSub.copy(fontWeight = FontWeight.Bold, color = AstroColors.Primary),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            if (error != null) {
                Text(
                    error!!,
                    style = AstroType.habitSub.copy(color = AstroColors.AccentText),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            Text(
                "Las copias JSON incluyen las fotos del diario y nunca el token de emparejamiento. Las copias automáticas son legibles; usa la exportación cifrada para proteger una copia manual con contraseña.",
                style = AstroType.caption,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

@Composable
private fun FrameCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        color = AstroColors.SurfaceAlt
    ) {
        Column(Modifier.padding(13.dp), content = { content() })
    }
}

@Composable
private fun BackupChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = AstroType.habitSub.copy(
            fontWeight = FontWeight.ExtraBold,
            color = if (selected) AstroColors.OnPrimary else AstroColors.InkMuted
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) AstroColors.Primary else AstroColors.SurfaceAlt)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
fun HabitActionsDialog(
    habit: Habit,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onReminders: () -> Unit,
    onSetArchived: (Boolean) -> Unit,
    onSetPaused: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by rememberSaveable(habit.id) { mutableStateOf(false) }
    AstroDialog(onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = 21.dp, vertical = 17.dp)) {
            DialogHeader(habit.name, onDismiss)
            Text(
                if (habit.archived) {
                    "Este hábito está archivado: no aparece en Hoy ni en Progreso, pero sus registros se conservan."
                } else if (habit.paused) {
                    "Este hábito está en pausa: no aparece en Hoy ni en Progreso y sus recordatorios no suenan. Su historial se conserva."
                } else {
                    "Pausar o archivar lo oculta de Hoy y Progreso sin perder su historial. Eliminarlo borra también sus registros."
                },
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
            )
            if (!confirmDelete) {
                HabitActionRow("Editar nombre, tipo u objetivo") {
                    onEdit()
                    onDismiss()
                }
                Spacer(Modifier.height(7.dp))
                HabitActionRow("Recordatorios diarios") {
                    onReminders()
                    onDismiss()
                }
                Spacer(Modifier.height(7.dp))
                if (!habit.archived) {
                    HabitActionRow(if (habit.paused) "Reanudar hábito" else "Pausar hábito") {
                        onSetPaused(!habit.paused)
                        onDismiss()
                    }
                    Spacer(Modifier.height(7.dp))
                }
                HabitActionRow(if (habit.archived) "Restaurar hábito" else "Archivar hábito") {
                    onSetArchived(!habit.archived)
                    onDismiss()
                }
                Spacer(Modifier.height(7.dp))
                HabitActionRow("Eliminar definitivamente", destructive = true) {
                    confirmDelete = true
                }
                Spacer(Modifier.height(4.dp))
            } else {
                Text(
                    "¿Eliminar «${habit.name}»?",
                    style = AstroType.habitName.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.AccentText)
                )
                Text(
                    "Se borrarán el hábito y todos sus registros en este dispositivo. La operación se enviará al portátil al sincronizar. No se puede deshacer.",
                    style = AstroType.habitSub,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DialogCancel { confirmDelete = false }
                    Spacer(Modifier.weight(1f))
                    PrimaryButton(
                        text = "Eliminar hábito",
                        onClick = {
                            onDelete()
                            onDismiss()
                        }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = "Cerrar",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HabitActionRow(label: String, destructive: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        style = AstroType.habitSub.copy(
            fontWeight = FontWeight.Bold,
            color = if (destructive) AstroColors.AccentText else AstroColors.Primary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AstroColors.SurfaceAlt)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp)
    )
}

@Composable
fun DiarySearchDialog(
    state: AppState,
    onDismiss: () -> Unit,
    onSelect: (LocalDate) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val needle = query.trim().trimStart('#').lowercase()
    val results = if (needle.isBlank()) {
        emptyList()
    } else {
        state.diary.values
            .filter { entry ->
                entry.body.lowercase().contains(needle) ||
                    entry.tags.any { it.lowercase().contains(needle) }
            }
            .sortedByDescending { it.date }
            .take(40)
    }
    fun snippet(body: String, word: String): String {
        val index = body.lowercase().indexOf(word)
        if (index < 0) return body.replace('\n', ' ').take(120)
        val start = (index - 36).coerceAtLeast(0)
        val end = (index + word.length + 90).coerceAtMost(body.length)
        return (if (start > 0) "…" else "") +
            body.substring(start, end).replace('\n', ' ') +
            (if (end < body.length) "…" else "")
    }
    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 21.dp, vertical = 17.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DialogHeader("Buscar en el diario", onDismiss)
            Text(
                "Busca una palabra del texto o una etiqueta. La búsqueda se hace en este dispositivo.",
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 5.dp, bottom = 11.dp)
            )
            AstroTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "calma, caminar, familia…",
                singleLine = true
            )
            Spacer(Modifier.height(10.dp))
            when {
                needle.isBlank() -> Text(
                    "Escribe al menos una letra para buscar.",
                    style = AstroType.caption
                )
                results.isEmpty() -> Text(
                    "No hay páginas que coincidan con «$query».",
                    style = AstroType.habitSub
                )
                else -> {
                    Text(
                        if (results.size == 40) "Primeras 40 páginas encontradas" else "${results.size} página${if (results.size == 1) "" else "s"} encontrada${if (results.size == 1) "" else "s"}",
                        style = AstroType.eyebrow.copy(color = AstroColors.InkMuted),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    results.forEach { entry ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 7.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(AstroColors.SurfaceAlt)
                                .clickable {
                                    onSelect(entry.date)
                                    onDismiss()
                                }
                                .padding(horizontal = 13.dp, vertical = 10.dp)
                        ) {
                            Text(
                                entry.date.upperSpanishDate(),
                                style = AstroType.eyebrow.copy(color = AstroColors.AccentText)
                            )
                            Text(
                                snippet(entry.body, needle),
                                style = AstroType.body.copy(color = AstroColors.Ink),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            if (entry.tags.isNotEmpty()) {
                                Text(
                                    entry.tags.joinToString(" ") { "#$it" },
                                    style = AstroType.caption.copy(color = AstroColors.Primary),
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReminderDialog(
    habit: Habit,
    reminders: List<Reminder>,
    onDismiss: () -> Unit,
    onAdd: (hour: Int, minute: Int) -> Unit,
    onRemove: (reminderId: Int) -> Unit
) {
    val context = LocalContext.current
    var hour by rememberSaveable(habit.id) { mutableStateOf("9") }
    var minute by rememberSaveable(habit.id) { mutableStateOf("00") }
    var error by rememberSaveable(habit.id) { mutableStateOf<String?>(null) }
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsEnabled = granted &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    AstroDialog(onDismiss = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 21.dp, vertical = 17.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DialogHeader("Recordatorios", onDismiss)
            Text(
                habit.name,
                style = AstroType.habitName,
                modifier = Modifier.padding(top = 5.dp)
            )
            Text(
                "Avisos diarios para este hábito. Se repiten cada día a la hora que elijas.",
                style = AstroType.habitSub,
                modifier = Modifier.padding(top = 4.dp, bottom = 11.dp)
            )
            if (!notificationsEnabled) {
                Text(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        "Astronium necesita permiso para mostrarte notificaciones."
                    } else {
                        "Las notificaciones de Astronium están desactivadas en los ajustes del sistema."
                    },
                    style = AstroType.habitSub.copy(color = AstroColors.AccentText, fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.height(7.dp))
                PrimaryButton(
                    text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        "Permitir notificaciones"
                    } else {
                        "Abrir ajustes de notificaciones"
                    },
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }
            Text(
                "HORA (0–23) Y MINUTO (0–59)",
                style = AstroType.eyebrow.copy(color = AstroColors.InkMuted)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AstroTextField(
                    value = hour,
                    onValueChange = { value ->
                        hour = value.filter(Char::isDigit).take(2)
                        error = null
                    },
                    placeholder = "9",
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    keyboardType = KeyboardType.Number
                )
                AstroTextField(
                    value = minute,
                    onValueChange = { value ->
                        minute = value.filter(Char::isDigit).take(2)
                        error = null
                    },
                    placeholder = "00",
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    keyboardType = KeyboardType.Number
                )
            }
            if (error != null) {
                Text(
                    error.orEmpty(),
                    style = AstroType.habitSub.copy(color = AstroColors.Error, fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = "Añadir recordatorio",
                onClick = {
                    val h = hour.trim().toIntOrNull()
                    val m = minute.trim().toIntOrNull() ?: if (minute.trim().isEmpty()) 0 else null
                    if (h == null || h !in 0..23) {
                        error = "La hora debe estar entre 0 y 23."
                    } else if (m == null || m !in 0..59) {
                        error = "Los minutos deben estar entre 0 y 59."
                    } else {
                        onAdd(h, m)
                        error = null
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            if (reminders.isEmpty()) {
                Text(
                    "Este hábito no tiene recordatorios.",
                    style = AstroType.habitSub,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            } else {
                reminders.sortedWith(compareBy({ it.hour }, { it.minute })).forEach { reminder ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 7.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(AstroColors.SurfaceAlt)
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            reminder.timeLabel(),
                            style = AstroType.habitName.copy(fontWeight = FontWeight.ExtraBold)
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "Quitar",
                            style = AstroType.caption.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = AstroColors.AccentText
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onRemove(reminder.id) }
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                        )
                    }
                }
            }
            Text(
                "Los recordatorios son propios de este Android. Si ya marcaste el hábito ese día, no se muestra el aviso.",
                style = AstroType.caption,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}
