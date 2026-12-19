package nl.vanvrouwerff.iptv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/** Channel logo, or short initials when there is none or the provider's link is dead (common). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ChannelLogo(name: String, url: String?, textStyle: TextStyle, modifier: Modifier = Modifier) {
    var failed by remember(url) { mutableStateOf(false) }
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
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** "NPO 1" → "NPO", "Kanaal 12" → "KA": a short first word is usually the brand itself. */
internal fun logoInitials(name: String): String {
    val first = name.trim().split(' ').firstOrNull { it.isNotBlank() } ?: return ""
    return (if (first.length <= 4) first else first.take(2)).uppercase()
}
