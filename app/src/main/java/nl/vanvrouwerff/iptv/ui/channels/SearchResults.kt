package nl.vanvrouwerff.iptv.ui.channels

import androidx.compose.material.icons.automirrored.filled.List
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.tv.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.vanvrouwerff.iptv.ui.components.PivotColumn
import nl.vanvrouwerff.iptv.ui.components.PivotRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.R
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ChannelLogo
import nl.vanvrouwerff.iptv.ui.components.AppIconButton
import nl.vanvrouwerff.iptv.ui.components.StateMessage
import nl.vanvrouwerff.iptv.ui.components.TvTextField
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    fieldFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    // Normally composed because the viewer asked to search, so it may open the keyboard at once.
    // With a search already filled in, the results are what they came back for.
    val startEditing = remember { query.isBlank() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { fieldFocus.requestFocus() }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // RecognizerIntent returns the full list ranked by confidence; take the top spoken
        // phrase and feed it straight into the query so the debounced search picks it up.
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotEmpty()) onQueryChange(spoken)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TvTextField(
            value = query,
            onValueChange = onQueryChange,
            label = stringResource(R.string.search_placeholder),
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = IptvPalette.TextSecondary)
            },
            imeAction = ImeAction.Search,
            startEditing = startEditing,
            modifier = Modifier.weight(1f).focusRequester(fieldFocus),
        )
        AppIconButton(
            icon = Icons.Filled.Mic,
            description = stringResource(R.string.icon_desc_voice),
            size = 48.dp,
            onClick = {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    putExtra(
                        RecognizerIntent.EXTRA_PROMPT,
                        context.getString(R.string.search_voice),
                    )
                }
                try {
                    voiceLauncher.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    // Some Android TV boxes ship without a speech recognizer — fall back to
                    // a toast rather than crashing.
                    Toast.makeText(
                        context,
                        context.getString(R.string.search_voice_unsupported),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )
        AppButton(text = stringResource(R.string.context_close), onClick = onClose)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun RecentSearchChips(
    recents: List<String>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
) {
    val firstChip = remember { FocusRequester() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The field above is wide: straight down from it is often "Recente wissen".
            .focusProperties { onEnter = { firstChip.requestFocus() } }
            .focusGroup()
            .padding(horizontal = 48.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.search_recent),
            style = MaterialTheme.typography.labelMedium.copy(
                color = IptvPalette.TextTertiary,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
            ),
        )
        PivotRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(recents, key = { _, q -> q }) { index, q ->
                RecentChip(
                    label = q,
                    modifier = if (index == 0) Modifier.focusRequester(firstChip) else Modifier,
                    onClick = { onPick(q) },
                )
            }
            item(key = "__clear__") {
                RecentChip(
                    label = stringResource(R.string.search_clear_recent),
                    subtle = true,
                    onClick = onClear,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RecentChip(label: String, modifier: Modifier = Modifier, subtle: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (subtle) Color.Transparent else IptvPalette.SurfaceElevated,
            contentColor = if (subtle) IptvPalette.TextTertiary else IptvPalette.TextSecondary,
            focusedContainerColor = IptvPalette.Accent,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SearchResultsView(
    query: String,
    results: List<Channel>,
    programmes: List<ProgrammeHit>,
    reminderKeys: Set<String>,
    nowPlaying: State<Map<String, NowPlaying>>,
    takeFocus: Boolean,
    onFocusTaken: () -> Unit,
    onPlay: (Channel, List<Channel>) -> Unit,
    onProgramme: (ProgrammeHit) -> Unit,
) {
    if (results.isEmpty() && programmes.isEmpty()) {
        // Still typing or indexing: only say "niets" once the answer had time to arrive.
        var settled by remember(query) { mutableStateOf(false) }
        LaunchedEffect(query) {
            kotlinx.coroutines.delay(900)
            settled = true
        }
        if (settled) {
            StateMessage(
                icon = Icons.Outlined.SearchOff,
                art = R.drawable.state_search,
                title = stringResource(R.string.search_empty, query),
                body = stringResource(R.string.search_empty_hint),
            )
        }
        return
    }

    val sections = remember(results) {
        listOf(ContentType.TV, ContentType.MOVIE, ContentType.SERIES)
            .map { type -> type to results.filter { it.type == type } }
            .filter { it.second.isNotEmpty() }
    }

    val resultsFocus = remember { FocusRequester() }
    if (takeFocus) LaunchedEffect(Unit) {
        // The list fills in the frame after this one.
        repeat(RESULT_FOCUS_FRAMES) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { resultsFocus.requestFocus() }.getOrDefault(false)) {
                onFocusTaken()
                return@LaunchedEffect
            }
        }
        onFocusTaken()
    }

    PivotColumn(
        modifier = Modifier.fillMaxSize().focusRequester(resultsFocus),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        fun programmeRows() {
            if (programmes.isEmpty()) return
            item(key = "header_programmes") { SearchHeading(stringResource(R.string.search_section_programmes, programmes.size)) }
            items(programmes.chunked(PROGRAMME_COLUMNS), key = { row -> "programme_${row.first().key}" }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { hit ->
                        ProgrammeCard(hit, reminded = hit.key in reminderKeys, onClick = { onProgramme(hit) })
                    }
                }
            }
        }
        // A station called what was typed comes first, then what's on, then films and series.
        if (sections.firstOrNull()?.first != ContentType.TV) programmeRows()
        sections.forEach { (type, sectionItems) ->
            val columns = if (type == ContentType.TV) 4 else 5
            val gap = 16.dp
            val playable = sectionItems.filter { it.streamUrl != null }
            item(key = "header_${type.name}") {
                SearchHeading(
                    stringResource(
                        when (type) {
                            ContentType.TV -> R.string.search_section_tv
                            ContentType.MOVIE -> R.string.search_section_movies
                            ContentType.SERIES -> R.string.search_section_series
                        },
                        sectionItems.size,
                    ),
                )
            }
            items(sectionItems.chunked(columns), key = { row -> "${type.name}_${row.first().id}" }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { channel ->
                        when (type) {
                            ContentType.TV -> LogoCard(
                                channel = channel,
                                width = SEARCH_LOGO_WIDTH,
                                progressFraction = onAir(channel, nowPlaying)?.progress,
                                nowPlaying = onAir(channel, nowPlaying)?.title,
                                onClick = {
                                    if (channel.streamUrl != null) onPlay(channel, playable)
                                },
                            )
                            ContentType.MOVIE, ContentType.SERIES -> PosterCard(
                                channel = channel,
                                width = SEARCH_POSTER_WIDTH,
                                progressFraction = null,
                                // Series cards have a null streamUrl but must still propagate —
                                // the outer router takes them to the detail screen.
                                onClick = { onPlay(channel, playable) },
                            )
                        }
                    }
                }
            }
            if (type == ContentType.TV) programmeRows()
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = IptvPalette.TextPrimary),
        modifier = Modifier.padding(top = 8.dp),
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProgrammeCard(hit: ProgrammeHit, reminded: Boolean, onClick: () -> Unit) {
    val now = System.currentTimeMillis()
    val live = hit.isLive(now)
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    FocusableCard(sizing = Modifier.size(PROGRAMME_CARD_WIDTH, 84.dp), onClick = onClick) { focused ->
        Box(modifier = Modifier.fillMaxSize().background(IptvPalette.SurfaceElevated)) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelLogo(
                    name = hit.channel.name,
                    url = hit.channel.logoUrl,
                    textStyle = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.size(width = 56.dp, height = 44.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hit.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = IptvPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = hit.channel.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = IptvPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            live -> stringResource(R.string.search_programme_live, clock.format(java.util.Date(hit.stopMs)))
                            reminded -> stringResource(R.string.search_programme_reminded, clock.format(java.util.Date(hit.startMs)))
                            focused -> stringResource(R.string.search_programme_remind, clock.format(java.util.Date(hit.startMs)))
                            else -> stringResource(R.string.search_programme_later, clock.format(java.util.Date(hit.startMs)))
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (live || reminded) IptvPalette.Accent else IptvPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (live) {
                CardProgressBar(
                    fraction = (now - hit.startMs).toFloat() / (hit.stopMs - hit.startMs).coerceAtLeast(1L),
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

/** Five posters / four logos fit exactly between the 48dp margins of a 960dp screen. */
private val SEARCH_POSTER_WIDTH = 160.dp

private val SEARCH_LOGO_WIDTH = 204.dp

private const val PROGRAMME_COLUMNS = 3

/** How long to wait for the first result to appear before leaving the focus where it is. */
private const val RESULT_FOCUS_FRAMES = 10

private val PROGRAMME_CARD_WIDTH = 277.dp
