package nl.vanvrouwerff.iptv.ui.components

import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.R
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/** Shared timings and curves, so every screen moves in the same rhythm. */
object Motion {
    const val QUICK = 140
    const val STANDARD = 240
    const val SLOW = 420
    /** Fast start, long settle: content arrives rather than slides. */
    val Enter = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
}

/**
 * Fades and shifts [content] in once. Enter-only on purpose: a real cross-transition keeps the
 * old screen in the tree for a moment, and its focusable cards would then catch D-pad presses
 * meant for the new one.
 */
@Composable
fun EnterTransition(
    modifier: Modifier = Modifier,
    offsetX: Dp = 0.dp,
    offsetY: Dp = 0.dp,
    durationMs: Int = Motion.STANDARD,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMs, easing = Motion.Enter)) }
    Box(
        modifier = modifier.graphicsLayer {
            val rest = 1f - progress.value
            alpha = progress.value
            translationX = offsetX.toPx() * rest
            translationY = offsetY.toPx() * rest
        },
    ) { content() }
}

/**
 * Last non-null value. Lets an AnimatedVisibility fade out what it was showing, instead of
 * going blank the moment its data is cleared.
 */
@Composable
fun <T : Any> rememberLastNonNull(value: T?): T? {
    val holder = remember { arrayOfNulls<Any>(1) }
    if (value != null) holder[0] = value
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T?
}

/**
 * App backdrop: near-black with one soft accent light in the top-left corner. Painted once into a
 * small image and stretched, because a full-screen gradient in every frame is too much for the
 * graphics chip of a TV box.
 */
@Composable
fun AmbientBackdrop(modifier: Modifier = Modifier) {
    val image = remember { ambientImage() }
    Canvas(modifier.fillMaxSize()) {
        drawImage(
            image = image,
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}

private const val AMBIENT_WIDTH = 240
private const val AMBIENT_HEIGHT = 135

private fun ambientImage(): ImageBitmap {
    val image = ImageBitmap(AMBIENT_WIDTH, AMBIENT_HEIGHT, hasAlpha = false)
    val size = Size(AMBIENT_WIDTH.toFloat(), AMBIENT_HEIGHT.toFloat())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), size) {
        drawRect(IptvPalette.BackgroundDeep)
        drawRect(
            Brush.radialGradient(
                colors = listOf(IptvPalette.AccentDeep.copy(alpha = 0.34f), Color.Transparent),
                center = Offset.Zero,
                radius = 1100f / 1920f * AMBIENT_WIDTH,
            ),
        )
    }
    return image
}

/** The picture behind the first screens someone sees: start-up, welcome and profile choice. */
@Composable
fun ArtBackdrop(modifier: Modifier = Modifier) {
    AsyncImage(
        model = R.drawable.art_backdrop,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize().background(IptvPalette.BackgroundDeep),
    )
}
