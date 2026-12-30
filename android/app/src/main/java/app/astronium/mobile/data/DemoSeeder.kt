package app.astronium.mobile.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import app.astronium.mobile.core.EntryMode
import java.time.Instant
import java.time.LocalDate
import kotlin.random.Random

/**
 * Only used by debug builds and by the explicit "restablecer datos de ejemplo" action.
 * The dates are relative to the day the demo is generated, so the first launch always
 * has a meaningful Today, a week and a month of history to look at.
 */
internal object DemoSeeder {
    fun seed(db: SQLiteDatabase, today: LocalDate) {
        val now = Instant.now().toString()

        fun addHabit(
            uuid: String,
            name: String,
            mode: EntryMode,
            unit: String = "",
            target: Double? = null,
            step: Double = 1.0,
            icon: String,
            color: String,
            position: Int
        ): Long {
            val values = ContentValues().apply {
                put("uuid", uuid)
                put("name", name)
                put("entry_mode", mode.name)
                put("unit", unit)
                if (target == null) putNull("target") else put("target", target)
                put("step", step)
                put("icon_key", icon)
                put("color_key", color)
                put("position", position)
                put("archived", 0)
                put("created_at", now)
            }
            return db.insertOrThrow("habits", null, values)
        }

        val readId = addHabit("00000000-0000-4000-8000-000000000001", "Leer 20 minutos", EntryMode.DURATION, "min", 20.0, 5.0, "book", "peach", 0)
        val waterId = addHabit("00000000-0000-4000-8000-000000000002", "Beber agua", EntryMode.QUANTITY, "vasos", 8.0, 1.0, "drop", "sky", 1)
        val walkId = addHabit("00000000-0000-4000-8000-000000000003", "Caminar al aire libre", EntryMode.CHECK, icon = "walk", color = "sage", position = 2)
        val sleepId = addHabit("00000000-0000-4000-8000-000000000004", "Dormir a tiempo", EntryMode.CHECK, icon = "moon", color = "lilac", position = 3)
        val meditateId = addHabit("00000000-0000-4000-8000-000000000005", "Meditar 5 minutos", EntryMode.DURATION, "min", 5.0, 5.0, "leaf", "gold", 4)
        val journalHabitId = addHabit("00000000-0000-4000-8000-000000000006", "Escribir en el diario", EntryMode.CHECK, icon = "pen", color = "rose", position = 5)

        fun putLog(habitId: Long, day: LocalDate, value: Double) {
            val values = ContentValues().apply {
                put("habit_id", habitId)
                put("date", day.toString())
                put("value", value)
                put("updated_at", now)
            }
            db.insertWithOnConflict("habit_logs", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }

        for (offset in 59 downTo 0) {
            val day = today.minusDays(offset.toLong())
            if (day == today) {
                putLog(readId, day, 20.0)
                putLog(waterId, day, 6.0)
                putLog(sleepId, day, 1.0)
                putLog(meditateId, day, 5.0)
                putLog(journalHabitId, day, 1.0)
                continue
            }

            // One generator per day, drawn in a fixed order. This avoids the
            // correlated first draws that appeared when each habit was seeded
            // with a different arithmetic-progression seed.
            val rng = Random((day.toEpochDay() * 811L + 19L).toInt())
            val readRoll = rng.nextDouble()
            val waterRoll = rng.nextDouble()
            val waterCups = rng.nextInt(4, 10)
            val walkRoll = rng.nextDouble()
            val sleepRoll = rng.nextDouble()
            val meditateRoll = rng.nextDouble()
            val journalRoll = rng.nextDouble()
            when {
                readRoll < 0.86 -> putLog(readId, day, 20.0)
                readRoll < 0.94 -> putLog(readId, day, 10.0)
            }

            if (waterRoll > 0.04) putLog(waterId, day, waterCups.toDouble())

            if (walkRoll < 0.76) putLog(walkId, day, 1.0)
            if (sleepRoll < 0.87) putLog(sleepId, day, 1.0)
            if (meditateRoll < 0.78) putLog(meditateId, day, 5.0)
            if (journalRoll < 0.68) putLog(journalHabitId, day, 1.0)
        }

        val diary = linkedMapOf(
            today to ("La tarde olía a tierra mojada y, por primera vez en semanas, no tuve prisa por llegar a casa.|calma|caminar|familia"),
            today.minusDays(1) to ("Una caminata al atardecer. El cielo se puso naranja y me quedé un rato más de lo previsto.|caminar|cielo"),
            today.minusDays(2) to ("Domingo sin prisa: desayuno largo, una lectura corta y la ventana abierta.|calma|domingo"),
            today.minusDays(7) to ("Primera semana del cuaderno. Me gusta ver los días juntos en una misma página.|astronium|comienzo")
        )
        diary.forEach { (day, raw) ->
            val parts = raw.split("|")
            val values = ContentValues().apply {
                put("date", day.toString())
                put("body", parts[0])
                put("tags", parts.drop(1).joinToString("|"))
                put("updated_at", now)
            }
            db.insertWithOnConflict("diary_entries", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }

        db.insertWithOnConflict(
            "meta",
            null,
            ContentValues().apply {
                put("key", "demo_seeded")
                put("value", now)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }
}
