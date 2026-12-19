package nl.vanvrouwerff.iptv.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One focus recipe for everything the D-pad can reach: a lighter fill (via [FocusStyle.Fill]
 * as the Surface's focusedContainerColor), a light outline and a subtle scale. A selected item
 * keeps its accent fill; focus adds the outline and scale on top, so "selected" and
 * "selected + focused" always look different.
 */
object FocusStyle {
    val Fill = Color(0xFF3B3F4C)
    val Border = SolidColor(IptvPalette.TextPrimary)
    val CardBorder = Brush.linearGradient(listOf(Color.White, IptvPalette.AccentSoft))
    const val RowScale = 1.02f
    const val ChipScale = 1.06f
    const val CardScale = 1.08f
}

/**
 * Animates outline, scale and (for cards) a soft glow. The animation value is only read in the
 * draw phase, so moving focus never recomposes the content: that keeps rails fluent on the
 * modest CPU of a set-top box.
 */
fun Modifier.tvFocus(
    focused: Boolean,
    shape: Shape,
    focusedScale: Float = FocusStyle.RowScale,
    border: Brush = FocusStyle.Border,
    glow: Dp = 0.dp,
): Modifier = composed {
    val progress = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = spring(stiffness = FOCUS_STIFFNESS, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "tv-focus",
    )
    this
        .graphicsLayer {
            val scale = 1f + (focusedScale - 1f) * progress.value
            scaleX = scale
            scaleY = scale
            if (glow > 0.dp && progress.value > 0f) {
                this.shape = shape
                shadowElevation = glow.toPx() * progress.value
                ambientShadowColor = IptvPalette.Accent
                spotShadowColor = IptvPalette.Accent
            }
        }
        .drawWithContent {
            drawContent()
            if (progress.value > 0.01f) {
                drawOutline(
                    outline = shape.createOutline(size, layoutDirection, this),
                    brush = border,
                    alpha = progress.value.coerceIn(0f, 1f),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
}

private const val FOCUS_STIFFNESS = 700f
