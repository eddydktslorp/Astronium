package app.astronium.mobile.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.DiaryEntry
import app.astronium.mobile.core.monthEntryCount
import app.astronium.mobile.core.monthWeekdaySpanish
import app.astronium.mobile.core.shortSpanishDate
import app.astronium.mobile.core.spanishMonth
import app.astronium.mobile.data.MAX_DIARY_PHOTOS
import app.astronium.mobile.core.totalTagCount
import app.astronium.mobile.core.upperSpanishDate
import app.astronium.mobile.core.weekDayLetter
import app.astronium.mobile.core.weekDaysMondayToSunday
import app.astronium.mobile.ui.components.AstroCard
import app.astronium.mobile.ui.components.AstroDivider
import app.astronium.mobile.ui.components.AstroEyebrow
import app.astronium.mobile.ui.components.AstroSectionHeader
import app.astronium.mobile.ui.components.DiaryEditorDialog
import app.astronium.mobile.ui.components.DiarySearchDialog
import app.astronium.mobile.ui.components.DiaryLandscape
import app.astronium.mobile.ui.components.LeafSprig
import app.astronium.mobile.ui.components.PrimaryButton
import app.astronium.mobile.ui.components.RoundIconButton
import app.astronium.mobile.ui.theme.AstroColors
import app.astronium.mobile.ui.theme.AstroType
import app.astronium.mobile.ui.theme.FrauncesFamily
import java.time.LocalDate
import java.io.File

@Composable
fun DiaryScreen(
    state: AppState,
    onSaveDiary: (day: LocalDate, body: String, tags: List<String>) -> Unit,
    onAddPhoto: (day: LocalDate, uri: Uri) -> Unit,
    onRemovePhoto: (day: LocalDate, hash: String) -> Unit,
    photoError: String?,
    modifier: Modifier = Modifier
) {
    var selectedIso by rememberSaveable { mutableStateOf(state.today.toString()) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val selectedDate = runCatching { LocalDate.parse(selectedIso) }.getOrDefault(state.today)
    val selectedEntry = state.diary[selectedDate]
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onAddPhoto(selectedDate, uri)
    }
    val weekDays = remember(state.today) { weekDaysMondayToSunday(state.today) }
    val previousEntries = state.diary.values
        .filter { it.date != selectedDate }
        .sortedByDescending { it.date }
        .take(4)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 116.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                AstroEyebrow("Tu cuaderno")
                Spacer(Modifier.height(5.dp))
                Text("Diario", style = AstroType.pageTitle)
            }
            Row(verticalAlignment = Alignment.Top) {
                RoundIconButton(
                    onClick = { searchOpen = true },
                    contentDescription = "Buscar en el diario",
                    icon = Icons.Rounded.Search
                )
                Spacer(Modifier.width(2.dp))
                RoundIconButton(
                    onClick = { editorOpen = true },
                    contentDescription = if (selectedEntry == null) "Escribir página" else "Editar página",
                    icon = Icons.Rounded.Add
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            weekDays.forEach { day ->
                val active = day == selectedDate
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !day.isAfter(state.today)) { selectedIso = day.toString() }
                        .padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        day.weekDayLetter(),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 8.5.sp,
                        color = if (active) AstroColors.AccentText else AstroColors.InkMuted
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .size(31.dp)
                            .clip(CircleShape)
                            .background(if (active) AstroColors.Primary else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            day.dayOfMonth.toString(),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.sp,
                            color = if (active) AstroColors.OnPrimary else AstroColors.InkSoft
                        )
                    }
                }
            }
        }

        if (selectedEntry != null) {
            JournalPageCard(
                day = selectedDate,
                entry = selectedEntry,
                onEdit = { editorOpen = true }
            )
        } else {
            BlankPageCard(day = selectedDate, onWrite = { editorOpen = true })
        }
        if (selectedEntry != null) {
            DiaryPhotoCard(
                entry = selectedEntry,
                onAdd = { photoPicker.launch("image/*") },
                onRemove = { hash -> onRemovePhoto(selectedDate, hash) },
                photoError = photoError
            )
        }

        if (previousEntries.isNotEmpty()) {
            AstroSectionHeader(
                title = "Días anteriores",
                modifier = Modifier.padding(top = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            previousEntries.forEachIndexed { index, entry ->
                PreviousEntryRow(
                    entry = entry,
                    modifier = Modifier.padding(bottom = if (index == previousEntries.lastIndex) 0.dp else 7.dp),
                    onClick = {
                        selectedIso = entry.date.toString()
                    }
                )
            }
        }

        MonthInWords(state = state, modifier = Modifier.padding(top = 10.dp))
    }

    if (editorOpen) {
        DiaryEditorDialog(
            day = selectedDate,
            initialBody = selectedEntry?.body.orEmpty(),
            initialTags = selectedEntry?.tags.orEmpty(),
            onDismiss = { editorOpen = false },
            onSave = { body, tags ->
                onSaveDiary(selectedDate, body, tags)
                editorOpen = false
            }
        )
    }
    if (searchOpen) {
        DiarySearchDialog(
            state = state,
            onDismiss = { searchOpen = false },
            onSelect = { day -> selectedIso = day.toString() }
        )
    }
}

@Composable
private fun JournalPageCard(
    day: LocalDate,
    entry: DiaryEntry,
    onEdit: () -> Unit
) {
    AstroCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(27.dp),
        contentPadding = PaddingValues(horizontal = 17.dp, vertical = 17.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        day.dayOfMonth.toString(),
                        fontFamily = FrauncesFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 40.sp,
                        lineHeight = 39.sp,
                        letterSpacing = (-1).sp,
                        color = AstroColors.Ink
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        day.monthWeekdaySpanish(),
                        style = AstroType.eyebrow.copy(fontSize = 9.5.sp, letterSpacing = 1.15.sp),
                        color = AstroColors.InkMuted
                    )
                }
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF4E7C8)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Star, null, tint = Color(0xFF9B7628), modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            AstroEyebrow("Hoy me quedó…", color = AstroColors.AccentText)
            Spacer(Modifier.height(5.dp))
            Text(entry.body, style = AstroType.diaryBody)
            if (entry.tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    entry.tags.take(3).forEach { tag ->
                        Text(
                            "# $tag",
                            style = AstroType.caption.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.Primary),
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(AstroColors.SurfaceAlt)
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                    if (entry.tags.size > 3) {
                        Text(
                            "+${entry.tags.size - 3}",
                            style = AstroType.caption,
                            modifier = Modifier.padding(top = 5.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            DiaryLandscape(
                Modifier.fillMaxWidth().height(106.dp).clip(RoundedCornerShape(17.dp))
            )
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "Editar página",
                    style = AstroType.habitSub.copy(fontWeight = FontWeight.ExtraBold, color = AstroColors.AccentText),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onEdit)
                        .padding(horizontal = 5.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun BlankPageCard(day: LocalDate, onWrite: () -> Unit) {
    AstroCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(27.dp),
        contentPadding = PaddingValues(17.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    day.dayOfMonth.toString(),
                    fontFamily = FrauncesFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 40.sp,
                    lineHeight = 39.sp,
                    color = AstroColors.Ink
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    day.monthWeekdaySpanish(),
                    style = AstroType.eyebrow.copy(fontSize = 9.5.sp),
                    color = AstroColors.InkMuted
                )
            }
            Spacer(Modifier.height(12.dp))
            DiaryLandscape(Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(17.dp)))
            Spacer(Modifier.height(13.dp))
            Text(
                "Este día aún está en blanco.",
                fontFamily = FrauncesFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 22.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.3).sp,
                color = AstroColors.Ink
            )
            Spacer(Modifier.height(5.dp))
            Text(
                "Una frase, una idea o algo que no quieras olvidar.",
                style = AstroType.habitSub
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(text = "Escribir página", onClick = onWrite)
        }
    }
}

@Composable
private fun PreviousEntryRow(
    entry: DiaryEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(43.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(AstroColors.Surface)
            .border(1.dp, AstroColors.Border, RoundedCornerShape(15.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(25.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFD8E7DB), Color(0xFFF3D8BF))))
        )
        Spacer(Modifier.width(10.dp))
        Text(
            entry.date.shortSpanishDate().uppercase(),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 9.sp,
            color = AstroColors.InkMuted,
            modifier = Modifier.width(44.dp),
            maxLines = 1
        )
        Text(
            entry.body.lineSequence().firstOrNull().orEmpty(),
            style = AstroType.habitSub.copy(fontWeight = FontWeight.Bold, fontSize = 11.4.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = AstroColors.InkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun MonthInWords(state: AppState, modifier: Modifier = Modifier) {
    AstroCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(76.dp)) {
            LeafSprig(Modifier.align(Alignment.CenterEnd).size(112.dp))
            Column(Modifier.padding(start = 16.dp, top = 13.dp)) {
                AstroEyebrow(
                    "${state.today.spanishMonth()} en palabras",
                    color = AstroColors.AccentText
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        state.monthEntryCount(state.today).toString(),
                        fontFamily = FrauncesFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 19.sp,
                        lineHeight = 20.sp,
                        color = AstroColors.Ink
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("entradas", style = AstroType.caption.copy(fontSize = 8.5.sp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        state.totalTagCount().toString(),
                        fontFamily = FrauncesFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 19.sp,
                        lineHeight = 20.sp,
                        color = AstroColors.Ink
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("etiquetas", style = AstroType.caption.copy(fontSize = 8.5.sp))
                }
            }
        }
    }
}

@Composable
private fun DiaryPhotoCard(
    entry: DiaryEntry,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    photoError: String?
) {
    val context = LocalContext.current
    AstroCard(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Column {
            val canAdd = entry.photos.size < MAX_DIARY_PHOTOS
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Fotos", style = AstroType.sectionTitle)
                Spacer(Modifier.weight(1f))
                Text(
                    if (canAdd) "Añadir foto" else "3 de 3 fotos",
                    style = AstroType.caption.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = if (canAdd) AstroColors.Primary else AstroColors.InkMuted
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = canAdd, onClick = onAdd)
                        .padding(vertical = 7.dp, horizontal = 4.dp)
                )
            }
            if (entry.photos.isEmpty()) {
                Text(
                    "Hasta tres imágenes para acompañar el día. Se guardan comprimidas sólo en este dispositivo y se sincronizan con tu portátil.",
                    style = AstroType.habitSub,
                    modifier = Modifier.padding(top = 5.dp)
                )
            } else {
                Spacer(Modifier.height(9.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    entry.photos.forEach { hash ->
                        val bitmap = remember(hash) {
                            BitmapFactory.decodeFile(
                                File(context.filesDir, "photos/$hash.jpg").absolutePath
                            )
                        }
                        Box(
                            Modifier
                                .width(154.dp)
                                .height(116.dp)
                                .clip(RoundedCornerShape(16.dp))
                        ) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "Foto del diario",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    Modifier.fillMaxSize().background(AstroColors.SurfaceAlt),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Foto no disponible", style = AstroType.caption)
                                }
                            }
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .clickable { onRemove(hash) }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    "Quitar",
                                    style = AstroType.caption.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                )
                            }
                        }
                    }
                }
            }
            if (photoError != null) {
                Text(
                    photoError,
                    style = AstroType.caption.copy(color = AstroColors.Error, fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(top = 7.dp)
                )
            }
        }
    }
}
