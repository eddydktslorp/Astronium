package app.astronium.mobile.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import app.astronium.mobile.AppController
import app.astronium.mobile.core.dayRatio
import app.astronium.mobile.core.shortSpanishDate
import app.astronium.mobile.data.SyncApi
import app.astronium.mobile.ui.theme.AstroThemeChoice
import app.astronium.mobile.ui.theme.AstroniumTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xhdpi")
class ScreenshotSmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun freshController(): AppController {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("astronium.db")
        context.getSharedPreferences("astronium_ui", Context.MODE_PRIVATE).edit().clear().commit()
        return AppController(context, seedDemo = true)
    }

    @Test
    fun rendersTheFirstLocalSlice() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Tus hábitos").assertExists()
        capture("01-hoy")
        val water = controller.state.habits.first { it.name == "Beber agua" }
        controller.saveLogNote(water.id, controller.state.today, "Con calma, sin prisa.")
        compose.waitForIdle()
        compose.onNodeWithText("Notas de hoy").assertExists()
        compose.onNodeWithText("Con calma, sin prisa.").performScrollTo()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        capture("23-hoy-notas")

        compose.onNodeWithText("Progreso").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Mapa de constancia").assertExists()
        val heatDay = controller.state.today
        val heatPercent = (controller.state.dayRatio(heatDay) * 100).roundToInt()
        compose.onNodeWithContentDescription(
            "${heatDay.shortSpanishDate()}: $heatPercent% de cumplimiento"
        ).assertExists()
        capture("02-progreso")
        compose.onNodeWithText("Dispersión de registros").performScrollTo()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        capture("26-progreso-dispersion")

        compose.onNodeWithText("Diario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Días anteriores").assertExists()
        capture("03-diario")

        compose.onNodeWithText("Hábitos").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Tus prácticas", ignoreCase = true).assertExists()
        capture("04-habitos")
    }

    @Test
    fun actionsAndDialogsWork() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Sumar a Beber agua").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("7 de 8 vasos").assertExists()

        compose.onNodeWithContentDescription("Marcar Caminar al aire libre como hecho").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Marcar Caminar al aire libre como no hecho").assertExists()

        compose.onNodeWithText("Ver todos").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Tus prácticas", ignoreCase = true).assertExists()

        compose.onNodeWithContentDescription("Añadir hábito").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nuevo hábito").assertExists()
        compose.onNodeWithContentDescription("Icono moon").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Color Lila").performScrollTo().performClick()
        compose.onNodeWithText("Icono y color").assertExists()
        compose.onNodeWithContentDescription("3 días por semana").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cupo semanal: 3 días por semana entre lunes y domingo. Puedes repartirlos como quieras.").assertExists()
        compose.onNodeWithText("Numérico").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Dirección del objetivo").performScrollTo().assertExists()
        compose.onNodeWithText("Como máximo").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Cerrar").performClick()
        compose.waitForIdle()
    }

    @Test
    fun undoRestoresThePreviousValueForNumericAndCheckHabits() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        assert(compose.onAllNodesWithText("ÚLTIMO CAMBIO").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithContentDescription("Sumar a Beber agua").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("7 de 8 vasos").assertExists()
        compose.onNodeWithText("ÚLTIMO CAMBIO").assertExists()
        capture("22-hoy-deshacer")

        compose.onNodeWithText("Deshacer").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("6 de 8 vasos").assertExists()
        assert(controller.lastLogUndo == null)

        compose.onNodeWithContentDescription("Marcar Caminar al aire libre como hecho").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Marcar Caminar al aire libre como no hecho").assertExists()
        compose.onNodeWithText("Deshacer").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Marcar Caminar al aire libre como hecho").assertExists()
    }

    @Test
    fun syncDialogCanOpen() {
        val parsed = SyncApi.parsePairingQr(
            """{"type":"astronium-pair","version":1,"url":"https://192.168.1.50:39731","code":"976329","security":"0e97dcdf51aba3fe"}"""
        )
        assert(parsed.baseUrl == "https://192.168.1.50:39731")
        assert(parsed.code == "976329")
        assert(parsed.securityCode == "0E97 DCDF 51AB A3FE")
        val invalidQr = runCatching {
            SyncApi.parsePairingQr("""{"type":"astronium-pair","version":1,"url":"https://192.168.1.50:39731","code":"123","security":"0E97 DCDF 51AB A3FE"}""")
        }.exceptionOrNull()
        assert(invalidQr is IllegalArgumentException)
        val controller = freshController()
        controller.forgetHost()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Sincronización con el portátil").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sincronización local").assertExists()
        compose.onNodeWithText("Escanear QR del portátil").assertExists()
        compose.onNodeWithText("Vincular y sincronizar").assertExists()
        compose.onNodeWithText("CÓDIGO DE SEGURIDAD TLS").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Cerrar").performClick()
        compose.waitForIdle()
    }

    @Test
    fun darkThemeRendersTodayAndDiary() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        controller.setDarkThemeEnabled(true)
        compose.waitForIdle()
        compose.onNodeWithText("Tus hábitos").assertExists()
        capture("05-hoy-oscuro")
        compose.onNodeWithText("Diario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Días anteriores").assertExists()
        capture("06-diario-oscuro")
        controller.setDarkThemeEnabled(false)
        compose.waitForIdle()
    }

    @Test
    fun settingsDialogSelectsCuratedTheme() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Atmósfera").assertExists()
        compose.onNodeWithText("Noche").performClick()
        compose.waitForIdle()
        assert(controller.themeChoice == AstroThemeChoice.NOCHE)
        compose.onNodeWithText("Amanecer").performClick()
        compose.waitForIdle()
        assert(controller.themeChoice == AstroThemeChoice.AMANECER)
        compose.onNodeWithText("Reducir movimiento").performClick()
        compose.waitForIdle()
        assert(controller.reduceMotion)
        compose.onNodeWithText("Normal").performClick()
        compose.waitForIdle()
        assert(!controller.reduceMotion)
        controller.selectTheme(AstroThemeChoice.SELVA)
        compose.waitForIdle()
    }

    @Test
    fun curatedDayThemesRenderTodayDiaryAndProgress() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        controller.selectTheme(AstroThemeChoice.AMANECER)
        compose.waitForIdle()
        compose.onNodeWithText("Tus hábitos").assertExists()
        capture("17-hoy-amanecer")
        compose.onNodeWithText("Diario").performClick()
        compose.waitForIdle()
        capture("18-diario-amanecer")
        controller.selectTheme(AstroThemeChoice.RIO)
        compose.waitForIdle()
        compose.onNodeWithText("Progreso").performClick()
        compose.waitForIdle()
        capture("19-progreso-rio")
        controller.selectTheme(AstroThemeChoice.SELVA)
        compose.waitForIdle()
    }

    @Test
    fun advancedProgressChartsRender() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Progreso").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Patrón semanal").assertExists()
        compose.onNodeWithText("Lecturas locales").performScrollTo()
        compose.waitForIdle()
        capture("16-progreso-lecturas")
        compose.onNodeWithText("Mapa de constancia").performScrollTo()
        compose.waitForIdle()
        capture("07-progreso-patron-semanal")
        compose.onAllNodesWithText("Leer 20 minutos").onLast().performScrollTo()
        compose.waitForIdle()
        capture("08-progreso-distribucion")
    }

    @Test
    fun backupDialogOffersAnEncryptedCopy() {
        val controller = freshController()
        compose.setContent {
            AstroniumTheme {
                AstroniumApp(controller)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Copias de seguridad").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("CONTRASEÑA PARA CIFRAR O ABRIR UNA COPIA").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText("Exportar copia cifrada").assertExists()
        compose.onNodeWithText("Elegir archivo de copia").assertExists()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        val directory = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(directory, "$name.png")).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }
}
