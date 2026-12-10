package app.tuyasync.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** TuyaSync is dark everywhere. The interface is greyscale; the light's colour is the only colour. */
object Ink {
    val Bg = Color(0xFF09090B)
    val Surface = Color(0xFF131316)
    val Surface2 = Color(0xFF1A1A1F)
    val Raised = Color(0xFF222228)
    val Line = Color(0xFF26262D)
    val Text = Color(0xFFF4F4F5)
    val Text2 = Color(0xFFA1A1AA)
    val Text3 = Color(0xFF62626C)
    val On = Color(0xFFFAFAFA)
    val OnText = Color(0xFF09090B)
    val Ok = Color(0xFF4ADE80)
    val Danger = Color(0xFFFF5D5D)
    val Warn = Color(0xFFFBBF24)
}

private val Scheme = darkColorScheme(
    primary = Ink.On,
    onPrimary = Ink.OnText,
    background = Ink.Bg,
    onBackground = Ink.Text,
    surface = Ink.Surface,
    onSurface = Ink.Text,
    surfaceVariant = Ink.Surface2,
    onSurfaceVariant = Ink.Text2,
    outline = Ink.Line,
    error = Ink.Danger,
)

private val Type = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
)

@Composable
fun TuyaSyncTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}
