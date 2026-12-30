package app.astronium.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.astronium.mobile.AppController
import app.astronium.mobile.BuildConfig
import app.astronium.mobile.ui.components.SettingsDialog
import app.astronium.mobile.ui.components.SyncDialog
import app.astronium.mobile.ui.components.BackupDialog
import app.astronium.mobile.ui.screens.DiaryScreen
import app.astronium.mobile.ui.screens.HabitsScreen
import app.astronium.mobile.ui.screens.ProgressScreen
import app.astronium.mobile.ui.screens.TodayScreen
import app.astronium.mobile.ui.theme.AstroColors
import app.astronium.mobile.ui.theme.ManropeFamily

enum class MainTab(val label: String, val icon: ImageVector) {
    TODAY("Hoy", Icons.Rounded.Home),
    HABITS("Hábitos", Icons.Rounded.Spa),
    PROGRESS("Progreso", Icons.Rounded.ShowChart),
    DIARY("Diario", Icons.Rounded.MenuBook)
}

@Composable
fun AstroniumApp(controller: AppController) {
    var tabName by rememberSaveable { mutableStateOf(MainTab.TODAY.name) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showSync by rememberSaveable { mutableStateOf(false) }
    var showBackup by rememberSaveable { mutableStateOf(false) }
    val tab = MainTab.valueOf(tabName)
    val state = controller.state

    Box(Modifier.fillMaxSize().background(AstroColors.Bg)) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            when (tab) {
                MainTab.TODAY -> TodayScreen(
                    state = state,
                    lastUndo = controller.lastLogUndo,
                    onUndo = { controller.undoLastLog() },
                    onHabitClick = { controller.toggleHabit(it) },
                    onOpenHabits = { tabName = MainTab.HABITS.name },
                    onOpenDiary = { tabName = MainTab.DIARY.name },
                    onOpenSettings = { showSettings = true },
                    onOpenSync = { showSync = true },
                    onSaveLogDetails = { habit, day, note, minutes, tags ->
                        controller.saveLogDetails(habit.id, day, note, minutes, tags)
                    }
                )
                MainTab.HABITS -> HabitsScreen(
                    state = state,
                    onAddHabit = { name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection ->
                        controller.addHabit(name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection)
                    },
                    onUpdateHabit = { id, name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection ->
                        controller.updateHabit(id, name, mode, unit, target, step, icon, color, scheduleMask, weeklyTarget, goalDirection)
                    },
                    onSetHabitArchived = { id, archived ->
                        controller.setHabitArchived(id, archived)
                    },
                    onSetHabitPaused = { id, paused -> controller.setHabitPaused(id, paused) },
                    onMoveHabit = { id, delta -> controller.moveHabit(id, delta) },
                    onDeleteHabit = { id -> controller.deleteHabit(id) },
                    reminders = controller.reminders,
                    onAddReminder = { habitId, hour, minute ->
                        controller.addReminder(habitId, hour, minute)
                    },
                    onRemoveReminder = { reminderId -> controller.removeReminder(reminderId) }
                )
                MainTab.PROGRESS -> ProgressScreen(state = state)
                MainTab.DIARY -> DiaryScreen(
                    state = state,
                    onSaveDiary = { day, body, tags -> controller.saveDiary(day, body, tags) },
                    onAddPhoto = { day, uri -> controller.attachPhoto(day, uri) },
                    onRemovePhoto = { day, hash -> controller.removePhoto(day, hash) },
                    photoError = controller.photoError
                )
            }
        }

        BottomBar(
            selected = tab,
            onSelect = { tabName = it.name },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }

    if (showSettings) {
        SettingsDialog(
            debugDemo = BuildConfig.DEBUG,
            themeChoice = controller.themeChoice,
            onSelectTheme = { theme -> controller.selectTheme(theme) },
            reduceMotion = controller.reduceMotion,
            onToggleReduceMotion = { enabled -> controller.changeReduceMotion(enabled) },
            onDismiss = { showSettings = false },
            onOpenBackup = {
                showSettings = false
                showBackup = true
            },
            onResetDemo = { controller.resetDemo() },
            updateState = controller.updateState,
            onCheckUpdate = { controller.checkForUpdates() },
            onDownloadUpdate = { controller.downloadUpdate() },
            onInstallUpdate = { controller.installUpdate() }
        )
    }
    if (showSync) {
        SyncDialog(
            state = controller.syncState,
            onDismiss = { showSync = false },
            onPair = { url, code, securityCode -> controller.pairWithHost(url, code, securityCode) },
            onSync = { controller.syncNow() },
            onForget = { controller.forgetHost() }
        )
    }
    if (showBackup) {
        BackupDialog(
            controller = controller,
            onDismiss = { showBackup = false }
        )
    }
}

@Composable
private fun BottomBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().height(66.dp),
        shape = RoundedCornerShape(23.dp),
        color = AstroColors.Surface,
        border = BorderStroke(1.dp, AstroColors.Border),
        shadowElevation = 12.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainTab.entries.forEach { item ->
                val active = item == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (active) AstroColors.Primary else Color.Transparent)
                        .clickable { onSelect(item) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            item.icon,
                            contentDescription = item.label,
                            tint = if (active) AstroColors.OnPrimary else AstroColors.InkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            item.label,
                            fontFamily = ManropeFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp,
                            color = if (active) AstroColors.OnPrimary else AstroColors.InkMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
