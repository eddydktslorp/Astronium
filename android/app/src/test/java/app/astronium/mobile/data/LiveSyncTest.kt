package app.astronium.mobile.data

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.astronium.mobile.AppController
import app.astronium.mobile.core.EntryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Optional end-to-end check against a running desktop host. Run with:
 *
 *   ASTRONIUM_LIVE_URL=https://127.0.0.1:39731 ASTRONIUM_LIVE_CODE=123456 \
 *   ASTRONIUM_LIVE_SECURITY_CODE="ABCD EF01 2345 6789" \
 *     ./gradlew testDebugUnitTest --tests app.astronium.mobile.data.LiveSyncTest
 *
 * Without the environment variable it is skipped, so ordinary unit-test runs stay hermetic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSyncTest {
    private fun waitForSync(controller: AppController, looper: org.robolectric.shadows.ShadowLooper) {
        val deadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < deadline) {
            looper.idle()
            if (!controller.syncState.busy) return
            Thread.sleep(100)
        }
        fail("La sincronización tardó demasiado.")
    }

    @Test
    fun pairsAndSyncsAgainstRunningDesktopHost() {
        val code = System.getenv("ASTRONIUM_LIVE_CODE")
        assumeTrue("ASTRONIUM_LIVE_CODE no definido; prueba en vivo omitida.", !code.isNullOrBlank())
        val url = System.getenv("ASTRONIUM_LIVE_URL") ?: "https://127.0.0.1:39731"
        val securityCode = System.getenv("ASTRONIUM_LIVE_SECURITY_CODE")
        assumeTrue(
            "ASTRONIUM_LIVE_SECURITY_CODE no definido; prueba en vivo omitida.",
            !securityCode.isNullOrBlank()
        )
        val liveCode = code!!
        val liveSecurity = securityCode!!
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("astronium.db")
        context.getSharedPreferences("astronium_sync", Context.MODE_PRIVATE).edit().clear().commit()

        val controller = AppController(context, seedDemo = true)
        val looper = Shadows.shadowOf(Looper.getMainLooper())

        controller.pairWithHost("http://127.0.0.1:39731", liveCode, liveSecurity)
        assertFalse(controller.syncState.paired)
        assertTrue(controller.syncState.error?.contains("https://") == true)

        controller.pairWithHost(url, liveCode, "0000 0000 0000 0000")
        waitForSync(controller, looper)
        assertFalse(controller.syncState.paired)
        assertTrue(controller.syncState.error?.contains("seguridad TLS") == true)

        controller.pairWithHost(url, liveCode, liveSecurity)
        waitForSync(controller, looper)
        assertNull(controller.syncState.error, controller.syncState.error)
        assertTrue(controller.syncState.paired)
        assertTrue(controller.syncState.status?.startsWith("Al día") == true)
        assertEquals(0, controller.syncState.pending)
        assertTrue(controller.state.habits.isNotEmpty())
        assertEquals(
            controller.state.habits.size,
            controller.state.habits.map { it.uuid }.toSet().size
        )
        val expected = System.getenv("ASTRONIUM_LIVE_EXPECT_HABIT")
        if (!expected.isNullOrBlank()) {
            assertTrue(
                "No llegó el hábito creado en el portátil: $expected",
                controller.state.habits.any { it.name == expected }
            )
        }

        val before = controller.state.habits.size
        controller.addHabit("Regalo del móvil", EntryMode.CHECK, "", null, 1.0, "leaf", "gold")
        assertEquals(1, controller.syncState.pending)
        controller.syncNow()
        waitForSync(controller, looper)
        assertNull(controller.syncState.error, controller.syncState.error)
        assertTrue(controller.state.habits.any { it.name == "Regalo del móvil" })
        assertEquals(0, controller.syncState.pending)
        println("LIVE_SYNC_OK habits=$before->${controller.state.habits.size}")
    }
}
