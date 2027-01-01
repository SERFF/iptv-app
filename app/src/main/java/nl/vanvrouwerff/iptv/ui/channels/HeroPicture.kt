package nl.vanvrouwerff.iptv.ui.channels

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import coil.transform.Transformation
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

internal data class HeroArt(val url: String?, val kind: Kind) {
    enum class Kind { LANDSCAPE, POSTER, PLAIN, NO_PICTURE }

    companion object {
        /** The title has no picture at all. */
        val None = HeroArt(null, Kind.NO_PICTURE)

        /** Its picture is not known yet, or doesn't load. */
        val Plain = HeroArt(null, Kind.PLAIN)
    }
}

internal fun heroArt(backdropUrl: String?, posterUrl: String?): HeroArt? =
    backdropUrl?.let { HeroArt(it, HeroArt.Kind.LANDSCAPE) }
        ?: posterUrl?.takeIf { it.isNotBlank() }?.let { HeroArt(it, HeroArt.Kind.POSTER) }

private class PictureLayer(val art: HeroArt, val bitmap: Bitmap) {
    val alpha = Animatable(0f)
    private var size = Size.Zero
    private var brush: ShaderBrush? = null

    fun brushFor(wanted: Size): ShaderBrush = brush?.takeIf { size == wanted } ?: run {
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply { setScale(wanted.width / bitmap.width, wanted.height / bitmap.height) })
        size = wanted
        ShaderBrush(shader).also { brush = it }
    }
}

/**
 * The banner picture. Each new [art] fades in over the previous one once it is loaded; what is
 * below goes away when it is covered. While the art of a new [owner] is unknown the old picture
 * stays for a moment, so there is no dip to an empty banner between two titles.
 *
 * The shade behind the text is part of the picture (see [BannerPicture]). During a change the
 * Formuler only has to draw two flat pictures, which is about what its graphics chip can keep up with.
 */
@Composable
internal fun HeroPicture(art: HeroArt?, owner: String, fadeMs: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val layers = remember { mutableStateListOf<PictureLayer>() }
    LaunchedEffect(art, owner) {
        if (art == null) delay(ART_WAIT_MS)
        val next = art ?: HeroArt.Plain
        if (layers.lastOrNull()?.art == next) return@LaunchedEffect
        val bitmap = BannerPicture.load(context, next, density) ?: BannerPicture.load(context, HeroArt.Plain, density)
        if (bitmap != null) layers.add(PictureLayer(next, bitmap))
    }
    layers.forEach { layer ->
        key(layer) {
            LaunchedEffect(Unit) {
                layer.alpha.animateTo(1f, tween(fadeMs))
                val covered = layers.indexOf(layer)
                if (covered > 0) layers.removeRange(0, covered)
            }
        }
    }
    Canvas(modifier) {
        val corner = CornerRadius(HERO_CORNER.toPx())
        if ((layers.firstOrNull()?.alpha?.value ?: 0f) < 1f) drawRoundRect(IptvPalette.SurfaceLift, cornerRadius = corner)
        layers.forEach { drawRoundRect(it.brushFor(size), cornerRadius = corner, alpha = it.alpha.value) }
    }
}

internal val HERO_CORNER = 24.dp
private const val ART_WAIT_MS = 250L

/** Makes one flat picture of everything behind the text, away from the main thread. */
private class BannerPicture(private val art: HeroArt, private val width: Int, private val height: Int, private val density: Float) :
    Transformation {

    override val cacheKey = "banner-${art.kind}-${width}x$height"

    override suspend fun transform(input: Bitmap, size: coil.size.Size): Bitmap = draw(input)

    fun draw(input: Bitmap?): Bitmap {
        // No larger than the source: a landscape picture is 1280 wide and would only be blown up.
        val scale = when {
            input == null -> PLAIN_SCALE
            art.kind == HeroArt.Kind.LANDSCAPE -> (1f / max(width.toFloat() / input.width, height.toFloat() / input.height)).coerceAtMost(1f)
            else -> 1f
        }
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(IptvPalette.SurfaceLift.toArgb())
        when {
            input == null -> if (art.kind == HeroArt.Kind.NO_PICTURE) {
                canvas.drawPaint(
                    Paint().apply {
                        shader = LinearGradient(
                            0f, 0f, 0f, h.toFloat(),
                            IptvPalette.AccentDeep.toArgb(), IptvPalette.SurfaceLift.toArgb(), Shader.TileMode.CLAMP,
                        )
                    },
                )
            }
            art.kind == HeroArt.Kind.LANDSCAPE -> canvas.drawPaint(crop(input, 0f, 0f, w.toFloat(), h.toFloat()))
            else -> {
                // Same picture as PosterArt: the whole poster over a faint enlargement of itself.
                canvas.drawPaint(crop(input, 0f, 0f, w.toFloat(), h.toFloat()).apply { alpha = FAINT })
                val top = 28 * density
                val posterHeight = h - 2 * top
                val right = w - 48 * density
                val left = right - posterHeight * 2 / 3
                val corner = 14 * density
                canvas.drawRoundRect(left, top, right, top + posterHeight, corner, corner, crop(input, left, top, right, top + posterHeight))
            }
        }
        shade(canvas, w.toFloat(), h.toFloat())
        out.setHasAlpha(false)
        return out.copy(Bitmap.Config.HARDWARE, false)?.also { out.recycle() } ?: out
    }

    private fun crop(input: Bitmap, left: Float, top: Float, right: Float, bottom: Float) =
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            val scale = max((right - left) / input.width, (bottom - top) / input.height)
            shader = BitmapShader(input, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(
                    Matrix().apply {
                        setScale(scale, scale)
                        postTranslate(
                            left + (right - left - input.width * scale) / 2,
                            top + (bottom - top - input.height * scale) / 2,
                        )
                    },
                )
            }
        }

    companion object {
        private const val PLAIN_SCALE = 0.25f
        private const val FAINT = 56 // 22 %

        private val deep = IptvPalette.BackgroundDeep

        private fun shade(canvas: Canvas, w: Float, h: Float) {
            canvas.drawPaint(
                Paint(Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w, 0f,
                        intArrayOf(deep.copy(alpha = 0.95f).toArgb(), deep.copy(alpha = 0.35f).toArgb(), 0),
                        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
                    )
                },
            )
            canvas.drawRect(
                0f, h * 0.75f, w, h,
                Paint(Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(0f, h * 0.75f, 0f, h, 0, deep.copy(alpha = 0.6f).toArgb(), Shader.TileMode.CLAMP)
                },
            )
        }

        suspend fun load(context: Context, art: HeroArt, density: Float): Bitmap? {
            val width = context.resources.displayMetrics.widthPixels - (2 * 48 * density).roundToInt()
            val height = (HERO_HEIGHT.value * density).roundToInt()
            val picture = BannerPicture(art, width, height, density)
            val url = art.url ?: return withContext(Dispatchers.Default) { picture.draw(null) }
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(width, height)
                .scale(Scale.FILL)
                .precision(Precision.INEXACT)
                .transformations(picture)
                .build()
            return (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
        }
    }
}
