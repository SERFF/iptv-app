package nl.vanvrouwerff.iptv.ui.channels

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.ui.graphics.graphicsLayer
import nl.vanvrouwerff.iptv.ui.components.StateMessage
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

@Composable
internal fun CenterMessage(text: String) {
    StateMessage(icon = Icons.Outlined.Info, art = R.drawable.state_tv, title = text)
}

/**
 * Placeholder layout shown while the initial refresh fills Room. Mirrors the real Netflix
 * layout (hero + poster rails) so the page doesn't visually jump when content arrives.
 * A slow alpha pulse provides just enough motion to feel alive without distracting.
 */
@Composable
internal fun ChannelsSkeleton(progress: nl.vanvrouwerff.iptv.data.repo.ImportProgress? = null) {
    val pulse = rememberSkeletonPulse()
    val block = IptvPalette.SurfaceElevated

    Column(modifier = Modifier.fillMaxSize()) {
        // Top-bar placeholder (title + tab pills).
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkeletonBlock(width = 120.dp, height = 22.dp, color = block, pulse = pulse)
            Spacer(Modifier.width(36.dp))
            repeat(3) {
                SkeletonBlock(width = 92.dp, height = 34.dp, shape = RoundedCornerShape(999.dp), color = block, pulse = pulse)
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.weight(1f))
            SkeletonBlock(width = 140.dp, height = 24.dp, shape = RoundedCornerShape(999.dp), color = block, pulse = pulse)
        }
        LoadingRails(pulse, progress)
    }
}

@Composable
private fun rememberSkeletonPulse(): androidx.compose.runtime.State<Float> =
    rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "pulse",
    )

/** Hero and two rails in grey, for as long as the content is on its way. */
@Composable
internal fun LoadingRails(
    pulse: androidx.compose.runtime.State<Float> = rememberSkeletonPulse(),
    progress: nl.vanvrouwerff.iptv.data.repo.ImportProgress? = null,
) {
    val block = IptvPalette.SurfaceElevated
    Column(modifier = Modifier.fillMaxSize()) {
        // Hero banner placeholder, carrying the import progress on a first run.
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SkeletonBlock(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp),
                width = null,
                height = HERO_HEIGHT,
                shape = RoundedCornerShape(24.dp),
                color = block,
                pulse = pulse,
            )
            importProgressLabel(progress)?.let { label ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = IptvPalette.Accent,
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = IptvPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }

        Spacer(Modifier.height(28.dp))

        // Two rail rows so the eye understands what's coming.
        repeat(2) { rail ->
            Column(modifier = Modifier.fillMaxWidth()) {
                SkeletonBlock(
                    modifier = Modifier.padding(start = 48.dp, bottom = 12.dp),
                    width = 180.dp,
                    height = 18.dp,
                    color = block,
                    pulse = pulse,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    repeat(5) {
                        SkeletonBlock(
                            width = 168.dp,
                            height = 252.dp,
                            shape = RoundedCornerShape(14.dp),
                            color = block,
                            pulse = pulse,
                        )
                    }
                }
            }
            if (rail == 0) Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SkeletonBlock(
    width: Dp?,
    height: Dp,
    color: Color,
    pulse: androidx.compose.runtime.State<Float>,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp),
    modifier: Modifier = Modifier,
) {
    val baseModifier = if (width != null) modifier.size(width = width, height = height)
    else modifier.height(height)
    Box(modifier = baseModifier.graphicsLayer { alpha = pulse.value }.clip(shape).background(color))
}

@Composable
internal fun EmptyState(onOpenSettings: () -> Unit, onRetry: () -> Unit) {
    StateMessage(
        icon = Icons.Outlined.LiveTv,
        art = R.drawable.state_tv,
        title = stringResource(R.string.channels_empty),
        body = stringResource(R.string.channels_empty_hint),
        primary = stringResource(R.string.channels_refresh) to onRetry,
        secondary = stringResource(R.string.channels_open_settings) to onOpenSettings,
    )
}

@Composable
internal fun ErrorState(message: String, onRetry: () -> Unit, onOpenSettings: () -> Unit) {
    StateMessage(
        icon = Icons.Outlined.CloudOff,
        art = R.drawable.state_offline,
        title = stringResource(R.string.channels_load_failed),
        body = message,
        primary = stringResource(R.string.error_retry) to onRetry,
        secondary = stringResource(R.string.channels_open_settings) to onOpenSettings,
    )
}

@Composable
private fun importProgressLabel(progress: nl.vanvrouwerff.iptv.data.repo.ImportProgress?): String? {
    if (progress == null) return null
    val count = java.text.NumberFormat.getIntegerInstance(java.util.Locale("nl", "NL")).format(progress.count)
    return when (progress.stage) {
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Downloading -> stringResource(R.string.import_downloading)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Live -> stringResource(R.string.import_live, count)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Movies -> stringResource(R.string.import_movies, count)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Series -> stringResource(R.string.import_series, count)
        nl.vanvrouwerff.iptv.data.repo.ImportProgress.Stage.Saving -> stringResource(R.string.import_saving, count)
    }
}
