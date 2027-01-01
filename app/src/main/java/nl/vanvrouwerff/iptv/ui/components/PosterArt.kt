package nl.vanvrouwerff.iptv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/**
 * Banner picture for a title that only has an upright poster: the whole poster on the right, over
 * a faint enlargement of itself. Stretched over the full width it is blurred and loses its head.
 */
@Composable
fun PosterArt(
    url: String,
    posterHeight: Dp,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    onLoaded: () -> Unit = {},
    onFailed: () -> Unit = {},
) {
    Box(modifier.fillMaxSize()) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.22f,
            modifier = Modifier.fillMaxSize(),
        )
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { onLoaded() },
            onError = { onFailed() },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(padding)
                .height(posterHeight)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp)),
        )
    }
}

/** How long a banner waits for a landscape picture before it settles for the poster. */
const val POSTER_ART_DELAY_MS = 1_500L
