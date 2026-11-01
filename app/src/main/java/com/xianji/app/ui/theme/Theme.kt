package com.xianji.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** 和原型一致的配色：浅灰底、白卡片、Meta 蓝，颜色只用来表达状态。 */
@Immutable
data class XjColors(
    val primary: Color,
    val onPrimary: Color,
    /** 图标、选中态、文字链接用的蓝（深色模式下更亮，保证对比度）。 */
    val accent: Color,
    val link: Color,
    val tint: Color,
    val ground: Color,
    val surface: Color,
    val text: Color,
    val textMuted: Color,
    val textSoft: Color,
    val divider: Color,
    val control: Color,
    val field: Color,
    val switchOff: Color,
    val expiredBg: Color,
    val expiredFg: Color,
    val soonBg: Color,
    val soonFg: Color,
    val freshBg: Color,
    val freshFg: Color,
    val danger: Color,
    val warn: Color,
    val success: Color,
    val toastBg: Color,
    val toastFg: Color,
    val toastAction: Color,
)

val LightXj = XjColors(
    primary = Color(0xFF0866FF),
    onPrimary = Color.White,
    accent = Color(0xFF0866FF),
    link = Color(0xFF0757D9),
    tint = Color(0xFFE7F0FF),
    ground = Color(0xFFF0F2F5),
    surface = Color.White,
    text = Color(0xFF1C1E21),
    textMuted = Color(0xFF65676B),
    textSoft = Color(0xFF4B4F56),
    divider = Color(0xFFE4E6EB),
    control = Color(0xFFE4E6EB),
    field = Color(0xFFF0F2F5),
    switchOff = Color(0xFFBCC0C4),
    expiredBg = Color(0xFFFFEBEE),
    expiredFg = Color(0xFFC4122F),
    soonBg = Color(0xFFFFF3E0),
    soonFg = Color(0xFFA15C00),
    freshBg = Color(0xFFE6F4EA),
    freshFg = Color(0xFF1E7B34),
    danger = Color(0xFFE41E3F),
    warn = Color(0xFFF5A623),
    success = Color(0xFF31A24C),
    toastBg = Color(0xFF1C1E21),
    toastFg = Color.White,
    toastAction = Color(0xFF7EB0FF),
)

val DarkXj = XjColors(
    primary = Color(0xFF0866FF),
    onPrimary = Color.White,
    accent = Color(0xFF6BA4FF),
    link = Color(0xFF6BA4FF),
    tint = Color(0xFF1F3254),
    ground = Color(0xFF18191A),
    surface = Color(0xFF242526),
    text = Color(0xFFE4E6EB),
    textMuted = Color(0xFFB0B3B8),
    textSoft = Color(0xFFB0B3B8),
    divider = Color(0xFF3A3B3C),
    control = Color(0xFF3A3B3C),
    field = Color(0xFF3A3B3C),
    switchOff = Color(0xFF5A5B5C),
    expiredBg = Color(0xFF4A2128),
    expiredFg = Color(0xFFFF8A9B),
    soonBg = Color(0xFF473518),
    soonFg = Color(0xFFFFC266),
    freshBg = Color(0xFF1E3A27),
    freshFg = Color(0xFF6FD68A),
    danger = Color(0xFFFF5C72),
    warn = Color(0xFFF5A623),
    success = Color(0xFF45BD62),
    toastBg = Color(0xFFE4E6EB),
    toastFg = Color(0xFF1C1E21),
    toastAction = Color(0xFF0757D9),
)

private val LocalXjColors = staticCompositionLocalOf { LightXj }

object Xj {
    val colors: XjColors
        @Composable @ReadOnlyComposable get() = LocalXjColors.current
}

private val base = Typography()
private fun TextStyle.flat() = copy(letterSpacing = 0.sp)

/** 中文不需要字间距；正文行高交给字体本身。 */
private val XjTypography = Typography(
    displayLarge = base.displayLarge.flat(),
    displayMedium = base.displayMedium.flat(),
    displaySmall = base.displaySmall.flat(),
    headlineLarge = base.headlineLarge.flat(),
    headlineMedium = base.headlineMedium.flat(),
    headlineSmall = base.headlineSmall.flat(),
    titleLarge = base.titleLarge.flat(),
    titleMedium = base.titleMedium.flat(),
    titleSmall = base.titleSmall.flat(),
    bodyLarge = base.bodyLarge.copy(letterSpacing = 0.sp, lineHeight = TextUnit.Unspecified),
    bodyMedium = base.bodyMedium.flat(),
    bodySmall = base.bodySmall.flat(),
    labelLarge = base.labelLarge.flat(),
    labelMedium = base.labelMedium.flat(),
    labelSmall = base.labelSmall.flat(),
)

@Composable
fun XianjiTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkXj else LightXj
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.primary, onPrimary = c.onPrimary, primaryContainer = c.tint, onPrimaryContainer = c.link,
            secondaryContainer = c.tint, onSecondaryContainer = c.link,
            background = c.ground, onBackground = c.text, surface = c.surface, onSurface = c.text,
            surfaceVariant = c.field, onSurfaceVariant = c.textMuted, outline = c.divider, outlineVariant = c.divider,
            surfaceContainerLowest = c.surface, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
            surfaceContainerHigh = c.surface, surfaceContainerHighest = c.field, error = c.danger,
        )
    } else {
        lightColorScheme(
            primary = c.primary, onPrimary = c.onPrimary, primaryContainer = c.tint, onPrimaryContainer = c.link,
            secondaryContainer = c.tint, onSecondaryContainer = c.link,
            background = c.ground, onBackground = c.text, surface = c.surface, onSurface = c.text,
            surfaceVariant = c.field, onSurfaceVariant = c.textMuted, outline = c.divider, outlineVariant = c.divider,
            surfaceContainerLowest = c.surface, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
            surfaceContainerHigh = c.surface, surfaceContainerHighest = c.field, error = c.danger,
        )
    }
    CompositionLocalProvider(LocalXjColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = XjTypography, content = content)
    }
}
