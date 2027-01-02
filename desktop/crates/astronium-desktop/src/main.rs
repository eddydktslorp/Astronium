#![cfg_attr(all(windows, not(debug_assertions), not(test)), windows_subsystem = "windows")]

use astronium_core::{
    days_label, format_value, greeting_now, heat_level, month_weekday_spanish,
    short_spanish_date, spanish_month, streak_label, upper_spanish_date, week_day_letter,
    AppState, DiaryEntry, EntryMode, GoalDirection, Habit,
};
use astronium_protocol::BackupBundle;
use astronium_store::{clean_log_tags, ImportSummary, Repository, MAX_DIARY_PHOTOS};
use chrono::{Datelike, Local, NaiveDate, Timelike};
use eframe::egui::{
    self, pos2, vec2, Align, Align2, Color32, CornerRadius, FontData, FontDefinitions,
    FontFamily, FontId, Frame, Layout, Margin, Painter, Pos2, Rect, RichText, ScrollArea,
    Sense, Shape, Stroke, StrokeKind, TextEdit, TextureHandle, Ui,
};
use eframe::{App, NativeOptions};
use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};
use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, AtomicU8, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

mod sync_server;
mod backup_ops;
mod photo_ops;
mod native_notifications;
mod settings_support;
use sync_server::{pairing_payload, HostServer};
use settings_support::{save_support_qr, AUTHOR_LABEL, AUTHOR_PROFILE_URL, KO_FI_URL};

#[derive(Clone)]
enum DesktopUpdateOutcome {
    Available(String),
    UpToDate,
    Updated(String),
}

type DesktopUpdateSlot = Arc<Mutex<Option<Result<DesktopUpdateOutcome, String>>>>;

fn desktop_updater(no_confirm: bool) -> Result<self_update::backends::github::Update, String> {
    self_update::backends::github::Update::configure()
        .repo_owner("eddydktslorp")
        .repo_name("Astronium")
        .current_version(env!("CARGO_PKG_VERSION"))
        .target("windows-x64")
        .asset_identifier("astronium-desktop")
        .bin_name("astronium-desktop")
        .show_download_progress(false)
        .show_output(false)
        .no_confirm(no_confirm)
        .build()
        .map_err(|error| error.to_string())
}

fn start_desktop_update_check(ctx: egui::Context) -> DesktopUpdateSlot {
    let slot: DesktopUpdateSlot = Arc::new(Mutex::new(None));
    let slot_for_thread = Arc::clone(&slot);
    std::thread::spawn(move || {
        let outcome = (|| -> Result<DesktopUpdateOutcome, String> {
            let releases = desktop_updater(false)?
                .get_latest_release()
                .map_err(|error| error.to_string())?;
            if releases
                .is_update_available()
                .map_err(|error| error.to_string())?
            {
                let version = releases
                    .latest()
                    .map(|release| release.version().to_owned())
                    .unwrap_or_else(|| "nueva".to_owned());
                Ok(DesktopUpdateOutcome::Available(version))
            } else {
                Ok(DesktopUpdateOutcome::UpToDate)
            }
        })();
        if let Ok(mut guard) = slot_for_thread.lock() {
            *guard = Some(outcome);
        }
        ctx.request_repaint();
    });
    slot
}

fn start_desktop_update_install(ctx: egui::Context) -> DesktopUpdateSlot {
    let slot: DesktopUpdateSlot = Arc::new(Mutex::new(None));
    let slot_for_thread = Arc::clone(&slot);
    std::thread::spawn(move || {
        let outcome = (|| -> Result<DesktopUpdateOutcome, String> {
            let status = desktop_updater(true)?
                .update()
                .map_err(|error| error.to_string())?;
            Ok(match status {
                self_update::VersionStatus::Updated(version) => {
                    DesktopUpdateOutcome::Updated(version)
                }
                _ => DesktopUpdateOutcome::UpToDate,
            })
        })();
        if let Ok(mut guard) = slot_for_thread.lock() {
            *guard = Some(outcome);
        }
        ctx.request_repaint();
    });
    slot
}

const DESKTOP_RUN_KEY: &str = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run";

#[cfg(windows)]
fn set_desktop_autostart(enabled: bool) -> Result<(), String> {
    use std::os::windows::process::CommandExt;

    const CREATE_NO_WINDOW: u32 = 0x08000000;
    fn run(args: &[&str]) -> std::io::Result<std::process::Output> {
        std::process::Command::new("reg.exe")
            .args(args)
            .creation_flags(CREATE_NO_WINDOW)
            .output()
    }

    if enabled {
        let executable = std::env::current_exe().map_err(|error| error.to_string())?;
        let quoted = format!("\"{}\"", executable.display());
        let output = run(&[
            "add",
            DESKTOP_RUN_KEY,
            "/v",
            "Astronium",
            "/t",
            "REG_SZ",
            "/d",
            &quoted,
            "/f",
        ])
        .map_err(|error| error.to_string())?;
        if !output.status.success() {
            return Err(String::from_utf8_lossy(&output.stderr).trim().to_owned());
        }
    } else {
        let query = run(&["query", DESKTOP_RUN_KEY, "/v", "Astronium"])
            .map_err(|error| error.to_string())?;
        if query.status.success() {
            let output = run(&["delete", DESKTOP_RUN_KEY, "/v", "Astronium", "/f"])
                .map_err(|error| error.to_string())?;
            if !output.status.success() {
                return Err(String::from_utf8_lossy(&output.stderr).trim().to_owned());
            }
        }
    }
    Ok(())
}

#[cfg(not(windows))]
fn set_desktop_autostart(_enabled: bool) -> Result<(), String> {
    Err("El autoarranque del escritorio solo está disponible en Windows.".to_owned())
}

#[derive(Clone, Copy)]
struct DesktopPalette {
    bg: Color32,
    surface: Color32,
    surface_alt: Color32,
    ink: Color32,
    ink_soft: Color32,
    ink_muted: Color32,
    primary: Color32,
    primary_strong: Color32,
    cream: Color32,
    accent_text: Color32,
    gold: Color32,
    gold_bright: Color32,
    border: Color32,
    border_strong: Color32,
    forest: Color32,
    hero: Color32,
    input_bg: Color32,
    selection: Color32,
}

const LIGHT_PALETTE: DesktopPalette = DesktopPalette {
    bg: Color32::from_rgb(245, 239, 228),
    surface: Color32::from_rgb(255, 252, 246),
    surface_alt: Color32::from_rgb(238, 242, 234),
    ink: Color32::from_rgb(24, 49, 43),
    ink_soft: Color32::from_rgb(77, 98, 89),
    ink_muted: Color32::from_rgb(91, 111, 99),
    primary: Color32::from_rgb(29, 101, 85),
    primary_strong: Color32::from_rgb(21, 77, 66),
    cream: Color32::from_rgb(255, 249, 239),
    accent_text: Color32::from_rgb(168, 77, 48),
    gold: Color32::from_rgb(225, 182, 93),
    gold_bright: Color32::from_rgb(241, 209, 139),
    border: Color32::from_rgba_premultiplied(24, 49, 43, 26),
    border_strong: Color32::from_rgb(201, 204, 191),
    forest: Color32::from_rgb(20, 56, 48),
    hero: Color32::from_rgb(28, 86, 73),
    input_bg: Color32::from_rgb(248, 244, 235),
    selection: Color32::from_rgb(191, 219, 208),
};

const AMANECER_PALETTE: DesktopPalette = DesktopPalette {
    bg: Color32::from_rgb(248, 239, 231),
    surface: Color32::from_rgb(255, 252, 248),
    surface_alt: Color32::from_rgb(245, 234, 224),
    ink: Color32::from_rgb(53, 35, 30),
    ink_soft: Color32::from_rgb(110, 86, 77),
    ink_muted: Color32::from_rgb(126, 101, 90),
    primary: Color32::from_rgb(147, 75, 55),
    primary_strong: Color32::from_rgb(115, 54, 38),
    cream: Color32::from_rgb(255, 248, 239),
    accent_text: Color32::from_rgb(153, 68, 36),
    gold: Color32::from_rgb(227, 173, 92),
    gold_bright: Color32::from_rgb(244, 214, 156),
    border: Color32::from_rgba_premultiplied(53, 35, 30, 26),
    border_strong: Color32::from_rgb(207, 186, 175),
    forest: Color32::from_rgb(74, 37, 30),
    hero: Color32::from_rgb(122, 59, 44),
    input_bg: Color32::from_rgb(250, 243, 236),
    selection: Color32::from_rgb(240, 207, 189),
};

const RIO_PALETTE: DesktopPalette = DesktopPalette {
    bg: Color32::from_rgb(238, 244, 242),
    surface: Color32::from_rgb(251, 254, 253),
    surface_alt: Color32::from_rgb(232, 241, 241),
    ink: Color32::from_rgb(18, 47, 54),
    ink_soft: Color32::from_rgb(69, 98, 106),
    ink_muted: Color32::from_rgb(91, 116, 124),
    primary: Color32::from_rgb(30, 97, 112),
    primary_strong: Color32::from_rgb(18, 71, 85),
    cream: Color32::from_rgb(247, 253, 252),
    accent_text: Color32::from_rgb(34, 103, 115),
    gold: Color32::from_rgb(214, 172, 92),
    gold_bright: Color32::from_rgb(234, 210, 153),
    border: Color32::from_rgba_premultiplied(18, 47, 54, 26),
    border_strong: Color32::from_rgb(185, 204, 207),
    forest: Color32::from_rgb(16, 52, 60),
    hero: Color32::from_rgb(28, 82, 96),
    input_bg: Color32::from_rgb(240, 247, 245),
    selection: Color32::from_rgb(195, 220, 226),
};

const DARK_PALETTE: DesktopPalette = DesktopPalette {
    bg: Color32::from_rgb(14, 27, 23),
    surface: Color32::from_rgb(23, 41, 35),
    surface_alt: Color32::from_rgb(33, 54, 46),
    ink: Color32::from_rgb(243, 235, 221),
    ink_soft: Color32::from_rgb(197, 212, 202),
    ink_muted: Color32::from_rgb(159, 180, 167),
    primary: Color32::from_rgb(126, 187, 159),
    primary_strong: Color32::from_rgb(162, 213, 189),
    cream: Color32::from_rgb(255, 249, 239),
    accent_text: Color32::from_rgb(240, 174, 132),
    gold: Color32::from_rgb(216, 178, 95),
    gold_bright: Color32::from_rgb(233, 190, 120),
    border: Color32::from_rgba_premultiplied(212, 228, 218, 26),
    border_strong: Color32::from_rgb(65, 92, 81),
    forest: Color32::from_rgb(11, 36, 30),
    hero: Color32::from_rgb(23, 70, 57),
    input_bg: Color32::from_rgb(18, 35, 29),
    selection: Color32::from_rgb(54, 92, 78),
};

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
#[repr(u8)]
enum DesktopTheme {
    Selva = 0,
    Amanecer = 1,
    Rio = 2,
    Noche = 3,
}

impl DesktopTheme {
    const ALL: [Self; 4] = [Self::Selva, Self::Amanecer, Self::Rio, Self::Noche];

    fn name(self) -> &'static str {
        match self {
            Self::Selva => "selva",
            Self::Amanecer => "amanecer",
            Self::Rio => "rio",
            Self::Noche => "noche",
        }
    }

    fn label(self) -> &'static str {
        match self {
            Self::Selva => "Selva",
            Self::Amanecer => "Amanecer",
            Self::Rio => "Río",
            Self::Noche => "Noche",
        }
    }

    fn description(self) -> &'static str {
        match self {
            Self::Selva => "Verde bosque y papel cálido. La atmósfera original.",
            Self::Amanecer => "Terracota y crema: una mañana lenta, sin prisa.",
            Self::Rio => "Agua fría y niebla: calma azul verde para mirar lejos.",
            Self::Noche => "Verdes profundos y luz de luna para cuando baja el día.",
        }
    }

    fn is_dark(self) -> bool {
        matches!(self, Self::Noche)
    }

    fn from_name(name: &str) -> Option<Self> {
        let normalized = name.trim().to_lowercase();
        match normalized.as_str() {
            "selva" => Some(Self::Selva),
            "amanecer" => Some(Self::Amanecer),
            "rio" | "río" => Some(Self::Rio),
            "noche" => Some(Self::Noche),
            _ => None,
        }
    }

    fn from_id(id: u8) -> Self {
        match id {
            1 => Self::Amanecer,
            2 => Self::Rio,
            3 => Self::Noche,
            _ => Self::Selva,
        }
    }
}

static DESKTOP_THEME: AtomicU8 = AtomicU8::new(DesktopTheme::Selva as u8);
static DESKTOP_REDUCE_MOTION: AtomicBool = AtomicBool::new(false);

fn desktop_theme() -> DesktopTheme {
    DesktopTheme::from_id(DESKTOP_THEME.load(Ordering::Relaxed))
}

fn desktop_reduce_motion() -> bool {
    DESKTOP_REDUCE_MOTION.load(Ordering::Relaxed)
}

fn desktop_palette() -> DesktopPalette {
    match desktop_theme() {
        DesktopTheme::Selva => LIGHT_PALETTE,
        DesktopTheme::Amanecer => AMANECER_PALETTE,
        DesktopTheme::Rio => RIO_PALETTE,
        DesktopTheme::Noche => DARK_PALETTE,
    }
}
fn desktop_is_dark() -> bool {
    desktop_theme().is_dark()
}
fn bg() -> Color32 { desktop_palette().bg }
fn surface() -> Color32 { desktop_palette().surface }
fn surface_alt() -> Color32 { desktop_palette().surface_alt }
fn ink() -> Color32 { desktop_palette().ink }
fn ink_soft() -> Color32 { desktop_palette().ink_soft }
fn ink_muted() -> Color32 { desktop_palette().ink_muted }
fn primary() -> Color32 { desktop_palette().primary }
fn primary_strong() -> Color32 { desktop_palette().primary_strong }
fn cream() -> Color32 { desktop_palette().cream }
fn accent_text() -> Color32 { desktop_palette().accent_text }
fn gold() -> Color32 { desktop_palette().gold }
fn gold_bright() -> Color32 { desktop_palette().gold_bright }
fn border() -> Color32 { desktop_palette().border }
fn border_strong() -> Color32 { desktop_palette().border_strong }
fn forest() -> Color32 { desktop_palette().forest }
fn hero() -> Color32 { desktop_palette().hero }
fn input_bg() -> Color32 { desktop_palette().input_bg }

fn ff(name: &str, size: f32) -> FontId {
    FontId::new(size, FontFamily::Name(name.into()))
}
fn fraunces(size: f32) -> FontId {
    ff("Fraunces", size)
}
fn fraunces_italic(size: f32) -> FontId {
    ff("FrauncesItalic", size)
}
fn manrope_semibold(size: f32) -> FontId {
    ff("ManropeSemiBold", size)
}
fn manrope_bold(size: f32) -> FontId {
    ff("ManropeBold", size)
}
fn manrope_extra(size: f32) -> FontId {
    ff("ManropeExtraBold", size)
}
fn body(size: f32) -> FontId {
    ff("Manrope", size)
}

fn setup_theme(ctx: &egui::Context) {
    let mut fonts = FontDefinitions::default();
    let mut add = |key: &str, bytes: &'static [u8]| {
        fonts
            .font_data
            .insert(key.to_owned(), Arc::new(FontData::from_static(bytes)));
    };
    add("Fraunces", include_bytes!("../assets/fonts/Fraunces-normal-500.ttf"));
    add("FrauncesSemi", include_bytes!("../assets/fonts/Fraunces-normal-600.ttf"));
    add("FrauncesItalic", include_bytes!("../assets/fonts/Fraunces-italic-500.ttf"));
    add("FrauncesSemiItalic", include_bytes!("../assets/fonts/Fraunces-italic-600.ttf"));
    add("Manrope", include_bytes!("../assets/fonts/Manrope-normal-400.ttf"));
    add("ManropeMedium", include_bytes!("../assets/fonts/Manrope-normal-500.ttf"));
    add("ManropeSemiBold", include_bytes!("../assets/fonts/Manrope-normal-600.ttf"));
    add("ManropeBold", include_bytes!("../assets/fonts/Manrope-normal-700.ttf"));
    add("ManropeExtraBold", include_bytes!("../assets/fonts/Manrope-normal-800.ttf"));

    fonts.families.insert(
        FontFamily::Name("Fraunces".into()),
        vec!["Fraunces".into(), "Manrope".into()],
    );
    fonts.families.insert(
        FontFamily::Name("FrauncesSemi".into()),
        vec!["FrauncesSemi".into(), "Manrope".into()],
    );
    fonts.families.insert(
        FontFamily::Name("FrauncesItalic".into()),
        vec!["FrauncesItalic".into(), "Manrope".into()],
    );
    fonts.families.insert(
        FontFamily::Name("FrauncesSemiItalic".into()),
        vec!["FrauncesSemiItalic".into(), "Manrope".into()],
    );
    fonts.families.insert(
        FontFamily::Name("ManropeMedium".into()),
        vec!["ManropeMedium".into(), "Manrope".into()],
    );
    fonts.families.insert(
        FontFamily::Name("ManropeSemiBold".into()),
        vec!["ManropeSemiBold".into(), "Manrope".into()],
    );
    fonts.families.insert(
        FontFamily::Name("ManropeBold".into()),
        vec!["ManropeBold".into(), "Manrope".into()],
    );
    fonts.families.insert(
        FontFamily::Name("ManropeExtraBold".into()),
        vec!["ManropeExtraBold".into(), "Manrope".into()],
    );
    if let Some(proportional) = fonts.families.get_mut(&FontFamily::Proportional) {
        proportional.insert(0, "Manrope".into());
    }
    ctx.set_fonts(fonts);
    apply_desktop_visuals(ctx);
}

fn apply_desktop_visuals(ctx: &egui::Context) {
    let dark = desktop_is_dark();
    let animation_time = if desktop_reduce_motion() {
        0.0
    } else {
        egui::Style::default().animation_time
    };
    ctx.set_theme(if dark {
        egui::ThemePreference::Dark
    } else {
        egui::ThemePreference::Light
    });
    ctx.all_styles_mut(|style| {
        style.visuals = if dark {
            egui::Visuals::dark()
        } else {
            egui::Visuals::light()
        };
        style.spacing.item_spacing = vec2(8.0, 8.0);
        style.spacing.button_padding = vec2(10.0, 6.0);
        style.animation_time = animation_time;
        style.visuals.panel_fill = bg();
        style.visuals.window_fill = surface();
        style.visuals.extreme_bg_color = input_bg();
        style.visuals.override_text_color = Some(ink());
        style.visuals.selection.bg_fill = desktop_palette().selection;
        style.visuals.selection.stroke = Stroke::new(1.0, primary());
        style.visuals.widgets.inactive.bg_stroke = Stroke::new(1.0, border_strong());
        style.visuals.widgets.hovered.bg_stroke = Stroke::new(1.0, primary());
        style.visuals.widgets.active.bg_stroke = Stroke::new(1.0, primary());
        style.visuals.widgets.inactive.corner_radius = CornerRadius::same(12);
        style.visuals.widgets.hovered.corner_radius = CornerRadius::same(12);
        style.visuals.widgets.active.corner_radius = CornerRadius::same(12);
    });
}

fn set_desktop_reduce_motion(ctx: &egui::Context, enabled: bool) {
    DESKTOP_REDUCE_MOTION.store(enabled, Ordering::Relaxed);
    apply_desktop_visuals(ctx);
    ctx.request_repaint();
}

fn set_desktop_theme(ctx: &egui::Context, theme: DesktopTheme) {
    DESKTOP_THEME.store(theme as u8, Ordering::Relaxed);
    apply_desktop_visuals(ctx);
    ctx.request_repaint();
}

fn set_desktop_dark_theme(ctx: &egui::Context, enabled: bool) {
    set_desktop_theme(
        ctx,
        if enabled { DesktopTheme::Noche } else { DesktopTheme::Selva },
    );
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Screen {
    Today,
    Habits,
    Progress,
    Diary,
    Devices,
}

#[derive(Clone, Serialize, Deserialize)]
struct DesktopReminder {
    id: u64,
    habit_id: i64,
    hour: u32,
    minute: u32,
}

impl DesktopReminder {
    fn time_label(&self) -> String {
        format!("{:02}:{:02}", self.hour, self.minute)
    }
}

fn reminder_has_arrived(reminder: &DesktopReminder, now_minutes: u32) -> bool {
    now_minutes >= reminder.hour * 60 + reminder.minute
}

const REMINDER_SNOOZE_SECONDS: i64 = 10 * 60;

fn reminder_is_snoozed(snoozed_until: Option<i64>, now_timestamp: i64) -> bool {
    snoozed_until
        .map(|until| now_timestamp < until)
        .unwrap_or(false)
}

#[derive(Clone)]
struct ReminderAlert {
    reminder_id: u64,
    habit_id: i64,
    habit_name: String,
    time_label: String,
}

#[derive(Clone)]
struct LogUndo {
    habit_id: i64,
    day: NaiveDate,
    previous: Option<f64>,
    habit_name: String,
}

struct AstroniumApp {
    repo: Repository,
    state: AppState,
    db_path: PathBuf,
    host: Option<HostServer>,
    host_generation_seen: u64,
    pairing_qr_payload: String,
    pairing_qr_texture: Option<TextureHandle>,
    yape_qr_texture: Option<TextureHandle>,
    screen: Screen,
    period_index: usize,
    distribution_habit_id: Option<i64>,
    show_add_form: bool,
    new_name: String,
    new_mode: EntryMode,
    new_unit: String,
    new_target: String,
    new_error: Option<String>,
    editing_habit_id: Option<i64>,
    editing_icon: Option<String>,
    editing_color: Option<String>,
    new_schedule_mask: u32,
    new_weekly_target: u32,
    new_goal_direction: GoalDirection,
    editing_step: Option<f64>,
    delete_habit_confirm: Option<i64>,
    selected_day: NaiveDate,
    diary_body: String,
    diary_tags: String,
    diary_editing: bool,
    diary_search: String,
    diary_photo_path: String,
    diary_photo_error: Option<String>,
    photo_textures: HashMap<String, TextureHandle>,
    backup_folder: String,
    backup_enabled: bool,
    backup_frequency_hours: i64,
    backup_retention: usize,
    backup_import_path: String,
    backup_password: String,
    pending_import: Option<(BackupBundle, ImportSummary)>,
    backup_feedback: Option<String>,
    backup_error: Option<String>,
    last_backup_check: Instant,
    reminders: Vec<DesktopReminder>,
    reminder_habit_id: Option<i64>,
    reminder_hour: String,
    reminder_minute: String,
    reminder_error: Option<String>,
    reminder_fired: HashMap<u64, String>,
    reminder_snoozed_until: HashMap<u64, i64>,
    last_reminder_check: Instant,
    reminder_alerts: Vec<ReminderAlert>,
    last_log_undo: Option<LogUndo>,
    log_note_drafts: HashMap<i64, String>,
    log_time_drafts: HashMap<i64, String>,
    log_tags_drafts: HashMap<i64, String>,
    log_detail_error: Option<String>,
    storage_notice: Option<String>,
    update_running: bool,
    update_available: Option<String>,
    update_message: Option<String>,
    update_error: Option<String>,
    update_slot: Option<DesktopUpdateSlot>,
    autostart_enabled: bool,
    autostart_feedback: Option<String>,
}

fn toggle_schedule_day(mask: u32, day: usize) -> u32 {
    let current = if mask == 0 { 0x7f } else { mask & 0x7f };
    let next = current ^ (1u32 << day);
    if next == 0 {
        mask
    } else if next == 0x7f {
        0
    } else {
        next
    }
}

impl AstroniumApp {
    fn new(cc: &eframe::CreationContext<'_>) -> Self {
        setup_theme(&cc.egui_ctx);
        let (mut repo, db_path, storage_notice) = open_app_storage();
        let stored_theme = repo
            .meta_get("theme")
            .ok()
            .flatten()
            .and_then(|name| DesktopTheme::from_name(&name));
        let env_theme = std::env::var("ASTRONIUM_THEME")
            .ok()
            .and_then(|name| DesktopTheme::from_name(&name));
        let dark_theme = repo
            .meta_get("dark_theme")
            .ok()
            .flatten()
            .as_deref()
            == Some("1")
            || std::env::var("ASTRONIUM_DARK").map(|v| v == "1").unwrap_or(false);
        let theme = env_theme
            .or(stored_theme)
            .unwrap_or(if dark_theme { DesktopTheme::Noche } else { DesktopTheme::Selva });
        set_desktop_theme(&cc.egui_ctx, theme);
        let reduce_motion = repo
            .meta_get("reduce_motion")
            .ok()
            .flatten()
            .as_deref()
            == Some("1")
            || std::env::var("ASTRONIUM_REDUCE_MOTION")
                .map(|value| value == "1")
                .unwrap_or(false);
        set_desktop_reduce_motion(&cc.egui_ctx, reduce_motion);
        let reminders: Vec<DesktopReminder> = repo
            .meta_get("desktop_reminders")
            .ok()
            .flatten()
            .and_then(|raw| serde_json::from_str(&raw).ok())
            .unwrap_or_default();
        let reminder_fired: HashMap<u64, String> = repo
            .meta_get("desktop_reminders_fired")
            .ok()
            .flatten()
            .and_then(|raw| serde_json::from_str(&raw).ok())
            .unwrap_or_default();
        let reminder_snoozed_until: HashMap<u64, i64> = repo
            .meta_get("desktop_reminders_snoozed")
            .ok()
            .flatten()
            .and_then(|raw| serde_json::from_str(&raw).ok())
            .unwrap_or_default();
        let autostart_enabled = repo
            .meta_get("autostart_windows")
            .ok()
            .flatten()
            .as_deref()
            == Some("1");
        let today = Local::now().date_naive();
        if std::env::var_os("ASTRONIUM_DEMO").is_some() {
            let _ = repo.ensure_demo_data(today);
        }
        let state = repo.load_state(today).unwrap_or_else(|_| AppState::new(today));
        let screen = match std::env::var("ASTRONIUM_START_SCREEN")
            .unwrap_or_default()
            .to_lowercase()
            .as_str()
        {
            "habits" => Screen::Habits,
            "progress" => Screen::Progress,
            "diary" => Screen::Diary,
            "devices" => Screen::Devices,
            _ => Screen::Today,
        };
        let reminder_habit_id = if std::env::var("ASTRONIUM_OPEN_REMINDERS")
            .map(|value| value == "1")
            .unwrap_or(false)
        {
            state.active_habits().next().map(|habit| habit.id)
        } else {
            None
        };
        let mut app = Self {
            repo,
            state,
            db_path: db_path.clone(),
            host: None,
            host_generation_seen: 0,
            pairing_qr_payload: String::new(),
            pairing_qr_texture: None,
            yape_qr_texture: None,
            screen,
            period_index: 1,
            distribution_habit_id: None,
            show_add_form: false,
            new_name: String::new(),
            new_mode: EntryMode::Check,
            new_unit: String::new(),
            new_target: String::new(),
            new_error: None,
            editing_habit_id: None,
            editing_icon: None,
            editing_color: None,
            new_schedule_mask: 0,
            new_weekly_target: 0,
            new_goal_direction: GoalDirection::AtLeast,
            editing_step: None,
            delete_habit_confirm: None,
            selected_day: today,
            diary_body: String::new(),
            diary_tags: String::new(),
            diary_editing: false,
            diary_search: String::new(),
            diary_photo_path: String::new(),
            diary_photo_error: None,
            photo_textures: HashMap::new(),
            backup_folder: backup_ops::default_backup_folder().display().to_string(),
            backup_enabled: false,
            backup_frequency_hours: 24,
            backup_retention: 7,
            backup_import_path: String::new(),
            backup_password: String::new(),
            pending_import: None,
            backup_feedback: None,
            backup_error: None,
            last_backup_check: Instant::now(),
            reminders,
            reminder_habit_id,
            reminder_hour: "9".into(),
            reminder_minute: "00".into(),
            reminder_error: None,
            reminder_fired,
            reminder_snoozed_until,
            last_reminder_check: Instant::now(),
            reminder_alerts: Vec::new(),
            last_log_undo: None,
            log_note_drafts: HashMap::new(),
            log_time_drafts: HashMap::new(),
            log_tags_drafts: HashMap::new(),
            log_detail_error: None,
            storage_notice,
            update_running: false,
            update_available: None,
            update_message: None,
            update_error: None,
            update_slot: None,
            autostart_enabled,
            autostart_feedback: None,
        };
        let _ = app.repo.queue_baseline_operations();
        app.load_diary_fields(today);
        app.load_backup_settings();
        let wake_ctx = cc.egui_ctx.clone();
        app.host = Some(HostServer::start_with_wakeup(
            db_path,
            Some(Arc::new(move || wake_ctx.request_repaint())),
        ));
        app.maybe_auto_backup();
        if std::env::var("ASTRONIUM_FORCE_REMINDER_CHECK")
            .map(|value| value == "1")
            .unwrap_or(false)
        {
            app.last_reminder_check = Instant::now() - std::time::Duration::from_secs(30);
        }
        match std::env::var("ASTRONIUM_OPEN_ADD_HABIT").as_deref() {
            Ok("1") => {
                app.screen = Screen::Habits;
                app.show_add_form = true;
            }
            Ok("numeric") => {
                app.screen = Screen::Habits;
                app.show_add_form = true;
                app.new_mode = EntryMode::Quantity;
                app.new_unit = "veces".into();
                app.new_target = "8".into();
                app.new_goal_direction = GoalDirection::AtMost;
            }
            Ok("weekly") => {
                app.screen = Screen::Habits;
                app.show_add_form = true;
                app.new_weekly_target = 3;
            }
            _ => {}
        }
        if std::env::var("ASTRONIUM_OPEN_EDIT_HABIT")
            .map(|value| value == "1")
            .unwrap_or(false)
        {
            app.screen = Screen::Habits;
            if let Some(habit_id) = app.state.habits.first().map(|habit| habit.id) {
                app.begin_edit_habit(habit_id);
            }
        }
        app
    }

    fn reload(&mut self) {
        if let Ok(state) = self.repo.load_state(self.state.today) {
            self.state = state;
        }
    }

    fn load_diary_fields(&mut self, day: NaiveDate) {
        self.selected_day = day;
        if let Some(entry) = self.state.diary.get(&day) {
            self.diary_body = entry.body.clone();
            self.diary_tags = entry.tags.join(", ");
        } else {
            self.diary_body.clear();
            self.diary_tags.clear();
        }
        self.diary_editing = false;
    }

    fn select_day(&mut self, day: NaiveDate) {
        if day != self.selected_day {
            self.load_diary_fields(day);
        }
    }

    fn toggle_habit(&mut self, habit_id: i64) {
        let Some(habit) = self.state.habits.iter().find(|h| h.id == habit_id).cloned() else {
            return;
        };
        let today = self.state.today;
        let previous = self.state.value_on(habit.id, today);
        let result = if habit.is_numeric() {
            self.repo.add_step(&habit, today)
        } else {
            let done = habit.is_complete(previous);
            self.repo.set_check(habit.id, today, !done)
        };
        if result.is_ok() {
            self.last_log_undo = Some(LogUndo {
                habit_id: habit.id,
                day: today,
                previous,
                habit_name: habit.name.clone(),
            });
        }
        self.reload();
    }

    fn undo_last_log(&mut self) {
        let Some(undo) = self.last_log_undo.take() else {
            return;
        };
        let _ = self.repo.set_log_value(undo.habit_id, undo.day, undo.previous);
        self.reload();
    }

    fn submit_habit(&mut self) {
        let name = self.new_name.trim().to_string();
        if name.is_empty() {
            self.new_error = Some("Ponle un nombre al hábito.".into());
            return;
        }
        let target = if self.new_target.trim().is_empty() {
            None
        } else {
            match self.new_target.trim().replace(',', ".").parse::<f64>() {
                Ok(value) if value > 0.0 => Some(value),
                _ => {
                    self.new_error = Some("La meta debe ser un número mayor que cero.".into());
                    return;
                }
            }
        };
        let mode = self.new_mode;
        let unit = if mode == EntryMode::Check {
            String::new()
        } else if self.new_unit.trim().is_empty() {
            match mode {
                EntryMode::Quantity => "veces",
                EntryMode::Duration => "min",
                EntryMode::Scale => "nivel",
                EntryMode::Check => "",
            }
            .to_string()
        } else {
            self.new_unit.trim().to_string()
        };
        let editing = self.editing_habit_id;
        let step = if editing.is_some() {
            self.editing_step.unwrap_or(if mode == EntryMode::Duration { 5.0 } else { 1.0 })
        } else if mode == EntryMode::Duration {
            5.0
        } else {
            1.0
        };
        let default_icon = match mode {
            EntryMode::Check => "leaf",
            EntryMode::Quantity => "drop",
            EntryMode::Duration => "book",
            EntryMode::Scale => "moon",
        };
        let default_color = match mode {
            EntryMode::Check => "sage",
            EntryMode::Quantity => "sky",
            EntryMode::Duration => "peach",
            EntryMode::Scale => "lilac",
        };
        let icon = self
            .editing_icon
            .as_deref()
            .unwrap_or(default_icon)
            .to_string();
        let color = self
            .editing_color
            .as_deref()
            .unwrap_or(default_color)
            .to_string();
        let result = if let Some(id) = editing {
            self.repo
                .update_habit(id, &name, mode, &unit, target, step, &icon, &color)
                .and_then(|_| self.repo.set_habit_schedule_mask(id, self.new_schedule_mask))
                .and_then(|_| self.repo.set_habit_weekly_target(id, self.new_weekly_target))
                .and_then(|_| self.repo.set_habit_goal_direction(id, self.new_goal_direction))
        } else {
            self.repo
                .add_habit_with_schedule(
                    &name,
                    mode,
                    &unit,
                    target,
                    step,
                    &icon,
                    &color,
                    self.new_schedule_mask,
                    self.new_weekly_target,
                    self.new_goal_direction,
                )
                .map(|_| ())
        };
        match result {
            Ok(_) => {
                self.reset_habit_form();
                self.reload();
            }
            Err(error) => self.new_error = Some(format!("No se pudo guardar: {error}")),
        }
    }

    fn reset_habit_form(&mut self) {
        self.show_add_form = false;
        self.new_name.clear();
        self.new_unit.clear();
        self.new_target.clear();
        self.new_mode = EntryMode::Check;
        self.new_error = None;
        self.editing_habit_id = None;
        self.editing_icon = None;
        self.editing_color = None;
        self.new_schedule_mask = 0;
        self.new_weekly_target = 0;
        self.new_goal_direction = GoalDirection::AtLeast;
        self.editing_step = None;
    }

    fn begin_edit_habit(&mut self, habit_id: i64) {
        let Some(habit) = self.state.habits.iter().find(|h| h.id == habit_id).cloned() else {
            return;
        };
        self.editing_habit_id = Some(habit.id);
        self.editing_icon = Some(habit.icon_key.clone());
        self.editing_color = Some(habit.color_key.clone());
        self.new_schedule_mask = habit.schedule_mask;
        self.new_weekly_target = habit.weekly_target;
        self.new_goal_direction = habit.goal_direction;
        self.editing_step = Some(habit.step);
        self.new_name = habit.name.clone();
        self.new_mode = habit.entry_mode;
        self.new_unit = habit.unit.clone();
        self.new_target = habit.target.map(format_value).unwrap_or_default();
        self.new_error = None;
        self.show_add_form = true;
        self.delete_habit_confirm = None;
    }

    fn set_habit_archived(&mut self, habit_id: i64, archived: bool) {
        if self.repo.set_habit_archived(habit_id, archived).is_ok() {
            self.reload();
            if self
                .editing_habit_id
                .is_some_and(|editing| editing == habit_id)
            {
                self.reset_habit_form();
            }
        }
    }

    fn set_habit_paused(&mut self, habit_id: i64, paused: bool) {
        if self.repo.set_habit_paused(habit_id, paused).is_ok() {
            self.reload();
        }
    }

    fn delete_habit(&mut self, habit_id: i64) {
        if self.repo.delete_habit(habit_id).is_ok() {
            self.remove_desktop_reminders_for_habit(habit_id);
            self.reload();
            self.delete_habit_confirm = None;
            if self
                .editing_habit_id
                .is_some_and(|editing| editing == habit_id)
            {
                self.reset_habit_form();
            }
        }
    }

    fn save_diary(&mut self) {
        let tags: Vec<String> = self
            .diary_tags
            .split(|c: char| c == ',' || c == '#')
            .map(|t| t.trim().trim_start_matches('#').to_lowercase())
            .filter(|t| !t.is_empty())
            .collect();
        let day = self.selected_day;
        if self.repo.save_diary(day, &self.diary_body, &tags).is_ok() {
            self.reload();
            self.load_diary_fields(day);
        }
    }

    fn add_diary_photo_from_path(&mut self) {
        let photo_count = self
            .state
            .diary
            .get(&self.selected_day)
            .map(|entry| entry.photos.len())
            .unwrap_or(0);
        if photo_count >= MAX_DIARY_PHOTOS {
            self.diary_photo_error =
                Some("Una página puede llevar hasta tres fotos. Quita una para añadir otra.".into());
            return;
        }
        let text = self.diary_photo_path.trim().to_string();
        if text.is_empty() {
            self.diary_photo_error = Some("Escribe la ruta de una imagen JPG o PNG.".into());
            return;
        }
        let photos_dir = photo_ops::photos_dir_for_db(&self.db_path);
        let result = photo_ops::import_photo_file(Path::new(&text), &photos_dir)
            .and_then(|hash| {
                self.repo
                    .add_diary_photo(self.selected_day, &hash)
                    .map_err(|e| e.to_string())
            });
        match result {
            Ok(()) => {
                self.diary_photo_path.clear();
                self.diary_photo_error = None;
                self.reload();
            }
            Err(error) => self.diary_photo_error = Some(error),
        }
    }

    fn reset_demo(&mut self) {
        let today = Local::now().date_naive();
        if self.repo.reset_demo(today).is_ok() {
            self.reload();
            self.selected_day = today;
            self.load_diary_fields(today);
            self.show_add_form = false;
            self.diary_editing = false;
            let pair_code = self.repo.get_or_create_pair_code().ok();
            let server_id = self.repo.get_or_create_device_id().ok();
            let token = self.repo.get_or_create_host_token().ok();
            if let Some(host) = self.host.as_mut() {
                if let Some(code) = pair_code {
                    host.pair_code = code;
                }
                if let Some(id) = server_id {
                    host.server_id = id;
                }
                if let Some(token) = token {
                    host.token = token;
                }
            }
            self.reminders.clear();
            self.reminder_fired.clear();
            self.log_note_drafts.clear();
            self.log_time_drafts.clear();
            self.log_tags_drafts.clear();
            self.log_detail_error = None;
            self.reminder_snoozed_until.clear();
            self.reminder_habit_id = None;
            self.reminder_error = None;
        }
    }

    fn save_desktop_reminders(&mut self) {
        if let Ok(raw) = serde_json::to_string(&self.reminders) {
            let _ = self.repo.meta_set("desktop_reminders", &raw);
        }
        if let Ok(raw) = serde_json::to_string(&self.reminder_fired) {
            let _ = self
                .repo
                .meta_set("desktop_reminders_fired", &raw);
        }
        if let Ok(raw) = serde_json::to_string(&self.reminder_snoozed_until) {
            let _ = self
                .repo
                .meta_set("desktop_reminders_snoozed", &raw);
        }
    }

    fn add_desktop_reminder(&mut self, habit_id: i64) {
        let hour = self.reminder_hour.trim().parse::<u32>().ok();
        let minute = self.reminder_minute.trim().parse::<u32>().ok();
        let Some(hour) = hour.filter(|h| *h <= 23) else {
            self.reminder_error = Some("La hora debe estar entre 0 y 23.".into());
            return;
        };
        let Some(minute) = minute.filter(|m| *m <= 59) else {
            self.reminder_error = Some("Los minutos deben estar entre 0 y 59.".into());
            return;
        };
        if self
            .reminders
            .iter()
            .any(|r| r.habit_id == habit_id && r.hour == hour && r.minute == minute)
        {
            self.reminder_error = Some("Ese recordatorio ya existe.".into());
            return;
        }
        let id = self.reminders.iter().map(|r| r.id).max().unwrap_or(0) + 1;
        self.reminders.push(DesktopReminder {
            id,
            habit_id,
            hour,
            minute,
        });
        // A reminder created after its time does not pop up immediately today.
        self.reminder_fired
            .insert(id, Local::now().date_naive().to_string());
        self.reminder_error = None;
        self.save_desktop_reminders();
    }

    fn remove_desktop_reminder(&mut self, reminder_id: u64) {
        self.reminders.retain(|r| r.id != reminder_id);
        self.reminder_fired.remove(&reminder_id);
        self.reminder_snoozed_until.remove(&reminder_id);
        self.save_desktop_reminders();
    }

    fn remove_desktop_reminders_for_habit(&mut self, habit_id: i64) {
        let removed: Vec<u64> = self
            .reminders
            .iter()
            .filter(|r| r.habit_id == habit_id)
            .map(|r| r.id)
            .collect();
        if removed.is_empty() {
            return;
        }
        self.reminders.retain(|r| r.habit_id != habit_id);
        for id in removed {
            self.reminder_fired.remove(&id);
            self.reminder_snoozed_until.remove(&id);
        }
        if self.reminder_habit_id == Some(habit_id) {
            self.reminder_habit_id = None;
        }
        self.save_desktop_reminders();
    }

    fn check_desktop_reminders(&mut self) {
        let now = Local::now();
        let today = now.date_naive();
        let date_key = today.to_string();
        let now_minutes = now.hour() * 60 + now.minute();
        let state = self.state.clone();
        let snapshot = self.reminders.clone();
        let mut changed = false;
        let now_timestamp = now.timestamp();
        for reminder in snapshot {
            let snoozed_until = self.reminder_snoozed_until.get(&reminder.id).copied();
            if reminder_is_snoozed(snoozed_until, now_timestamp) {
                continue;
            }
            if snoozed_until.is_some() {
                self.reminder_snoozed_until.remove(&reminder.id);
                changed = true;
            }
            if self.reminder_fired.get(&reminder.id).map(String::as_str) == Some(date_key.as_str()) {
                continue;
            }
            if !reminder_has_arrived(&reminder, now_minutes) {
                continue;
            }
            let Some(habit) = state.habits.iter().find(|h| h.id == reminder.habit_id) else {
                continue;
            };
            if habit.archived
                || habit.paused
                || !habit.runs_on(today)
                || state.weekly_quota_met(habit, today)
                || habit.is_complete(state.value_on(habit.id, today))
            {
                self.reminder_fired.insert(reminder.id, date_key.clone());
                changed = true;
                continue;
            }
            self.reminder_alerts.push(ReminderAlert {
                reminder_id: reminder.id,
                habit_id: habit.id,
                habit_name: habit.name.clone(),
                time_label: reminder.time_label(),
            });
            if std::env::var_os("EFRAME_SCREENSHOT_TO").is_none()
                && std::env::var_os("ASTRONIUM_DISABLE_NATIVE_NOTIFY").is_none()
            {
                let body = if habit.is_numeric() {
                    "Tu recordatorio diario sigue pendiente. Ábrelo para sumar un paso."
                } else {
                    "Tu recordatorio diario sigue pendiente. ¿Lo marcamos como hecho?"
                };
                let shown = native_notifications::show(
                    &format!("Astronium · {}", habit.name),
                    &format!("{} · {}", reminder.time_label(), body),
                );
                println!(
                    "[recordatorio] bandeja del sistema: {}",
                    if shown { "mostrada" } else { "no disponible" }
                );
            }
            self.reminder_fired.insert(reminder.id, date_key.clone());
            changed = true;
        }
        if changed {
            self.save_desktop_reminders();
        }
    }

    fn load_backup_settings(&mut self) {
        if let Ok(Some(folder)) = self.repo.meta_get("backup_folder") {
            if !folder.trim().is_empty() {
                self.backup_folder = folder;
            }
        }
        self.backup_enabled = self
            .repo
            .meta_get("backup_enabled")
            .ok()
            .flatten()
            .as_deref()
            == Some("1");
        if let Ok(Some(value)) = self.repo.meta_get("backup_frequency_hours") {
            if let Ok(hours) = value.parse::<i64>() {
                if matches!(hours, 6 | 24 | 168) {
                    self.backup_frequency_hours = hours;
                }
            }
        }
        if let Ok(Some(value)) = self.repo.meta_get("backup_retention") {
            if let Ok(retention) = value.parse::<usize>() {
                if matches!(retention, 5 | 10 | 20) {
                    self.backup_retention = retention;
                }
            }
        }
        if self.backup_import_path.trim().is_empty() {
            if let Some(latest) = backup_ops::latest_snapshot(Path::new(self.backup_folder.trim())) {
                self.backup_import_path = latest.display().to_string();
            }
        }
    }

    fn persist_backup_settings(&mut self) {
        let _ = self.repo.meta_set("backup_folder", self.backup_folder.trim());
        let _ = self
            .repo
            .meta_set("backup_enabled", if self.backup_enabled { "1" } else { "0" });
        let _ = self
            .repo
            .meta_set("backup_frequency_hours", &self.backup_frequency_hours.to_string());
        let _ = self
            .repo
            .meta_set("backup_retention", &self.backup_retention.to_string());
    }

    fn run_backup_now(&mut self) {
        let folder = PathBuf::from(self.backup_folder.trim());
        let photos_dir = photo_ops::photos_dir_for_db(&self.db_path);
        match backup_ops::write_snapshot(
            &self.repo,
            &photos_dir,
            &folder,
            self.backup_retention,
        ) {
            Ok(path) => {
                let now = Local::now().timestamp();
                let _ = self.repo.meta_set("last_backup_at", &now.to_string());
                self.backup_feedback = Some(format!("Copia guardada: {}", path.display()));
                self.backup_error = None;
            }
            Err(error) => {
                self.backup_error = Some(error);
                self.backup_feedback = None;
            }
        }
    }

    fn maybe_auto_backup(&mut self) {
        if !self.backup_enabled {
            return;
        }
        if self.backup_folder.trim().is_empty() {
            self.backup_error = Some("Elige una carpeta para el respaldo automático.".into());
            return;
        }
        let last = self
            .repo
            .meta_get("last_backup_at")
            .ok()
            .flatten()
            .and_then(|v| v.parse::<i64>().ok())
            .unwrap_or(0);
        let frequency_seconds = self.backup_frequency_hours.max(1) * 3600;
        if Local::now().timestamp() - last < frequency_seconds {
            return;
        }
        self.run_backup_now();
    }

    fn run_encrypted_backup_export(&mut self) {
        let folder = PathBuf::from(self.backup_folder.trim());
        let photos_dir = photo_ops::photos_dir_for_db(&self.db_path);
        match backup_ops::write_encrypted_snapshot(
            &self.repo,
            &photos_dir,
            &folder,
            self.backup_retention,
            &self.backup_password,
        ) {
            Ok(path) => {
                self.backup_feedback = Some(format!(
                    "Copia cifrada guardada: {}. Sin la contraseña no se puede recuperar.",
                    path.display()
                ));
                self.backup_import_path = path.display().to_string();
                self.backup_error = None;
            }
            Err(error) => {
                self.backup_error = Some(error);
                self.backup_feedback = None;
            }
        }
    }

    fn run_csv_export(&mut self) {
        let folder = PathBuf::from(self.backup_folder.trim());
        match backup_ops::write_csv_export(&self.repo, &folder) {
            Ok(paths) => {
                self.backup_feedback = Some(format!(
                    "Exportadas 3 tablas CSV a {} (hábitos, registros y diario).",
                    folder.display()
                ));
                self.backup_error = None;
                self.backup_import_path = self
                    .backup_import_path
                    .trim()
                    .to_string();
                let _ = paths;
            }
            Err(error) => {
                self.backup_error = Some(error);
                self.backup_feedback = None;
            }
        }
    }

    fn review_import(&mut self) {
        let text = self.backup_import_path.trim().to_string();
        if text.is_empty() {
            self.backup_error = Some("Escribe la ruta del archivo JSON que quieres importar.".into());
            return;
        }
        let password = self.backup_password.clone();
        match backup_ops::read_backup_with_password(Path::new(&text), Some(&password)) {
            Ok(bundle) => {
                let summary = ImportSummary {
                    habits: bundle.habits.len(),
                    logs: bundle.logs.len(),
                    diary: bundle
                        .diary
                        .iter()
                        .filter(|entry| !entry.body.trim().is_empty())
                        .count(),
                    photos: bundle.photos.len(),
                };
                self.pending_import = Some((bundle, summary));
                self.backup_error = None;
                self.backup_feedback = None;
            }
            Err(error) => {
                self.pending_import = None;
                self.backup_error = Some(error);
                self.backup_feedback = None;
            }
        }
    }

    fn confirm_import(&mut self) {
        let Some((bundle, summary)) = self.pending_import.take() else {
            return;
        };
        let photos_dir = photo_ops::photos_dir_for_db(&self.db_path);
        if let Err(error) = backup_ops::restore_photos(&bundle, &photos_dir) {
            self.backup_error = Some(error);
            self.pending_import = Some((bundle, summary));
            return;
        }
        match self.repo.import_backup_replace(&bundle) {
            Ok(imported) => {
                backup_ops::prune_unreferenced_photos(&bundle, &photos_dir);
                self.reload();
                self.load_diary_fields(self.state.today);
                self.diary_editing = false;
                self.backup_feedback = Some(format!(
                    "Copia importada: {} hábitos, {} registros, {} páginas, {} fotos.",
                    imported.habits, imported.logs, imported.diary, imported.photos
                ));
                self.backup_error = None;
                self.pending_import = None;
                self.backup_password.clear();
            }
            Err(error) => {
                self.backup_error = Some(error);
                self.pending_import = Some((bundle, summary));
            }
        }
    }
}

fn push_data_dir(candidates: &mut Vec<PathBuf>, path: PathBuf) {
    if !candidates.contains(&path) {
        candidates.push(path);
    }
}

fn data_dir_candidates() -> Vec<PathBuf> {
    let mut candidates = Vec::new();
    if let Some(custom) = std::env::var_os("ASTRONIUM_DATA_DIR") {
        push_data_dir(&mut candidates, PathBuf::from(custom));
    }
    if let Some(appdata) = std::env::var_os("APPDATA") {
        push_data_dir(&mut candidates, PathBuf::from(appdata).join("Astronium"));
    }
    if let Some(local) = std::env::var_os("LOCALAPPDATA") {
        push_data_dir(&mut candidates, PathBuf::from(local).join("Astronium"));
    }
    if let Some(profile) = std::env::var_os("USERPROFILE") {
        push_data_dir(
            &mut candidates,
            PathBuf::from(profile)
                .join("Documents")
                .join("Astronium Datos"),
        );
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(parent) = exe.parent() {
            push_data_dir(&mut candidates, parent.join("AstroniumDatos"));
        }
    }
    if let Ok(cwd) = std::env::current_dir() {
        push_data_dir(&mut candidates, cwd.join("AstroniumDatos"));
    }
    candidates
}

fn storage_notice_for(preferred_dir: &Path, chosen_db_path: &Path) -> Option<String> {
    let chosen_dir = chosen_db_path.parent().unwrap_or(chosen_db_path);
    if chosen_dir == preferred_dir {
        return None;
    }
    Some(format!(
        "Astronium no puede usar su carpeta habitual de datos. Para no perder nada, los guarda en «{}». Los próximos inicios usarán esta misma ubicación.",
        chosen_dir.display()
    ))
}

/// Opens the first available database, preferring one that already exists so a
/// previously used fallback folder is not silently replaced by a new empty
/// database. If the preferred folder is not writable (for example because an
/// OS policy denies it), the app keeps working from the user's Documents folder
/// and shows the location in a visible banner instead of hiding the failure.
fn open_app_storage() -> (Repository, PathBuf, Option<String>) {
    let explicit = std::env::var_os("ASTRONIUM_DATA_DIR").map(PathBuf::from);
    let candidates = data_dir_candidates();
    let preferred = explicit.clone().unwrap_or_else(|| {
        candidates
            .first()
            .cloned()
            .unwrap_or_else(|| PathBuf::from(".").join("Astronium"))
    });
    let mut errors: Vec<String> = Vec::new();

    // An explicitly requested folder always wins, even when an older
    // fallback database exists elsewhere.
    if let Some(dir) = &explicit {
        let db_path = dir.join("astronium.db");
        if db_path.is_file() {
            match Repository::open(&db_path) {
                Ok(repo) => return (repo, db_path, None),
                Err(error) => {
                    let notice = format!(
                        "No se pudo abrir la base de datos existente en «{}»: {error}. Para no crear datos nuevos por error, esta sesión se guardará solo en memoria. Exporta una copia antes de cerrar.",
                        db_path.display()
                    );
                    eprintln!("Astronium: {notice}");
                    return (
                        Repository::open_in_memory().expect("SQLite en memoria"),
                        db_path,
                        Some(notice),
                    );
                }
            }
        }
        match std::fs::create_dir_all(dir) {
            Ok(()) => match Repository::open(&db_path) {
                Ok(repo) => return (repo, db_path, None),
                Err(error) => errors.push(format!("{}: {error}", db_path.display())),
            },
            Err(error) => errors.push(format!("{}: {error}", dir.display())),
        }
    }

    for dir in &candidates {
        let db_path = dir.join("astronium.db");
        if !db_path.is_file() {
            continue;
        }
        match Repository::open(&db_path) {
            Ok(repo) => {
                let notice = storage_notice_for(&preferred, &db_path);
                return (repo, db_path, notice);
            }
            Err(error) => {
                let notice = format!(
                    "No se pudo abrir la base de datos existente en «{}»: {error}. Para no crear datos nuevos por error, esta sesión se guardará solo en memoria. Exporta una copia antes de cerrar.",
                    db_path.display()
                );
                eprintln!("Astronium: {notice}");
                return (
                    Repository::open_in_memory().expect("SQLite en memoria"),
                    db_path,
                    Some(notice),
                );
            }
        }
    }

    for dir in &candidates {
        if let Err(error) = std::fs::create_dir_all(dir) {
            errors.push(format!("{}: {error}", dir.display()));
            continue;
        }
        let db_path = dir.join("astronium.db");
        match Repository::open(&db_path) {
            Ok(repo) => {
                let notice = storage_notice_for(&preferred, &db_path);
                return (repo, db_path, notice);
            }
            Err(error) => {
                errors.push(format!("{}: {error}", db_path.display()));
            }
        }
    }

    let detail = errors
        .first()
        .cloned()
        .unwrap_or_else(|| "no hay una carpeta disponible".to_string());
    let notice = format!(
        "No se pudo guardar en disco ({detail}). Esta sesión se guarda solo en memoria y se perderá al cerrar; exporta una copia antes."
    );
    eprintln!("Astronium: {notice}");
    (
        Repository::open_in_memory().expect("SQLite en memoria"),
        preferred.join("astronium.db"),
        Some(notice),
    )
}

fn tone(color_key: &str) -> (Color32, Color32) {
    match color_key {
        "peach" => (Color32::from_rgb(247, 227, 216), Color32::from_rgb(181, 95, 64)),
        "sky" => (Color32::from_rgb(222, 237, 240), Color32::from_rgb(57, 123, 150)),
        "sage" => (Color32::from_rgb(225, 235, 221), Color32::from_rgb(77, 122, 101)),
        "gold" => (Color32::from_rgb(245, 235, 205), Color32::from_rgb(146, 112, 35)),
        "lilac" => (Color32::from_rgb(234, 226, 240), Color32::from_rgb(120, 89, 147)),
        "rose" => (Color32::from_rgb(244, 224, 228), Color32::from_rgb(157, 86, 104)),
        _ => (Color32::from_rgb(225, 235, 221), Color32::from_rgb(77, 122, 101)),
    }
}

fn leaf_points(base: Pos2, tip: Pos2, width: f32) -> Vec<Pos2> {
    let delta = tip - base;
    let length = delta.length().max(1.0);
    let dir = delta / length;
    let normal = vec2(-dir.y, dir.x);
    let mut points = vec![base];
    for t in [0.22_f32, 0.45, 0.7, 0.9] {
        let half_width = width * (1.0 - (2.0 * t - 1.0).abs().powf(1.6)).max(0.0);
        points.push(base + dir * (length * t) + normal * half_width);
    }
    points.push(tip);
    for t in [0.9_f32, 0.7, 0.45, 0.22] {
        let half_width = width * (1.0 - (2.0 * t - 1.0).abs().powf(1.6)).max(0.0);
        points.push(base + dir * (length * t) - normal * half_width);
    }
    points
}

fn draw_leaf(p: &Painter, base: Pos2, tip: Pos2, width: f32, color: Color32) {
    p.add(Shape::convex_polygon(
        leaf_points(base, tip, width),
        color,
        Stroke::NONE,
    ));
}

fn draw_star_seed(p: &Painter, center: Pos2, radius: f32, color: Color32) {
    let mut points = Vec::new();
    for i in 0..8 {
        let angle = -std::f32::consts::FRAC_PI_2 + i as f32 * std::f32::consts::PI / 4.0;
        let r = if i % 2 == 0 { radius } else { radius * 0.2 };
        points.push(center + vec2(angle.cos(), angle.sin()) * r);
    }
    p.add(Shape::convex_polygon(points, color, Stroke::NONE));
}

fn draw_ring(
    p: &Painter,
    center: Pos2,
    radius: f32,
    thickness: f32,
    progress: f32,
    color: Color32,
    track: Color32,
) {
    p.circle_stroke(center, radius, Stroke::new(thickness, track));
    let progress = progress.clamp(0.0, 1.0);
    if progress <= 0.0 {
        return;
    }
    let steps = (90.0 * progress).ceil().max(1.0) as usize;
    let start = -std::f32::consts::FRAC_PI_2;
    let sweep = progress * std::f32::consts::TAU;
    let mut previous: Option<Pos2> = None;
    for i in 0..=steps {
        let angle = start + sweep * i as f32 / steps as f32;
        let point = center + vec2(angle.cos(), angle.sin()) * radius;
        if let Some(prev) = previous {
            p.line_segment([prev, point], Stroke::new(thickness, color));
        }
        previous = Some(point);
    }
}

fn draw_tile(p: &Painter, rect: Rect, habit: &Habit) {
    let (bg, fg) = tone(&habit.color_key);
    p.rect_filled(rect, CornerRadius::same(12), bg);
    let letter = habit
        .name
        .chars()
        .find(|c| c.is_alphabetic())
        .unwrap_or('A')
        .to_uppercase()
        .next()
        .unwrap_or('A');
    p.text(
        rect.center(),
        Align2::CENTER_CENTER,
        letter.to_string(),
        fraunces(20.0),
        fg,
    );
}

fn habit_subtitle(state: &AppState, habit: &Habit) -> String {
    if habit.weekly_target > 0 {
        return format!(
            "{} de {} días esta semana",
            state.weekly_completions(habit, state.today),
            habit.weekly_target
        );
    }
    if habit.is_numeric() {
        let current = state.value_on(habit.id, state.today);
        match (current, habit.target) {
            (None, Some(goal)) => {
                let prefix = if habit.goal_direction == GoalDirection::AtMost { "máx." } else { "meta" };
                format!("Sin registro · {prefix} {} {}", format_value(goal), habit.unit)
            }
            (None, None) => "Sin registro".to_string(),
            (Some(value), Some(goal)) if habit.goal_direction == GoalDirection::AtMost => format!(
                "{} · máx. {} {}",
                format_value(value),
                format_value(goal),
                habit.unit
            ),
            (Some(value), Some(goal)) => format!(
                "{} de {} {}",
                format_value(value),
                format_value(goal),
                habit.unit
            ),
            (Some(value), None) => format!("{} {}", format_value(value), habit.unit),
        }
    } else {
        let streak = state.current_streak(habit, state.today);
        if streak == 0 {
            "Toca para registrar".to_string()
        } else {
            streak_label(streak)
        }
    }
}

fn section_header(ui: &mut Ui, title: &str, action: Option<&str>) -> bool {
    let mut clicked = false;
    ui.horizontal(|ui| {
        ui.label(
            RichText::new(title)
                .font(manrope_extra(15.0))
                .color(ink()),
        );
        if let Some(action) = action {
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                let response = ui.add(
                    egui::Button::new(
                        RichText::new(action)
                            .font(manrope_extra(11.5))
                            .color(accent_text()),
                    )
                    .frame(false),
                );
                clicked = response.clicked();
            });
        }
    });
    clicked
}

fn primary_button(ui: &mut Ui, label: &str, width: f32) -> bool {
    let (rect, response) = ui.allocate_exact_size(vec2(width, 42.0), Sense::click());
    let fill = if response.hovered() { primary_strong() } else { primary() };
    ui.painter().rect_filled(rect, CornerRadius::same(14), fill);
    ui.painter().text(
        rect.center(),
        Align2::CENTER_CENTER,
        label,
        manrope_extra(12.5),
        cream(),
    );
    response.clicked()
}

fn soft_button(ui: &mut Ui, label: &str, width: f32) -> bool {
    let (rect, response) = ui.allocate_exact_size(vec2(width, 38.0), Sense::click());
    ui.painter()
        .rect_filled(rect, CornerRadius::same(13), surface());
    ui.painter().rect_stroke(
        rect,
        CornerRadius::same(13),
        Stroke::new(1.0, border_strong()),
        StrokeKind::Inside,
    );
    ui.painter().text(
        rect.center(),
        Align2::CENTER_CENTER,
        label,
        manrope_bold(11.5),
        ink(),
    );
    response.clicked()
}

fn page_header(ui: &mut Ui, eyebrow: &str, title: &str) {
    ui.label(
        RichText::new(eyebrow.to_uppercase())
            .font(manrope_extra(9.5))
            .color(ink_muted()),
    );
    ui.add_space(3.0);
    ui.horizontal(|ui| {
        ui.label(RichText::new(title).font(fraunces(36.0)).color(ink()));
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            Frame::new()
                .fill(surface())
                .corner_radius(CornerRadius::same(99))
                .stroke(Stroke::new(1.0, border()))
                .inner_margin(Margin::symmetric(11, 6))
                .show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let (dot_rect, _) =
                            ui.allocate_exact_size(vec2(7.0, 7.0), Sense::hover());
                        ui.painter().circle_filled(
                            dot_rect.center(),
                            3.5,
                            Color32::from_rgb(77, 155, 125),
                        );
                        ui.label(
                            RichText::new("Solo en este equipo")
                                .font(manrope_bold(10.0))
                                .color(ink_soft()),
                        );
                    });
                });
        });
    });
}

fn card_frame() -> Frame {
    Frame::new()
        .fill(surface())
        .corner_radius(CornerRadius::same(24))
        .stroke(Stroke::new(1.0, border()))
        .inner_margin(Margin::same(16))
}

fn draw_today_hero(ui: &mut Ui, state: &AppState) {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 256.0), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    p.rect_filled(rect, CornerRadius::same(30), hero());

    // A soft golden light in the upper right, painted with a few translucent circles.
    let origin = rect.min;
    for (radius, alpha) in [(160.0, 8), (120.0, 10), (84.0, 12), (52.0, 16)] {
        p.circle_filled(
            origin + vec2(width - 140.0, 70.0),
            radius,
            Color32::from_rgba_unmultiplied(246, 214, 150, alpha),
        );
    }

    // Botanical art: a stem and three translucent leaves.
    let stem_top = origin + vec2(width - 72.0, 30.0);
    let stem_bottom = origin + vec2(width - 118.0, 268.0);
    p.add(Shape::line(
        vec![
            stem_bottom,
            origin + vec2(width - 105.0, 180.0),
            origin + vec2(width - 94.0, 110.0),
            stem_top,
        ],
        Stroke::new(1.2, Color32::from_rgba_unmultiplied(220, 235, 211, 115)),
    ));
    draw_leaf(
        &p,
        origin + vec2(width - 118.0, 160.0),
        origin + vec2(width - 20.0, 120.0),
        26.0,
        Color32::from_rgba_unmultiplied(187, 208, 168, 92),
    );
    draw_leaf(
        &p,
        origin + vec2(width - 110.0, 224.0),
        origin + vec2(width - 8.0, 260.0),
        26.0,
        Color32::from_rgba_unmultiplied(169, 196, 163, 62),
    );
    draw_leaf(
        &p,
        origin + vec2(width - 124.0, 250.0),
        origin + vec2(width - 185.0, 320.0),
        22.0,
        Color32::from_rgba_unmultiplied(141, 180, 154, 52),
    );
    draw_star_seed(
        &p,
        origin + vec2(width - 70.0, 50.0),
        13.0,
        Color32::from_rgb(246, 212, 134),
    );
    p.circle_filled(origin + vec2(width - 178.0, 92.0), 1.8, Color32::from_rgb(246, 212, 134));
    p.circle_filled(origin + vec2(width - 32.0, 130.0), 1.1, Color32::from_rgba_unmultiplied(246, 212, 134, 170));

    p.text(
        origin + vec2(24.0, 22.0),
        Align2::LEFT_TOP,
        "TU DÍA",
        manrope_extra(10.0),
        gold_bright(),
    );
    p.text(
        origin + vec2(24.0, 41.0),
        Align2::LEFT_TOP,
        "Un día",
        fraunces(46.0),
        cream(),
    );
    p.text(
        origin + vec2(24.0, 86.0),
        Align2::LEFT_TOP,
        "a la vez.",
        fraunces_italic(46.0),
        cream(),
    );
    p.text(
        origin + vec2(26.0, 143.0),
        Align2::LEFT_TOP,
        "Pequeños gestos, raíces profundas.",
        body(11.5),
        Color32::from_rgba_unmultiplied(218, 232, 221, 235),
    );

    let total = state.active_habits().filter(|habit| habit.runs_on(state.today)).count();
    let done = state.completed_on(state.today);
    let progress = if total == 0 { 0.0 } else { done as f32 / total as f32 };
    let ring_center = origin + vec2(54.0, 214.0);
    draw_ring(
        &p,
        ring_center,
        27.0,
        4.0,
        progress,
        gold_bright(),
        Color32::from_rgba_unmultiplied(255, 249, 239, 45),
    );
    p.text(
        ring_center + vec2(-3.0, 1.0),
        Align2::RIGHT_CENTER,
        format!("{done}"),
        fraunces(23.0),
        cream(),
    );
    p.text(
        ring_center + vec2(0.0, 5.0),
        Align2::LEFT_CENTER,
        format!("/{total}"),
        manrope_bold(9.5),
        Color32::from_rgba_unmultiplied(255, 249, 239, 185),
    );
    let remaining = total.saturating_sub(done);
    let (headline, copy) = if total == 0 {
        ("Empieza hoy", "Crea tu primer hábito.".to_string())
    } else if remaining == 0 {
        ("Día redondo", "Todo hecho por hoy.".to_string())
    } else if remaining == 1 {
        ("Muy buen ritmo", "Te queda 1 hábito por disfrutar.".to_string())
    } else {
        (
            "Muy buen ritmo",
            format!("Te quedan {remaining} hábitos por disfrutar."),
        )
    };
    p.text(
        origin + vec2(92.0, 195.0),
        Align2::LEFT_TOP,
        headline,
        manrope_extra(12.0),
        cream(),
    );
    p.text(
        origin + vec2(92.0, 214.0),
        Align2::LEFT_TOP,
        copy,
        manrope_semibold(10.5),
        Color32::from_rgba_unmultiplied(255, 249, 239, 188),
    );
}

fn draw_week_bars(p: &Painter, rect: Rect, values: &[f64], labels: &[&str], today_index: usize) {
    if values.is_empty() {
        return;
    }
    let count = values.len();
    let slot = rect.width() / count as f32;
    let base_y = rect.bottom() - 15.0;
    let max_height = rect.height() - 18.0;
    for (index, value) in values.iter().enumerate() {
        let ratio = (*value).clamp(0.0, 1.0) as f32;
        let bar_width = 11.0_f32.min(slot * 0.36);
        let center_x = rect.left() + slot * (index as f32 + 0.5);
        let bar_height = (5.0 + max_height * ratio).min(max_height + 5.0);
        let bar_rect = Rect::from_min_max(
            pos2(center_x - bar_width / 2.0, base_y - bar_height),
            pos2(center_x + bar_width / 2.0, base_y),
        );
        let color = if index == today_index {
            gold()
        } else if ratio >= 0.5 {
            primary()
        } else {
            if desktop_is_dark() {
                Color32::from_rgb(55, 80, 70)
            } else {
                Color32::from_rgb(220, 229, 220)
            }
        };
        p.rect_filled(bar_rect, CornerRadius::same(6), color);
        if let Some(label) = labels.get(index) {
            p.text(
                pos2(center_x, rect.bottom() - 2.0),
                Align2::CENTER_BOTTOM,
                label,
                manrope_extra(8.0),
                if index == today_index { accent_text() } else { ink_muted() },
            );
        }
    }
}

fn draw_week_card(ui: &mut Ui, state: &AppState) {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 256.0), Sense::hover());
    let p = ui.painter();
    p.rect_filled(rect, CornerRadius::same(24), surface());
    p.rect_stroke(
        rect,
        CornerRadius::same(24),
        Stroke::new(1.0, border()),
        StrokeKind::Inside,
    );
    let origin = rect.min;
    p.text(
        origin + vec2(18.0, 17.0),
        Align2::LEFT_TOP,
        "Ritmo de la semana",
        manrope_extra(14.5),
        ink(),
    );
    p.text(
        origin + vec2(18.0, 39.0),
        Align2::LEFT_TOP,
        "Esta semana",
        manrope_semibold(10.0),
        ink_muted(),
    );
    let monday = state.today
        - chrono::Duration::days(state.today.weekday().num_days_from_monday() as i64);
    let days: Vec<NaiveDate> = (0..7)
        .map(|offset| monday + chrono::Duration::days(offset))
        .collect();
    let series: Vec<f64> = days.iter().map(|day| state.day_ratio(*day)).collect();
    let labels: Vec<&str> = days.iter().map(|day| week_day_letter(*day)).collect();
    let today_index = days.iter().position(|day| *day == state.today).unwrap_or(6);
    let grid = Rect::from_min_max(
        origin + vec2(18.0, 70.0),
        origin + vec2(width - 18.0, 180.0),
    );
    draw_week_bars(p, grid, &series, &labels, today_index);
    let week_elapsed = state.today.weekday().num_days_from_monday() as usize + 1;
    let percent = (state.consistency(week_elapsed, state.today) * 100.0).round() as i32;
    p.text(
        origin + vec2(18.0, 204.0),
        Align2::LEFT_TOP,
        format!("{percent}%"),
        fraunces(29.0),
        ink(),
    );
    p.text(
        origin + vec2(18.0 + 62.0, 218.0),
        Align2::LEFT_TOP,
        "de constancia esta semana",
        manrope_semibold(10.0),
        ink_muted(),
    );
}

fn draw_diary_cta(ui: &mut Ui, state: &AppState, height: f32) -> bool {
    let width = ui.available_width();
    let (rect, response) = ui.allocate_exact_size(vec2(width, height), Sense::click());
    let p = ui.painter().with_clip_rect(rect);
    p.rect_filled(rect, CornerRadius::same(26), surface_alt());
    p.rect_stroke(
        rect,
        CornerRadius::same(26),
        Stroke::new(1.0, border()),
        StrokeKind::Inside,
    );
    let origin = rect.min;
    let glow_center = origin + vec2(width - 80.0, height * 0.55);
    for (radius, alpha) in [(96.0, 22), (74.0, 30), (52.0, 38)] {
        p.circle_filled(
            glow_center,
            radius,
            Color32::from_rgba_unmultiplied(243, 200, 135, alpha),
        );
    }
    draw_leaf(
        &p,
        origin + vec2(width - 136.0, height - 18.0),
        origin + vec2(width - 46.0, height - 82.0),
        20.0,
        Color32::from_rgba_unmultiplied(110, 153, 122, 165),
    );
    draw_leaf(
        &p,
        origin + vec2(width - 122.0, height - 35.0),
        origin + vec2(width - 28.0, height - 12.0),
        17.0,
        Color32::from_rgba_unmultiplied(162, 185, 140, 185),
    );
    p.text(
        origin + vec2(18.0, 17.0),
        Align2::LEFT_TOP,
        "DIARIO · 2 MIN",
        manrope_extra(9.5),
        accent_text(),
    );
    p.text(
        origin + vec2(18.0, 42.0),
        Align2::LEFT_TOP,
        "Una página para hoy",
        fraunces(24.0),
        ink(),
    );
    p.text(
        origin + vec2(18.0, 78.0),
        Align2::LEFT_TOP,
        if state.diary.contains_key(&state.today) {
            "Tu página de hoy ya está escrita."
        } else {
            "¿Qué quieres recordar de este día?"
        },
        body(11.5),
        ink_soft(),
    );
    let link_rect = Rect::from_min_size(origin + vec2(18.0, height - 38.0), vec2(118.0, 26.0));
    p.text(
        link_rect.left_center(),
        Align2::LEFT_CENTER,
        "Abrir diario  →",
        manrope_extra(11.0),
        primary_strong(),
    );
    response.clicked()
}

fn draw_habit_row(ui: &mut Ui, state: &AppState, habit: &Habit, show_divider: bool) -> bool {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 50.0), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    let center_y = rect.center().y;
    let tile_rect = Rect::from_min_size(pos2(rect.left() + 12.0, center_y - 16.0), vec2(34.0, 34.0));
    draw_tile(&p, tile_rect, habit);
    let text_left = rect.left() + 56.0;
    let action_rect = Rect::from_center_size(pos2(rect.right() - 28.0, center_y), vec2(42.0, 42.0));
    let text_clip = Rect::from_min_max(
        pos2(text_left, rect.top()),
        pos2(action_rect.left() - 6.0, rect.bottom()),
    );
    let tp = p.with_clip_rect(text_clip);
    tp.text(
        pos2(text_left, center_y - 11.0),
        Align2::LEFT_CENTER,
        &habit.name,
        manrope_extra(13.2),
        ink(),
    );
    let subtitle = habit_subtitle(state, habit);
    tp.text(
        pos2(text_left, center_y + 8.0),
        Align2::LEFT_CENTER,
        subtitle,
        manrope_semibold(10.8),
        ink_muted(),
    );

    let complete = habit.is_complete(state.value_on(habit.id, state.today));
    let action_id = ui.scope_id().with(("habit_action", habit.id));
    let action_response = ui.interact(action_rect, action_id, Sense::click());
    let hovered = action_response.hovered();
    let fill = if complete {
        if hovered { primary_strong() } else { primary() }
    } else if hovered {
        if desktop_is_dark() {
            surface_alt()
        } else {
            Color32::from_rgb(248, 251, 246)
        }
    } else {
        Color32::TRANSPARENT
    };
    p.circle_filled(action_rect.center(), 15.0, fill);
    if !complete {
        p.circle_stroke(
            action_rect.center(),
            15.0,
            Stroke::new(1.4, border_strong()),
        );
    }
    if habit.is_numeric() {
        let icon_color = if complete { cream() } else { primary() };
        let c = action_rect.center();
        p.line_segment([c + vec2(-5.0, 0.0), c + vec2(5.0, 0.0)], Stroke::new(1.8, icon_color));
        p.line_segment([c + vec2(0.0, -5.0), c + vec2(0.0, 5.0)], Stroke::new(1.8, icon_color));
    } else if complete {
        let c = action_rect.center();
        p.add(Shape::line(
            vec![c + vec2(-6.0, 0.0), c + vec2(-1.5, 4.5), c + vec2(6.0, -4.0)],
            Stroke::new(1.9, cream()),
        ));
    }
    if show_divider {
        p.line_segment(
            [
                pos2(rect.left() + 56.0, rect.bottom() - 0.5),
                pos2(rect.right() - 14.0, rect.bottom() - 0.5),
            ],
            Stroke::new(1.0, border()),
        );
    }
    action_response.clicked()
}

fn draw_habits_card(ui: &mut Ui, state: &AppState) -> Option<i64> {
    let habits: Vec<Habit> = state.active_habits().filter(|habit| habit.runs_on(state.today)).cloned().collect();
    let mut toggled = None;
    Frame::new()
        .fill(surface())
        .corner_radius(CornerRadius::same(24))
        .stroke(Stroke::new(1.0, border()))
        .inner_margin(Margin::ZERO)
        .show(ui, |ui| {
            ui.set_width(ui.available_width());
            for (index, habit) in habits.iter().enumerate() {
                if draw_habit_row(ui, state, habit, index != habits.len() - 1) {
                    toggled = Some(habit.id);
                }
            }
        });
    toggled
}

impl AstroniumApp {
fn draw_today(&mut self, ui: &mut Ui) {
    let state = self.state.clone();
    page_header(ui, &upper_spanish_date(state.today), greeting_now());
    ui.add_space(15.0);
    let total_width = ui.available_width();
    let gap = 18.0;
    let left_width = (total_width - gap) * 0.63;
    let right_width = total_width - gap - left_width;
    ui.horizontal_top(|ui| {
        ui.allocate_ui_with_layout(vec2(left_width, 0.0), Layout::top_down(Align::Min), |ui| {
            ui.set_width(left_width);
            draw_today_hero(ui, &state);
        });
        ui.add_space(gap);
        ui.allocate_ui_with_layout(vec2(right_width, 0.0), Layout::top_down(Align::Min), |ui| {
            ui.set_width(right_width);
            draw_week_card(ui, &state);
        });
    });
    ui.add_space(19.0);
    let mut undo_clicked = false;
    if let Some(undo) = self.last_log_undo.clone() {
        card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(
                        RichText::new("ÚLTIMO CAMBIO")
                            .font(manrope_extra(8.8))
                            .color(ink_muted()),
                    );
                    let detail = if let Some(previous) = undo.previous {
                        format!("{} · volverá a {}", undo.habit_name, format_value(previous))
                    } else {
                        format!("{} · quedó sin registro", undo.habit_name)
                    };
                    ui.label(
                        RichText::new(detail)
                            .font(manrope_semibold(11.2))
                            .color(ink()),
                    );
                });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if ui
                        .button(
                            RichText::new("Deshacer")
                                .font(manrope_bold(11.2))
                                .color(primary()),
                        )
                        .clicked()
                    {
                        undo_clicked = true;
                    }
                });
            });
        });
        ui.add_space(12.0);
    }
    let mut go_habits = section_header(ui, "Tus hábitos de hoy", Some("Ver todos"));
    ui.add_space(6.0);
    let mut go_diary = false;
    let mut toggled = None;
    ui.horizontal_top(|ui| {
        ui.allocate_ui_with_layout(vec2(left_width, 0.0), Layout::top_down(Align::Min), |ui| {
            ui.set_width(left_width);
            if state.active_habits().next().is_none() {
                card_frame().show(ui, |ui| {
                    ui.label(
                        RichText::new("Tu primer hábito cabe aquí.")
                            .font(manrope_extra(15.0))
                            .color(ink()),
                    );
                    ui.label(
                        RichText::new("Empieza con algo pequeño y fácil de repetir.")
                            .font(manrope_semibold(11.0))
                            .color(ink_muted()),
                    );
                    ui.add_space(8.0);
                    if primary_button(ui, "Ir a Hábitos", 130.0) {
                        go_habits = true;
                    }
                });
            } else {
                toggled = draw_habits_card(ui, &state);
            }
        });
        ui.add_space(gap);
        ui.allocate_ui_with_layout(vec2(right_width, 0.0), Layout::top_down(Align::Min), |ui| {
            ui.set_width(right_width);
            let row_height = if state.active_habits().next().is_none() { 176.0 } else { 300.0 };
            go_diary = draw_diary_cta(ui, &state, row_height);
        });
    });
    if let Some(id) = toggled {
        self.toggle_habit(id);
    }
    if undo_clicked {
        self.undo_last_log();
    }
    if go_habits {
        self.screen = Screen::Habits;
    }
    if go_diary {
        self.load_diary_fields(state.today);
        self.screen = Screen::Diary;
    }
    self.draw_today_notes(ui);
}
}

impl AstroniumApp {
    fn draw_today_notes(&mut self, ui: &mut Ui) {
        let today = self.state.today;
        let entries: Vec<(i64, String, String, String, String)> = self
            .state
            .active_habits()
            .filter(|habit| self.state.value_on(habit.id, today).is_some())
            .map(|habit| {
                (
                    habit.id,
                    habit.name.clone(),
                    self.state.note_on(habit.id, today).unwrap_or("").to_string(),
                    self.state
                        .time_on(habit.id, today)
                        .map(format_log_time)
                        .unwrap_or_default(),
                    self.state
                        .tags_on(habit.id, today)
                        .map(|tags| tags.join(" "))
                        .unwrap_or_default(),
                )
            })
            .collect();
        if entries.is_empty() {
            return;
        }
        ui.add_space(15.0);
        section_header(ui, "Notas de hoy", None);
        ui.add_space(3.0);
        ui.label(
            RichText::new("Añade la hora y las etiquetas que quieras. Se guardan con el registro.")
                .font(manrope_semibold(10.2))
                .color(ink_muted()),
        );
        ui.add_space(5.0);
        let mut save: Option<(i64, String, String, String)> = None;
        card_frame().show(ui, |ui| {
            for (index, (id, name, saved, saved_time, saved_tags)) in entries.iter().enumerate() {
                if index > 0 {
                    ui.add_space(5.0);
                    ui.separator();
                    ui.add_space(4.0);
                }
                ui.label(
                    RichText::new(name)
                        .font(manrope_bold(11.4))
                        .color(ink()),
                );
                let draft = self
                    .log_note_drafts
                    .entry(*id)
                    .or_insert_with(|| saved.clone());
                let time_draft = self
                    .log_time_drafts
                    .entry(*id)
                    .or_insert_with(|| saved_time.clone());
                let tags_draft = self
                    .log_tags_drafts
                    .entry(*id)
                    .or_insert_with(|| saved_tags.clone());
                ui.horizontal(|ui| {
                    let width = (ui.available_width() - 100.0).max(160.0);
                    ui.add(
                        TextEdit::singleline(draft)
                            .hint_text("¿Cómo fue? ¿Qué ayudó?")
                            .desired_width(width)
                            .font(manrope_semibold(11.0))
                            .text_color(ink()),
                    );
                    if ui
                        .button(RichText::new("Guardar").font(manrope_bold(10.8)).color(primary()))
                        .clicked()
                    {
                        save = Some((
                            *id,
                            draft.trim().to_string(),
                            time_draft.trim().to_string(),
                            tags_draft.trim().to_string(),
                        ));
                    }
                });
                ui.horizontal(|ui| {
                    ui.add(
                        TextEdit::singleline(time_draft)
                            .hint_text("HH:MM")
                            .desired_width(66.0)
                            .font(manrope_semibold(11.0))
                            .text_color(ink()),
                    );
                    let width = (ui.available_width() - 8.0).max(160.0);
                    ui.add(
                        TextEdit::singleline(tags_draft)
                            .hint_text("Etiquetas: calma, noche")
                            .desired_width(width)
                            .font(manrope_semibold(11.0))
                            .text_color(ink()),
                    );
                });
            }
        });
        if let Some((id, text, time_text, tags_text)) = save {
            let time = match parse_desktop_log_time(&time_text) {
                Ok(time) => time,
                Err(()) => {
                    self.log_detail_error =
                        Some("Usa una hora entre 00:00 y 23:59, por ejemplo 09:30.".to_string());
                    return;
                }
            };
            let tags = clean_log_tags(
                &tags_text
                    .split(|character: char| character == ',' || character.is_whitespace())
                    .map(str::to_string)
                    .collect::<Vec<_>>(),
            );
            let note = if text.is_empty() {
                None
            } else {
                Some(text.as_str())
            };
            match self.repo.set_log_details(id, today, note, time, &tags) {
                Ok(()) => {
                    self.log_note_drafts.remove(&id);
                    self.log_time_drafts.remove(&id);
                    self.log_tags_drafts.remove(&id);
                    self.log_detail_error = None;
                    self.reload();
                }
                Err(error) => {
                    self.log_detail_error =
                        Some("No se pudieron guardar los detalles del registro.".to_string());
                    eprintln!("Astronium: no se pudieron guardar los detalles del registro: {error}");
                }
            }
        }
        if let Some(error) = &self.log_detail_error {
            ui.add_space(4.0);
            ui.label(
                RichText::new(error)
                    .font(manrope_semibold(10.4))
                    .color(Color32::from_rgb(170, 62, 52)),
            );
        }
    }
}

fn format_log_time(minutes: u32) -> String {
    format!("{:02}:{:02}", minutes / 60, minutes % 60)
}

fn parse_desktop_log_time(raw: &str) -> Result<Option<u32>, ()> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Ok(None);
    }
    let (hours, minutes) = trimmed.split_once(':').ok_or(())?;
    if hours.is_empty()
        || minutes.is_empty()
        || hours.len() > 2
        || minutes.len() > 2
        || hours.trim() != hours
        || minutes.trim() != minutes
    {
        return Err(());
    }
    let hours: u32 = hours.parse().map_err(|_| ())?;
    let minutes: u32 = minutes.parse().map_err(|_| ())?;
    if hours >= 24 || minutes >= 60 {
        return Err(());
    }
    Ok(Some(hours * 60 + minutes))
}

fn choice_chip(ui: &mut Ui, label: &str, selected: bool, width: f32) -> bool {
    let (rect, response) = ui.allocate_exact_size(vec2(width, 34.0), Sense::click());
    let fill = if selected {
        primary()
    } else if response.hovered() {
        if desktop_is_dark() {
            surface_alt()
        } else {
            Color32::from_rgb(247, 243, 234)
        }
    } else {
        surface()
    };
    ui.painter().rect_filled(rect, CornerRadius::same(12), fill);
    if !selected {
        ui.painter().rect_stroke(
            rect,
            CornerRadius::same(12),
            Stroke::new(1.0, border_strong()),
            StrokeKind::Inside,
        );
    }
    ui.painter().text(
        rect.center(),
        Align2::CENTER_CENTER,
        label,
        manrope_bold(11.0),
        if selected { cream() } else { ink_muted() },
    );
    response.clicked()
}

fn schedule_mask_label(mask: u32) -> String {
    if mask == 0 {
        return "Todos los días".to_string();
    }
    ["lun", "mar", "mié", "jue", "vie", "sáb", "dom"]
        .iter()
        .enumerate()
        .filter(|(index, _)| mask & (1 << index) != 0)
        .map(|(_, day)| *day)
        .collect::<Vec<_>>()
        .join(", ")
}

fn goal_direction_word(direction: GoalDirection) -> &'static str {
    match direction {
        GoalDirection::AtLeast => "al menos",
        GoalDirection::AtMost => "como máximo",
    }
}

impl AstroniumApp {
    fn draw_add_form(&mut self, ui: &mut Ui) {
        let mut submit = false;
        let mut cancel = false;
        let editing = self.editing_habit_id.is_some();
        card_frame().show(ui, |ui| {
            ui.label(
                RichText::new(if editing { "Editar hábito" } else { "Nuevo hábito" })
                    .font(fraunces(24.0))
                    .color(ink()),
            );
            ui.label(
                RichText::new(if editing {
                    "Ajusta su nombre, su tipo o su objetivo. El historial se conserva."
                } else {
                    "Elige algo pequeño, concreto y fácil de repetir."
                })
                    .font(manrope_semibold(11.0))
                    .color(ink_muted()),
            );
            ui.add_space(6.0);
            ui.add(
                TextEdit::singleline(&mut self.new_name)
                    .hint_text("Nombre del hábito")
                    .desired_width(f32::INFINITY)
                    .font(body(13.0))
                    .text_color(ink()),
            );
            ui.add_space(6.0);
            ui.label(
                RichText::new("TIPO")
                    .font(manrope_extra(9.0))
                    .color(ink_muted()),
            );
            ui.horizontal(|ui| {
                if choice_chip(ui, "Sí / No", self.new_mode == EntryMode::Check, 90.0) {
                    self.new_mode = EntryMode::Check;
                    self.new_error = None;
                }
                let is_numeric = self.new_mode != EntryMode::Check;
                if choice_chip(ui, "Numérico", is_numeric, 96.0) && !is_numeric {
                    self.new_mode = EntryMode::Quantity;
                    if self.new_unit.is_empty() {
                        self.new_unit = "veces".into();
                    }
                    self.new_error = None;
                }
            });
            if self.new_mode != EntryMode::Check {
                ui.horizontal(|ui| {
                    if choice_chip(ui, "Cantidad", self.new_mode == EntryMode::Quantity, 98.0) {
                        self.new_mode = EntryMode::Quantity;
                    }
                    if choice_chip(ui, "Duración", self.new_mode == EntryMode::Duration, 98.0) {
                        self.new_mode = EntryMode::Duration;
                    }
                    if choice_chip(ui, "Escala", self.new_mode == EntryMode::Scale, 98.0) {
                        self.new_mode = EntryMode::Scale;
                    }
                });
                ui.add_space(2.0);
                ui.label(
                    RichText::new("DIRECCIÓN DEL OBJETIVO")
                        .font(manrope_extra(9.0))
                        .color(ink_muted()),
                );
                ui.horizontal(|ui| {
                    if choice_chip(
                        ui,
                        "Al menos",
                        self.new_goal_direction == GoalDirection::AtLeast,
                        92.0,
                    ) {
                        self.new_goal_direction = GoalDirection::AtLeast;
                    }
                    if choice_chip(
                        ui,
                        "Como máximo",
                        self.new_goal_direction == GoalDirection::AtMost,
                        112.0,
                    ) {
                        self.new_goal_direction = GoalDirection::AtMost;
                    }
                });
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(
                            RichText::new("UNIDAD")
                                .font(manrope_extra(9.0))
                                .color(ink_muted()),
                        );
                        ui.add(
                            TextEdit::singleline(&mut self.new_unit)
                                .hint_text("vasos, min…")
                                .desired_width(148.0)
                                .font(body(13.0))
                                .text_color(ink()),
                        );
                    });
                    ui.add_space(8.0);
                    ui.vertical(|ui| {
                        ui.label(
                            RichText::new("META (OPCIONAL)")
                                .font(manrope_extra(9.0))
                                .color(ink_muted()),
                        );
                        ui.add(
                            TextEdit::singleline(&mut self.new_target)
                                .hint_text("8")
                                .desired_width(148.0)
                                .font(body(13.0))
                                .text_color(ink()),
                        );
                    });
                });
            }
            ui.add_space(4.0);
            let default_color = match self.new_mode {
                EntryMode::Check => "sage",
                EntryMode::Quantity => "sky",
                EntryMode::Duration => "peach",
                EntryMode::Scale => "lilac",
            };
            let selected_color = self
                .editing_color
                .clone()
                .unwrap_or_else(|| default_color.to_string());
            ui.label(
                RichText::new("COLOR DEL HÁBITO")
                    .font(manrope_extra(9.0))
                    .color(ink_muted()),
            );
            ui.horizontal_wrapped(|ui| {
                for (key, label) in [
                    ("peach", "Melocotón"),
                    ("sky", "Cielo"),
                    ("sage", "Salvia"),
                    ("gold", "Oro"),
                    ("lilac", "Lila"),
                    ("rose", "Rosa"),
                ] {
                    let (bg, fg) = tone(key);
                    let (rect, response) = ui.allocate_exact_size(vec2(74.0, 30.0), Sense::click());
                    if ui.is_rect_visible(rect) {
                        ui.painter().rect_filled(rect, CornerRadius::same(10), bg);
                        if selected_color == key {
                            ui.painter().rect_stroke(
                                rect,
                                CornerRadius::same(10),
                                Stroke::new(2.0, primary()),
                                StrokeKind::Inside,
                            );
                        }
                        ui.painter().text(
                            rect.center(),
                            Align2::CENTER_CENTER,
                            label,
                            manrope_bold(10.0),
                            fg,
                        );
                    }
                    if response.clicked() {
                        self.editing_color = Some(key.to_string());
                    }
                }
            });
            ui.add_space(2.0);
            ui.label(
                RichText::new("FRECUENCIA SEMANAL")
                    .font(manrope_extra(9.0))
                    .color(ink_muted()),
            );
            let mut next_weekly = self.new_weekly_target;
            ui.horizontal_wrapped(|ui| {
                for option in 0..=7u32 {
                    let label = if option == 0 {
                        "Días fijos".to_string()
                    } else {
                        format!("{option} por semana")
                    };
                    let width = if option == 0 { 88.0 } else { 86.0 };
                    let selected = next_weekly == option;
                    let (rect, response) = ui.allocate_exact_size(vec2(width, 28.0), Sense::click());
                    if ui.is_rect_visible(rect) {
                        if selected {
                            ui.painter().rect_filled(rect, CornerRadius::same(10), primary());
                        } else {
                            ui.painter().rect_filled(rect, CornerRadius::same(10), surface());
                            ui.painter().rect_stroke(
                                rect,
                                CornerRadius::same(10),
                                Stroke::new(1.0, border()),
                                StrokeKind::Inside,
                            );
                        }
                        ui.painter().text(
                            rect.center(),
                            Align2::CENTER_CENTER,
                            label,
                            manrope_bold(10.0),
                            if selected { cream() } else { ink_muted() },
                        );
                    }
                    if response.clicked() {
                        next_weekly = option;
                    }
                }
            });
            self.new_weekly_target = next_weekly;
            if next_weekly == 0 {
                let selected_mask = self.new_schedule_mask;
                let mut next_mask = selected_mask;
                ui.label(
                    RichText::new("DÍAS DE LA SEMANA")
                        .font(manrope_extra(9.0))
                        .color(ink_muted()),
                );
                ui.horizontal(|ui| {
                    for (index, label) in ["L", "M", "M", "J", "V", "S", "D"].iter().enumerate() {
                        let bit = 1u32 << index;
                        let selected = selected_mask == 0 || (selected_mask & bit) != 0;
                        let (rect, response) =
                            ui.allocate_exact_size(vec2(34.0, 30.0), Sense::click());
                        if ui.is_rect_visible(rect) {
                            if selected {
                                ui.painter().rect_filled(rect, CornerRadius::same(10), primary());
                            } else {
                                ui.painter().rect_filled(rect, CornerRadius::same(10), surface());
                                ui.painter().rect_stroke(
                                    rect,
                                    CornerRadius::same(10),
                                    Stroke::new(1.0, border()),
                                    StrokeKind::Inside,
                                );
                            }
                            ui.painter().text(
                                rect.center(),
                                Align2::CENTER_CENTER,
                                *label,
                                manrope_bold(11.0),
                                if selected { cream() } else { ink_muted() },
                            );
                        }
                        if response.clicked() {
                            next_mask = toggle_schedule_day(selected_mask, index);
                        }
                    }
                });
                self.new_schedule_mask = next_mask;
                ui.label(
                    RichText::new(if next_mask == 0 {
                        "Todos los días."
                    } else {
                        "Solo cuenta para Hoy, rachas y Progreso en los días marcados."
                    })
                    .font(manrope_semibold(10.0))
                    .color(ink_muted()),
                );
            } else {
                ui.label(
                    RichText::new(format!(
                        "Cupo flexible: {next_weekly} días entre lunes y domingo, cuando puedas."
                    ))
                    .font(manrope_semibold(10.0))
                    .color(ink_muted()),
                );
            }
            if let Some(history) = self
                .editing_habit_id
                .and_then(|id| self.state.habits.iter().find(|habit| habit.id == id))
                .map(|habit| habit.history.clone())
                .filter(|history| !history.is_empty())
            {
                ui.add_space(4.0);
                ui.label(
                    RichText::new("HISTORIAL DE FRECUENCIA Y OBJETIVO")
                        .font(manrope_extra(9.0))
                        .color(ink_muted()),
                );
                for change in history.iter().rev() {
                    let target = change
                        .target
                        .map(|value| format!("{} {}", format_value(value), self.new_unit.trim()))
                        .unwrap_or_else(|| "sin meta numérica".to_string());
                    let goal = if change.target.is_some() {
                        format!("{} {}", goal_direction_word(change.goal_direction), target)
                    } else {
                        target
                    };
                    let frequency = if change.weekly_target > 0 {
                        format!("{} días por semana", change.weekly_target)
                    } else {
                        schedule_mask_label(change.schedule_mask)
                    };
                    ui.label(
                        RichText::new(format!(
                            "{} · {} · {}",
                            short_spanish_date(change.changed_on),
                            frequency,
                            goal
                        ))
                        .font(manrope_semibold(10.5))
                        .color(ink()),
                    );
                }
                ui.label(
                    RichText::new("Se conservan los últimos 30 cambios.")
                        .font(manrope_semibold(9.5))
                        .color(ink_muted()),
                );
            }
            if let Some(error) = &self.new_error {
                ui.label(
                    RichText::new(error)
                        .font(manrope_bold(11.0))
                        .color(Color32::from_rgb(179, 86, 72)),
                );
            }
            ui.add_space(5.0);
            ui.horizontal(|ui| {
                if soft_button(ui, "Cancelar", 96.0) {
                    cancel = true;
                }
                if primary_button(ui, if editing { "Guardar cambios" } else { "Crear hábito" }, 150.0) {
                    submit = true;
                }
            });
        });
        if submit {
            self.submit_habit();
        }
        if cancel {
            self.reset_habit_form();
        }
    }

    fn show_desktop_reminder_alert(&mut self, ctx: &egui::Context) {
        let Some(alert) = self.reminder_alerts.first().cloned() else {
            return;
        };
        let habit = self
            .state
            .habits
            .iter()
            .find(|h| h.id == alert.habit_id)
            .cloned();
        let mut dismiss = false;
        let mut complete = false;
        let mut go_today = false;
        let mut snooze = false;
        let screen = ctx.content_rect();
        let alert_pos = pos2(
            (screen.right() - 404.0).max(screen.left() + 12.0),
            (screen.bottom() - 290.0).max(screen.top() + 12.0),
        );
        egui::Area::new(egui::Id::new("desktop_reminder_alert"))
            .fixed_pos(alert_pos)
            .order(egui::Order::Foreground)
            .show(ctx, |ui| {
                card_frame()
                    .fill(surface())
                    .stroke(Stroke::new(1.0, border_strong()))
                    .inner_margin(Margin::same(18))
                    .show(ui, |ui| {
                ui.set_max_width(330.0);
                ui.label(
                    RichText::new(format!("HORA DEL RECORDATORIO · {}", alert.time_label))
                        .font(manrope_extra(9.0))
                        .color(accent_text()),
                );
                ui.label(
                    RichText::new(&alert.habit_name)
                        .font(fraunces(24.0))
                        .color(ink()),
                );
                if let Some(habit) = &habit {
                    let copy = if habit.is_numeric() {
                        "Tu recordatorio diario sigue pendiente. Ábrelo para sumar un paso."
                    } else {
                        "Tu recordatorio diario sigue pendiente. ¿Lo marcamos como hecho?"
                    };
                    ui.label(
                        RichText::new(copy)
                            .font(manrope_semibold(11.0))
                            .color(ink_soft()),
                    );
                    ui.add_space(5.0);
                    ui.horizontal(|ui| {
                        if habit.is_numeric() {
                            if primary_button(ui, "Abrir y sumar", 120.0) {
                                go_today = true;
                            }
                        } else if primary_button(ui, "Marcar hecho", 112.0) {
                            complete = true;
                        }
                        if soft_button(ui, "Abrir", 64.0) {
                            go_today = true;
                        }
                        if soft_button(ui, "Cerrar", 68.0) {
                            dismiss = true;
                        }
                    });
                    ui.add_space(4.0);
                    if soft_button(ui, "Posponer 10 min", 132.0) {
                        snooze = true;
                    }
                }
                    });
            });
        if complete {
            let today = Local::now().date_naive();
            let _ = self.repo.set_check(alert.habit_id, today, true);
            self.reload();
            dismiss = true;
        }
        if go_today {
            self.screen = Screen::Today;
            dismiss = true;
        }
        if snooze {
            self.reminder_snoozed_until.insert(
                alert.reminder_id,
                Local::now().timestamp() + REMINDER_SNOOZE_SECONDS,
            );
            self.reminder_fired.remove(&alert.reminder_id);
            self.save_desktop_reminders();
            dismiss = true;
        }
        if dismiss {
            self.reminder_alerts.remove(0);
            ctx.request_repaint();
        }
    }

    fn draw_desktop_reminder_panel(&mut self, ui: &mut Ui) {
        let Some(habit_id) = self.reminder_habit_id else {
            return;
        };
        let Some(habit) = self
            .state
            .habits
            .iter()
            .find(|h| h.id == habit_id)
            .cloned()
        else {
            self.reminder_habit_id = None;
            return;
        };
        let reminders: Vec<DesktopReminder> = self
            .reminders
            .iter()
            .filter(|r| r.habit_id == habit_id)
            .cloned()
            .collect();
        let mut add = false;
        let mut close = false;
        let mut remove_id: Option<u64> = None;
        card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new(format!("Recordatorios · {}", habit.name))
                        .font(manrope_extra(15.0))
                        .color(ink()),
                );
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if soft_button(ui, "Cerrar", 74.0) {
                        close = true;
                    }
                });
            });
            ui.label(
                RichText::new("Avisos diarios mientras Astronium esté abierta. En Windows sale también una notificación del sistema. Si ya marcaste el hábito ese día, no aparece el aviso.")
                    .font(manrope_semibold(11.0))
                    .color(ink_soft()),
            );
            ui.add_space(5.0);
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new("HORA")
                        .font(manrope_extra(8.8))
                        .color(ink_muted()),
                );
                ui.add(
                    TextEdit::singleline(&mut self.reminder_hour)
                        .desired_width(46.0)
                        .font(body(12.0))
                        .text_color(ink()),
                );
                ui.label(
                    RichText::new("MINUTO")
                        .font(manrope_extra(8.8))
                        .color(ink_muted()),
                );
                ui.add(
                    TextEdit::singleline(&mut self.reminder_minute)
                        .desired_width(46.0)
                        .font(body(12.0))
                        .text_color(ink()),
                );
                if primary_button(ui, "Añadir", 88.0) {
                    add = true;
                }
            });
            if let Some(error) = &self.reminder_error {
                ui.label(
                    RichText::new(error)
                        .font(manrope_bold(10.5))
                        .color(Color32::from_rgb(220, 120, 100)),
                );
            }
            ui.add_space(5.0);
            if reminders.is_empty() {
                ui.label(
                    RichText::new("Este hábito no tiene recordatorios diarios.")
                        .font(manrope_semibold(10.8))
                        .color(ink_muted()),
                );
            } else {
                for reminder in &reminders {
                    ui.horizontal(|ui| {
                        ui.label(
                            RichText::new(reminder.time_label())
                                .font(manrope_extra(15.0))
                                .color(ink()),
                        );
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if soft_button(ui, "Quitar", 72.0) {
                                remove_id = Some(reminder.id);
                            }
                        });
                    });
                }
            }
        });
        if add {
            self.add_desktop_reminder(habit_id);
        }
        if let Some(id) = remove_id {
            self.remove_desktop_reminder(id);
        }
        if close {
            self.reminder_habit_id = None;
            self.reminder_error = None;
        }
    }

    fn draw_habits(&mut self, ui: &mut Ui) {
        let state = self.state.clone();
        ui.label(
            RichText::new("TUS PRÁCTICAS")
                .font(manrope_extra(9.5))
                .color(ink_muted()),
        );
        ui.add_space(3.0);
        let mut toggle_add = false;
        ui.horizontal(|ui| {
            ui.label(RichText::new("Hábitos").font(fraunces(36.0)).color(ink()));
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                if primary_button(ui, "+  Añadir hábito", 150.0) {
                    toggle_add = true;
                }
            });
        });
        ui.label(
            RichText::new("Lo que repites, florece. Elige pocas cosas y hazlas visibles.")
                .font(manrope_semibold(11.5))
                .color(ink_muted()),
        );
        ui.add_space(10.0);
        if toggle_add {
            self.reset_habit_form();
            self.show_add_form = true;
        }
        if self.show_add_form {
            self.draw_add_form(ui);
            ui.add_space(10.0);
        }

        let habits: Vec<Habit> = state.active_habits().cloned().collect();
        if habits.is_empty() {
            card_frame().show(ui, |ui| {
                ui.label(
                    RichText::new("Aún no hay hábitos.")
                        .font(manrope_extra(15.0))
                        .color(ink()),
                );
                ui.label(
                    RichText::new("Crea el primero: puede ser un Sí/No o una cantidad, duración o escala.")
                        .font(manrope_semibold(11.0))
                    .color(ink_muted()),
                );
            });
        } else {
            for (index, habit) in habits.iter().enumerate() {
                draw_habit_card(ui, &state, habit);
                let mut edit = false;
                let mut archive = false;
                let mut pause = false;
                let mut manage_reminders = false;
                let mut move_delta = None;
                ui.horizontal(|ui| {
                    ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                        if soft_button(ui, "Archivar", 94.0) {
                            archive = true;
                        }
                        if soft_button(ui, "Editar", 86.0) {
                            edit = true;
                        }
                        if soft_button(ui, "Recordatorios", 128.0) {
                            manage_reminders = true;
                        }
                        if soft_button(ui, "Pausar", 78.0) {
                            pause = true;
                        }
                        if index + 1 < habits.len() && soft_button(ui, "Bajar", 72.0) {
                            move_delta = Some(1);
                        }
                        if index > 0 && soft_button(ui, "Subir", 72.0) {
                            move_delta = Some(-1);
                        }
                    });
                });
                ui.add_space(8.0);
                if edit {
                    self.begin_edit_habit(habit.id);
                }
                if archive {
                    self.set_habit_archived(habit.id, true);
                }
                if pause {
                    self.set_habit_paused(habit.id, true);
                }
                if manage_reminders {
                    self.reminder_habit_id = Some(habit.id);
                    self.reminder_hour = "9".into();
                    self.reminder_minute = "00".into();
                    self.reminder_error = None;
                }
                if let Some(delta) = move_delta {
                    if self.repo.move_habit(habit.id, delta).unwrap_or(false) {
                        self.reload();
                    }
                }
                if self.reminder_habit_id == Some(habit.id) {
                    self.draw_desktop_reminder_panel(ui);
                    ui.add_space(8.0);
                }
            }
            ui.label(
                RichText::new("Toca un hábito en Hoy para registrar tu día. Editar conserva el historial; pausar o archivar lo oculta sin borrar sus registros.")
                    .font(manrope_semibold(10.5))
                    .color(ink_muted()),
            );
        }

        if let Some(id) = self.delete_habit_confirm {
            if let Some(habit) = state.habits.iter().find(|h| h.id == id) {
                let mut confirm = false;
                let mut cancel = false;
                card_frame().show(ui, |ui| {
                    ui.label(
                        RichText::new(format!("¿Eliminar «{}» definitivamente?", habit.name))
                            .font(manrope_extra(14.0))
                            .color(accent_text()),
                    );
                    ui.label(
                        RichText::new("Se borrarán el hábito y todos sus registros. La operación se enviará al Android vinculado al sincronizar. No se puede deshacer.")
                            .font(manrope_semibold(11.0))
                            .color(ink_soft()),
                    );
                    ui.add_space(5.0);
                    ui.horizontal(|ui| {
                        if soft_button(ui, "Cancelar", 100.0) {
                            cancel = true;
                        }
                        if primary_button(ui, "Eliminar definitivamente", 210.0) {
                            confirm = true;
                        }
                    });
                });
                ui.add_space(8.0);
                if confirm {
                    self.delete_habit(id);
                } else if cancel {
                    self.delete_habit_confirm = None;
                }
            } else {
                self.delete_habit_confirm = None;
            }
        }

        let paused: Vec<Habit> = state
            .habits
            .iter()
            .filter(|h| !h.archived && h.paused)
            .cloned()
            .collect();
        if !paused.is_empty() {
            ui.add_space(16.0);
            let _ = section_header(ui, "En pausa", None);
            ui.label(
                RichText::new("No cuentan para Hoy, Progreso ni recordatorios. Su historial se conserva; reanúdalos cuando quieras.")
                    .font(manrope_semibold(10.5))
                    .color(ink_muted()),
            );
            ui.add_space(5.0);
            for habit in &paused {
                let mut resume = false;
                let mut archive = false;
                card_frame().show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let (tile_rect, _) = ui.allocate_exact_size(vec2(35.0, 35.0), Sense::hover());
                        draw_tile(ui.painter(), tile_rect, habit);
                        ui.add_space(8.0);
                        ui.vertical(|ui| {
                            ui.spacing_mut().item_spacing.y = 0.0;
                            ui.label(RichText::new(&habit.name).font(manrope_extra(13.0)).color(ink()));
                            ui.label(
                                RichText::new("En pausa · su historial sigue aquí")
                                    .font(manrope_semibold(9.8))
                                    .color(ink_muted()),
                            );
                        });
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if soft_button(ui, "Archivar", 94.0) {
                                archive = true;
                            }
                            if soft_button(ui, "Reanudar", 102.0) {
                                resume = true;
                            }
                        });
                    });
                });
                ui.add_space(6.0);
                if resume {
                    self.set_habit_paused(habit.id, false);
                }
                if archive {
                    self.set_habit_archived(habit.id, true);
                }
            }
        }
        let archived: Vec<Habit> = state.habits.iter().filter(|h| h.archived).cloned().collect();
        if !archived.is_empty() {
            ui.add_space(16.0);
            let _ = section_header(ui, "Archivados", None);
            ui.label(
                RichText::new("No cuentan para Hoy ni Progreso. Puedes restaurarlos o eliminarlos.")
                    .font(manrope_semibold(10.5))
                    .color(ink_muted()),
            );
            ui.add_space(5.0);
            for habit in &archived {
                let mut restore = false;
                let mut ask_delete = false;
                card_frame().show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let (tile_rect, _) = ui.allocate_exact_size(vec2(35.0, 35.0), Sense::hover());
                        draw_tile(ui.painter(), tile_rect, habit);
                        ui.add_space(8.0);
                        ui.vertical(|ui| {
                            ui.spacing_mut().item_spacing.y = 0.0;
                            ui.label(RichText::new(&habit.name).font(manrope_extra(13.0)).color(ink()));
                            ui.label(
                                RichText::new("Archivado · su historial sigue aquí")
                                    .font(manrope_semibold(9.8))
                                    .color(ink_muted()),
                            );
                        });
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if soft_button(ui, "Eliminar", 90.0) {
                                ask_delete = true;
                            }
                            if soft_button(ui, "Restaurar", 102.0) {
                                restore = true;
                            }
                        });
                    });
                });
                ui.add_space(6.0);
                if restore {
                    self.set_habit_archived(habit.id, false);
                }
                if ask_delete {
                    self.delete_habit_confirm = Some(habit.id);
                }
            }
        }
    }
}

fn draw_habit_card(ui: &mut Ui, state: &AppState, habit: &Habit) {
    // Cumplimiento del mes calendario en curso, desde el día 1 hasta hoy.
    let rate = state.habit_completion_rate(habit, state.today.day() as usize, state.today);
    let percent = (rate * 100.0).round() as i32;
    let best = state.best_streak(habit);
    card_frame().show(ui, |ui| {
        ui.horizontal(|ui| {
            let (tile_rect, _) = ui.allocate_exact_size(vec2(43.0, 43.0), Sense::hover());
            draw_tile(ui.painter(), tile_rect, habit);
            ui.add_space(6.0);
            let right_width = 84.0_f32;
            let left_width = (ui.available_width() - right_width).max(120.0);
            ui.allocate_ui_with_layout(
                vec2(left_width, 0.0),
                Layout::top_down(Align::Min),
                |ui| {
                    ui.set_width(left_width);
                ui.spacing_mut().item_spacing.y = 1.0;
                ui.label(
                    RichText::new(&habit.name)
                        .font(manrope_extra(14.0))
                        .color(ink()),
                );
                let detail = if habit.is_numeric() {
                    match habit.target {
                        Some(target) => format!(
                            "{} · {} {} {}",
                            habit.entry_mode.label(),
                            if habit.goal_direction == GoalDirection::AtMost { "máx." } else { "meta" },
                            format_value(target),
                            habit.unit
                        ),
                        None => format!("{} · registro libre", habit.entry_mode.label()),
                    }
                } else {
                    "Sí / No · cada día".to_string()
                };
                ui.label(RichText::new(detail).font(manrope_semibold(10.5)).color(ink_muted()));
                },
            );
            ui.allocate_ui_with_layout(
                vec2(right_width, 0.0),
                Layout::top_down(Align::Max),
                |ui| {
                    ui.set_width(right_width);
                ui.vertical(|ui| {
                    ui.spacing_mut().item_spacing.y = 0.0;
                    ui.label(RichText::new(format!("{percent}%")).font(fraunces(25.0)).color(ink()));
                    ui.label(RichText::new("Este mes").font(manrope_bold(8.5)).color(ink_muted()));
                });
                },
            );
        });
        ui.add_space(7.0);
        let (bar_rect, _) = ui.allocate_exact_size(vec2(ui.available_width(), 6.0), Sense::hover());
        ui.painter().rect_filled(bar_rect, CornerRadius::same(99), surface_alt());
        let mut filled = bar_rect;
        filled.set_width(bar_rect.width() * rate.clamp(0.0, 1.0) as f32);
        ui.painter().rect_filled(filled, CornerRadius::same(99), primary());
        ui.add_space(4.0);
        ui.horizontal(|ui| {
            let left_text = if habit.is_numeric() && habit.target.is_some() {
                format!("Objetivo diario: {} {}", format_value(habit.target.unwrap()), habit.unit)
            } else if habit.is_numeric() {
                "Registro libre".to_string()
            } else {
                "Se marca una vez al día".to_string()
            };
            ui.label(RichText::new(left_text).font(manrope_semibold(9.8)).color(ink_muted()));
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                if best > 0 {
                    ui.label(
                        RichText::new(format!("Mejor racha: {}", days_label(best)))
                            .font(manrope_semibold(9.8))
                            .color(ink_soft()),
                    );
                }
            });
        });
    });
}

fn draw_trend_line(p: &Painter, rect: Rect, values: &[f64], color: Color32, end_dot: bool) {
    if values.len() < 2 {
        return;
    }
    let min_v = values.iter().cloned().fold(f64::INFINITY, f64::min);
    let max_v = values.iter().cloned().fold(f64::NEG_INFINITY, f64::max);
    let span = max_v - min_v;
    let mut points = Vec::with_capacity(values.len());
    for (index, value) in values.iter().enumerate() {
        let t = index as f32 / (values.len() - 1) as f32;
        let normalized = if span > 0.0001 {
            ((value - min_v) / span) as f32
        } else {
            0.5
        };
        points.push(pos2(
            rect.left() + t * rect.width(),
            rect.bottom() - normalized * rect.height(),
        ));
    }
    p.add(Shape::line(points.clone(), Stroke::new(2.1, color)));
    if end_dot {
        if let Some(last) = points.last() {
            p.circle_filled(*last, 3.7, gold_bright());
            p.circle_filled(*last, 1.8, hero());
        }
    }
}

fn draw_stat_card(ui: &mut Ui, label: &str, value: &str) {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 94.0), Sense::hover());
    let p = ui.painter();
    p.rect_filled(rect, CornerRadius::same(20), surface());
    p.rect_stroke(
        rect,
        CornerRadius::same(20),
        Stroke::new(1.0, border()),
        StrokeKind::Inside,
    );
    p.text(
        rect.min + vec2(14.0, 13.0),
        Align2::LEFT_TOP,
        label,
        manrope_bold(9.5),
        ink_muted(),
    );
    p.text(
        rect.min + vec2(14.0, 35.0),
        Align2::LEFT_TOP,
        value,
        fraunces(27.0),
        ink(),
    );
}

fn draw_progress_hero(ui: &mut Ui, state: &AppState, days: usize) {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 204.0), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    p.rect_filled(rect, CornerRadius::same(28), hero());
    let p2 = &p;
    for (radius, alpha) in [(180.0, 6), (130.0, 7), (90.0, 8)] {
        p2.circle_filled(
            rect.right_top() + vec2(-100.0, 40.0),
            radius,
            Color32::from_rgba_unmultiplied(125, 200, 176, alpha),
        );
    }
    let origin = rect.min;
    p.text(
        origin + vec2(22.0, 18.0),
        Align2::LEFT_TOP,
        "CONSTANCIA",
        manrope_extra(9.5),
        gold_bright(),
    );
    let score = (state.consistency(days, state.today) * 100.0).round() as i32;
    p.text(
        origin + vec2(20.0, 32.0),
        Align2::LEFT_TOP,
        format!("{score}%"),
        fraunces(66.0),
        cream(),
    );
    let previous = state.previous_consistency(days, state.today);
    let pill_text = if previous > 0.0 {
        let delta = ((state.consistency(days, state.today) - previous) * 100.0).round() as i32;
        let unit = if delta.abs() == 1 { "pt" } else { "pts" };
        format!("{delta} {unit} frente al periodo anterior")
    } else {
        "Aún sin periodo anterior".to_string()
    };
    let pill_rect = Rect::from_min_size(origin + vec2(21.0, 144.0), vec2(244.0, 28.0));
    p.rect_filled(
        pill_rect,
        CornerRadius::same(99),
        Color32::from_rgba_unmultiplied(125, 200, 176, 34),
    );
    p.text(
        pill_rect.left_center() + vec2(10.0, 0.0),
        Align2::LEFT_CENTER,
        pill_text,
        manrope_bold(9.5),
        Color32::from_rgb(168, 223, 206),
    );
    let chart_width = (width * 0.38).clamp(190.0, 330.0);
    let chart_rect = Rect::from_min_size(
        pos2(rect.right() - chart_width - 20.0, rect.top() + 52.0),
        vec2(chart_width, 124.0),
    );
    let series = state.day_ratio_series(state.today, days);
    draw_trend_line(
        &p,
        chart_rect,
        &series,
        Color32::from_rgb(144, 214, 186),
        true,
    );
}

fn draw_heatmap_card(ui: &mut Ui, state: &AppState) {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 242.0), Sense::hover());
    let p = ui.painter();
    p.rect_filled(rect, CornerRadius::same(24), surface());
    p.rect_stroke(
        rect,
        CornerRadius::same(24),
        Stroke::new(1.0, border()),
        StrokeKind::Inside,
    );
    let origin = rect.min;
    p.text(
        origin + vec2(16.0, 13.0),
        Align2::LEFT_TOP,
        "Mapa de constancia",
        manrope_extra(14.5),
        ink(),
    );
    let with_record = state.days_with_any_record(35, state.today);
    p.text(
        origin + vec2(16.0, 38.0),
        Align2::LEFT_TOP,
        "Cinco semanas de pequeños pasos",
        manrope_extra(11.5),
        ink(),
    );
    let cells = state.heatmap_days();
    let left = origin.x + 17.0;
    let candidate_cell = ((width * 0.46) - 36.0) / 7.0;
    let cell_width = candidate_cell.clamp(36.0, 64.0);
    let grid_width = cell_width * 7.0 + 36.0;
    let gap = 5.0;
    for (col, label) in ["L", "M", "M", "J", "V", "S", "D"].iter().enumerate() {
        p.text(
            pos2(left + cell_width * (col as f32 + 0.5) + gap * col as f32, origin.y + 64.0),
            Align2::CENTER_BOTTOM,
            *label,
            manrope_extra(8.0),
            ink_muted(),
        );
    }
    let top = origin.y + 70.0;
    let cell_height = 24.0;
    for row in 0..5 {
        for col in 0..7 {
            let index = row * 7 + col;
            let day = cells.get(index).copied().flatten();
            let cell_rect = Rect::from_min_size(
                pos2(
                    left + col as f32 * (cell_width + gap),
                    top + row as f32 * (cell_height + gap),
                ),
                vec2(cell_width, cell_height),
            );
            if let Some(day) = day {
                let level = heat_level(state.day_ratio(day));
                let color = match level {
                    1 => Color32::from_rgb(217, 232, 223),
                    2 => Color32::from_rgb(177, 209, 193),
                    3 => Color32::from_rgb(123, 176, 155),
                    4 => Color32::from_rgb(47, 119, 99),
                    _ => Color32::from_rgb(238, 242, 234),
                };
                p.rect_filled(cell_rect, CornerRadius::same(6), color);
                if day == state.today {
                    p.rect_stroke(
                        cell_rect,
                        CornerRadius::same(6),
                        Stroke::new(1.6, gold()),
                        StrokeKind::Inside,
                    );
                }
            }
        }
    }
    let legend_y = origin.y + 226.0;
    p.text(
        pos2(left, legend_y),
        Align2::LEFT_CENTER,
        "Menos",
        manrope_bold(8.3),
        ink_muted(),
    );
    for (index, color) in [
        Color32::from_rgb(238, 242, 234),
        Color32::from_rgb(217, 232, 223),
        Color32::from_rgb(177, 209, 193),
        Color32::from_rgb(123, 176, 155),
        Color32::from_rgb(47, 119, 99),
    ]
    .iter()
    .enumerate()
    {
        let legend_rect = Rect::from_min_size(
            pos2(left + 44.0 + index as f32 * 14.0, legend_y - 5.0),
            vec2(10.0, 10.0),
        );
        p.rect_filled(legend_rect, CornerRadius::same(3), *color);
    }
    p.text(
        pos2(left + 44.0 + 5.0 * 14.0 + 3.0, legend_y),
        Align2::LEFT_CENTER,
        "Más",
        manrope_bold(8.3),
        ink_muted(),
    );
    let right_x = left + grid_width + 34.0;
    p.text(
        pos2(right_x, origin.y + 74.0),
        Align2::LEFT_TOP,
        format!("{with_record}/35"),
        fraunces(43.0),
        ink(),
    );
    p.text(
        pos2(right_x, origin.y + 126.0),
        Align2::LEFT_TOP,
        "días con registro",
        manrope_semibold(10.5),
        ink_muted(),
    );
    let today_swatch = Rect::from_min_size(pos2(right_x, origin.y + 165.0), vec2(19.0, 19.0));
    p.rect_stroke(
        today_swatch,
        CornerRadius::same(6),
        Stroke::new(1.6, gold()),
        StrokeKind::Inside,
    );
    p.text(
        pos2(right_x + 28.0, today_swatch.center().y),
        Align2::LEFT_CENTER,
        "Hoy",
        manrope_bold(9.0),
        Color32::from_rgb(141, 106, 34),
    );
}

fn draw_progress_chart_card(p: &Painter, rect: Rect) {
    p.rect_filled(rect, CornerRadius::same(24), surface());
    p.rect_stroke(
        rect,
        CornerRadius::same(24),
        Stroke::new(1.0, border()),
        StrokeKind::Inside,
    );
}

fn draw_local_insights(ui: &mut Ui, state: &AppState, days: usize) {
    let insights = state.local_insights(days, state.today);
    card_frame().show(ui, |ui| {
        ui.set_width(ui.available_width());
        ui.label(
            RichText::new("LO QUE DICEN TUS DATOS")
                .font(manrope_bold(9.5))
                .color(accent_text()),
        );
        ui.add_space(5.0);
        for line in insights {
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new("•")
                        .font(manrope_bold(15.0))
                        .color(gold()),
                );
                ui.label(
                    RichText::new(line)
                        .font(manrope_semibold(13.0))
                        .color(ink_soft()),
                );
            });
            ui.add_space(2.0);
        }
        ui.add_space(3.0);
        ui.label(
            RichText::new("Frases derivadas de tus registros con reglas locales.")
                .font(manrope_bold(9.5))
                .color(ink_muted()),
        );
    });
}

fn draw_weekday_pattern(ui: &mut Ui, state: &AppState, days: usize) {
    let width = ui.available_width();
    let height = 228.0;
    let (rect, _) = ui.allocate_exact_size(vec2(width, height), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    draw_progress_chart_card(&p, rect);
    p.text(
        rect.min + vec2(16.0, 13.0),
        Align2::LEFT_TOP,
        "Patrón semanal",
        manrope_extra(14.5),
        ink(),
    );
    p.text(
        rect.min + vec2(16.0, 35.0),
        Align2::LEFT_TOP,
        format!("Constancia media por día · últimos {days} días"),
        manrope_extra(10.5),
        ink_muted(),
    );
    let values = state.weekday_consistency(days, state.today);
    let best_index = values
        .iter()
        .enumerate()
        .max_by(|(_, a), (_, b)| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal))
        .map(|(index, _)| index)
        .unwrap_or(0);
    let best = values[best_index];
    let chart_left = rect.left() + 16.0;
    let chart_width = rect.width() - 32.0;
    let column_width = chart_width / 7.0;
    let baseline = rect.bottom() - 58.0;
    let chart_top = rect.top() + 64.0;
    let chart_height = (baseline - chart_top).max(1.0);
    let names = ["lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"];
    for (index, value) in values.iter().enumerate() {
        let center = chart_left + column_width * (index as f32 + 0.5);
        let is_best = best > 0.0 && index == best_index;
        let bar_height = if *value > 0.0 {
            ((*value as f32) * chart_height).max(3.0)
        } else {
            0.0
        };
        if bar_height > 0.0 {
            let bar = Rect::from_min_max(
                pos2(center - column_width * 0.22, baseline - bar_height),
                pos2(center + column_width * 0.22, baseline),
            );
            p.rect_filled(
                bar,
                CornerRadius {
                    nw: 7,
                    ne: 7,
                    sw: 3,
                    se: 3,
                },
                if is_best { gold() } else { primary() },
            );
        }
        p.text(
            pos2(center, baseline - bar_height - 5.0),
            Align2::CENTER_BOTTOM,
            format!("{:.0}%", value * 100.0),
            manrope_extra(9.0),
            if is_best { accent_text() } else { ink_muted() },
        );
        p.text(
            pos2(center, baseline + 14.0),
            Align2::CENTER_CENTER,
            ["L", "M", "M", "J", "V", "S", "D"][index],
            manrope_extra(9.0),
            ink_muted(),
        );
    }
    p.text(
        pos2(rect.left() + 16.0, rect.bottom() - 16.0),
        Align2::LEFT_BOTTOM,
        if best > 0.0 {
            format!("Tu día más fuerte: {} · {:.0}%", names[best_index], best * 100.0)
        } else {
            "Todavía no hay registros suficientes para comparar tus días.".to_owned()
        },
        manrope_bold(10.0),
        if best > 0.0 { ink() } else { ink_muted() },
    );
}

fn draw_distribution_card(ui: &mut Ui, state: &AppState, days: usize, habit: Option<&Habit>) {
    let width = ui.available_width();
    let height = 228.0;
    let (rect, _) = ui.allocate_exact_size(vec2(width, height), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    draw_progress_chart_card(&p, rect);
    p.text(
        rect.min + vec2(16.0, 13.0),
        Align2::LEFT_TOP,
        "Distribución por nivel",
        manrope_extra(14.5),
        ink(),
    );
    let Some(habit) = habit else {
        p.text(
            rect.min + vec2(16.0, 36.0),
            Align2::LEFT_TOP,
            "Cuando registres un hábito con cantidad o duración,",
            manrope_extra(10.5),
            ink_muted(),
        );
        p.text(
            rect.min + vec2(16.0, 51.0),
            Align2::LEFT_TOP,
            "verás aquí cómo se reparten tus días.",
            manrope_extra(10.5),
            ink_muted(),
        );
        return;
    };
    p.text(
        rect.min + vec2(16.0, 35.0),
        Align2::LEFT_TOP,
        format!("{} · {days} días", habit.name),
        manrope_extra(10.5),
        ink_muted(),
    );
    let bins = state.habit_ratio_histogram(habit, days, state.today);
    let max_count = bins.iter().copied().max().unwrap_or(0).max(1);
    let labels = ["0–24%", "25–49%", "50–74%", "75–99%", "100%"];
    let chart_left = rect.left() + 16.0;
    let chart_width = rect.width() - 32.0;
    let column_width = chart_width / 5.0;
    let baseline = rect.bottom() - 54.0;
    let chart_top = rect.top() + 64.0;
    let chart_height = (baseline - chart_top).max(1.0);
    for (index, count) in bins.iter().enumerate() {
        let center = chart_left + column_width * (index as f32 + 0.5);
        let bar_height = if *count > 0 {
            ((*count as f32 / max_count as f32) * chart_height).max(3.0)
        } else {
            0.0
        };
        if bar_height > 0.0 {
            let bar = Rect::from_min_max(
                pos2(center - column_width * 0.20, baseline - bar_height),
                pos2(center + column_width * 0.20, baseline),
            );
            p.rect_filled(
                bar,
                CornerRadius {
                    nw: 7,
                    ne: 7,
                    sw: 3,
                    se: 3,
                },
                if index == 4 { gold() } else { primary() },
            );
        }
        p.text(
            pos2(center, baseline - bar_height - 4.0),
            Align2::CENTER_BOTTOM,
            count.to_string(),
            manrope_extra(9.0),
            ink_muted(),
        );
        p.text(
            pos2(center, baseline + 14.0),
            Align2::CENTER_CENTER,
            labels[index],
            manrope_bold(8.5),
            ink_muted(),
        );
    }
    let dominant = bins
        .iter()
        .enumerate()
        .max_by_key(|(_, count)| **count)
        .map(|(index, _)| index)
        .unwrap_or(0);
    p.text(
        pos2(rect.left() + 16.0, rect.bottom() - 14.0),
        Align2::LEFT_BOTTOM,
        format!("Lo más habitual: {} del objetivo · {} días", labels[dominant], bins[dominant]),
        manrope_bold(10.0),
        ink(),
    );
}

fn draw_scatter_card(ui: &mut Ui, state: &AppState, days: usize, habit: Option<&Habit>) {
    let width = ui.available_width();
    let height = 242.0;
    let (rect, _) = ui.allocate_exact_size(vec2(width, height), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    draw_progress_chart_card(&p, rect);
    p.text(
        rect.min + vec2(16.0, 13.0),
        Align2::LEFT_TOP,
        "Dispersión de registros",
        manrope_extra(14.5),
        ink(),
    );
    let Some(habit) = habit else {
        p.text(
            rect.min + vec2(16.0, 36.0),
            Align2::LEFT_TOP,
            "Elige un hábito numérico para ver sus valores a lo largo del periodo.",
            manrope_extra(10.5),
            ink_muted(),
        );
        return;
    };
    let points = state.habit_scatter_points(habit, days, state.today);
    p.text(
        rect.min + vec2(16.0, 35.0),
        Align2::LEFT_TOP,
        format!("{} · {} registros", habit.name, points.len()),
        manrope_extra(10.5),
        ink_muted(),
    );
    if points.is_empty() {
        p.text(
            rect.min + vec2(16.0, 62.0),
            Align2::LEFT_TOP,
            "Aún no hay valores registrados en este periodo.",
            manrope_extra(10.5),
            ink_muted(),
        );
        return;
    }
    let target = habit.target.filter(|value| *value > 0.0);
    let max_value = points
        .iter()
        .map(|(_, value)| *value)
        .fold(target.unwrap_or(0.0), f64::max)
        .max(1.0)
        * 1.12;
    let chart_left = rect.left() + 24.0;
    let chart_right = rect.right() - 16.0;
    let chart_top = rect.top() + 70.0;
    let chart_bottom = rect.bottom() - 48.0;
    let chart_height = (chart_bottom - chart_top).max(1.0);
    let chart_width = (chart_right - chart_left).max(1.0);
    p.line_segment(
        [
            pos2(chart_left, chart_bottom),
            pos2(chart_right, chart_bottom),
        ],
        Stroke::new(1.0, border()),
    );
    if let Some(target) = target {
        let y = chart_bottom - (target / max_value).clamp(0.0, 1.0) as f32 * chart_height;
        p.line_segment(
            [pos2(chart_left, y), pos2(chart_right, y)],
            Stroke::new(1.0, gold()),
        );
        p.text(
            pos2(chart_right, y - 5.0),
            Align2::RIGHT_BOTTOM,
            format!("Objetivo {}", format_value(target)),
            manrope_bold(9.0),
            gold(),
        );
    }
    let denominator = days.saturating_sub(1).max(1) as f32;
    for (index, value) in &points {
        let x = if days <= 1 {
            (chart_left + chart_right) / 2.0
        } else {
            chart_left + chart_width * *index as f32 / denominator
        };
        let y = chart_bottom - (*value / max_value).clamp(0.0, 1.0) as f32 * chart_height;
        p.circle_filled(pos2(x, y), 3.4, primary());
    }
    p.text(
        pos2(chart_left, chart_bottom + 13.0),
        Align2::LEFT_CENTER,
        format!("hace {} días", days.saturating_sub(1)),
        manrope_semibold(9.0),
        ink_muted(),
    );
    p.text(
        pos2(chart_right, chart_bottom + 13.0),
        Align2::RIGHT_CENTER,
        "Hoy",
        manrope_semibold(9.0),
        ink_muted(),
    );
    p.text(
        pos2(rect.left() + 16.0, rect.bottom() - 12.0),
        Align2::LEFT_BOTTOM,
        "Cada punto es un día con registro; la línea dorada marca el objetivo.",
        manrope_bold(10.0),
        ink(),
    );
}

fn draw_time_pattern_card(ui: &mut Ui, state: &AppState, days: usize, habit: Option<&Habit>) {
    let width = ui.available_width();
    let height = 250.0;
    let (rect, _) = ui.allocate_exact_size(vec2(width, height), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    draw_progress_chart_card(&p, rect);
    p.text(
        rect.min + vec2(16.0, 13.0),
        Align2::LEFT_TOP,
        "Patrones por hora",
        manrope_extra(14.5),
        ink(),
    );
    let Some(habit) = habit else {
        p.text(
            rect.min + vec2(16.0, 36.0),
            Align2::LEFT_TOP,
            "Elige un hábito numérico para ver a qué horas registras sus valores.",
            manrope_extra(10.5),
            ink_muted(),
        );
        return;
    };
    let bands = state.habit_time_bands(habit.id, days, state.today);
    let total: usize = bands.iter().sum();
    p.text(
        rect.min + vec2(16.0, 35.0),
        Align2::LEFT_TOP,
        format!("{} · {} registros con hora", habit.name, total),
        manrope_extra(10.5),
        ink_muted(),
    );
    if total == 0 {
        p.text(
            rect.min + vec2(16.0, 64.0),
            Align2::LEFT_TOP,
            "Añade la hora a tus registros para descubrir en qué momento del día sueles hacerlo.",
            manrope_extra(10.5),
            ink_muted(),
        );
        return;
    }
    let labels = ["00–03", "04–07", "08–11", "12–15", "16–19", "20–23"];
    let chart_left = rect.left() + 22.0;
    let chart_right = rect.right() - 18.0;
    let chart_top = rect.top() + 72.0;
    let chart_bottom = rect.bottom() - 50.0;
    let chart_height = (chart_bottom - chart_top).max(1.0);
    let chart_width = (chart_right - chart_left).max(1.0);
    let slot_width = chart_width / 6.0;
    let max_count = bands.iter().copied().max().unwrap_or(0).max(1) as f32;
    let dominant = bands
        .iter()
        .enumerate()
        .max_by_key(|(_, count)| **count)
        .map(|(index, _)| index)
        .unwrap_or(0);
    p.line_segment(
        [pos2(chart_left, chart_bottom), pos2(chart_right, chart_bottom)],
        Stroke::new(1.0, border()),
    );
    for (index, count) in bands.iter().enumerate() {
        let center_x = chart_left + slot_width * (index as f32 + 0.5);
        if *count > 0 {
            let bar_height = (*count as f32 / max_count).max(0.04) * chart_height;
            let bar = Rect::from_min_max(
                pos2(center_x - 9.0, chart_bottom - bar_height),
                pos2(center_x + 9.0, chart_bottom),
            );
            p.rect_filled(
                bar,
                CornerRadius::same(4),
                if index == dominant { gold() } else { primary() },
            );
            p.text(
                pos2(center_x, bar.top() - 4.0),
                Align2::CENTER_BOTTOM,
                count.to_string(),
                manrope_bold(9.0),
                ink_muted(),
            );
        }
        p.text(
            pos2(center_x, chart_bottom + 13.0),
            Align2::CENTER_CENTER,
            labels[index],
            manrope_semibold(8.5),
            ink_muted(),
        );
    }
    p.text(
        pos2(rect.left() + 16.0, rect.bottom() - 12.0),
        Align2::LEFT_BOTTOM,
        format!(
            "Lo más habitual: de {} · {} registros. Solo cuentan los registros con hora.",
            labels[dominant], bands[dominant]
        ),
        manrope_bold(10.0),
        ink(),
    );
}

fn draw_progress_row(ui: &mut Ui, state: &AppState, habit: &Habit, days: usize, spark_color: Color32, show_divider: bool) {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 50.0), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    let center_y = rect.center().y;
    let tile_rect = Rect::from_min_size(pos2(rect.left() + 12.0, center_y - 15.0), vec2(31.0, 31.0));
    draw_tile(&p, tile_rect, habit);
    let percent = (state.habit_completion_rate(habit, days, state.today) * 100.0).round() as i32;
    let text_left = rect.left() + 53.0;
    let spark_rect = Rect::from_min_size(
        pos2(rect.right() - 132.0, center_y - 13.0),
        vec2(58.0, 26.0),
    );
    let text_clip = Rect::from_min_max(
        pos2(text_left, rect.top()),
        pos2(spark_rect.left() - 5.0, rect.bottom()),
    );
    let tp = p.with_clip_rect(text_clip);
    tp.text(
        pos2(text_left, center_y - 10.0),
        Align2::LEFT_CENTER,
        &habit.name,
        manrope_extra(12.4),
        ink(),
    );
    tp.text(
        pos2(text_left, center_y + 8.0),
        Align2::LEFT_CENTER,
        streak_label(state.current_streak(habit, state.today)),
        manrope_semibold(10.0),
        ink_muted(),
    );
    let series = state.habit_series(habit, 30, state.today);
    if series.len() >= 2 {
        let mut points = Vec::new();
        for (index, value) in series.iter().enumerate() {
            let x = spark_rect.left() + spark_rect.width() * index as f32 / (series.len() - 1) as f32;
            let y = spark_rect.bottom() - (*value as f32).clamp(0.0, 1.0) * spark_rect.height();
            points.push(pos2(x, y));
        }
        p.add(Shape::line(points, Stroke::new(2.0, spark_color)));
    }
    p.text(
        pos2(rect.right() - 16.0, center_y),
        Align2::RIGHT_CENTER,
        format!("{percent}%"),
        manrope_extra(11.2),
        ink_soft(),
    );
    if show_divider {
        p.line_segment(
            [
                pos2(rect.left() + 53.0, rect.bottom() - 0.5),
                pos2(rect.right() - 12.0, rect.bottom() - 0.5),
            ],
            Stroke::new(1.0, border()),
        );
    }
}

fn draw_progress_habits_card(ui: &mut Ui, state: &AppState, days: usize) {
    let habits: Vec<Habit> = state.active_habits().cloned().collect();
    let colors = [
        Color32::from_rgb(234, 167, 137),
        Color32::from_rgb(140, 184, 211),
        Color32::from_rgb(126, 200, 171),
        Color32::from_rgb(197, 168, 220),
        Color32::from_rgb(229, 196, 111),
        Color32::from_rgb(228, 160, 180),
    ];
    Frame::new()
        .fill(surface())
        .corner_radius(CornerRadius::same(24))
        .stroke(Stroke::new(1.0, border()))
        .inner_margin(Margin::ZERO)
        .show(ui, |ui| {
            ui.set_width(ui.available_width());
            if habits.is_empty() {
                ui.add_space(14.0);
                ui.horizontal(|ui| {
                    ui.add_space(16.0);
                    ui.label(
                        RichText::new("Cuando registres tu primer hábito, aquí aparecerán su tendencia y su constancia.")
                            .font(manrope_semibold(11.0))
                            .color(ink_muted()),
                    );
                });
                ui.add_space(14.0);
            } else {
                for (index, habit) in habits.iter().enumerate() {
                    draw_progress_row(
                        ui,
                        state,
                        habit,
                        days,
                        colors[index % colors.len()],
                        index != habits.len() - 1,
                    );
                }
            }
        });
}

impl AstroniumApp {
    fn draw_progress(&mut self, ui: &mut Ui) {
        let mut chosen_period = None;
        page_header(ui, "TU RITMO", "Progreso");
        ui.add_space(10.0);
        ui.horizontal(|ui| {
            for (index, label) in ["7 días", "30 días", "90 días"].iter().enumerate() {
                if choice_chip(ui, label, self.period_index == index, 100.0) {
                    chosen_period = Some(index);
                }
            }
        });
        if let Some(index) = chosen_period {
            self.period_index = index;
        }
        let state = self.state.clone();
        let days = [7_usize, 30, 90][self.period_index];
        ui.add_space(10.0);
        let width = ui.available_width();
        let gap = 18.0;
        let left_width = (width - gap) * 0.64;
        let right_width = width - gap - left_width;
        ui.horizontal_top(|ui| {
            ui.allocate_ui_with_layout(vec2(left_width, 0.0), Layout::top_down(Align::Min), |ui| {
                ui.set_width(left_width);
                draw_progress_hero(ui, &state, days);
            });
            ui.add_space(gap);
            ui.allocate_ui_with_layout(vec2(right_width, 0.0), Layout::top_down(Align::Min), |ui| {
                ui.set_width(right_width);
                let active = state.active_days(days, state.today, 0.5);
                draw_stat_card(ui, "Días activos", &format!("{active}/{days}"));
                ui.add_space(14.0);
                let best = state
                    .active_habits()
                    .map(|habit| state.best_streak(habit))
                    .max()
                    .unwrap_or(0);
                draw_stat_card(ui, "Mejor racha", &days_label(best));
            });
        });
        ui.add_space(16.0);
        let _ = section_header(ui, "Lecturas locales", None);
        ui.add_space(5.0);
        draw_local_insights(ui, &state, days);
        ui.add_space(16.0);
        let numeric_habits: Vec<Habit> = state
            .active_habits()
            .filter(|habit| habit.entry_mode != EntryMode::Check)
            .cloned()
            .collect();
        let chart_gap = 18.0;
        let chart_width = ui.available_width();
        let chart_left = (chart_width - chart_gap) * 0.56;
        let chart_right = chart_width - chart_gap - chart_left;
        ui.horizontal_top(|ui| {
            ui.allocate_ui_with_layout(
                vec2(chart_left, 0.0),
                Layout::top_down(Align::Min),
                |ui| {
                    ui.set_width(chart_left);
                    draw_weekday_pattern(ui, &state, days);
                },
            );
            ui.add_space(chart_gap);
            ui.allocate_ui_with_layout(
                vec2(chart_right, 0.0),
                Layout::top_down(Align::Min),
                |ui| {
                    ui.set_width(chart_right);
                    let mut selected_id = self
                        .distribution_habit_id
                        .filter(|id| numeric_habits.iter().any(|habit| habit.id == *id))
                        .or_else(|| numeric_habits.first().map(|habit| habit.id));
                    if numeric_habits.len() > 1 {
                        ui.horizontal_wrapped(|ui| {
                            for habit in &numeric_habits {
                                if choice_chip(ui, &habit.name, selected_id == Some(habit.id), 150.0) {
                                    selected_id = Some(habit.id);
                                }
                            }
                        });
                        ui.add_space(5.0);
                    }
                    let selected_habit = selected_id
                        .and_then(|id| numeric_habits.iter().find(|habit| habit.id == id));
                    draw_distribution_card(ui, &state, days, selected_habit);
                    ui.add_space(10.0);
                    draw_scatter_card(ui, &state, days, selected_habit);
                    ui.add_space(10.0);
                    draw_time_pattern_card(ui, &state, days, selected_habit);
                    if selected_id != self.distribution_habit_id {
                        self.distribution_habit_id = selected_id;
                    }
                },
            );
        });
        ui.add_space(16.0);
        draw_heatmap_card(ui, &state);
        ui.add_space(16.0);
        let _ = section_header(ui, "Tus hábitos", None);
        ui.add_space(5.0);
        draw_progress_habits_card(ui, &state, days);
    }
}

fn hill_polygon(rect: Rect, top_height: f32, phase: f32) -> Vec<Pos2> {
    let mut points = vec![rect.left_bottom(), rect.right_bottom(), rect.right_top() + vec2(0.0, top_height)];
    let steps = 28;
    for i in (0..=steps).rev() {
        let t = i as f32 / steps as f32;
        let x = rect.left() + rect.width() * t;
        let wave = (t * 3.4 + phase).sin() * 0.5 + (t * 7.1 + phase * 0.7).sin() * 0.18;
        let y = rect.top() + top_height + wave * rect.height() * 0.16;
        points.push(pos2(x, y));
    }
    points
}

fn draw_diary_landscape(ui: &mut Ui, height: f32) {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, height), Sense::hover());
    let p = ui.painter().with_clip_rect(rect);
    p.rect_filled(rect, CornerRadius::same(18), Color32::from_rgb(248, 223, 185));
    let sun_center = rect.min + vec2(width * 0.68, height * 0.34);
    for (radius, alpha) in [(height * 0.29, 32), (height * 0.2, 50)] {
        p.circle_filled(sun_center, radius, Color32::from_rgba_unmultiplied(248, 218, 159, alpha));
    }
    p.circle_filled(sun_center, height * 0.18, Color32::from_rgb(247, 214, 143));
    let back_rect = Rect::from_min_max(
        pos2(rect.left(), rect.top() + height * 0.50),
        pos2(rect.right(), rect.bottom()),
    );
    p.add(Shape::convex_polygon(
        hill_polygon(back_rect, 0.0, 1.1),
        Color32::from_rgb(94, 132, 115),
        Stroke::NONE,
    ));
    let front_rect = Rect::from_min_max(
        pos2(rect.left(), rect.top() + height * 0.68),
        pos2(rect.right(), rect.bottom()),
    );
    p.add(Shape::convex_polygon(
        hill_polygon(front_rect, 0.0, 2.4),
        Color32::from_rgb(29, 81, 68),
        Stroke::NONE,
    ));
    for (sx, sy, tx, ty) in [
        (0.08, 0.98, 0.23, 0.25),
        (0.90, 0.98, 0.78, 0.2),
    ] {
        p.line_segment(
            [
                rect.min + vec2(width * sx, height * sy),
                rect.min + vec2(width * tx, height * ty),
            ],
            Stroke::new(1.1, Color32::from_rgba_unmultiplied(230, 231, 207, 180)),
        );
    }
    p.circle_filled(rect.min + vec2(width * 0.28, height * 0.25), 1.5, Color32::from_rgb(245, 213, 141));
    p.circle_filled(rect.min + vec2(width * 0.52, height * 0.2), 1.0, Color32::from_rgb(245, 213, 141));
}

fn draw_day_strip(ui: &mut Ui, state: &AppState, selected: NaiveDate) -> Option<NaiveDate> {
    let width = ui.available_width();
    let (rect, _) = ui.allocate_exact_size(vec2(width, 64.0), Sense::hover());
    let mut chosen = None;
    let monday = state.today
        - chrono::Duration::days(state.today.weekday().num_days_from_monday() as i64);
    let days: Vec<NaiveDate> = (0..7)
        .map(|offset| monday + chrono::Duration::days(offset))
        .collect();
    let slot = width / 7.0;
    for (index, day) in days.iter().enumerate() {
        let active = *day == selected;
        let center_x = rect.left() + slot * (index as f32 + 0.5);
        let p = ui.painter();
        p.text(
            pos2(center_x, rect.top() + 16.0),
            Align2::CENTER_CENTER,
            week_day_letter(*day),
            manrope_extra(8.5),
            if active { accent_text() } else { ink_muted() },
        );
        if active {
            p.circle_filled(pos2(center_x, rect.top() + 42.0), 16.0, primary());
        }
        p.text(
            pos2(center_x, rect.top() + 42.0),
            Align2::CENTER_CENTER,
            day.day().to_string(),
            manrope_extra(11.0),
            if active { cream() } else { ink_soft() },
        );
        let hit = Rect::from_center_size(pos2(center_x, rect.top() + 34.0), vec2(slot, 58.0));
        if *day <= state.today {
            let response = ui.interact(hit, ui.scope_id().with(("diary_day", day)), Sense::click());
            if response.clicked() {
                chosen = Some(*day);
            }
        }
    }
    chosen
}

fn draw_previous_row(ui: &mut Ui, entry: &DiaryEntry) -> bool {
    let width = ui.available_width();
    let (rect, response) = ui.allocate_exact_size(vec2(width, 43.0), Sense::click());
    let p = ui.painter();
    p.rect_filled(rect, CornerRadius::same(14), surface());
    p.rect_stroke(
        rect,
        CornerRadius::same(14),
        Stroke::new(1.0, border()),
        StrokeKind::Inside,
    );
    let swatch = Rect::from_min_size(rect.left_center() + vec2(11.0, -12.5), vec2(25.0, 25.0));
    p.rect_filled(swatch, CornerRadius::same(8), Color32::from_rgb(218, 231, 219));
    let full_date = short_spanish_date(entry.date).to_uppercase();
    let mut date_parts = full_date.split_whitespace();
    let date_label = format!(
        "{} {}",
        date_parts.next().unwrap_or(""),
        date_parts
            .next()
            .unwrap_or("")
            .chars()
            .take(3)
            .collect::<String>()
    );
    p.text(
        pos2(rect.left() + 45.0, rect.center().y),
        Align2::LEFT_CENTER,
        date_label,
        manrope_extra(8.8),
        ink_muted(),
    );
    let first_line = entry.body.lines().next().unwrap_or("");
    let clip = Rect::from_min_max(
        pos2(rect.left() + 98.0, rect.top()),
        pos2(rect.right() - 16.0, rect.bottom()),
    );
    p.with_clip_rect(clip).text(
        pos2(rect.left() + 98.0, rect.center().y),
        Align2::LEFT_CENTER,
        first_line,
        manrope_bold(11.0),
        ink_soft(),
    );
    response.clicked()
}

impl AstroniumApp {
    fn draw_diary(&mut self, ui: &mut Ui) {
        let state = self.state.clone();
        let photos_dir = photo_ops::photos_dir_for_db(&self.db_path);
        let photo_ids = state
            .diary
            .get(&self.selected_day)
            .map(|entry| entry.photos.clone())
            .unwrap_or_default();
        let ctx = ui.ctx().clone();
        let mut loaded_textures = Vec::new();
        for hash in photo_ids {
            if self.photo_textures.contains_key(&hash) {
                continue;
            }
            if let Ok(bytes) = std::fs::read(photo_ops::photo_path(&photos_dir, &hash)) {
                if let Ok(image) = image::load_from_memory(&bytes) {
                    let rgba = image.to_rgba8();
                    let size = [rgba.width() as usize, rgba.height() as usize];
                    let color = egui::ColorImage::from_rgba_unmultiplied(size, rgba.as_raw());
                    let texture = ctx.load_texture(hash.clone(), color, egui::TextureOptions::LINEAR);
                    loaded_textures.push((hash, texture));
                }
            }
        }
        for (hash, texture) in loaded_textures {
            self.photo_textures.insert(hash, texture);
        }
        page_header(ui, "TU CUADERNO", "Diario");
        ui.add_space(4.0);
        ui.horizontal(|ui| {
            ui.label(
                RichText::new("BUSCAR")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            ui.add(
                TextEdit::singleline(&mut self.diary_search)
                    .hint_text("palabra o etiqueta en todas las páginas")
                    .desired_width(360.0)
                    .font(body(12.0))
                    .text_color(ink()),
            );
        });
        ui.add_space(6.0);
        let chosen = draw_day_strip(ui, &state, self.selected_day);
        if let Some(day) = chosen {
            self.select_day(day);
            return;
        }
        ui.add_space(12.0);
        let width = ui.available_width();
        let gap = 18.0;
        let left_width = (width - gap) * 0.64;
        let right_width = width - gap - left_width;
        let mut choose_day: Option<NaiveDate> = None;
        let mut start_editing = false;
        let mut save = false;
        let mut cancel = false;
        let mut add_photo = false;
        let mut remove_photo: Option<String> = None;
        let has_entry = state.diary.contains_key(&self.selected_day);
        let search_needle = self
            .diary_search
            .trim()
            .trim_start_matches('#')
            .to_lowercase();
        ui.horizontal_top(|ui| {
            ui.allocate_ui_with_layout(vec2(left_width, 0.0), Layout::top_down(Align::Min), |ui| {
                ui.set_width(left_width);
                card_frame()
                    .inner_margin(Margin::symmetric(17, 17))
                    .show(ui, |ui| {
                        if self.diary_editing {
                            ui.label(
                                RichText::new("Una página para el día")
                                    .font(fraunces(24.0))
                                    .color(ink()),
                            );
                            ui.label(
                                RichText::new(month_weekday_spanish(self.selected_day))
                                    .font(manrope_extra(9.3))
                                    .color(accent_text()),
                            );
                            ui.add_space(8.0);
                            ui.add(
                                TextEdit::multiline(&mut self.diary_body)
                                    .hint_text("Hoy me quedó…")
                                    .desired_rows(7)
                                    .desired_width(f32::INFINITY)
                                    .font(fraunces(19.0))
                                    .text_color(ink()),
                            );
                            ui.add_space(7.0);
                            ui.label(
                                RichText::new("ETIQUETAS")
                                    .font(manrope_extra(9.0))
                                    .color(ink_muted()),
                            );
                            ui.add(
                                TextEdit::singleline(&mut self.diary_tags)
                                    .hint_text("calma, caminar, familia")
                                    .desired_width(f32::INFINITY)
                                    .font(body(13.0))
                                    .text_color(ink()),
                            );
                            ui.add_space(8.0);
                            ui.horizontal(|ui| {
                                if soft_button(ui, "Cancelar", 96.0) {
                                    cancel = true;
                                }
                                if primary_button(ui, "Guardar página", 145.0) {
                                    save = true;
                                }
                            });
                        } else if let Some(entry) = self.state.diary.get(&self.selected_day) {
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.spacing_mut().item_spacing.y = 1.0;
                                    ui.label(
                                        RichText::new(self.selected_day.day().to_string())
                                            .font(fraunces(44.0))
                                            .color(ink()),
                                    );
                                    ui.label(
                                        RichText::new(month_weekday_spanish(self.selected_day))
                                            .font(manrope_extra(9.2))
                                            .color(ink_muted()),
                                    );
                                });
                                ui.with_layout(Layout::right_to_left(Align::Min), |ui| {
                                    let (star_rect, _) =
                                        ui.allocate_exact_size(vec2(34.0, 34.0), Sense::hover());
                                    ui.painter().circle_filled(star_rect.center(), 17.0, Color32::from_rgb(244, 231, 200));
                                    draw_star_seed(
                                        ui.painter(),
                                        star_rect.center(),
                                        8.0,
                                        Color32::from_rgb(155, 118, 40),
                                    );
                                });
                            });
                            ui.add_space(8.0);
                            ui.label(
                                RichText::new("HOY ME QUEDÓ…")
                                    .font(manrope_extra(9.5))
                                    .color(accent_text()),
                            );
                            ui.add_space(2.0);
                            ui.label(
                                RichText::new(&entry.body)
                                    .font(fraunces(20.0))
                                    .color(ink()),
                            );
                            if !entry.tags.is_empty() {
                                ui.add_space(7.0);
                                ui.horizontal_wrapped(|ui| {
                                    for tag in &entry.tags {
                                        Frame::new()
                                            .fill(surface_alt())
                                            .corner_radius(CornerRadius::same(99))
                                            .inner_margin(Margin::symmetric(9, 5))
                                            .show(ui, |ui| {
                                                ui.label(
                                                    RichText::new(format!("# {tag}"))
                                                        .font(manrope_extra(10.0))
                                                        .color(primary()),
                                                );
                                            });
                                    }
                                });
                            }
                            if !entry.photos.is_empty() {
                                ui.add_space(9.0);
                                ui.label(
                                    RichText::new("FOTOS")
                                        .font(manrope_extra(9.0))
                                        .color(accent_text()),
                                );
                                ui.add_space(3.0);
                                ui.horizontal_wrapped(|ui| {
                                    for hash in &entry.photos {
                                        ui.vertical(|ui| {
                                            if let Some(texture) = self.photo_textures.get(hash) {
                                                ui.add(
                                                    egui::Image::new(texture)
                                                        .fit_to_exact_size(vec2(154.0, 112.0)),
                                                );
                                            } else {
                                                ui.label(
                                                    RichText::new("Foto pendiente de sincronizar")
                                                        .font(manrope_semibold(10.0))
                                                        .color(ink_muted()),
                                                );
                                            }
                                            if ui
                                                .add(
                                                    egui::Button::new(
                                                        RichText::new("Quitar")
                                                            .font(manrope_bold(9.5))
                                                            .color(accent_text()),
                                                    )
                                                    .frame(false),
                                                )
                                                .clicked()
                                            {
                                                remove_photo = Some(hash.clone());
                                            }
                                        });
                                        ui.add_space(4.0);
                                    }
                                });
                            }
                            ui.add_space(11.0);
                            draw_diary_landscape(ui, 150.0);
                            ui.add_space(2.0);
                            let response = ui.add(
                                egui::Button::new(
                                    RichText::new("Editar página")
                                        .font(manrope_extra(11.0))
                                        .color(accent_text()),
                                )
                                .frame(false),
                            );
                            if response.clicked() {
                                start_editing = true;
                            }
                        } else {
                            ui.horizontal(|ui| {
                                ui.label(
                                    RichText::new(self.selected_day.day().to_string())
                                        .font(fraunces(44.0))
                                        .color(ink()),
                                );
                                ui.add_space(7.0);
                                ui.label(
                                    RichText::new(month_weekday_spanish(self.selected_day))
                                        .font(manrope_extra(9.2))
                                        .color(ink_muted()),
                                );
                            });
                            ui.add_space(8.0);
                            draw_diary_landscape(ui, 150.0);
                            ui.add_space(10.0);
                            ui.label(
                                RichText::new("Este día aún está en blanco.")
                                    .font(fraunces(23.0))
                                    .color(ink()),
                            );
                            ui.label(
                                RichText::new("Una frase, una idea o algo que no quieras olvidar.")
                                    .font(manrope_semibold(11.0))
                                    .color(ink_muted()),
                            );
                            ui.add_space(9.0);
                            if primary_button(ui, "Escribir página", 142.0) {
                                start_editing = true;
                            }
                        }
                    });
                if has_entry {
                    ui.add_space(8.0);
                    Frame::new()
                        .fill(surface())
                        .corner_radius(CornerRadius::same(20))
                        .stroke(Stroke::new(1.0, border()))
                        .inner_margin(Margin::same(12))
                        .show(ui, |ui| {
                            let at_photo_limit = state
                                .diary
                                .get(&self.selected_day)
                                .map(|entry| entry.photos.len() >= MAX_DIARY_PHOTOS)
                                .unwrap_or(false);
                            ui.label(
                                RichText::new(if at_photo_limit {
                                    "TRES FOTOS EN ESTA PÁGINA"
                                } else {
                                    "AÑADIR UNA FOTO"
                                })
                                    .font(manrope_extra(9.0))
                                    .color(ink_muted()),
                            );
                            if at_photo_limit {
                                ui.label(
                                    RichText::new("Esta página ya tiene tres fotos. Quita una para añadir otra.")
                                        .font(manrope_semibold(10.5))
                                        .color(ink_soft()),
                                );
                            } else {
                                ui.label(
                                    RichText::new("JPG o PNG desde una ruta de este equipo. Se reduce a 1600 px y se guarda como JPEG.")
                                        .font(manrope_semibold(10.5))
                                        .color(ink_soft()),
                                );
                                ui.add_space(3.0);
                                let field_width = (ui.available_width() - 112.0).max(160.0);
                                ui.horizontal(|ui| {
                                    ui.add(
                                        TextEdit::singleline(&mut self.diary_photo_path)
                                            .hint_text("C:\\ruta\\foto.jpg")
                                            .desired_width(field_width)
                                            .font(body(12.0))
                                            .text_color(ink()),
                                    );
                                    if primary_button(ui, "Añadir", 96.0) {
                                        add_photo = true;
                                    }
                                });
                            }
                            if let Some(error) = &self.diary_photo_error {
                                ui.label(
                                    RichText::new(error)
                                        .font(manrope_bold(10.5))
                                        .color(Color32::from_rgb(179, 86, 72)),
                                );
                            }
                        });
                }
            });
            ui.add_space(gap);
            ui.allocate_ui_with_layout(vec2(right_width, 0.0), Layout::top_down(Align::Min), |ui| {
                ui.set_width(right_width);
                if !search_needle.is_empty() {
                    let mut matches: Vec<&DiaryEntry> = state
                        .diary
                        .values()
                        .filter(|entry| {
                            entry.body.to_lowercase().contains(&search_needle)
                                || entry
                                    .tags
                                    .iter()
                                    .any(|tag| tag.to_lowercase().contains(&search_needle))
                        })
                        .collect();
                    matches.sort_by_key(|entry| std::cmp::Reverse(entry.date));
                    let _ = section_header(ui, &format!("Resultados ({})", matches.len()), None);
                    ui.add_space(4.0);
                    if matches.is_empty() {
                        ui.label(
                            RichText::new("No hay páginas que coincidan. Prueba otra palabra o etiqueta.")
                                .font(manrope_semibold(10.5))
                                .color(ink_muted()),
                        );
                    } else {
                        for entry in matches.iter().take(6) {
                            if draw_previous_row(ui, entry) {
                                choose_day = Some(entry.date);
                            }
                            ui.add_space(6.0);
                        }
                        if matches.len() > 6 {
                            ui.label(
                                RichText::new("Se muestran las 6 páginas más recientes.")
                                    .font(manrope_semibold(9.8))
                                    .color(ink_muted()),
                            );
                        }
                    }
                    ui.add_space(8.0);
                } else {
                    let mut previous: Vec<&DiaryEntry> = state
                        .diary
                        .values()
                        .filter(|entry| entry.date != self.selected_day)
                        .collect();
                    previous.sort_by_key(|entry| std::cmp::Reverse(entry.date));
                    let _ = section_header(ui, "Días anteriores", None);
                    ui.add_space(4.0);
                    if previous.is_empty() {
                        ui.label(
                            RichText::new("Todavía no hay otras páginas.")
                                .font(manrope_semibold(10.5))
                                .color(ink_muted()),
                        );
                    } else {
                        for entry in previous.iter().take(5) {
                            if draw_previous_row(ui, entry) {
                                choose_day = Some(entry.date);
                            }
                            ui.add_space(6.0);
                        }
                    }
                }
                ui.add_space(11.0);
                card_frame().show(ui, |ui| {
                    ui.label(
                        RichText::new(format!("{} EN PALABRAS", spanish_month(state.today).to_uppercase()))
                            .font(manrope_extra(9.0))
                            .color(accent_text()),
                    );
                    ui.add_space(5.0);
                    ui.horizontal(|ui| {
                        ui.label(
                            RichText::new(state.month_entry_count(state.today).to_string())
                                .font(fraunces(23.0))
                                .color(ink()),
                        );
                        ui.label(RichText::new("entradas").font(manrope_bold(9.0)).color(ink_muted()));
                        ui.add_space(10.0);
                        ui.label(
                            RichText::new(state.total_tag_count().to_string())
                                .font(fraunces(23.0))
                                .color(ink()),
                        );
                        ui.label(RichText::new("etiquetas").font(manrope_bold(9.0)).color(ink_muted()));
                    });
                });
            });
        });
        if let Some(day) = choose_day {
            self.select_day(day);
        }
        if add_photo {
            self.add_diary_photo_from_path();
        }
        if let Some(hash) = remove_photo {
            if self
                .repo
                .remove_diary_photo(self.selected_day, &hash)
                .is_ok()
            {
                self.reload();
            }
        }
        if start_editing {
            self.diary_editing = true;
        }
        if save {
            self.save_diary();
        }
        if cancel {
            self.load_diary_fields(self.selected_day);
        }
    }

    fn draw_devices(&mut self, ui: &mut Ui) {
        self.ensure_pairing_qr(ui.ctx());
        let pairing_qr_texture = self.pairing_qr_texture.as_ref();
        page_header(ui, "AJUSTES · SINCRONIZACIÓN", "Tus dispositivos");
        ui.add_space(12.0);
        let width = ui.available_width();
        let (hero_rect, _) = ui.allocate_exact_size(vec2(width, 218.0), Sense::hover());
        let p = ui.painter().with_clip_rect(hero_rect);
        p.rect_filled(hero_rect, CornerRadius::same(30), hero());
        for (radius, alpha) in [(190.0, 5), (135.0, 7), (90.0, 9)] {
            p.circle_filled(
                hero_rect.right_center() + vec2(-120.0, 0.0),
                radius,
                Color32::from_rgba_unmultiplied(246, 214, 150, alpha),
            );
        }
        let center = hero_rect.right_center() + vec2(-130.0, 0.0);
        draw_star_seed(&p, center, 20.0, gold());
        draw_leaf(
            &p,
            center + vec2(-48.0, 65.0),
            center + vec2(15.0, -15.0),
            18.0,
            Color32::from_rgba_unmultiplied(164, 198, 162, 130),
        );
        draw_leaf(
            &p,
            center + vec2(50.0, 60.0),
            center + vec2(90.0, -40.0),
            18.0,
            Color32::from_rgba_unmultiplied(112, 157, 128, 135),
        );
        let origin = hero_rect.min;
        p.text(
            origin + vec2(24.0, 22.0),
            Align2::LEFT_TOP,
            "CERCA, AUNQUE NO EN LA NUBE",
            manrope_extra(9.0),
            gold_bright(),
        );
        p.text(
            origin + vec2(24.0, 42.0),
            Align2::LEFT_TOP,
            "Tus datos,",
            fraunces(38.0),
            cream(),
        );
        p.text(
            origin + vec2(24.0, 84.0),
            Align2::LEFT_TOP,
            "en casa.",
            fraunces_italic(38.0),
            cream(),
        );
        p.text(
            origin + vec2(26.0, 135.0),
            Align2::LEFT_TOP,
            "Tu portátil y Android ya pueden encontrarse en esta red.\nSin cuentas, sin nube y sin servidores propios.",
            body(11.5),
            Color32::from_rgba_unmultiplied(255, 249, 239, 195),
        );
        ui.add_space(14.0);
        let mut rotate_code = false;
        let mut retry = false;
        if let Some(host) = self.host.as_ref() {
            if let Some(error) = &host.error {
                card_frame().show(ui, |ui| {
                    ui.label(
                        RichText::new("El anfitrión LAN no está activo")
                            .font(manrope_extra(15.0))
                            .color(ink()),
                    );
                    ui.label(RichText::new(error).font(manrope_semibold(11.5)).color(ink_soft()));
                    ui.add_space(6.0);
                    if soft_button(ui, "Reintentar", 120.0) {
                        retry = true;
                    }
                });
            } else {
                card_frame().show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let (dot_rect, _) = ui.allocate_exact_size(vec2(8.0, 8.0), Sense::hover());
                        ui.painter().circle_filled(dot_rect.center(), 4.0, Color32::from_rgb(77, 155, 125));
                        ui.label(
                            RichText::new("ANFITRIÓN LAN ACTIVO")
                                .font(manrope_extra(9.2))
                                .color(primary_strong()),
                        );
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            ui.label(
                                RichText::new(format!("Puerto {}", host.port))
                                    .font(manrope_bold(9.5))
                                    .color(ink_muted()),
                            );
                        });
                    });
                    ui.label(
                        RichText::new("Abre Astronium en Android → Dispositivos y escanea el QR; también puedes escribir la dirección, el código de emparejamiento y el código de seguridad TLS.")
                            .font(manrope_semibold(12.0))
                            .color(ink_soft()),
                    );
                    ui.add_space(6.0);
                    ui.label(
                        RichText::new("DIRECCIÓN DEL PORTÁTIL")
                            .font(manrope_extra(8.8))
                            .color(ink_muted()),
                    );
                    if host.local_addresses.is_empty() {
                        ui.label(
                            RichText::new(format!("https://127.0.0.1:{}", host.port))
                                .font(manrope_bold(13.0))
                                .color(ink()),
                        );
                    } else {
                        for addr in &host.local_addresses {
                            ui.label(
                                RichText::new(format!("https://{addr}:{}", host.port))
                                    .font(manrope_bold(13.0))
                                    .color(ink()),
                            );
                        }
                    }
                    ui.label(
                        RichText::new(format!(
                            "Desde el emulador de Android usa https://10.0.2.2:{}",
                            host.port
                        ))
                        .font(manrope_semibold(10.5))
                        .color(ink_muted()),
                    );
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        let (code_rect, _) = ui.allocate_exact_size(vec2(270.0, 82.0), Sense::hover());
                        ui.painter().rect_filled(code_rect, CornerRadius::same(18), surface_alt());
                        let cp = ui.painter().with_clip_rect(code_rect);
                        cp.text(
                            code_rect.min + vec2(14.0, 10.0),
                            Align2::LEFT_TOP,
                            "CÓDIGO DE EMPAREJAMIENTO",
                            manrope_extra(8.3),
                            ink_muted(),
                        );
                        let spaced = if host.pair_code.len() == 6 {
                            format!("{} {}", &host.pair_code[..3], &host.pair_code[3..])
                        } else {
                            host.pair_code.clone()
                        };
                        cp.text(
                            code_rect.left_bottom() + vec2(13.0, -10.0),
                            Align2::LEFT_BOTTOM,
                            spaced,
                            fraunces(36.0),
                            ink(),
                        );
                        ui.add_space(8.0);
                        ui.vertical(|ui| {
                            ui.label(
                                RichText::new("Compártelo sólo con tu teléfono.")
                                    .font(manrope_semibold(10.5))
                                    .color(ink_muted()),
                            );
                            if soft_button(ui, "Nuevo código", 125.0) {
                                rotate_code = true;
                            }
                        });
                    });
                    ui.add_space(4.0);
                    ui.label(
                        RichText::new("CÓDIGO DE SEGURIDAD TLS")
                            .font(manrope_extra(8.3))
                            .color(ink_muted()),
                    );
                    ui.label(
                        RichText::new(&host.security_code)
                            .font(manrope_extra(20.0))
                            .color(ink()),
                    );
                    ui.label(
                        RichText::new("Compáralo con el que muestra Android: la conexión usa HTTPS con un certificado propio y solo se acepta si coinciden.")
                            .font(manrope_semibold(9.8))
                            .color(ink_muted()),
                    );
                    if let Some(texture) = pairing_qr_texture {
                        ui.add_space(10.0);
                        ui.separator();
                        ui.add_space(6.0);
                        ui.horizontal(|ui| {
                            ui.add(
                                egui::Image::new(texture)
                                    .fit_to_exact_size(vec2(164.0, 164.0))
                                    .maintain_aspect_ratio(true),
                            );
                            ui.add_space(12.0);
                            ui.vertical(|ui| {
                                ui.label(
                                    RichText::new("EMPAREJAMIENTO POR QR")
                                        .font(manrope_extra(8.8))
                                        .color(ink_muted()),
                                );
                                ui.label(
                                    RichText::new("Abre Astronium en Android → Dispositivos y pulsa «Escanear QR del portátil».")
                                        .font(manrope_semibold(11.5))
                                        .color(ink_soft()),
                                );
                                ui.add_space(4.0);
                                ui.label(
                                    RichText::new("El QR contiene la dirección de esta red, el código de emparejamiento y el código de seguridad TLS. Compártelo solo con tu teléfono.")
                                        .font(manrope_semibold(10.0))
                                        .color(ink_muted()),
                                );
                            });
                        });
                    }
                });
            }
        } else {
            card_frame().show(ui, |ui| {
                ui.label(
                    RichText::new("El anfitrión LAN no se ha iniciado.")
                        .font(manrope_extra(14.0))
                        .color(ink()),
                );
            });
        }
        if rotate_code {
            if let Ok(code) = self.repo.rotate_pair_code() {
                if let Some(host) = self.host.as_mut() {
                    host.pair_code = code;
                }
            }
        }
        if retry {
            let wake_ctx = ui.ctx().clone();
            self.host = Some(HostServer::start_with_wakeup(
                self.db_path.clone(),
                Some(Arc::new(move || wake_ctx.request_repaint())),
            ));
        }
        ui.add_space(12.0);
        let mut theme_change: Option<DesktopTheme> = None;
        let mut motion_change: Option<bool> = None;
        card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new("Apariencia")
                        .font(manrope_extra(15.5))
                        .color(ink()),
                );
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.label(
                        RichText::new(format!(
                            "ATMÓSFERA · {}",
                            desktop_theme().label().to_uppercase()
                        ))
                        .font(manrope_extra(8.8))
                        .color(ink_muted()),
                    );
                });
            });
            ui.label(
                RichText::new("Cuatro atmósferas para tu cuaderno: Selva, Amanecer, Río y Noche. Elige la que te acompañe; la preferencia se guarda en tu base local.")
                    .font(manrope_semibold(11.4))
                    .color(ink_soft()),
            );
            ui.add_space(4.0);
            ui.horizontal_wrapped(|ui| {
                for theme in DesktopTheme::ALL {
                    if ui
                        .selectable_label(
                            desktop_theme() == theme,
                            RichText::new(theme.label())
                                .font(manrope_semibold(11.6))
                                .color(ink()),
                        )
                        .clicked()
                    {
                        theme_change = Some(theme);
                    }
                }
            });
            ui.label(
                RichText::new(desktop_theme().description())
                    .font(manrope_semibold(10.9))
                    .color(ink_muted()),
            );
            ui.add_space(9.0);
            ui.label(
                RichText::new("MOVIMIENTO")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            ui.label(
                RichText::new("Si las animaciones te distraen, reduce el movimiento de la interfaz.")
                    .font(manrope_semibold(11.4))
                    .color(ink_soft()),
            );
            ui.add_space(3.0);
            ui.horizontal(|ui| {
                if ui
                    .selectable_label(
                        !desktop_reduce_motion(),
                        RichText::new("Normal")
                            .font(manrope_semibold(11.6))
                            .color(ink()),
                    )
                    .clicked()
                {
                    motion_change = Some(false);
                }
                if ui
                    .selectable_label(
                        desktop_reduce_motion(),
                        RichText::new("Reducir movimiento")
                            .font(manrope_semibold(11.6))
                            .color(ink()),
                    )
                    .clicked()
                {
                    motion_change = Some(true);
                }
            });
            ui.label(
                RichText::new(if desktop_reduce_motion() {
                    "Movimiento reducido: sin transiciones ni destellos en la interfaz."
                } else {
                    "Movimiento normal: las transiciones de la interfaz están activas."
                })
                .font(manrope_semibold(10.9))
                .color(ink_muted()),
            );
        });
        if let Some(theme) = theme_change {
            let _ = self.repo.meta_set("theme", theme.name());
            let _ = self
                .repo
                .meta_set("dark_theme", if theme.is_dark() { "1" } else { "0" });
            set_desktop_theme(ui.ctx(), theme);
        }
        if let Some(enabled) = motion_change {
            let _ = self
                .repo
                .meta_set("reduce_motion", if enabled { "1" } else { "0" });
            set_desktop_reduce_motion(ui.ctx(), enabled);
        }
        ui.add_space(12.0);
        self.draw_update_section(ui);
        ui.add_space(12.0);
        self.draw_autostart_section(ui);
        ui.add_space(12.0);
        self.draw_backup_section(ui);
        if cfg!(debug_assertions) {
            ui.add_space(14.0);
            ui.label(
                RichText::new("DATOS DE EJEMPLO")
                    .font(manrope_extra(9.2))
                    .color(ink_muted()),
            );
            ui.label(
                RichText::new("Esta compilación de prueba incluye un mes de ejemplos para ver las gráficas con vida.")
                    .font(manrope_semibold(11.0))
                    .color(ink_muted()),
            );
            ui.add_space(6.0);
            if soft_button(ui, "Restablecer demostración", 210.0) {
                self.reset_demo();
            }
        }
    }
}

impl AstroniumApp {
    fn draw_autostart_section(&mut self, ui: &mut Ui) {
        let mut change = None;
        card_frame().show(ui, |ui| {
            ui.label(
                RichText::new("INICIO AUTOMÁTICO")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            ui.label(
                RichText::new("Iniciar Astronium con Windows")
                    .font(manrope_semibold(12.4))
                    .color(ink()),
            );
            ui.label(
                RichText::new("Desactivado por defecto. Si lo activas, Astronium se abrirá al iniciar sesión mediante el registro de Windows; no se ejecuta en segundo plano oculto. Si lo actualizas, se usará la ruta nueva.")
                    .font(manrope_semibold(11.0))
                    .color(ink_soft()),
            );
            ui.add_space(4.0);
            let label = if self.autostart_enabled {
                "Desactivar autoarranque"
            } else {
                "Activar autoarranque"
            };
            if soft_button(ui, label, 230.0) {
                change = Some(!self.autostart_enabled);
            }
            if let Some(feedback) = &self.autostart_feedback {
                ui.label(
                    RichText::new(feedback)
                        .font(manrope_semibold(10.6))
                        .color(ink_muted()),
                );
            }
        });
        if let Some(enabled) = change {
            match set_desktop_autostart(enabled) {
                Ok(()) => {
                    self.autostart_enabled = enabled;
                    let _ = self.repo.meta_set(
                        "autostart_windows",
                        if enabled { "1" } else { "0" },
                    );
                    self.autostart_feedback = Some(if enabled {
                        "Autoarranque activado para este usuario.".to_owned()
                    } else {
                        "Autoarranque desactivado.".to_owned()
                    });
                }
                Err(error) => {
                    self.autostart_feedback =
                        Some(format!("No se pudo cambiar el autoarranque: {error}"));
                }
            }
        }
    }

    fn draw_update_section(&mut self, ui: &mut Ui) {
        if self.yape_qr_texture.is_none() {
            let rgba = image::load_from_memory(include_bytes!("../assets/yape-qr.png"))
                .expect("QR de Yape válido")
                .to_rgba8();
            let size = [rgba.width() as usize, rgba.height() as usize];
            let pixels = egui::ColorImage::from_rgba_unmultiplied(size, rgba.as_raw());
            self.yape_qr_texture = Some(ui.ctx().load_texture(
                "yape-qr",
                pixels,
                egui::TextureOptions::LINEAR,
            ));
        }
        let yape_qr_texture = self.yape_qr_texture.as_ref();
        let mut completed = None;
        if let Some(slot) = &self.update_slot {
            if let Ok(mut guard) = slot.lock() {
                completed = guard.take();
            }
        }
        if let Some(result) = completed {
            self.update_slot = None;
            self.update_running = false;
            match result {
                Ok(DesktopUpdateOutcome::Available(version)) => {
                    self.update_available = Some(version.clone());
                    self.update_message = Some(format!(
                        "Hay una versión nueva disponible ({version}). Todavía no se ha descargado."
                    ));
                }
                Ok(DesktopUpdateOutcome::Updated(version)) => {
                    self.update_available = None;
                    self.update_message = Some(format!(
                        "Astronium {version} está instalado. Cierra y vuelve a abrir la app para usar la nueva versión."
                    ));
                }
                Ok(DesktopUpdateOutcome::UpToDate) => {
                    self.update_available = None;
                    self.update_message = Some(format!(
                        "Ya tienes la última versión ({}).",
                        env!("CARGO_PKG_VERSION")
                    ));
                }
                Err(error) => {
                    self.update_error = Some(format!(
                        "No se pudo actualizar: {error}. Revisa tu conexión e inténtalo de nuevo."
                    ));
                }
            }
        }

        let mut start_check = false;
        let mut start_install = false;
        card_frame().show(ui, |ui| {
            ui.label(
                RichText::new("ACTUALIZACIONES")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            ui.label(
                RichText::new("Astronium consulta GitHub Releases sin descargar nada. Si hay una versión nueva, puedes pedir la descarga; solo entonces comprueba y reemplaza este binario. Reinicia la app al terminar.")
                    .font(manrope_semibold(11.4))
                    .color(ink_soft()),
            );
            if let Some(message) = &self.update_message {
                ui.label(
                    RichText::new(message)
                        .font(manrope_semibold(11.0))
                        .color(ink()),
                );
            }
            if let Some(error) = &self.update_error {
                ui.label(
                    RichText::new(error)
                        .font(manrope_semibold(11.0))
                        .color(accent_text()),
                );
            }
            ui.add_space(4.0);
            ui.horizontal(|ui| {
                if self.update_running {
                    ui.spinner();
                    let message = if self.update_available.is_some() {
                        "Descargando e instalando la actualización…"
                    } else {
                        "Buscando la última versión…"
                    };
                    ui.label(
                        RichText::new(message)
                            .font(manrope_semibold(11.2))
                            .color(ink_soft()),
                    );
                } else if soft_button(ui, "Buscar actualizaciones", 210.0) {
                    start_check = true;
                } else if self.update_available.is_some()
                    && soft_button(ui, "Descargar e instalar actualización", 300.0)
                {
                    start_install = true;
                }
            });
            ui.add_space(8.0);
            ui.label(
                RichText::new("APOYO")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            ui.horizontal_wrapped(|ui| {
                if ui
                    .link(
                        RichText::new("Ko-fi · ko-fi.com/eddydktslorp")
                            .font(manrope_semibold(11.2))
                            .color(primary()),
                    )
                    .on_hover_text(KO_FI_URL)
                    .clicked()
                {
                    ui.ctx()
                        .open_url(egui::OpenUrl::new_tab(KO_FI_URL));
                }
            });
            ui.add_space(3.0);
            let mut qr_save_message: Option<String> = None;
            ui.horizontal(|ui| {
                if let Some(texture) = yape_qr_texture {
                    ui.add(
                        egui::Image::new(texture)
                            .fit_to_exact_size(vec2(132.0, 132.0))
                            .corner_radius(12.0),
                    );
                }
                ui.add_space(10.0);
                ui.vertical(|ui| {
                    ui.label(
                        RichText::new("Yape")
                            .font(manrope_semibold(11.4))
                            .color(ink()),
                    );
                    ui.label(
                        RichText::new("Escanea el QR para apoyar el proyecto.")
                            .font(manrope_semibold(10.4))
                            .color(ink_soft()),
                    );
                    if soft_button(ui, "Descargar QR", 132.0) {
                        qr_save_message = Some(match save_support_qr() {
                            Ok(path) => format!("QR guardado en {}", path.display()),
                            Err(error) => error,
                        });
                    }
                });
            });
            if let Some(message) = qr_save_message {
                ui.label(
                    RichText::new(message)
                        .font(manrope_semibold(10.4))
                        .color(ink_muted()),
                );
            }
            ui.add_space(4.0);
            if ui
                .link(
                    RichText::new(AUTHOR_LABEL)
                        .font(manrope_semibold(11.2))
                        .color(primary()),
                )
                .on_hover_text(AUTHOR_PROFILE_URL)
                .clicked()
            {
                ui.ctx()
                    .open_url(egui::OpenUrl::new_tab(AUTHOR_PROFILE_URL));
            }
            ui.label(
                RichText::new("Diseño Studio · StudioTheme · studio-ui")
                    .font(manrope_semibold(10.4))
                    .color(ink_muted()),
            );
        });
        if start_check {
            self.update_running = true;
            self.update_available = None;
            self.update_message = None;
            self.update_error = None;
            self.update_slot = Some(start_desktop_update_check(ui.ctx().clone()));
        }
        if start_install {
            self.update_running = true;
            self.update_message = None;
            self.update_error = None;
            self.update_slot = Some(start_desktop_update_install(ui.ctx().clone()));
        }
        if self.update_running {
            ui.ctx().request_repaint_after(Duration::from_millis(200));
        }
    }
}

fn pairing_qr_image(payload: &str) -> Option<egui::ColorImage> {
    let code = qrcode::QrCode::with_error_correction_level(
        payload.as_bytes(),
        qrcode::EcLevel::M,
    )
    .ok()?;
    let modules = code.width();
    let border = 4;
    let side = modules + border * 2;
    let mut pixels = vec![Color32::from_rgb(255, 255, 255); side * side];
    for (index, color) in code.to_colors().into_iter().enumerate() {
        if color == qrcode::Color::Dark {
            let x = index % modules;
            let y = index / modules;
            pixels[(y + border) * side + x + border] = Color32::from_rgb(18, 32, 27);
        }
    }
    Some(egui::ColorImage::new([side, side], pixels))
}

impl AstroniumApp {
    fn ensure_pairing_qr(&mut self, ctx: &egui::Context) {
        let payload = self
            .host
            .as_ref()
            .filter(|host| host.error.is_none())
            .map(pairing_payload)
            .unwrap_or_default();
        if payload == self.pairing_qr_payload {
            return;
        }
        self.pairing_qr_payload = payload;
        self.pairing_qr_texture = if self.pairing_qr_payload.is_empty() {
            None
        } else {
            pairing_qr_image(&self.pairing_qr_payload).map(|image| {
                ctx.load_texture("pairing-qr", image, egui::TextureOptions::NEAREST)
            })
        };
    }

    fn draw_backup_section(&mut self, ui: &mut Ui) {
        let mut save_settings = false;
        let mut copy_now = false;
        let mut csv_export = false;
        let mut review_import = false;
        let mut confirm_import = false;
        let mut cancel_import = false;
        let mut encrypted_export = false;
        card_frame().show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new("Respaldos y copias")
                        .font(manrope_extra(15.5))
                        .color(ink()),
                );
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    ui.label(
                        RichText::new("JSON + CSV")
                            .font(manrope_extra(8.8))
                            .color(ink_muted()),
                    );
                });
            });
            ui.label(
                RichText::new("Copias completas y legibles en una carpeta que tú eliges. Las copias automáticas se conservan según la retención indicada.")
                    .font(manrope_semibold(11.2))
                    .color(ink_soft()),
            );
            ui.add_space(6.0);
            ui.label(
                RichText::new("CARPETA DE COPIAS")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            let folder_response = ui.add(
                TextEdit::singleline(&mut self.backup_folder)
                    .desired_width(f32::INFINITY)
                    .font(body(12.0))
                    .text_color(ink()),
            );
            if folder_response.changed() {
                save_settings = true;
            }
            let auto_response = ui.checkbox(
                &mut self.backup_enabled,
                RichText::new("Copia automática mientras Astronium esté abierta")
                    .font(manrope_semibold(11.4))
                    .color(ink()),
            );
            if auto_response.changed() {
                save_settings = true;
            }
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new("FRECUENCIA")
                        .font(manrope_extra(8.8))
                        .color(ink_muted()),
                );
                for (hours, label) in [(6, "Cada 6 h"), (24, "Cada día"), (168, "Cada semana")] {
                    if choice_chip(ui, label, self.backup_frequency_hours == hours, 98.0) {
                        self.backup_frequency_hours = hours;
                        save_settings = true;
                    }
                }
            });
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new("RETENCIÓN")
                        .font(manrope_extra(8.8))
                        .color(ink_muted()),
                );
                for (count, label) in [(5, "5 copias"), (10, "10 copias"), (20, "20 copias")] {
                    if choice_chip(ui, label, self.backup_retention == count, 98.0) {
                        self.backup_retention = count;
                        save_settings = true;
                    }
                }
            });
            ui.horizontal(|ui| {
                if primary_button(ui, "Copiar ahora", 130.0) {
                    copy_now = true;
                }
                if soft_button(ui, "Exportar CSV", 130.0) {
                    csv_export = true;
                }
            });
            ui.add_space(7.0);
            ui.label(
                RichText::new("COPIA CIFRADA (OPCIONAL)")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            ui.label(
                RichText::new("Protege una copia manual con contraseña (AES-256-GCM). La contraseña no se guarda; las copias automáticas siguen siendo JSON legibles.")
                    .font(manrope_semibold(9.8))
                    .color(ink_muted()),
            );
            ui.add(
                TextEdit::singleline(&mut self.backup_password)
                    .password(true)
                    .hint_text("Contraseña (mín. 8 caracteres)")
                    .desired_width(320.0)
                    .font(body(12.0))
                    .text_color(ink()),
            );
            if soft_button(ui, "Exportar copia cifrada", 190.0) {
                encrypted_export = true;
            }
            if let Some(message) = &self.backup_feedback {
                ui.label(
                    RichText::new(message)
                        .font(manrope_bold(10.5))
                        .color(primary_strong()),
                );
            }
            if let Some(error) = &self.backup_error {
                ui.label(
                    RichText::new(error)
                        .font(manrope_bold(10.5))
                        .color(Color32::from_rgb(179, 86, 72)),
                );
            }
            ui.add_space(8.0);
            ui.label(
                RichText::new("RESTAURAR DESDE UNA COPIA JSON")
                    .font(manrope_extra(8.8))
                    .color(ink_muted()),
            );
            ui.add(
                TextEdit::singleline(&mut self.backup_import_path)
                    .hint_text("ruta\\astronium-backup-…json")
                    .desired_width(f32::INFINITY)
                    .font(body(12.0))
                    .text_color(ink()),
            );
            if soft_button(ui, "Revisar copia", 130.0) {
                review_import = true;
            }
            if let Some((bundle, summary)) = &self.pending_import {
                ui.add_space(6.0);
                Frame::new()
                    .fill(surface_alt())
                    .corner_radius(CornerRadius::same(16))
                    .inner_margin(Margin::same(12))
                    .show(ui, |ui| {
                        ui.label(
                            RichText::new("Vista previa antes de importar")
                                .font(manrope_extra(13.0))
                                .color(ink()),
                        );
                        ui.label(
                            RichText::new(format!(
                                "{} hábitos · {} registros · {} páginas de diario · {} fotos",
                                summary.habits, summary.logs, summary.diary, summary.photos
                            ))
                            .font(manrope_extra(12.0))
                            .color(primary_strong()),
                        );
                        ui.label(
                            RichText::new(format!("Copia exportada: {}", bundle.exported_at))
                                .font(manrope_semibold(10.0))
                                .color(ink_muted()),
                        );
                        ui.label(
                            RichText::new("Al confirmar se reemplazan los datos locales de este equipo. El registro de sincronización se regenera con el estado importado para enviarlo en la próxima vuelta.")
                                .font(manrope_semibold(10.5))
                                .color(ink_soft()),
                        );
                        ui.add_space(5.0);
                        ui.horizontal(|ui| {
                            if primary_button(ui, "Reemplazar mis datos locales", 230.0) {
                                confirm_import = true;
                            }
                            if soft_button(ui, "Cancelar", 88.0) {
                                cancel_import = true;
                            }
                        });
                    });
            }
            ui.label(
                RichText::new("Los CSV exportan tres tablas: hábitos, registros y diario. Importar nunca modifica los datos hasta que confirmes la vista previa.")
                    .font(manrope_semibold(9.8))
                    .color(ink_muted()),
            );
        });
        if save_settings {
            self.persist_backup_settings();
        }
        if copy_now {
            self.run_backup_now();
        }
        if csv_export {
            self.run_csv_export();
        }
        if encrypted_export {
            self.run_encrypted_backup_export();
        }
        if review_import {
            self.review_import();
        }
        if confirm_import {
            self.confirm_import();
        }
        if cancel_import {
            self.pending_import = None;
        }
    }
}

fn sidebar_item(ui: &mut Ui, label: &str, selected: bool) -> bool {
    let (rect, response) = ui.allocate_exact_size(vec2(ui.available_width(), 43.0), Sense::click());
    let inner = Rect::from_min_max(
        pos2(rect.left() + 14.0, rect.top()),
        pos2(rect.right() - 14.0, rect.bottom()),
    );
    if selected {
        ui.painter()
            .rect_filled(inner, CornerRadius::same(13), cream());
    } else if response.hovered() {
        ui.painter().rect_filled(
            inner,
            CornerRadius::same(13),
            Color32::from_rgba_unmultiplied(255, 255, 255, 14),
        );
    }
    ui.painter().text(
        pos2(inner.left() + 14.0, inner.center().y),
        Align2::LEFT_CENTER,
        label,
        manrope_bold(12.8),
        if selected { forest() } else { Color32::from_rgb(201, 217, 207) },
    );
    response.clicked()
}

fn draw_mark(p: &Painter, rect: Rect) {
    p.circle_filled(rect.center(), rect.width() * 0.5, Color32::from_rgba_unmultiplied(255, 255, 255, 15));
    p.circle_stroke(
        rect.center(),
        rect.width() * 0.46,
        Stroke::new(1.0, Color32::from_rgba_unmultiplied(255, 249, 239, 65)),
    );
    draw_star_seed(p, rect.center() + vec2(0.0, -2.0), rect.width() * 0.29, gold());
    draw_leaf(
        p,
        rect.center() + vec2(-14.0, 14.0),
        rect.center() + vec2(2.0, 2.0),
        5.0,
        Color32::from_rgb(95, 145, 123),
    );
    draw_leaf(
        p,
        rect.center() + vec2(14.0, 14.0),
        rect.center() + vec2(2.0, 0.0),
        5.0,
        Color32::from_rgb(136, 184, 160),
    );
}

impl AstroniumApp {
    fn draw_sidebar(&mut self, ui: &mut Ui) {
        ui.add_space(25.0);
        ui.horizontal(|ui| {
            ui.add_space(18.0);
            let (mark_rect, _) = ui.allocate_exact_size(vec2(36.0, 36.0), Sense::hover());
            draw_mark(ui.painter(), mark_rect);
            ui.add_space(6.0);
            ui.vertical(|ui| {
                ui.spacing_mut().item_spacing.y = 0.0;
                ui.label(
                    RichText::new("astronium")
                        .font(fraunces_italic(28.0))
                        .color(cream()),
                );
            });
        });
        ui.add_space(31.0);
        ui.horizontal(|ui| {
            ui.add_space(22.0);
            ui.label(
                RichText::new("TU ESPACIO")
                    .font(manrope_extra(8.5))
                    .color(Color32::from_rgb(139, 167, 155)),
            );
        });
        ui.add_space(7.0);
        let items = [
            (Screen::Today, "Hoy"),
            (Screen::Habits, "Hábitos"),
            (Screen::Progress, "Progreso"),
            (Screen::Diary, "Diario"),
        ];
        for (screen, label) in items {
            if sidebar_item(ui, label, self.screen == screen) {
                self.screen = screen;
                if screen == Screen::Diary {
                    self.load_diary_fields(self.selected_day);
                }
            }
            ui.add_space(3.0);
        }
        ui.add_space(18.0);
        ui.horizontal(|ui| {
            ui.add_space(22.0);
            ui.label(
                RichText::new("TU RED")
                    .font(manrope_extra(8.5))
                    .color(Color32::from_rgb(139, 167, 155)),
            );
        });
        ui.add_space(7.0);
        if sidebar_item(ui, "Dispositivos", self.screen == Screen::Devices) {
            self.screen = Screen::Devices;
        }

        let spare = (ui.available_height() - 132.0).max(0.0);
        ui.add_space(spare);
        let (card_rect, _) = ui.allocate_exact_size(vec2(ui.available_width() - 30.0, 80.0), Sense::hover());
        let card_rect = card_rect.translate(vec2(15.0, 0.0));
        ui.painter()
            .rect_filled(card_rect, CornerRadius::same(16), Color32::from_rgba_unmultiplied(255, 255, 255, 14));
        ui.painter().rect_stroke(
            card_rect,
            CornerRadius::same(16),
            Stroke::new(1.0, Color32::from_rgba_unmultiplied(255, 255, 255, 32)),
            StrokeKind::Inside,
        );
        ui.painter().text(
            card_rect.min + vec2(12.0, 11.0),
            Align2::LEFT_TOP,
            "SINCRONIZACIÓN LOCAL",
            manrope_extra(9.0),
            gold_bright(),
        );
        ui.painter().text(
            card_rect.min + vec2(12.0, 31.0),
            Align2::LEFT_TOP,
            "El portátil es anfitrión LAN.\nAndroid se conecta desde Dispositivos.",
            manrope_semibold(9.5),
            Color32::from_rgb(172, 195, 182),
        );
        ui.add_space(11.0);
        ui.horizontal(|ui| {
            ui.add_space(18.0);
            let (avatar_rect, _) = ui.allocate_exact_size(vec2(31.0, 31.0), Sense::hover());
            ui.painter().circle_filled(avatar_rect.center(), 15.5, Color32::from_rgb(221, 162, 111));
            ui.painter().text(
                avatar_rect.center(),
                Align2::CENTER_CENTER,
                "A",
                fraunces(17.0),
                Color32::from_rgb(59, 37, 28),
            );
            ui.add_space(6.0);
            ui.vertical(|ui| {
                ui.spacing_mut().item_spacing.y = 0.0;
                ui.label(
                    RichText::new(format!("Astronium {}", env!("CARGO_PKG_VERSION")))
                        .font(manrope_bold(10.5))
                        .color(cream()),
                );
                ui.label(
                    RichText::new("Tu espacio local")
                        .font(manrope_semibold(8.5))
                        .color(Color32::from_rgb(168, 189, 177)),
                );
            });
        });
        ui.add_space(18.0);
    }
}

impl Drop for AstroniumApp {
    fn drop(&mut self) {
        native_notifications::shutdown();
    }
}

fn storage_notice_banner(ui: &mut Ui, message: &str) {
    egui::Frame::new()
        .fill(Color32::from_rgb(255, 246, 220))
        .stroke(Stroke::new(1.0, Color32::from_rgb(224, 190, 117)))
        .corner_radius(CornerRadius::same(12))
        .inner_margin(Margin::symmetric(16, 11))
        .show(ui, |ui| {
            ui.horizontal_wrapped(|ui| {
                ui.label(
                    RichText::new("UBICACIÓN DE LOS DATOS")
                        .font(manrope_extra(9.5))
                        .color(Color32::from_rgb(125, 82, 24)),
                );
                ui.label(
                    RichText::new(message)
                        .font(manrope_semibold(11.0))
                        .color(Color32::from_rgb(73, 51, 24)),
                );
            });
        });
}

fn main() -> eframe::Result {
    let icon_pixels = image::load_from_memory(include_bytes!("../assets/astronium-256.png"))
        .expect("icono de Astronium válido")
        .to_rgba8();
    let (icon_width, icon_height) = icon_pixels.dimensions();
    let app_icon = egui::IconData {
        rgba: icon_pixels.into_raw(),
        width: icon_width,
        height: icon_height,
    };
    let options = NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([1440.0, 920.0])
            .with_min_inner_size([1120.0, 740.0])
            .with_title("Astronium")
            .with_icon(Arc::new(app_icon)),
        ..Default::default()
    };
    eframe::run_native(
        "Astronium",
        options,
        Box::new(|cc| Ok(Box::new(AstroniumApp::new(cc)))),
    )
}

impl App for AstroniumApp {
    fn ui(&mut self, ui: &mut Ui, _frame: &mut eframe::Frame) {
        if self.last_backup_check.elapsed() >= std::time::Duration::from_secs(30) {
            self.last_backup_check = Instant::now();
            self.maybe_auto_backup();
        }
        if self.last_reminder_check.elapsed() >= std::time::Duration::from_secs(20) {
            self.last_reminder_check = Instant::now();
            self.check_desktop_reminders();
        }
        let mut next_wake: Option<std::time::Duration> = None;
        if !self.reminders.is_empty() {
            let wait = std::time::Duration::from_secs(20)
                .saturating_sub(self.last_reminder_check.elapsed());
            next_wake = Some(next_wake.map_or(wait, |current| current.min(wait)));
        }
        if self.backup_enabled {
            let wait = std::time::Duration::from_secs(30)
                .saturating_sub(self.last_backup_check.elapsed());
            next_wake = Some(next_wake.map_or(wait, |current| current.min(wait)));
        }
        if let Some(wait) = next_wake {
            ui.ctx().request_repaint_after(wait);
        }
        let alert_ctx = ui.ctx().clone();
        self.show_desktop_reminder_alert(&alert_ctx);
        if let Some(host) = &self.host {
            let current = host.generation();
            if current != self.host_generation_seen {
                self.host_generation_seen = current;
                self.reload();
                if !self.diary_editing {
                    self.load_diary_fields(self.selected_day);
                }
            }
        }
        egui::Panel::left("sidebar")
            .exact_size(248.0)
            .resizable(false)
            .frame(Frame::new().fill(forest()))
            .show(ui, |ui| {
                self.draw_sidebar(ui);
            });
        egui::CentralPanel::default()
            .frame(
                Frame::new()
                    .fill(bg())
                    .inner_margin(Margin::symmetric(34, 21)),
            )
            .show(ui, |ui| {
                if let Some(notice) = self.storage_notice.clone() {
                    storage_notice_banner(ui, &notice);
                    ui.add_space(12.0);
                }
                let mut scroll = ScrollArea::vertical().auto_shrink([false, false]);
                if self.screen == Screen::Progress {
                    if let Some(offset) = std::env::var("ASTRONIUM_PROGRESS_SCROLL")
                        .ok()
                        .and_then(|value| value.parse::<f32>().ok())
                    {
                        scroll = scroll.vertical_scroll_offset(offset);
                    }
                } else if self.screen == Screen::Devices {
                    if let Some(offset) = std::env::var("ASTRONIUM_DEVICES_SCROLL")
                        .ok()
                        .and_then(|value| value.parse::<f32>().ok())
                    {
                        scroll = scroll.vertical_scroll_offset(offset);
                    }
                }
                scroll.show(ui, |ui| {
                        match self.screen {
                            Screen::Today => self.draw_today(ui),
                            Screen::Habits => self.draw_habits(ui),
                            Screen::Progress => self.draw_progress(ui),
                            Screen::Diary => self.draw_diary(ui),
                            Screen::Devices => self.draw_devices(ui),
                        }
                });
            });
    }
}

#[cfg(test)]
mod theme_switching_tests {
    use super::*;

    static THEME_TEST_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());

    #[test]
    fn dark_palette_can_be_switched_at_runtime() {
        let _guard = THEME_TEST_LOCK.lock().unwrap();
        let ctx = egui::Context::default();
        set_desktop_dark_theme(&ctx, false);
        assert_eq!(bg(), LIGHT_PALETTE.bg);
        assert_eq!(ink(), LIGHT_PALETTE.ink);
        set_desktop_dark_theme(&ctx, true);
        assert!(desktop_is_dark());
        assert_eq!(bg(), DARK_PALETTE.bg);
        assert_eq!(ink(), DARK_PALETTE.ink);
        set_desktop_dark_theme(&ctx, false);
        assert!(!desktop_is_dark());
        assert_eq!(bg(), LIGHT_PALETTE.bg);
        set_desktop_reduce_motion(&ctx, true);
        assert!(desktop_reduce_motion());
        assert_eq!(ctx.style_of(egui::Theme::Light).animation_time, 0.0);
        set_desktop_reduce_motion(&ctx, false);
        assert!(!desktop_reduce_motion());
        assert!(ctx.style_of(egui::Theme::Light).animation_time > 0.0);
    }

    #[test]
    fn curated_themes_switch_and_are_stored_by_name() {
        let _guard = THEME_TEST_LOCK.lock().unwrap();
        let ctx = egui::Context::default();
        set_desktop_theme(&ctx, DesktopTheme::Amanecer);
        assert_eq!(desktop_theme().label(), "Amanecer");
        assert_eq!(bg(), AMANECER_PALETTE.bg);
        assert_eq!(ink(), AMANECER_PALETTE.ink);
        assert!(!desktop_is_dark());
        set_desktop_theme(&ctx, DesktopTheme::Rio);
        assert_eq!(bg(), RIO_PALETTE.bg);
        assert_eq!(primary(), RIO_PALETTE.primary);
        assert_eq!(DesktopTheme::from_name("Río"), Some(DesktopTheme::Rio));
        assert_eq!(DesktopTheme::from_name("noche"), Some(DesktopTheme::Noche));
        set_desktop_theme(&ctx, DesktopTheme::Selva);
        assert_eq!(bg(), LIGHT_PALETTE.bg);
    }

    #[test]
    fn reminder_serializes_and_formats_hour() {
        let reminder = DesktopReminder {
            id: 7,
            habit_id: 42,
            hour: 9,
            minute: 5,
        };
        assert_eq!(reminder.time_label(), "09:05");
        let text = serde_json::to_string(&reminder).unwrap();
        let restored: DesktopReminder = serde_json::from_str(&text).unwrap();
        assert_eq!(restored.id, 7);
        assert_eq!(restored.habit_id, 42);
        assert_eq!(restored.time_label(), "09:05");
    }

    #[test]
    fn reminder_arrives_at_its_scheduled_minute() {
        let reminder = DesktopReminder {
            id: 1,
            habit_id: 2,
            hour: 9,
            minute: 30,
        };
        assert!(!reminder_has_arrived(&reminder, 9 * 60 + 29));
        assert!(reminder_has_arrived(&reminder, 9 * 60 + 30));
        assert!(reminder_has_arrived(&reminder, 18 * 60));
    }

    #[test]
    fn snoozed_reminder_waits_until_its_new_time() {
        let now = 1_000_000_i64;
        assert!(reminder_is_snoozed(Some(now + REMINDER_SNOOZE_SECONDS), now));
        assert!(!reminder_is_snoozed(Some(now), now));
        assert!(!reminder_is_snoozed(Some(now - 1), now));
        assert!(!reminder_is_snoozed(None, now));
    }
}

#[cfg(test)]
mod storage_tests {
    use super::storage_notice_for;
    use std::path::Path;

    #[test]
    fn notice_only_appears_when_the_chosen_directory_is_not_the_preferred_one() {
        let preferred = Path::new("C:/Datos/Astronium");
        assert!(storage_notice_for(preferred, Path::new("C:/Datos/Astronium/astronium.db")).is_none());
        assert!(storage_notice_for(preferred, Path::new("C:/Datos/Astronium Datos/astronium.db")).is_some());
    }
}
