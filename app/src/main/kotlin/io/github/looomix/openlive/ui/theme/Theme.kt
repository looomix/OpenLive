package io.github.looomix.openlive.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 电视与手机共用的深色配色：深海军蓝底 + 青色主色，长时间观看低刺激。 */
private val OpenLiveDarkColors = darkColorScheme(
    primary = Color(0xFF3BD6F5),
    onPrimary = Color(0xFF03151E),
    primaryContainer = Color(0xFF0E3B52),
    onPrimaryContainer = Color(0xFFD9F6FF),
    secondary = Color(0xFF7C5CFF),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF2B2352),
    onSecondaryContainer = Color(0xFFE7E1FF),
    tertiary = Color(0xFFF7C948),
    onTertiary = Color(0xFF241A00),
    background = Color(0xFF070C17),
    onBackground = Color(0xFFF3F6FC),
    surface = Color(0xFF0E1627),
    onSurface = Color(0xFFF3F6FC),
    surfaceVariant = Color(0xFF17233A),
    onSurfaceVariant = Color(0xFFA6B6CE),
    surfaceContainerLowest = Color(0xFF080D18),
    surfaceContainerLow = Color(0xFF0C1423),
    surfaceContainer = Color(0xFF101B2F),
    surfaceContainerHigh = Color(0xFF16233B),
    surfaceContainerHighest = Color(0xFF1C2B46),
    outline = Color(0xFF2A3A55),
    outlineVariant = Color(0xFF1D2B42),
    error = Color(0xFFFF6B7A),
    onError = Color(0xFF2A0509),
    scrim = Color(0xFF000000),
)

private val OpenLiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OpenLiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OpenLiveDarkColors,
        shapes = OpenLiveShapes,
    ) {
        // 用 Surface 提供默认内容色（onBackground），避免未显式指定颜色的 Text 落到黑色。
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            content = content,
        )
    }
}