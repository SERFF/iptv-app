package nl.vanvrouwerff.iptv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

enum class ButtonTone {
    /** The one action the screen is about. */
    Primary,
    Secondary,
    /** Over video or artwork. */
    OnMedia,
    Danger,
}

/**
 * The app's only button. Focus always turns it white with dark text, whatever its tone, so
 * "where am I" reads the same on every screen from three metres away.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconDescription: String? = null,
    tone: ButtonTone = ButtonTone.Secondary,
    large: Boolean = false,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    val container = when (tone) {
        ButtonTone.Primary -> IptvPalette.AccentStrong
        ButtonTone.Secondary -> IptvPalette.SurfaceElevated
        ButtonTone.OnMedia -> Color(0x40FFFFFF)
        ButtonTone.Danger -> IptvPalette.AccentDeep
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            // Driven by our own state: Surface misses focus that arrives in its very first frame.
            containerColor = if (focused) Color.White else container,
            contentColor = if (focused) IptvPalette.BackgroundDeep else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = IptvPalette.BackgroundDeep,
            pressedContainerColor = Color(0xFFDADCE2),
            pressedContentColor = IptvPalette.BackgroundDeep,
            disabledContainerColor = IptvPalette.SurfaceLift,
            disabledContentColor = IptvPalette.TextTertiary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (large) 22.dp else 18.dp,
                vertical = if (large) 12.dp else 9.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = iconDescription, modifier = Modifier.size(if (large) 22.dp else 19.dp))
            }
            Text(
                text = text,
                style = (if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge)
                    .copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Round icon-only button, for the top bar and other tight rows. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tone: ButtonTone = ButtonTone.Secondary,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when {
                focused -> Color.White
                tone == ButtonTone.OnMedia -> Color(0x40FFFFFF)
                else -> IptvPalette.SurfaceElevated.copy(alpha = 0.7f)
            },
            contentColor = if (focused) IptvPalette.BackgroundDeep else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = IptvPalette.BackgroundDeep,
            pressedContainerColor = Color(0xFFDADCE2),
            pressedContentColor = IptvPalette.BackgroundDeep,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .size(size)
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, CircleShape, 1.1f),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.align(Alignment.Center).size(size * 0.52f),
        )
    }
}
