package app.astronium.mobile.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.astronium.mobile.R

data class AstroPalette(
    val bg: Color,
    val bgGreen: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkMuted: Color,
    val primary: Color,
    val primaryStrong: Color,
    val onPrimary: Color,
    val accent: Color,
    val accentText: Color,
    val gold: Color,
    val goldText: Color,
    val lilac: Color,
    val sky: Color,
    val rose: Color,
    val border: Color,
    val borderStrong: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val heroCream: Color,
    val error: Color,
)

private val LightPalette = AstroPalette(
    bg = Color(0xFFF5EFE4),
    bgGreen = Color(0xFFEAF0E7),
    surface = Color(0xFFFFFCF6),
    surfaceAlt = Color(0xFFEEF2EA),
    ink = Color(0xFF18312B),
    inkSoft = Color(0xFF4D6259),
    inkMuted = Color(0xFF5B6F63),
    primary = Color(0xFF1D6555),
    primaryStrong = Color(0xFF154D42),
    onPrimary = Color(0xFFFFF9EF),
    accent = Color(0xFFD77550),
    accentText = Color(0xFFA84D30),
    gold = Color(0xFFE1B65D),
    goldText = Color(0xFF8D6A22),
    lilac = Color(0xFF82679C),
    sky = Color(0xFF477E9C),
    rose = Color(0xFFAD5E72),
    border = Color(0x1A18312B),
    borderStrong = Color(0x2918312B),
    heroStart = Color(0xFF143F37),
    heroMid = Color(0xFF1F5B4D),
    heroEnd = Color(0xFF377962),
    heroCream = Color(0xFFFFF9EF),
    error = Color(0xFFB35648),
)

private val DarkPalette = AstroPalette(
    bg = Color(0xFF0E1B17),
    bgGreen = Color(0xFF13241E),
    surface = Color(0xFF172923),
    surfaceAlt = Color(0xFF21362E),
    ink = Color(0xFFF3EBDD),
    inkSoft = Color(0xFFC5D4CA),
    inkMuted = Color(0xFF9FB4A7),
    primary = Color(0xFF7EBB9F),
    primaryStrong = Color(0xFFA2D5BD),
    onPrimary = Color(0xFF0A1F18),
    accent = Color(0xFFD98B64),
    accentText = Color(0xFFF0AE84),
    gold = Color(0xFFD8B25F),
    goldText = Color(0xFFE9C88A),
    lilac = Color(0xFFB09AC8),
    sky = Color(0xFF7BAFC9),
    rose = Color(0xFFD48BA0),
    border = Color(0x33D4E4DA),
    borderStrong = Color(0x55D4E4DA),
    heroStart = Color(0xFF0E332C),
    heroMid = Color(0xFF1B5145),
    heroEnd = Color(0xFF316C5A),
    heroCream = Color(0xFFFFF9EF),
    error = Color(0xFFEF9B8D),
)

private val AmanecerPalette = AstroPalette(
    bg = Color(0xFFF8EFE7),
    bgGreen = Color(0xFFF3E9DD),
    surface = Color(0xFFFFFCF8),
    surfaceAlt = Color(0xFFF5EAE0),
    ink = Color(0xFF35231E),
    inkSoft = Color(0xFF6E564D),
    inkMuted = Color(0xFF7E655A),
    primary = Color(0xFF934B37),
    primaryStrong = Color(0xFF733626),
    onPrimary = Color(0xFFFFF8EF),
    accent = Color(0xFFC66A43),
    accentText = Color(0xFF994424),
    gold = Color(0xFFD9A752),
    goldText = Color(0xFF855E18),
    lilac = Color(0xFF8B6695),
    sky = Color(0xFF4F7F95),
    rose = Color(0xFFB3586A),
    border = Color(0x1F35231E),
    borderStrong = Color(0x3335231E),
    heroStart = Color(0xFF4A251E),
    heroMid = Color(0xFF7A3B2C),
    heroEnd = Color(0xFFB45A3F),
    heroCream = Color(0xFFFFF7EC),
    error = Color(0xFFAD4639),
)

private val RioPalette = AstroPalette(
    bg = Color(0xFFEEF4F2),
    bgGreen = Color(0xFFE6EFEE),
    surface = Color(0xFFFBFEFD),
    surfaceAlt = Color(0xFFE8F1F1),
    ink = Color(0xFF122F36),
    inkSoft = Color(0xFF45626A),
    inkMuted = Color(0xFF5B747C),
    primary = Color(0xFF1E6170),
    primaryStrong = Color(0xFF124755),
    onPrimary = Color(0xFFF7FDFC),
    accent = Color(0xFF3B8490),
    accentText = Color(0xFF226773),
    gold = Color(0xFFD6AC5C),
    goldText = Color(0xFF816021),
    lilac = Color(0xFF786F9D),
    sky = Color(0xFF2F7B97),
    rose = Color(0xFFAA5E7A),
    border = Color(0x1A122F36),
    borderStrong = Color(0x2A122F36),
    heroStart = Color(0xFF10343C),
    heroMid = Color(0xFF1C5260),
    heroEnd = Color(0xFF3A7C88),
    heroCream = Color(0xFFF7FCF9),
    error = Color(0xFFB04850),
)

enum class AstroThemeChoice(val label: String, val isDark: Boolean) {
    SELVA("Selva", false),
    AMANECER("Amanecer", false),
    RIO("Río", false),
    NOCHE("Noche", true),
}

private var activePalette by mutableStateOf(LightPalette)
private var activeTheme by mutableStateOf(AstroThemeChoice.SELVA)

fun applyAstroniumTheme(theme: AstroThemeChoice) {
    activeTheme = theme
    activePalette = when (theme) {
        AstroThemeChoice.SELVA -> LightPalette
        AstroThemeChoice.AMANECER -> AmanecerPalette
        AstroThemeChoice.RIO -> RioPalette
        AstroThemeChoice.NOCHE -> DarkPalette
    }
}

fun applyAstroniumTheme(dark: Boolean) {
    applyAstroniumTheme(if (dark) AstroThemeChoice.NOCHE else AstroThemeChoice.SELVA)
}

fun currentAstroniumTheme(): AstroThemeChoice = activeTheme

object AstroColors {
    val Bg get() = activePalette.bg
    val BgGreen get() = activePalette.bgGreen
    val Surface get() = activePalette.surface
    val SurfaceAlt get() = activePalette.surfaceAlt
    val Ink get() = activePalette.ink
    val InkSoft get() = activePalette.inkSoft
    val InkMuted get() = activePalette.inkMuted
    val Primary get() = activePalette.primary
    val PrimaryStrong get() = activePalette.primaryStrong
    val OnPrimary get() = activePalette.onPrimary
    val Accent get() = activePalette.accent
    val AccentText get() = activePalette.accentText
    val Gold get() = activePalette.gold
    val GoldText get() = activePalette.goldText
    val Lilac get() = activePalette.lilac
    val Sky get() = activePalette.sky
    val Rose get() = activePalette.rose
    val Border get() = activePalette.border
    val BorderStrong get() = activePalette.borderStrong
    val HeroStart get() = activePalette.heroStart
    val HeroMid get() = activePalette.heroMid
    val HeroEnd get() = activePalette.heroEnd
    val HeroCream get() = activePalette.heroCream
    val Error get() = activePalette.error
}

val FrauncesFamily = FontFamily(
    Font(R.font.fraunces_medium, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.fraunces_semibold, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.fraunces_medium_italic, FontWeight.Medium, FontStyle.Italic),
    Font(R.font.fraunces_semibold_italic, FontWeight.SemiBold, FontStyle.Italic)
)

val ManropeFamily = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold)
)

object AstroType {
    val greeting get() = TextStyle(
        fontFamily = FrauncesFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.7).sp,
        color = AstroColors.Ink
    )
    val pageTitle get() = TextStyle(
        fontFamily = FrauncesFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.8).sp,
        color = AstroColors.Ink
    )
    val heroTitle get() = TextStyle(
        fontFamily = FrauncesFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 36.sp,
        lineHeight = 35.sp,
        letterSpacing = (-0.9).sp,
        color = AstroColors.HeroCream
    )
    val eyebrow get() = TextStyle(
        fontFamily = ManropeFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 1.3.sp
    )
    val sectionTitle get() = TextStyle(
        fontFamily = ManropeFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.2).sp,
        color = AstroColors.Ink
    )
    val habitName get() = TextStyle(
        fontFamily = ManropeFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.1).sp,
        color = AstroColors.Ink
    )
    val habitSub get() = TextStyle(
        fontFamily = ManropeFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        color = AstroColors.InkMuted
    )
    val body get() = TextStyle(
        fontFamily = ManropeFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = AstroColors.Ink
    )
    val diaryBody get() = TextStyle(
        fontFamily = FrauncesFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
        color = AstroColors.Ink
    )
    val caption get() = TextStyle(
        fontFamily = ManropeFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        color = AstroColors.InkMuted
    )
}

private val AstroniumColorScheme get() = lightColorScheme(
    primary = AstroColors.Primary,
    onPrimary = AstroColors.OnPrimary,
    primaryContainer = AstroColors.SurfaceAlt,
    onPrimaryContainer = AstroColors.Ink,
    secondary = AstroColors.Accent,
    onSecondary = Color.White,
    tertiary = AstroColors.Gold,
    background = AstroColors.Bg,
    onBackground = AstroColors.Ink,
    surface = AstroColors.Surface,
    onSurface = AstroColors.Ink,
    surfaceVariant = AstroColors.SurfaceAlt,
    onSurfaceVariant = AstroColors.InkSoft,
    outline = AstroColors.BorderStrong,
    error = AstroColors.Error
)

private val AstroniumTypography get() = Typography(
    displayLarge = AstroType.heroTitle,
    displayMedium = AstroType.heroTitle,
    headlineLarge = AstroType.pageTitle,
    headlineMedium = AstroType.greeting,
    titleLarge = AstroType.pageTitle.copy(fontSize = 22.sp, lineHeight = 25.sp),
    titleMedium = AstroType.sectionTitle,
    bodyLarge = AstroType.body,
    bodyMedium = AstroType.body.copy(fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = AstroType.caption,
    labelLarge = AstroType.habitName,
    labelMedium = AstroType.caption,
    labelSmall = AstroType.eyebrow
)

private val AstroniumShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun AstroniumTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AstroniumColorScheme,
        typography = AstroniumTypography,
        shapes = AstroniumShapes,
        content = content
    )
}

/**
 * Diseño Studio: el sistema visual compartido de Astronium.
 * Los tokens de referencia están en design/studio/studio.css (variables --studio).
 */
object StudioTheme {
    const val NAME = "Diseño Studio"
    const val UI_MARKER = "studio-ui"
    const val TOKENS_FILE = "studio.css"
    const val PROVIDER_MARKER = "StudioProvider"
}

@Composable
fun StudioProvider(content: @Composable () -> Unit) {
    AstroniumTheme(content = content)
}
