package app.astronium.mobile.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.completedOn
import app.astronium.mobile.core.completionRatio
import app.astronium.mobile.core.noteOn
import app.astronium.mobile.core.tagsOn
import app.astronium.mobile.core.timeOn
import app.astronium.mobile.core.valueOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject
import java.time.LocalDate
import java.util.Base64
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncJournalTest {
    private lateinit var context: Context
    private lateinit var repository: AstroniumRepository
    private val day = LocalDate.of(2026, 12, 30)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("astronium.db")
        repository = AstroniumRepository(context)
    }

    @Test
    fun demoBaselineRoundTripsThroughOperationReplay() {
        repository.ensureDemoData(day)
        val before = repository.loadState(day)
        val operations = repository.outboxOperations()
        assertTrue(operations.size > 50)
        assertTrue(operations.any { it.kind == "habit.upsert" })
        assertTrue(operations.any { it.kind == "log.set" })
        assertTrue(operations.any { it.kind == "diary.set" })
        val waterBefore = before.habits.first { it.name == "Beber agua" }
        val waterValue = before.valueOn(waterBefore.id, day)
        assertTrue(before.completedOn(day) > 0)

        repository.ackOutbox(operations.map { it.opId })
        assertEquals(0, repository.outboxCount())
        repository.rebuildFromServerOperations(operations)

        val after = repository.loadState(day)
        val waterAfter = after.habits.first { it.name == "Beber agua" }
        assertEquals(before.habits.size, after.habits.size)
        assertEquals(before.completedOn(day), after.completedOn(day))
        assertEquals(waterValue, after.valueOn(waterAfter.id, day))
        assertEquals(waterBefore.uuid, waterAfter.uuid)
        assertEquals(before.diary.size, after.diary.size)
        assertEquals(0, repository.outboxCount())
        assertFalse(repository.applyRemoteOperation(operations.first()))
    }

    @Test
    fun lwwRejectsStaleRemoteAndDeleteLeavesTombstone() {
        repository.ensureJournalBaseline(day)
        val id = repository.addHabit(
            "Reciente",
            EntryMode.CHECK,
            "",
            1.0,
            1.0,
            "leaf",
            "gold"
        )
        val created = repository.outboxOperations().last()
        repository.ackOutbox(listOf(created.opId))

        // Un cambio remoto anterior a la versión local no debe pisar el nombre.
        val older = created.copy(
            opId = "remote-old",
            deviceId = "otro",
            wallMs = created.wallMs - 50,
            payload = JSONObject(created.payload.toString()).put("name", "Antiguo")
        )
        assertTrue(repository.applyRemoteOperation(older))
        assertEquals("Reciente", repository.loadState(day).habits.first { it.id == id }.name)

        // Una versión remota posterior sí gana (last-write-wins).
        val newer = created.copy(
            opId = "remote-new",
            deviceId = "otro",
            wallMs = created.wallMs + 100,
            payload = JSONObject(created.payload.toString()).put("name", "Remoto")
        )
        assertTrue(repository.applyRemoteOperation(newer))
        assertEquals("Remoto", repository.loadState(day).habits.first { it.id == id }.name)

        repository.deleteHabit(id)
        val deletion = repository.outboxOperations().last()
        repository.ackOutbox(repository.outboxOperations().map { it.opId })
        repository.rebuildFromServerOperations(listOf(deletion))

        // La tombstone sobrevive al rebuild y frena una resurrección antigua.
        val resurrect = created.copy(
            opId = "remote-resurrect",
            deviceId = "otro",
            wallMs = created.wallMs - 10,
            payload = JSONObject(created.payload.toString()).put("name", "Resucitado")
        )
        repository.applyRemoteOperation(resurrect)
        val names = repository.loadState(day).habits.map { it.name }
        assertFalse(names.contains("Resucitado"))
        assertFalse(names.contains("Remoto"))
    }

    @Test
    fun localEditsBecomeOperations() {
        repository.ensureJournalBaseline(day)
        val id = repository.addHabit(
            "Sincronizar",
            EntryMode.QUANTITY,
            "pasos",
            2.0,
            1.0,
            "leaf",
            "gold"
        )
        repository.addStep(repository.loadState(day).habits.first { it.id == id }, day)
        repository.setCheck(id, day, true)
        repository.saveDiary(day, "Una prueba local.", listOf("Sincronía"))
        val operations = repository.outboxOperations()
        assertEquals(
            listOf("habit.upsert", "log.add", "log.set", "diary.set"),
            operations.map { it.kind }
        )
        val added = operations[1]
        assertEquals(1.0, added.payload.getDouble("delta"), 0.0001)
        assertTrue(added.payload.getString("habit_id").isNotBlank())
        assertTrue(operations[0].payload.getString("id").isNotBlank())
    }

    @Test
    fun logSetCanRestoreThePreviousValueAndClearTheDay() {
        repository.ensureDemoData(day)
        val water = repository.loadState(day).habits.first { it.name == "Beber agua" }
        repository.setLogValue(water.id, day, 7.0)
        assertEquals(7.0, repository.loadState(day).valueOn(water.id, day)!!, 0.0001)
        repository.setLogValue(water.id, day, 6.0)
        assertEquals(6.0, repository.loadState(day).valueOn(water.id, day)!!, 0.0001)
        repository.setLogValue(water.id, day, null)
        assertTrue(repository.loadState(day).valueOn(water.id, day) == null)
        val last = repository.outboxOperations().last()
        assertEquals("log.set", last.kind)
        assertTrue(last.payload.isNull("value"))
    }

    @Test
    fun logNotesTravelWithTheLogAndBackup() {
        repository.ensureDemoData(day)
        val water = repository.loadState(day).habits.first { it.name == "Beber agua" }
        repository.setLogDetails(water.id, day, "  con calma  ", 1290, listOf("Noche", "calma"))
        repository.setLogNote(water.id, day, "  con calma  ")
        assertEquals("con calma", repository.loadState(day).noteOn(water.id, day))
        assertEquals(1290, repository.loadState(day).timeOn(water.id, day))
        assertEquals(listOf("calma", "noche"), repository.loadState(day).tagsOn(water.id, day))
        val last = repository.outboxOperations().last()
        assertEquals("log.set", last.kind)
        assertEquals("con calma", last.payload.getString("note"))
        assertEquals(1290, last.payload.getInt("time_minutes"))
        assertEquals(listOf("calma", "noche"), (0 until last.payload.getJSONArray("tags").length()).map {
            last.payload.getJSONArray("tags").getString(it)
        })
        repository.addStep(water, day)
        val state = repository.loadState(day)
        assertEquals(7.0, state.valueOn(water.id, day)!!, 0.0001)
        assertEquals("con calma", state.noteOn(water.id, day))
        assertEquals(1290, state.timeOn(water.id, day))
        assertEquals(listOf("calma", "noche"), state.tagsOn(water.id, day))
        val backup = JSONObject(repository.exportBackupJson())
        val logs = backup.getJSONArray("logs")
        var savedNote = false
        for (index in 0 until logs.length()) {
            val saved = logs.getJSONObject(index)
            if (saved.optString("note") == "con calma") {
                assertEquals(1290, saved.getInt("time_minutes"))
                assertEquals("calma", saved.getJSONArray("tags").getString(0))
                assertEquals("noche", saved.getJSONArray("tags").getString(1))
                savedNote = true
            }
        }
        assertTrue(savedNote)
        val parsed = BackupCodec.parse(repository.exportBackupJson())
        assertTrue(parsed.logs.any { it.timeMinutes == 1290 && it.tags == listOf("calma", "noche") })
    }

    @Test
    fun diaryPhotosAreLimitedToThree() {
        repository.saveDiary(day, "Una página con fotos.", listOf("calma"))
        repository.setDiaryPhotos(day, listOf("hash-a", "hash-b", "hash-c"))
        var rejected = false
        try {
            repository.setDiaryPhotos(day, listOf("hash-a", "hash-b", "hash-c", "hash-d"))
        } catch (error: IllegalArgumentException) {
            rejected = true
            assertEquals("Una página puede llevar hasta tres fotos.", error.message)
        }
        assertTrue(rejected)
        assertEquals(
            listOf("hash-a", "hash-b", "hash-c"),
            repository.loadState(day).diary[day]!!.photos
        )
        val last = repository.outboxOperations().last()
        assertEquals("diary.set", last.kind)
        assertEquals(3, last.payload.getJSONArray("photo_ids").length())
    }

    @Test
    fun backupRoundTripsThroughJsonAndImportRebuildsJournal() {
        repository.ensureDemoData(day)
        val water = repository.loadState(day).habits.first { it.name == "Beber agua" }
        repository.setLogNote(water.id, day, "Con calma")
        val bundle = repository.exportBackupBundle()
        val json = repository.exportBackupJson()
        val parsed = BackupCodec.parse(json)
        assertEquals(bundle.habits.map { it.id }, parsed.habits.map { it.id })
        assertEquals(bundle.habits.map { it.name }, parsed.habits.map { it.name })
        assertEquals(bundle.logs.map { it.habitId to it.date }, parsed.logs.map { it.habitId to it.date })
        assertEquals(bundle.diary.map { it.body }, parsed.diary.map { it.body })

        repository.saveDiary(day, "", emptyList())
        val counts = repository.importBackupReplace(parsed)
        assertEquals(bundle.habits.size, counts.habits)
        assertEquals(bundle.logs.size, counts.logs)
        assertEquals(bundle.diary.count { it.body.isNotBlank() }, counts.diary)
        assertTrue(repository.outboxCount() > 0)
        val restored = repository.loadState(day)
        assertEquals(bundle.habits.size, restored.habits.size)
        assertEquals(bundle.diary.size, restored.diary.size)
        assertEquals(bundle.habits.first().id, restored.habits.first { it.name == bundle.habits.first().name }.uuid)

        val zipBytes = BackupCodec.csvZip(parsed)
        val entryNames = mutableListOf<String>()
        val contents = mutableMapOf<String, String>()
        ZipInputStream(zipBytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryNames += entry.name
                // Read each entry fully so the next entry is reachable.
                contents[entry.name] = String(zip.readBytes(), Charsets.UTF_8)
            }
        }
        assertEquals(
            listOf("astronium-habitos.csv", "astronium-registros.csv", "astronium-diario.csv"),
            entryNames
        )
        val logsCsv = contents.getValue("astronium-registros.csv")
        assertTrue(logsCsv.startsWith("habit_id,date,value,note,time_minutes,tags\n"))
        assertTrue(logsCsv.contains("Con calma"))
        try {
            BackupCodec.parse("{\"format\":\"otro\"}")
            throw AssertionError("Debió rechazar un JSON que no es una copia.")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun habitUpdateArchiveRestoreAndDeleteProduceOperations() {
        repository.ensureJournalBaseline(day)
        val id = repository.addHabit("Caminar", EntryMode.CHECK, "", null, 1.0, "walk", "sage")
        repository.setCheck(id, day, true)
        repository.updateHabit(id, "Caminar más", EntryMode.DURATION, "min", 30.0, 5.0, "walk", "sage")
        val updated = repository.loadState(day).habits.first { it.id == id }
        assertEquals("Caminar más", updated.name)
        assertEquals(EntryMode.DURATION, updated.entryMode)
        assertEquals(30.0, updated.target)
        assertEquals(5.0, updated.step, 0.0001)
        assertEquals(1, updated.history.size)
        assertEquals(30.0, updated.history.last().target)

        repository.setHabitPaused(id, true)
        assertTrue(repository.loadState(day).habits.first { it.id == id }.paused)
        assertTrue(repository.outboxOperations().last().payload.getBoolean("paused"))
        repository.setHabitPaused(id, false)
        assertFalse(repository.loadState(day).habits.first { it.id == id }.paused)
        val onlyToday = 1 shl (day.dayOfWeek.value - 1)
        repository.setHabitScheduleMask(id, onlyToday)
        val scheduled = repository.loadState(day).habits.first { it.id == id }
        assertEquals(onlyToday, scheduled.scheduleMask)
        assertTrue(scheduled.runsOn(day))
        assertFalse(scheduled.runsOn(day.plusDays(1)))
        assertEquals(onlyToday, scheduled.history.last().scheduleMask)
        assertEquals(onlyToday, repository.outboxOperations().last().payload.getInt("schedule_mask"))
        repository.setHabitScheduleMask(id, 0)
        repository.setHabitWeeklyTarget(id, 3)
        val weekly = repository.loadState(day).habits.first { it.id == id }
        assertEquals(3, weekly.weeklyTarget)
        assertEquals(3, weekly.history.last().weeklyTarget)
        assertEquals(3, repository.outboxOperations().last().payload.getInt("weekly_target"))
        assertEquals(
            3,
            repository.outboxOperations().last().payload.getJSONArray("history").getJSONObject(0).getInt("weekly_target")
        )
        repository.setHabitWeeklyTarget(id, 0)
        repository.updateHabit(
            id, "Caminar más", EntryMode.DURATION, "min", 30.0, 5.0, "walk", "sage",
            goalDirection = GoalDirection.AT_MOST
        )
        val limited = repository.loadState(day).habits.first { it.id == id }
        assertEquals(GoalDirection.AT_MOST, limited.goalDirection)
        assertEquals(1.0, limited.completionRatio(20.0), 0.0001)
        assertEquals(0.6, limited.completionRatio(50.0), 0.0001)
        assertEquals("at_most", repository.outboxOperations().last().payload.getString("goal_direction"))
        assertEquals(1, limited.history.size)
        assertEquals(GoalDirection.AT_MOST, limited.history.last().goalDirection)
        assertEquals(
            "at_most",
            repository.outboxOperations().last().payload.getJSONArray("history").getJSONObject(0).getString("goal_direction")
        )
        val backupHabit = JSONObject(repository.exportBackupJson()).getJSONArray("habits").getJSONObject(0)
        assertEquals("at_most", backupHabit.getString("goal_direction"))
        assertEquals(
            "at_most",
            backupHabit.getJSONArray("history").getJSONObject(0).getString("goal_direction")
        )

        repository.setHabitArchived(id, true)
        assertTrue(repository.loadState(day).habits.filterNot { it.archived }.isEmpty())
        assertTrue(repository.loadState(day).habits.first { it.id == id }.archived)
        repository.setHabitArchived(id, false)
        assertEquals(1, repository.loadState(day).habits.count { !it.archived })
        repository.deleteHabit(id)
        assertTrue(repository.loadState(day).habits.isEmpty())
        assertTrue(repository.loadState(day).logs.isEmpty())
        val operations = repository.outboxOperations()
        assertEquals("habit.delete", operations.last().kind)
        assertTrue(operations.last().payload.getString("id").isNotBlank())
        assertTrue(operations.count { it.kind == "habit.upsert" } >= 4)
    }

    @Test
    fun habitOrderCanBeMovedAndReplayedFromOperations() {
        repository.ensureJournalBaseline(day)
        val first = repository.addHabit("Uno", EntryMode.CHECK, "", null, 1.0, "walk", "sage")
        val second = repository.addHabit("Dos", EntryMode.CHECK, "", null, 1.0, "walk", "sage")
        repository.addHabit("Tres", EntryMode.CHECK, "", null, 1.0, "walk", "sage")
        fun order(): List<String> = repository.loadState(day).habits.filterNot { it.archived }.map { it.name }
        assertEquals(listOf("Uno", "Dos", "Tres"), order())

        val before = repository.outboxOperations().size
        repository.moveHabit(first, -1)
        assertEquals(listOf("Uno", "Dos", "Tres"), order())
        repository.moveHabit(second, -1)
        assertEquals(listOf("Dos", "Uno", "Tres"), order())
        val operations = repository.outboxOperations()
        assertEquals(before + 2, operations.size)
        assertTrue(operations.takeLast(2).all { it.kind == "habit.upsert" && it.payload.getInt("position") in 0..1 })

        repository.ackOutbox(operations.map { it.opId })
        repository.rebuildFromServerOperations(operations)
        assertEquals(listOf("Dos", "Uno", "Tres"), order())
    }

    @Test
    fun diaryPhotoIdsAreJournaledAndBackedUp() {
        repository.ensureJournalBaseline(day)
        repository.saveDiary(day, "Un día con foto.", listOf("calma"))
        val hash = "a".repeat(64)
        repository.addDiaryPhoto(day, hash)
        val entry = repository.loadState(day).diary.getValue(day)
        assertEquals(listOf(hash), entry.photos)
        val last = repository.outboxOperations().last()
        assertEquals("diary.set", last.kind)
        assertEquals(hash, last.payload.getJSONArray("photo_ids").getString(0))
        val backedUp = BackupCodec.parse(repository.exportBackupJson())
        assertEquals(listOf(hash), backedUp.diary.first { it.date == day }.photoIds)
        repository.removeDiaryPhoto(day, hash)
        assertTrue(repository.loadState(day).diary.getValue(day).photos.isEmpty())
    }

    @Test
    fun backupEmbedsAndRestoresDiaryPhotos() {
        repository.ensureJournalBaseline(day)
        repository.saveDiary(day, "Una página con foto.", listOf("calma"))
        val bytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val hash = PhotoStore.sha256(bytes)
        PhotoStore.saveBytes(context, hash, bytes)
        repository.addDiaryPhoto(day, hash)

        val bundle = repository.exportBackupBundle()
        assertEquals(listOf(hash), bundle.photos.map { it.hash })
        assertEquals("image/jpeg", bundle.photos.single().mime)
        assertEquals(Base64.getEncoder().encodeToString(bytes), bundle.photos.single().data)

        val parsed = BackupCodec.parse(repository.exportBackupJson())
        assertEquals(bundle.photos, parsed.photos)
        PhotoStore.photoFile(context, hash).delete()
        assertFalse(PhotoStore.exists(context, hash))

        val counts = repository.importBackupReplace(parsed)
        assertEquals(1, counts.photos)
        assertTrue(PhotoStore.exists(context, hash))
        assertArrayEquals(bytes, PhotoStore.photoFile(context, hash).readBytes())
        assertEquals(listOf(hash), repository.loadState(day).diary.getValue(day).photos)

        var rejected = false
        val badJson = BackupCodec.toJson(
            bundle.copy(photos = listOf(BackupPhoto(hash, data = Base64.getEncoder().encodeToString(byteArrayOf(9)))))
        )
        try {
            BackupCodec.parse(badJson)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
    }
}
