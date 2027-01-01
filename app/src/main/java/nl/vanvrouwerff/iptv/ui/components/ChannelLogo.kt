package nl.vanvrouwerff.iptv.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/**
 * Channel logo, or short initials when there is none or the provider's link is dead (common).
 * A dark logo without a background of its own gets a light plate, or it vanishes on our dark cards.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ChannelLogo(name: String, url: String?, textStyle: TextStyle, modifier: Modifier = Modifier) {
    var failed by remember(url) { mutableStateOf(false) }
    var plate by remember(url) { mutableStateOf(url?.let(plates::get) ?: NO_PLATE) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank() || failed) {
            Text(
                text = logoInitials(name),
                style = textStyle.copy(fontWeight = FontWeight.Black),
                color = IptvPalette.TextSecondary,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            val context = LocalContext.current
            AsyncImage(
                // Pixels of a hardware bitmap can't be read back.
                model = remember(url) { ImageRequest.Builder(context).data(url).allowHardware(false).build() },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                onSuccess = { state ->
                    plate = plates.get(url) ?: plateFor(state.result.drawable).also { plates.put(url, it) }
                },
                modifier = if (plate > NO_PLATE) {
                    Modifier.aspectRatio(plate).background(LogoPlate, RoundedCornerShape(8.dp)).padding(4.dp)
                } else {
                    Modifier.fillMaxSize()
                },
            )
        }
    }
}

private val LogoPlate = Color(0xFFE6E8EE)

private const val NO_PLATE = 0f

/** Per logo the shape (width over height) of the plate it needs, or [NO_PLATE]. */
private val plates = LruCache<String, Float>(2_000)

private fun plateFor(logo: Drawable): Float {
    val bitmap = (logo as? BitmapDrawable)?.bitmap ?: return NO_PLATE
    return if (isDarkLogo(samplePixels(bitmap))) (bitmap.width.toFloat() / bitmap.height).coerceIn(0.5f, 4f) else NO_PLATE
}

private const val SAMPLES = 24

private fun samplePixels(bitmap: Bitmap): IntArray {
    if (bitmap.config == Bitmap.Config.HARDWARE) return IntArray(0)
    return IntArray(SAMPLES * SAMPLES) { i ->
        bitmap.getPixel((i % SAMPLES) * (bitmap.width - 1) / (SAMPLES - 1), (i / SAMPLES) * (bitmap.height - 1) / (SAMPLES - 1))
    }
}

/**
 * True for a see-through logo drawn almost entirely in dark colours. One with its own background
 * is left alone, and so is one with a good part in light or bright colours.
 */
internal fun isDarkLogo(argb: IntArray): Boolean {
    val visible = argb.filter { (it ushr 24) > 128 }
    if (visible.size < MIN_VISIBLE || visible.size > argb.size * 0.9f) return false
    val dark = visible.count { c ->
        val luma = 0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)
        luma < DARK_LUMA
    }
    return dark >= visible.size * 0.8f
}

private const val MIN_VISIBLE = 6
private const val DARK_LUMA = 70f

/** "NPO 1" → "NPO", "Kanaal 12" → "KA": a short first word is usually the brand itself. */
internal fun logoInitials(name: String): String {
    val first = name.trim().split(' ').firstOrNull { it.isNotBlank() } ?: return ""
    return (if (first.length <= 4) first else first.take(2)).uppercase()
}
