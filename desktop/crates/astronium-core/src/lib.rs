use chrono::{Datelike, Local, NaiveDate, Timelike, Weekday};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap};

#[derive(Clone, Copy, Debug, Serialize, Deserialize, PartialEq, Eq)]
pub enum EntryMode {
    Check,
    Quantity,
    Duration,
    Scale,
}

impl EntryMode {
    pub fn from_db(value: &str) -> Self {
        match value {
            "CHECK" => Self::Check,
            "QUANTITY" => Self::Quantity,
            "DURATION" => Self::Duration,
            "SCALE" => Self::Scale,
            _ => Self::Check,
        }
    }

    pub fn db_name(self) -> &'static str {
        match self {
            Self::Check => "CHECK",
            Self::Quantity => "QUANTITY",
            Self::Duration => "DURATION",
            Self::Scale => "SCALE",
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::Check => "Sí / No",
            Self::Quantity => "Cantidad",
            Self::Duration => "Duración",
            Self::Scale => "Escala",
        }
    }
}

#[derive(Clone, Copy, Debug, Default, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum GoalDirection {
    #[default]
    AtLeast,
    AtMost,
}

impl GoalDirection {
    pub fn from_db(value: &str) -> Self {
        if value == "at_most" {
            Self::AtMost
        } else {
            Self::AtLeast
        }
    }

    pub fn as_db(self) -> &'static str {
        match self {
            Self::AtLeast => "at_least",
            Self::AtMost => "at_most",
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::AtLeast => "Al menos",
            Self::AtMost => "Como máximo",
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct HabitChange {
    pub changed_on: NaiveDate,
    pub schedule_mask: u32,
    #[serde(default)]
    pub weekly_target: u32,
    pub target: Option<f64>,
    pub goal_direction: GoalDirection,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct Habit {
    pub id: i64,
    pub uuid: String,
    pub name: String,
    pub entry_mode: EntryMode,
    pub unit: String,
    pub target: Option<f64>,
    pub step: f64,
    pub icon_key: String,
    pub color_key: String,
    pub position: i32,
    pub archived: bool,
    #[serde(default)]
    pub paused: bool,
    #[serde(default)]
    pub schedule_mask: u32,
    #[serde(default)]
    pub weekly_target: u32,
    #[serde(default)]
    pub goal_direction: GoalDirection,
    #[serde(default)]
    pub history: Vec<HabitChange>,
}

impl Habit {
    pub fn record_history_change(&mut self, day: NaiveDate) {
        let entry = HabitChange {
            changed_on: day,
            schedule_mask: self.schedule_mask,
            weekly_target: self.weekly_target,
            target: self.target,
            goal_direction: self.goal_direction,
        };
        if let Some(last) = self.history.last_mut() {
            if last.changed_on == day {
                *last = entry;
                return;
            }
        }
        if self.history.len() >= 30 {
            self.history.remove(0);
        }
        self.history.push(entry);
    }

    pub fn history_matches_current(&self, entry: &HabitChange) -> bool {
        entry.schedule_mask == self.schedule_mask
            && entry.weekly_target == self.weekly_target
            && entry.target == self.target
            && entry.goal_direction == self.goal_direction
    }

    pub fn runs_on(&self, date: NaiveDate) -> bool {
        self.weekly_target > 0
            || self.schedule_mask == 0
            || (self.schedule_mask & (1 << date.weekday().num_days_from_monday())) != 0
    }

    pub fn is_numeric(&self) -> bool {
        self.entry_mode != EntryMode::Check
    }

    pub fn is_complete(&self, value: Option<f64>) -> bool {
        let Some(value) = value else { return false };
        match self.entry_mode {
            EntryMode::Check => value >= 1.0,
            _ => match (self.target, self.goal_direction) {
                (Some(goal), GoalDirection::AtLeast) if goal > 0.0 => value >= goal - 0.000001,
                (Some(goal), GoalDirection::AtMost) if goal > 0.0 => value <= goal + 0.000001,
                _ => value > 0.0,
            },
        }
    }

    pub fn completion_ratio(&self, value: Option<f64>) -> f64 {
        let Some(value) = value else { return 0.0 };
        match self.entry_mode {
            EntryMode::Check => {
                if value >= 1.0 {
                    1.0
                } else {
                    0.0
                }
            }
            _ => match (self.target, self.goal_direction) {
                (Some(goal), GoalDirection::AtLeast) if goal > 0.0 => (value / goal).clamp(0.0, 1.0),
                (Some(goal), GoalDirection::AtMost) if goal > 0.0 => {
                    if value <= goal {
                        1.0
                    } else {
                        (goal / value).clamp(0.0, 1.0)
                    }
                }
                _ => {
                    if value > 0.0 {
                        1.0
                    } else {
                        0.0
                    }
                }
            },
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct DiaryEntry {
    pub date: NaiveDate,
    pub body: String,
    pub tags: Vec<String>,
    #[serde(default)]
    pub photos: Vec<String>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct AppState {
    pub habits: Vec<Habit>,
    pub logs: HashMap<i64, BTreeMap<NaiveDate, f64>>,
    #[serde(default)]
    pub log_notes: HashMap<i64, BTreeMap<NaiveDate, String>>,
    #[serde(default)]
    pub log_times: HashMap<i64, BTreeMap<NaiveDate, u32>>,
    #[serde(default)]
    pub log_tags: HashMap<i64, BTreeMap<NaiveDate, Vec<String>>>,
    pub diary: BTreeMap<NaiveDate, DiaryEntry>,
    pub today: NaiveDate,
}

impl AppState {
    pub fn new(today: NaiveDate) -> Self {
        Self {
            today,
            ..Self::default()
        }
    }

    pub fn active_habits(&self) -> impl Iterator<Item = &Habit> {
        self.habits.iter().filter(|h| !h.archived && !h.paused)
    }

    pub fn value_on(&self, habit_id: i64, date: NaiveDate) -> Option<f64> {
        self.logs.get(&habit_id).and_then(|m| m.get(&date)).copied()
    }

    pub fn note_on(&self, habit_id: i64, date: NaiveDate) -> Option<&str> {
        self.log_notes
            .get(&habit_id)
            .and_then(|m| m.get(&date))
            .map(String::as_str)
            .filter(|note| !note.is_empty())
    }

    /// Minutos desde medianoche del momento en que se registró el hábito.
    pub fn time_on(&self, habit_id: i64, date: NaiveDate) -> Option<u32> {
        self.log_times
            .get(&habit_id)
            .and_then(|m| m.get(&date))
            .copied()
    }

    pub fn tags_on(&self, habit_id: i64, date: NaiveDate) -> Option<&[String]> {
        self.log_tags
            .get(&habit_id)
            .and_then(|m| m.get(&date))
            .map(Vec::as_slice)
            .filter(|tags| !tags.is_empty())
    }

    fn week_start(date: NaiveDate) -> NaiveDate {
        date - chrono::Duration::days(date.weekday().num_days_from_monday() as i64)
    }

    pub fn weekly_completions(&self, habit: &Habit, date: NaiveDate) -> u32 {
        let monday = Self::week_start(date);
        (0..7)
            .filter(|offset| {
                let day = monday + chrono::Duration::days(*offset as i64);
                habit.is_complete(self.value_on(habit.id, day))
            })
            .count() as u32
    }

    pub fn weekly_quota_met(&self, habit: &Habit, date: NaiveDate) -> bool {
        habit.weekly_target > 0 && self.weekly_completions(habit, date) >= habit.weekly_target
    }

    pub fn habit_progress(&self, habit: &Habit, date: NaiveDate) -> f64 {
        if habit.weekly_target > 0 {
            (self.weekly_completions(habit, date) as f64 / habit.weekly_target as f64)
                .clamp(0.0, 1.0)
        } else if habit.runs_on(date) {
            habit.completion_ratio(self.value_on(habit.id, date))
        } else {
            0.0
        }
    }

    pub fn day_ratio(&self, date: NaiveDate) -> f64 {
        let active: Vec<&Habit> = self
            .active_habits()
            .filter(|habit| habit.runs_on(date))
            .collect();
        if active.is_empty() {
            return 0.0;
        }
        active
            .iter()
            .map(|h| self.habit_progress(h, date))
            .sum::<f64>()
            / active.len() as f64
    }

    pub fn day_ratio_series(&self, end_date: NaiveDate, days: usize) -> Vec<f64> {
        if days == 0 {
            return Vec::new();
        }
        (0..days)
            .rev()
            .map(|offset| self.day_ratio(end_date - chrono::Duration::days(offset as i64)))
            .collect()
    }

    pub fn consistency(&self, days: usize, end_date: NaiveDate) -> f64 {
        if days == 0 || self.active_habits().next().is_none() {
            return 0.0;
        }
        let mut total = 0.0;
        let mut counted = 0usize;
        for offset in 0..days {
            let date = end_date - chrono::Duration::days(offset as i64);
            if self.active_habits().any(|habit| habit.runs_on(date)) {
                total += self.day_ratio(date);
                counted += 1;
            }
        }
        if counted == 0 {
            0.0
        } else {
            total / counted as f64
        }
    }

    pub fn previous_consistency(&self, days: usize, end_date: NaiveDate) -> f64 {
        if days == 0 {
            return 0.0;
        }
        self.consistency(days, end_date - chrono::Duration::days(days as i64))
    }

    pub fn completed_on(&self, date: NaiveDate) -> usize {
        self.active_habits()
            .filter(|h| h.runs_on(date))
            .filter(|h| {
                if h.weekly_target > 0 {
                    self.habit_progress(h, date) >= 1.0 - 0.000001
                } else {
                    h.is_complete(self.value_on(h.id, date))
                }
            })
            .count()
    }

    pub fn current_streak(&self, habit: &Habit, end_date: NaiveDate) -> usize {
        if habit.weekly_target > 0 {
            let mut week = Self::week_start(end_date);
            if self.habit_progress(habit, week) < 1.0 - 0.000001 {
                week -= chrono::Duration::weeks(1);
            }
            let mut streak = 0;
            for _ in 0..800 {
                if self.habit_progress(habit, week) < 1.0 - 0.000001 {
                    break;
                }
                streak += 1;
                week -= chrono::Duration::weeks(1);
            }
            return streak;
        }
        let mut cursor = end_date;
        while !habit.runs_on(cursor) {
            cursor -= chrono::Duration::days(1);
        }
        if !habit.is_complete(self.value_on(habit.id, cursor)) {
            cursor -= chrono::Duration::days(1);
        }
        let mut streak = 0;
        for _ in 0..4000 {
            if !habit.runs_on(cursor) {
                cursor -= chrono::Duration::days(1);
                continue;
            }
            if !habit.is_complete(self.value_on(habit.id, cursor)) {
                break;
            }
            streak += 1;
            cursor -= chrono::Duration::days(1);
        }
        streak
    }

    pub fn best_streak(&self, habit: &Habit) -> usize {
        let Some(entries) = self.logs.get(&habit.id) else {
            return 0;
        };
        let Some(first) = entries.keys().next().copied() else {
            return 0;
        };
        let last = self
            .today
            .max(entries.keys().next_back().copied().unwrap_or(self.today));
        if habit.weekly_target > 0 {
            let mut week = Self::week_start(first);
            let last_week = Self::week_start(last);
            let mut best = 0;
            let mut current = 0;
            while week <= last_week {
                if self.habit_progress(habit, week) >= 1.0 - 0.000001 {
                    current += 1;
                    best = best.max(current);
                } else {
                    current = 0;
                }
                week += chrono::Duration::weeks(1);
            }
            return best;
        }
        let mut cursor = first;
        let mut best = 0;
        let mut current = 0;
        while cursor <= last {
            if !habit.runs_on(cursor) {
                cursor += chrono::Duration::days(1);
                continue;
            }
            if habit.is_complete(entries.get(&cursor).copied()) {
                current += 1;
                best = best.max(current);
            } else {
                current = 0;
            }
            cursor += chrono::Duration::days(1);
        }
        best
    }

    pub fn habit_completion_rate(&self, habit: &Habit, days: usize, end_date: NaiveDate) -> f64 {
        if days == 0 {
            return 0.0;
        }
        let mut sum = 0.0;
        let mut counted = 0usize;
        for offset in 0..days {
            let date = end_date - chrono::Duration::days(offset as i64);
            if !habit.runs_on(date) {
                continue;
            }
            sum += self.habit_progress(habit, date);
            counted += 1;
        }
        if counted == 0 {
            0.0
        } else {
            sum / counted as f64
        }
    }

    pub fn habit_series(&self, habit: &Habit, days: usize, end_date: NaiveDate) -> Vec<f64> {
        if days == 0 {
            return Vec::new();
        }
        (0..days)
            .rev()
            .map(|offset| {
                let date = end_date - chrono::Duration::days(offset as i64);
                self.habit_progress(habit, date)
            })
            .collect()
    }

    /// Registered numeric values in the window, as `(day_index, value)`.
    /// The index is zero for the first day of the window and `days - 1` for the last.
    pub fn habit_scatter_points(
        &self,
        habit: &Habit,
        days: usize,
        end_date: NaiveDate,
    ) -> Vec<(usize, f64)> {
        (0..days)
            .rev()
            .filter_map(|offset| {
                let date = end_date - chrono::Duration::days(offset as i64);
                self.value_on(habit.id, date)
                    .map(|value| (days - 1 - offset, value))
            })
            .collect()
    }

    /// Registered records with a local time, grouped into six four-hour bands.
    /// Index 0 covers 00:00–03:59 and index 5 covers 20:00–23:59.
    pub fn habit_time_bands(&self, habit_id: i64, days: usize, end_date: NaiveDate) -> [usize; 6] {
        let mut bands = [0usize; 6];
        for offset in 0..days {
            let date = end_date - chrono::Duration::days(offset as i64);
            if let Some(minutes) = self.time_on(habit_id, date) {
                if minutes < 24 * 60 {
                    bands[(minutes / 240) as usize] += 1;
                }
            }
        }
        bands
    }

    /// Average daily completion for each Monday-to-Sunday weekday in the window.
    /// Each weekday is averaged only over the dates of that weekday that fall in the range.
    pub fn weekday_consistency(&self, days: usize, end_date: NaiveDate) -> [f64; 7] {
        let mut totals = [0.0; 7];
        let mut counts = [0usize; 7];
        for offset in 0..days {
            let date = end_date - chrono::Duration::days(offset as i64);
            let weekday = date.weekday().num_days_from_monday() as usize;
            if !self.active_habits().any(|habit| habit.runs_on(date)) {
                continue;
            }
            totals[weekday] += self.day_ratio(date);
            counts[weekday] += 1;
        }
        for weekday in 0..7 {
            if counts[weekday] > 0 {
                totals[weekday] /= counts[weekday] as f64;
            }
        }
        totals
    }

    /// Number of dates in the window whose completion ratio falls into each band:
    /// 0–24 %, 25–49 %, 50–74 %, 75–99 %, and 100 % or more.
    pub fn habit_ratio_histogram(
        &self,
        habit: &Habit,
        days: usize,
        end_date: NaiveDate,
    ) -> [usize; 5] {
        let mut bins = [0usize; 5];
        for offset in 0..days {
            let date = end_date - chrono::Duration::days(offset as i64);
            if !habit.runs_on(date) {
                continue;
            }
            let ratio = self.habit_progress(habit, date);
            let index = if ratio < 0.25 {
                0
            } else if ratio < 0.5 {
                1
            } else if ratio < 0.75 {
                2
            } else if ratio < 1.0 {
                3
            } else {
                4
            };
            bins[index] += 1;
        }
        bins
    }

    pub fn active_days(&self, days: usize, end_date: NaiveDate, threshold: f64) -> usize {
        self.day_ratio_series(end_date, days)
            .into_iter()
            .filter(|r| *r >= threshold)
            .count()
    }

    pub fn days_with_any_record(&self, days: usize, end_date: NaiveDate) -> usize {
        if days == 0 {
            return 0;
        }
        (0..days)
            .filter(|offset| {
                let date = end_date - chrono::Duration::days(*offset as i64);
                self.logs.values().any(|entries| entries.contains_key(&date))
            })
            .count()
    }

    pub fn month_entry_count(&self, date: NaiveDate) -> usize {
        self.diary
            .keys()
            .filter(|d| d.year() == date.year() && d.month() == date.month())
            .count()
    }

    pub fn total_tag_count(&self) -> usize {
        self.diary.values().map(|e| e.tags.len()).sum()
    }

    /// Five Monday-to-Sunday weeks ending in the week containing `today`.
    /// Future cells are `None`.
    pub fn heatmap_days(&self) -> Vec<Option<NaiveDate>> {
        let offset = match self.today.weekday() {
            Weekday::Mon => 0,
            Weekday::Tue => 1,
            Weekday::Wed => 2,
            Weekday::Thu => 3,
            Weekday::Fri => 4,
            Weekday::Sat => 5,
            Weekday::Sun => 6,
        };
        let monday = self.today - chrono::Duration::days(offset);
        let start = monday - chrono::Duration::weeks(4);
        (0..35)
            .map(|i| {
                let day = start + chrono::Duration::days(i);
                if day > self.today {
                    None
                } else {
                    Some(day)
                }
            })
            .collect()
    }

    /// Local, deterministic readings of the selected period. No model, network or
    /// prediction is involved: every phrase is a rule over the values above.
    pub fn local_insights(&self, days: usize, end_date: NaiveDate) -> Vec<String> {
        const WEEKDAYS: [&str; 7] = [
            "lunes",
            "martes",
            "miércoles",
            "jueves",
            "viernes",
            "sábado",
            "domingo",
        ];
        let active: Vec<&Habit> = self.active_habits().collect();
        if days == 0 || active.is_empty() || self.days_with_any_record(days, end_date) == 0 {
            return vec![
                "Aún no hay registros en este periodo. Cuando empieces a registrar, aquí verás lecturas de tu ritmo."
                    .to_string(),
            ];
        }
        let percent = |value: f64| (value * 100.0).round() as i64;
        let mut insights = Vec::new();

        // Compare the last seven days with the seven days before them. Only emit
        // a trend when there is data on both sides and the change is meaningful.
        let previous_week_end = end_date - chrono::Duration::days(7);
        if self.days_with_any_record(7, previous_week_end) > 0 {
            let current = self.consistency(7, end_date);
            let previous = self.previous_consistency(7, end_date);
            let delta = ((current - previous) * 100.0).round() as i64;
            if delta >= 5 {
                insights.push(format!(
                    "En los últimos 7 días mejoraste {delta} puntos frente a los 7 anteriores."
                ));
            } else if delta <= -5 {
                insights.push(format!(
                    "En los últimos 7 días bajaste {} puntos frente a los 7 anteriores.",
                    delta.abs()
                ));
            }
        }

        // Average each weekday only over the dates that actually fall in the window.
        let mut totals = [0.0; 7];
        let mut counts = [0usize; 7];
        for offset in 0..days {
            let date = end_date - chrono::Duration::days(offset as i64);
            let weekday = date.weekday().num_days_from_monday() as usize;
            totals[weekday] += self.day_ratio(date);
            counts[weekday] += 1;
        }
        let present: Vec<(usize, f64)> = (0..7)
            .filter(|weekday| counts[*weekday] > 0)
            .map(|weekday| (weekday, totals[weekday] / counts[weekday] as f64))
            .collect();
        if present.len() >= 2 {
            let mut best = present[0];
            let mut worst = present[0];
            for &(weekday, value) in &present[1..] {
                if value > best.1 + 0.000001 {
                    best = (weekday, value);
                }
                if value < worst.1 - 0.000001 {
                    worst = (weekday, value);
                }
            }
            if best.1 - worst.1 >= 0.05 {
                insights.push(format!(
                    "Tu día más fuerte es el {}: {}%. El que más te cuesta, el {}: {}%.",
                    WEEKDAYS[best.0],
                    percent(best.1),
                    WEEKDAYS[worst.0],
                    percent(worst.1)
                ));
            }
        }

        // Keep ties deterministic: the first weekday in Monday-to-Sunday order wins.
        let mut strongest: Option<(&Habit, f64)> = None;
        for habit in active {
            let rate = self.habit_completion_rate(habit, days, end_date);
            if strongest.map_or(true, |(_, best)| rate > best + 0.000001) {
                strongest = Some((habit, rate));
            }
        }
        if let Some((habit, rate)) = strongest {
            if rate > 0.0 {
                insights.push(format!(
                    "Tu hábito más constante es «{}»: {}% en el periodo.",
                    habit.name,
                    percent(rate)
                ));
            }
        }
        insights.truncate(3);
        insights
    }
}

pub fn heat_level(ratio: f64) -> u8 {
    if ratio <= 0.001 {
        0
    } else if ratio < 0.25 {
        1
    } else if ratio < 0.5 {
        2
    } else if ratio < 0.75 {
        3
    } else {
        4
    }
}

const MONTHS: [&str; 12] = [
    "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
    "octubre", "noviembre", "diciembre",
];

const WEEKDAYS: [&str; 7] = [
    "lunes",
    "martes",
    "miércoles",
    "jueves",
    "viernes",
    "sábado",
    "domingo",
];

fn weekday_name(date: NaiveDate) -> &'static str {
    WEEKDAYS[date.weekday().num_days_from_monday() as usize]
}

fn month_name(date: NaiveDate) -> &'static str {
    MONTHS[date.month0() as usize]
}

pub fn upper_spanish_date(date: NaiveDate) -> String {
    format!(
        "{} · {} DE {}",
        weekday_name(date).to_uppercase(),
        date.day(),
        month_name(date).to_uppercase()
    )
}

pub fn short_spanish_date(date: NaiveDate) -> String {
    format!("{} {}", date.day(), month_name(date))
}

pub fn spanish_month(date: NaiveDate) -> String {
    let name = month_name(date);
    let mut chars = name.chars();
    match chars.next() {
        Some(first) => first.to_uppercase().collect::<String>() + chars.as_str(),
        None => String::new(),
    }
}

pub fn month_weekday_spanish(date: NaiveDate) -> String {
    format!(
        "{} · {}",
        spanish_month(date).to_uppercase(),
        weekday_name(date).to_uppercase()
    )
}

pub fn week_day_letter(date: NaiveDate) -> &'static str {
    match date.weekday() {
        Weekday::Mon => "L",
        Weekday::Tue => "M",
        Weekday::Wed => "M",
        Weekday::Thu => "J",
        Weekday::Fri => "V",
        Weekday::Sat => "S",
        Weekday::Sun => "D",
    }
}

pub fn greeting_now() -> &'static str {
    let hour = Local::now().hour();
    match hour {
        5..=11 => "Buenos días",
        12..=18 => "Buenas tardes",
        _ => "Buenas noches",
    }
}

pub fn format_value(value: f64) -> String {
    if (value.fract()).abs() < 0.000001 {
        format!("{value:.0}")
    } else {
        format!("{value:.1}")
    }
}

pub fn days_label(days: usize) -> String {
    if days == 1 {
        "1 día".to_string()
    } else {
        format!("{days} días")
    }
}

pub fn streak_label(days: usize) -> String {
    format!("{} de racha", days_label(days))
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::NaiveDate;
    use std::collections::BTreeMap;

    fn today() -> NaiveDate {
        NaiveDate::from_ymd_opt(2026, 12, 30).unwrap()
    }

    fn walk() -> Habit {
        Habit {
            id: 1,
            uuid: "00000000-0000-4000-8000-000000000001".into(),
            name: "Caminar".into(),
            entry_mode: EntryMode::Check,
            unit: String::new(),
            target: None,
            step: 1.0,
            icon_key: "walk".into(),
            color_key: "sage".into(),
            position: 0,
            archived: false,
            paused: false,
            schedule_mask: 0,
            weekly_target: 0,
            goal_direction: GoalDirection::AtLeast,
            history: Vec::new(),
        }
    }

    fn water() -> Habit {
        Habit {
            id: 2,
            uuid: "00000000-0000-4000-8000-000000000002".into(),
            name: "Beber agua".into(),
            entry_mode: EntryMode::Quantity,
            unit: "vasos".into(),
            target: Some(8.0),
            step: 1.0,
            icon_key: "drop".into(),
            color_key: "sky".into(),
            position: 1,
            archived: false,
            paused: false,
            schedule_mask: 0,
            weekly_target: 0,
            goal_direction: GoalDirection::AtLeast,
            history: Vec::new(),
        }
    }

    fn state(logs: HashMap<i64, BTreeMap<NaiveDate, f64>>) -> AppState {
        AppState {
            habits: vec![walk(), water()],
            logs,
            log_notes: HashMap::new(),
            log_times: HashMap::new(),
            log_tags: HashMap::new(),
            diary: BTreeMap::new(),
            today: today(),
        }
    }

    #[test]
    fn completion_rules_differ_for_check_and_numeric() {
        assert!(walk().is_complete(Some(1.0)));
        assert!(!walk().is_complete(Some(0.0)));
        assert!(water().is_complete(Some(8.0)));
        assert!(water().is_complete(Some(9.0)));
        assert!(!water().is_complete(Some(7.9)));
        assert!((water().completion_ratio(Some(4.0)) - 0.5).abs() < 0.0001);
        assert!((water().completion_ratio(Some(12.0)) - 1.0).abs() < 0.0001);
        let mut limit = water();
        limit.goal_direction = GoalDirection::AtMost;
        assert!(limit.is_complete(Some(7.9)));
        assert!(limit.is_complete(Some(8.0)));
        assert!(!limit.is_complete(Some(8.1)));
        assert!((limit.completion_ratio(Some(4.0)) - 1.0).abs() < 0.0001);
        assert!((limit.completion_ratio(Some(10.0)) - 0.8).abs() < 0.0001);
    }

    #[test]
    fn daily_ratio_averages_check_and_numeric() {
        let mut logs = HashMap::new();
        logs.insert(1, BTreeMap::from([(today(), 1.0)]));
        logs.insert(2, BTreeMap::from([(today(), 4.0)]));
        let s = state(logs);
        assert!((s.day_ratio(today()) - 0.75).abs() < 0.0001);
        assert_eq!(s.completed_on(today()), 1);
    }

    #[test]
    fn consistency_counts_missing_days_as_zero() {
        let mut logs = HashMap::new();
        logs.insert(1, BTreeMap::from([(today(), 1.0), (today() - chrono::Duration::days(1), 1.0)]));
        logs.insert(2, BTreeMap::from([(today(), 8.0), (today() - chrono::Duration::days(1), 8.0)]));
        let s = state(logs);
        assert!((s.consistency(2, today()) - 1.0).abs() < 0.0001);
        assert!((s.consistency(3, today()) - 2.0 / 3.0).abs() < 0.0001);
    }

    #[test]
    fn weekday_pattern_averages_only_matching_days() {
        let mut logs = HashMap::new();
        logs.insert(
            1,
            BTreeMap::from([(today(), 1.0), (today() - chrono::Duration::days(1), 1.0)]),
        );
        logs.insert(2, BTreeMap::from([(today(), 8.0)]));
        let s = state(logs);
        let pattern = s.weekday_consistency(7, today());
        // 2026-12-30 is Wednesday (index 2), yesterday is Tuesday (index 1).
        assert!((pattern[2] - 1.0).abs() < 0.0001);
        assert!((pattern[1] - 0.5).abs() < 0.0001);
        assert_eq!(week_day_letter(today()), "M");
        assert_eq!(week_day_letter(today() - chrono::Duration::days(1)), "M");
        assert_eq!(week_day_letter(today() - chrono::Duration::days(2)), "L");
        for index in [0, 3, 4, 5, 6] {
            assert!(pattern[index].abs() < 0.0001);
        }
        assert_eq!(s.weekday_consistency(0, today()), [0.0; 7]);
    }

    #[test]
    fn ratio_histogram_bins_round_down_and_counts_missing_days() {
        let mut logs = HashMap::new();
        logs.insert(
            2,
            BTreeMap::from([
                (today(), 8.0),
                (today() - chrono::Duration::days(1), 4.0),
                (today() - chrono::Duration::days(2), 2.0),
                (today() - chrono::Duration::days(3), 0.0),
            ]),
        );
        let s = state(logs);
        assert_eq!(s.habit_ratio_histogram(&water(), 5, today()), [2, 1, 1, 0, 1]);
        assert_eq!(s.habit_ratio_histogram(&water(), 0, today()), [0; 5]);
        assert_eq!(
            s.habit_scatter_points(&water(), 5, today()),
            vec![(1, 0.0), (2, 2.0), (3, 4.0), (4, 8.0)]
        );
        assert!(s.habit_scatter_points(&water(), 0, today()).is_empty());
        let timed = AppState {
            log_times: HashMap::from([(
                2,
                BTreeMap::from([
                    (today(), 1290),
                    (today() - chrono::Duration::days(1), 60),
                    (today() - chrono::Duration::days(2), 480),
                    (today() - chrono::Duration::days(3), 1440),
                    (today() - chrono::Duration::days(4), 1100),
                    (today() - chrono::Duration::days(5), 1290),
                ]),
            )]),
            ..s
        };
        assert_eq!(timed.habit_time_bands(2, 5, today()), [1, 0, 1, 0, 1, 1]);
        assert_eq!(timed.habit_time_bands(2, 0, today()), [0; 6]);
    }

    #[test]
    fn current_streak_counts_yesterday_when_today_is_open() {
        let mut logs = HashMap::new();
        logs.insert(
            1,
            BTreeMap::from([
                (today() - chrono::Duration::days(1), 1.0),
                (today() - chrono::Duration::days(2), 1.0),
            ]),
        );
        let s = state(logs);
        assert_eq!(s.current_streak(&walk(), today()), 2);
    }

    #[test]
    fn best_streak_finds_longest_run() {
        let mut logs = HashMap::new();
        logs.insert(
            1,
            BTreeMap::from([
                (today() - chrono::Duration::days(10), 1.0),
                (today() - chrono::Duration::days(9), 1.0),
                (today() - chrono::Duration::days(8), 1.0),
                (today() - chrono::Duration::days(7), 1.0),
                (today() - chrono::Duration::days(5), 1.0),
                (today() - chrono::Duration::days(4), 1.0),
                (today(), 1.0),
            ]),
        );
        let s = state(logs);
        assert_eq!(s.best_streak(&walk()), 4);
        assert_eq!(s.current_streak(&walk(), today()), 1);

        let mut weekdays = walk();
        weekdays.schedule_mask = 0b0010101;
        let monday = NaiveDate::from_ymd_opt(2026, 12, 28).unwrap();
        let scheduled_logs = HashMap::from([(
            1,
            BTreeMap::from([(monday, 1.0), (monday + chrono::Duration::days(2), 1.0)]),
        )]);
        let scheduled = state(scheduled_logs);
        assert_eq!(scheduled.best_streak(&weekdays), 2);
        assert_eq!(
            scheduled.current_streak(&weekdays, monday + chrono::Duration::days(2)),
            2
        );
        assert!(weekdays.runs_on(monday));
        assert!(!weekdays.runs_on(monday + chrono::Duration::days(1)));

        let weekly = Habit { weekly_target: 2, ..walk() };
        let weekly_logs = HashMap::from([(
            1,
            BTreeMap::from([
                (monday - chrono::Duration::days(13), 1.0),
                (monday - chrono::Duration::days(11), 1.0),
                (monday - chrono::Duration::days(6), 1.0),
                (monday - chrono::Duration::days(5), 1.0),
                (monday, 1.0),
                (monday + chrono::Duration::days(1), 1.0),
            ]),
        )]);
        let weekly_state = state(weekly_logs);
        assert_eq!(weekly_state.weekly_completions(&weekly, monday), 2);
        assert_eq!(weekly_state.best_streak(&weekly), 3);
        assert_eq!(
            weekly_state.current_streak(&weekly, monday + chrono::Duration::days(1)),
            3
        );
        assert_eq!(weekly_state.habit_progress(&weekly, monday), 1.0);
        assert!(weekly_state.weekly_quota_met(&weekly, monday));
        assert!(!weekly_state.weekly_quota_met(
            &Habit { weekly_target: 3, ..weekly.clone() },
            monday
        ));
    }

    #[test]
    fn heatmap_is_five_monday_based_weeks_and_hides_future() {
        let s = state(HashMap::new());
        let cells = s.heatmap_days();
        assert_eq!(cells.len(), 35);
        assert_eq!(cells[0].unwrap().weekday(), Weekday::Mon);
        assert_eq!(cells[30], Some(today()));
        assert_eq!(cells[31], None);
        assert_eq!(cells[34], None);
    }

    #[test]
    fn active_days_uses_threshold() {
        let mut logs = HashMap::new();
        logs.insert(2, BTreeMap::from([(today(), 3.0)]));
        let s = state(logs);
        assert_eq!(s.active_days(7, today(), 0.5), 0);
        let mut logs = HashMap::new();
        logs.insert(1, BTreeMap::from([(today(), 1.0)]));
        logs.insert(2, BTreeMap::from([(today(), 8.0)]));
        assert_eq!(state(logs).active_days(7, today(), 0.5), 1);
    }

    #[test]
    fn local_insights_report_weekday_gap_and_strongest_habit() {
        // Water's target is 8: the values below produce ratios of
        // 1, 1, 1, 0, 1, 0.8 and 0.8 for the seven days ending today (Wed).
        let offsets = [8.0, 8.0, 8.0, 0.0, 8.0, 6.4, 6.4];
        let mut logs = HashMap::new();
        logs.insert(
            2,
            offsets
                .iter()
                .enumerate()
                .map(|(offset, value)| {
                    (
                        today() - chrono::Duration::days(offset as i64),
                        *value,
                    )
                })
                .collect(),
        );
        let mut s = state(logs);
        s.habits = vec![water()];
        let insights = s.local_insights(7, today());
        assert_eq!(
            insights,
            vec![
                "Tu día más fuerte es el lunes: 100%. El que más te cuesta, el domingo: 0%."
                    .to_string(),
                "Tu hábito más constante es «Beber agua»: 80% en el periodo.".to_string(),
            ]
        );
    }

    #[test]
    fn local_insights_compare_last_week_with_the_previous_one() {
        let mut logs = HashMap::new();
        logs.insert(
            2,
            (0..14)
                .map(|offset| {
                    (
                        today() - chrono::Duration::days(offset),
                        if offset < 7 { 8.0 } else { 4.0 },
                    )
                })
                .collect(),
        );
        let mut s = state(logs);
        s.habits = vec![water()];
        let insights = s.local_insights(7, today());
        assert_eq!(
            insights[0],
            "En los últimos 7 días mejoraste 50 puntos frente a los 7 anteriores."
        );
        assert!(insights
            .iter()
            .any(|line| line == "Tu hábito más constante es «Beber agua»: 100% en el periodo."));
        assert!(!insights.iter().any(|line| line.contains("día más fuerte")));
    }

    #[test]
    fn local_insights_have_a_kind_empty_state() {
        let s = state(HashMap::new());
        let insights = s.local_insights(7, today());
        assert_eq!(insights.len(), 1);
        assert!(insights[0].starts_with("Aún no hay registros en este periodo."));
        assert!(s.local_insights(0, today()).len() == 1);
    }
}
