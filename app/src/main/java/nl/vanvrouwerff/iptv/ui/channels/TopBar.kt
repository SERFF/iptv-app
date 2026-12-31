package nl.vanvrouwerff.iptv.ui.channels

import nl.vanvrouwerff.iptv.ui.components.rememberClock
import nl.vanvrouwerff.iptv.ui.components.ProfileAvatar
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.tv.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import nl.vanvrouwerff.iptv.ui.components.AppIconButton
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.avatarTextColor
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

internal data class TypeTab(val type: ContentType, val labelRes: Int, val emptyRes: Int)

internal val Tabs = listOf(
    TypeTab(ContentType.TV, R.string.tab_tv, R.string.channels_empty_type_tv),
    TypeTab(ContentType.MOVIE, R.string.tab_movies, R.string.channels_empty_type_movies),
    TypeTab(ContentType.SERIES, R.string.tab_series, R.string.channels_empty_type_series),
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TopBar(
    selected: ContentType,
    onSelect: (ContentType) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenGuide: (() -> Unit)? = null,
    onManageChannels: (() -> Unit)? = null,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    lastRefreshAtMs: Long,
    error: String?,
    activeProfileName: String?,
    activeProfileColorArgb: Int?,
    activeProfileEmoji: String?,
    selectedTabFocusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 48.dp, end = 48.dp, top = 22.dp, bottom = 14.dp)
            .onFocusChanged { onFocusChanged(it.hasFocus) }
            // ▲ from anywhere lands on the current tab instead of on whichever icon is nearest.
            // Nothing above this bar; without this ▲ wanders sideways to a slightly taller button.
            .onPreviewKeyEvent { it.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP }
            .focusProperties {
                onEnter = { if (requestedFocusDirection == FocusDirection.Up) selectedTabFocusRequester.requestFocus() }
            }
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = 1.sp),
            color = IptvPalette.Accent,
            maxLines = 1,
        )
        Spacer(Modifier.width(20.dp))
        Tabs.forEach { tab ->
            val isSelected = tab.type == selected
            TabPill(
                label = stringResource(tab.labelRes),
                selected = isSelected,
                onClick = { onSelect(tab.type) },
                focusRequester = if (isSelected) selectedTabFocusRequester else null,
            )
            Spacer(Modifier.width(4.dp))
        }
        TabPill(label = stringResource(R.string.categories_open), selected = false, onClick = onOpenCategories)
        if (onOpenGuide != null) {
            Spacer(Modifier.width(4.dp))
            TabPill(label = stringResource(R.string.guide_open), selected = false, onClick = onOpenGuide)
        }
        // The status gets whatever is left and the buttons after it always keep their place:
        // in a plain row the last one (Instellingen) was pushed off a 960dp screen.
        Box(modifier = Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
            SourceStatusPill(
                refreshing = refreshing,
                lastRefreshAtMs = lastRefreshAtMs,
                error = error,
                onClick = onRefresh,
            )
        }
        Text(
            text = rememberClock().value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = IptvPalette.TextSecondary,
        )
        Spacer(Modifier.width(16.dp))
        if (onManageChannels != null) {
            AppIconButton(Icons.Filled.StarBorder, stringResource(R.string.favorites_manage), onManageChannels)
            Spacer(Modifier.width(10.dp))
        }
        AppIconButton(Icons.Filled.Search, stringResource(R.string.icon_desc_search), onOpenSearch)
        Spacer(Modifier.width(10.dp))
        if (activeProfileName != null) {
            ProfileChip(activeProfileName, activeProfileColorArgb, activeProfileEmoji, onOpenProfiles)
            Spacer(Modifier.width(10.dp))
        }
        AppIconButton(Icons.Filled.Settings, stringResource(R.string.channels_settings_hint), onOpenSettings)
    }
}

/** Only speaks up when something is going on: refreshing, failed, or a catalogue over a day old. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceStatusPill(
    refreshing: Boolean,
    lastRefreshAtMs: Long,
    error: String?,
    onClick: () -> Unit,
) {
    val ageMs = System.currentTimeMillis() - lastRefreshAtMs
    val label = when {
        refreshing -> stringResource(R.string.status_refreshing)
        error != null -> stringResource(R.string.status_error)
        lastRefreshAtMs == 0L -> stringResource(R.string.status_never)
        ageMs > STALE_THRESHOLD_MS -> stringResource(R.string.status_stale, humanDuration(ageMs))
        else -> return
    }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = { if (!refreshing) onClick() },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceElevated.copy(alpha = 0.7f),
            contentColor = if (error != null && !refreshing) IptvPalette.AccentSoft else IptvPalette.TextSecondary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (refreshing) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = IptvPalette.Accent,
                )
            } else {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileChip(name: String, colorArgb: Int?, emoji: String?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val color = colorArgb?.let { Color(it) } ?: IptvPalette.AccentStrong
    val description = stringResource(R.string.profile_current, name)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = color,
            contentColor = avatarTextColor(color),
            focusedContainerColor = color,
            focusedContentColor = avatarTextColor(color),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .size(40.dp)
            .semantics { contentDescription = description }
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, CircleShape, 1.1f),
    ) {
        ProfileAvatar(emoji, name, letterSize = MaterialTheme.typography.titleMedium.fontSize)
    }
}

@Composable
private fun humanDuration(ms: Long): String {
    val abs = ms.coerceAtLeast(0)
    val minutes = abs / 60_000
    val hours = abs / 3_600_000
    val days = abs / 86_400_000
    return when {
        minutes < 1 -> stringResource(R.string.duration_just_now)
        minutes < 60 -> stringResource(R.string.duration_minutes_ago, minutes.toInt())
        hours < 24 -> stringResource(R.string.duration_hours_ago, hours.toInt())
        else -> stringResource(R.string.duration_days_ago, days.toInt())
    }
}

// Older than this and we show the "stale" variant instead of "ok".
private const val STALE_THRESHOLD_MS: Long = 24L * 3_600_000L

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.AccentStrong else Color.Transparent,
            contentColor = if (selected) Color.White else IptvPalette.TextSecondary,
            focusedContainerColor = if (selected) IptvPalette.AccentStrong else FocusStyle.Fill,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}
