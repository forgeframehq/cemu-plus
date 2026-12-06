package info.cemu.cemu.common.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme()

private val LightColorScheme = lightColorScheme()

// true black behind everything, near black panels and the cyan of the Wii U menus
private val PureBlackColorScheme = darkColorScheme(
    primary = Color(0xFF2CB5EC),
    onPrimary = Color(0xFF04202C),
    primaryContainer = Color(0xFF062330),
    onPrimaryContainer = Color(0xFF9FE3FB),
    secondary = Color(0xFF2CB5EC),
    onSecondary = Color(0xFF04202C),
    secondaryContainer = Color(0xFF13262E),
    onSecondaryContainer = Color(0xFFCFEFFB),
    tertiary = Color(0xFF2CB5EC),
    background = Color.Black,
    onBackground = Color(0xFFECEDEF),
    surface = Color.Black,
    onSurface = Color(0xFFECEDEF),
    surfaceVariant = Color(0xFF17191C),
    onSurfaceVariant = Color(0xFF9DA1A8),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF08090A),
    surfaceContainer = Color(0xFF0C0D0F),
    surfaceContainerHigh = Color(0xFF131417),
    surfaceContainerHighest = Color(0xFF1B1D21),
    surfaceBright = Color(0xFF1B1D21),
    surfaceDim = Color.Black,
    inverseSurface = Color(0xFFECEDEF),
    inverseOnSurface = Color.Black,
    outline = Color(0xFF383B41),
    outlineVariant = Color(0xFF26292E),
    scrim = Color.Black,
)

@Composable
fun CemuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        PureBlack.isEnabled -> PureBlackColorScheme

        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}