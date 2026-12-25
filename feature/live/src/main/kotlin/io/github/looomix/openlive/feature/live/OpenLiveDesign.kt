package io.github.looomix.openlive.feature.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 手机与 TV 共用的设计令牌（与 app 模块 Theme 的 colorScheme 对齐）。 */
object OpenLiveColors {
    val backgroundTop = Color(0xFF050A14)
    val backgroundMid = Color(0xFF0A1426)
    val backgroundBottom = Color(0xFF070C17)
    val card = Color(0xFF101B2F)
    val cardElevated = Color(0xFF16233B)
    val stroke = Color(0xFF23344F)
    val strokeSoft = Color(0xFF1A2941)
    val accent = Color(0xFF3BD6F5)
    val accentDeep = Color(0xFF1176C9)
    val violet = Color(0xFF7C5CFF)
    val gold = Color(0xFFF7C948)
    val success = Color(0xFF45D483)
    val warning = Color(0xFFFFB454)
    val danger = Color(0xFFFF6B7A)
    val textPrimary = Color(0xFFF3F6FC)
    val textSecondary = Color(0xFFA6B6CE)
    val textMuted = Color(0xFF6F809A)
    val scrimTop = Color(0xCC03070F)
    val scrimBottom = Color(0xF203070F)
}

val AppBackgroundBrush: Brush
    get() = Brush.verticalGradient(
        listOf(
            OpenLiveColors.backgroundTop,
            OpenLiveColors.backgroundMid,
            OpenLiveColors.backgroundBottom,
        ),
    )

/** OpenLive 品牌标记：深蓝圆角方块 + 青色播放三角 + 底部进度条。 */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(
                brush = Brush.linearGradient(listOf(OpenLiveColors.accentDeep, Color(0xFF0B2B54))),
                shape = RoundedCornerShape(size * 0.28f),
            ),
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.40f, h * 0.28f)
                lineTo(w * 0.72f, h * 0.50f)
                lineTo(w * 0.40f, h * 0.72f)
                close()
            }
            drawPath(path, color = Color(0xFFE9FBFF))
            drawRoundRect(
                color = OpenLiveColors.accent,
                topLeft = Offset(w * 0.24f, h * 0.80f),
                size = Size(w * 0.52f, h * 0.075f),
                cornerRadius = CornerRadius(h * 0.04f),
            )
        }
    }
}