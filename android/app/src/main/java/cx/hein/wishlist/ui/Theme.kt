package cx.hein.wishlist.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
  primary = Color(0xFF5B47D1),
  onPrimary = Color.White,
  primaryContainer = Color(0xFFE5E0FF),
  onPrimaryContainer = Color(0xFF1B0A6B),
  secondary = Color(0xFF5E5A78),
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFE4DFFA),
  onSecondaryContainer = Color(0xFF1B1732),
  tertiary = Color(0xFF9A5200),
  onTertiary = Color.White,
  tertiaryContainer = Color(0xFFFFE3C7),
  onTertiaryContainer = Color(0xFF5A2F00),
  background = Color(0xFFF6F5FB),
  onBackground = Color(0xFF1B1A22),
  surface = Color(0xFFF6F5FB),
  onSurface = Color(0xFF1B1A22),
  surfaceVariant = Color(0xFFE6E3EF),
  onSurfaceVariant = Color(0xFF5C5969),
  surfaceContainerLowest = Color.White,
  surfaceContainerLow = Color(0xFFF9F8FD),
  surfaceContainer = Color(0xFFF1EFF8),
  surfaceContainerHigh = Color(0xFFEBE9F3),
  surfaceContainerHighest = Color(0xFFE5E3EE),
  outline = Color(0xFF7A7688),
  outlineVariant = Color(0xFFD5D1E0),
)

private val dark = darkColorScheme(
  primary = Color(0xFFB3A7FF),
  onPrimary = Color(0xFF24108A),
  primaryContainer = Color(0xFF4231A6),
  onPrimaryContainer = Color(0xFFE7E1FF),
  secondary = Color(0xFFC8C2E4),
  onSecondary = Color(0xFF302C48),
  secondaryContainer = Color(0xFF45405F),
  onSecondaryContainer = Color(0xFFE5DFFF),
  tertiary = Color(0xFFFFB871),
  onTertiary = Color(0xFF4B2700),
  tertiaryContainer = Color(0xFF5F3A10),
  onTertiaryContainer = Color(0xFFFFDDBB),
  background = Color(0xFF121118),
  onBackground = Color(0xFFE6E3EE),
  surface = Color(0xFF121118),
  onSurface = Color(0xFFE6E3EE),
  surfaceVariant = Color(0xFF45424F),
  onSurfaceVariant = Color(0xFFC0BCCC),
  surfaceContainerLowest = Color(0xFF1D1B25),
  surfaceContainerLow = Color(0xFF1A1922),
  surfaceContainer = Color(0xFF211F29),
  surfaceContainerHigh = Color(0xFF2A2833),
  surfaceContainerHighest = Color(0xFF35333F),
  outline = Color(0xFF928E9F),
  outlineVariant = Color(0xFF45424F),
)

/** Text colors for "bought" and "found"; Material has no success color. */
val successColor: Color
  @Composable get() = if (isSystemInDarkTheme()) Color(0xFF7DDB96) else Color(0xFF1E7A3C)
val starColor: Color
  @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFB84D) else Color(0xFFE08A00)

@Composable
fun WishlistTheme(content: @Composable () -> Unit) =
  MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
