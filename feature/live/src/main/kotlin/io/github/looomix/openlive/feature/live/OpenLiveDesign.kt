package io.github.looomix.openlive.feature.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

/** 应用内公开展示的项目链接与联系邮箱（README 不出现邮箱地址）。 */
object OpenLiveLinks {
    const val GITHUB_URL = "https://github.com/looomix/OpenLive"
    const val GITHUB_DISPLAY = "github.com/looomix/OpenLive"
    const val EMAIL = "wu011111@gmail.com"
}

val AppBackgroundBrush: Brush
    get() = Brush.verticalGradient(
        listOf(
            OpenLiveColors.backgroundTop,
            OpenLiveColors.backgroundMid,
            OpenLiveColors.backgroundBottom,
        ),
    )

/**
 * OpenLive 品牌徽标：把首字母 O 设计成青蓝→靛紫渐变的播放环，环内嵌白色播放三角。
 * 与启动图标 / TV Banner 同一套视觉语言。
 */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val center = Offset(w / 2f, w / 2f)
        val stroke = w * 0.135f
        val radius = w * 0.405f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x553BD6F5), Color.Transparent),
                center = center,
                radius = w * 0.54f,
            ),
            radius = w * 0.54f,
            center = center,
        )
        drawCircle(
            color = Color(0xFF041223),
            radius = radius - stroke * 0.3f,
            center = center,
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF7C5CFF), Color(0xFF3BD6F5), Color(0xFF22A7F5)),
                start = Offset(0f, 0f),
                end = Offset(w, w),
            ),
            radius = radius,
            center = center,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val play = Path().apply {
            moveTo(w * 0.43f, w * 0.315f)
            lineTo(w * 0.705f, w * 0.50f)
            lineTo(w * 0.43f, w * 0.685f)
            close()
        }
        drawPath(play, color = Color(0xFFF4FBFF))
    }
}

/**
 * 品牌字标组合：播放环 O + “pen” + 青色 “Live” = OpenLive。
 * showDot 在较大尺寸下追加直播指示红点，与图标 / Banner 呼应。
 */
@Composable
fun BrandLockup(
    modifier: Modifier = Modifier,
    emblemSize: Dp = 32.dp,
    wordSize: TextUnit = 21.sp,
    showDot: Boolean = false,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        BrandMark(size = emblemSize)
        Spacer(Modifier.width(emblemSize * 0.28f))
        Text(
            text = "pen",
            color = OpenLiveColors.textPrimary,
            fontSize = wordSize,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.5).sp,
        )
        Text(
            text = "Live",
            color = OpenLiveColors.accent,
            fontSize = wordSize,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.5).sp,
        )
        if (showDot) {
            val density = LocalDensity.current
            val dotSize = with(density) { (wordSize * 0.22f).toDp() }
            val dotLift = with(density) { (wordSize * 0.34f).toDp() }
            Spacer(Modifier.width(emblemSize * 0.10f))
            Box(
                modifier = Modifier
                    .offset(y = -dotLift)
                    .size(dotSize)
                    .background(OpenLiveColors.danger, CircleShape),
            )
        }
    }
}