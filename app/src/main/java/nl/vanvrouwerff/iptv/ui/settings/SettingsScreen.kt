package nl.vanvrouwerff.iptv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.PeopleAlt
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.BuildConfig
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.update.UpdateCheck
import nl.vanvrouwerff.iptv.data.xtream.XtreamAccount
import nl.vanvrouwerff.iptv.data.remote.NetErrors
import nl.vanvrouwerff.iptv.data.settings.SourceTestResult
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.components.EnterTransition
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.components.TvTextField
import nl.vanvrouwerff.iptv.ui.parental.NewPinPrompt
import nl.vanvrouwerff.iptv.ui.parental.PinPrompt
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

private enum class SettingsTab(val titleRes: Int, val icon: ImageVector) {
    Source(R.string.settings_section_source, Icons.Outlined.Lan),
    Playback(R.string.settings_section_display, Icons.Outlined.PlayCircle),
    Refresh(R.string.settings_section_refresh, Icons.Outlined.Sync),
    Profiles(R.string.settings_section_profiles, Icons.Outlined.PeopleAlt),
    Backup(R.string.settings_section_backup, Icons.Outlined.Save),
    About(R.string.about_title, Icons.Outlined.Info),
}

private enum class PinFlow { VerifyToChange, VerifyToRemove, Choose }

/** Sections on the left, their settings on the right: every option is within a few presses. */
@Composable
fun SettingsScreen(
    onSaved: () -> Unit,
    onBack: () -> Unit,
    onOpenProfiles: () -> Unit,
    vm: SettingsViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableStateOf(SettingsTab.Source) }
    var pinFlow by remember { mutableStateOf<PinFlow?>(null) }
    val menuFocus = remember { FocusRequester() }
    val paneFocus = remember { FocusRequester() }
    val pinRowFocus = remember { FocusRequester() }
    var pinWasOpen by remember { mutableStateOf(false) }
    var menuFocused by remember { mutableStateOf(true) }

    // A form sent from the phone is what the viewer is waiting for: show it.
    LaunchedEffect(state.filledFromPhone) { if (state.filledFromPhone) tab = SettingsTab.Source }
    LaunchedEffect(state.uploadedBackup) { if (state.uploadedBackup != null) tab = SettingsTab.Backup }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { menuFocus.requestFocus() }
    }
    LaunchedEffect(pinFlow) {
        if (pinFlow != null) {
            pinWasOpen = true
        } else if (pinWasOpen) {
            pinWasOpen = false
            androidx.compose.runtime.withFrameNanos { }
            runCatching { pinRowFocus.requestFocus() }
        }
    }
    // First BACK returns to the section list, the next one leaves Instellingen.
    BackHandler(enabled = true) {
        if (menuFocused || runCatching { menuFocus.requestFocus() }.isFailure) onBack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .width(268.dp)
                    .fillMaxHeight()
                    .background(IptvPalette.BackgroundLift.copy(alpha = 0.6f))
                    .padding(start = 40.dp, end = 16.dp, top = 36.dp)
                    .onFocusChanged { menuFocused = it.hasFocus },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    stringResource(R.string.settings_screen_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = IptvPalette.TextPrimary,
                    modifier = Modifier.padding(start = 12.dp, bottom = 16.dp),
                )
                SettingsTab.entries.forEach { item ->
                    MenuItem(
                        label = stringResource(item.titleRes),
                        icon = item.icon,
                        selected = item == tab,
                        modifier = if (item == tab) {
                            // Nearest-neighbour focus would land halfway down the section.
                            Modifier.focusRequester(menuFocus).focusProperties { right = paneFocus }
                        } else {
                            Modifier
                        },
                        onSelect = { tab = item },
                    )
                }
            }
            key(tab) {
                EnterTransition(modifier = Modifier.weight(1f).fillMaxHeight(), offsetX = 20.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(paneFocus)
                            .focusGroup()
                            .verticalScroll(rememberScrollState())
                            .padding(PaddingValues(start = 32.dp, end = 48.dp, top = 40.dp, bottom = 40.dp)),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (tab) {
                            SettingsTab.Source -> SourceSection(state, vm, onSaved)
                            SettingsTab.Playback -> PlaybackSection(state, vm)
                            SettingsTab.Refresh -> RefreshSection(state, vm)
                            SettingsTab.Profiles -> ProfilesSection(
                                state = state,
                                pinRowFocus = pinRowFocus,
                                onOpenProfiles = onOpenProfiles,
                                onChangePin = {
                                    pinFlow = if (state.parentalPinSet) PinFlow.VerifyToChange else PinFlow.Choose
                                },
                                onRemovePin = { pinFlow = PinFlow.VerifyToRemove },
                            )
                            SettingsTab.Backup -> BackupSection(state, vm)
                            SettingsTab.About -> AboutSection()
                        }
                    }
                }
            }
        }
        when (pinFlow) {
            null -> Unit
            PinFlow.VerifyToChange -> PinPrompt(
                title = stringResource(R.string.pin_current),
                onUnlocked = { pinFlow = PinFlow.Choose },
                onCancel = { pinFlow = null },
            )
            PinFlow.VerifyToRemove -> PinPrompt(
                title = stringResource(R.string.pin_current),
                onUnlocked = {
                    vm.setParentalPin("")
                    pinFlow = null
                },
                onCancel = { pinFlow = null },
            )
            PinFlow.Choose -> NewPinPrompt(
                onChosen = {
                    vm.setParentalPin(it)
                    pinFlow = null
                },
                onCancel = { pinFlow = null },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MenuItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onSelect,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.SurfaceElevated else Color.Transparent,
            contentColor = if (selected) IptvPalette.TextPrimary else IptvPalette.TextSecondary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                // Walking the list previews each section, so OK is never needed here.
                if (it.isFocused && !selected) onSelect()
            }
            .tvFocus(focused, shape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SourceSection(state: SettingsUiState, vm: SettingsViewModel, onSaved: () -> Unit) {
    val saveFocus = remember { FocusRequester() }
    LaunchedEffect(state.filledFromPhone) {
        if (state.filledFromPhone) runCatching { saveFocus.requestFocus() }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SegmentPill(stringResource(R.string.settings_source_xtream), state.type == SourceType.Xtream) {
                    vm.setType(SourceType.Xtream)
                }
                SegmentPill(stringResource(R.string.settings_source_m3u), state.type == SourceType.M3u) {
                    vm.setType(SourceType.M3u)
                }
            }
            when (state.type) {
                SourceType.M3u -> TvTextField(
                    value = state.m3uUrl,
                    onValueChange = vm::setM3uUrl,
                    label = stringResource(R.string.settings_m3u_url),
                    keyboardType = KeyboardType.Uri,
                    modifier = Modifier.fillMaxWidth().focusProperties { down = saveFocus },
                )
                SourceType.Xtream -> {
                    TvTextField(
                        value = state.host,
                        onValueChange = vm::setHost,
                        label = stringResource(R.string.settings_xtream_host),
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvTextField(
                            value = state.username,
                            onValueChange = vm::setUsername,
                            label = stringResource(R.string.settings_xtream_user),
                            modifier = Modifier.weight(1f),
                        )
                        TvTextField(
                            value = state.password,
                            onValueChange = vm::setPassword,
                            label = stringResource(R.string.settings_xtream_pass),
                            password = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TvTextField(
                        value = state.categoryFilter,
                        onValueChange = vm::setCategoryFilter,
                        label = stringResource(R.string.settings_category_filter),
                        supportingText = stringResource(R.string.settings_category_filter_hint),
                        capitalization = KeyboardCapitalization.Characters,
                        modifier = Modifier.fillMaxWidth().focusProperties { down = saveFocus },
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                AppButton(
                    stringResource(R.string.settings_save),
                    { vm.save(onSaved) },
                    tone = ButtonTone.Primary,
                    modifier = Modifier.focusRequester(saveFocus),
                )
                AppButton(
                    stringResource(if (state.testing) R.string.settings_testing else R.string.settings_test),
                    vm::testConnection,
                    modifier = Modifier.focusProperties { right = FocusRequester.Cancel },
                )
                if (state.testing) Spinner()
            }
            SourceFeedback(state)
            if (state.type == SourceType.Xtream) state.account?.let { AccountLine(it) }
        }
        PhoneSetupPanel(modifier = Modifier.width(196.dp))
    }
}

/** One line under the form: validation, test result, or "received from your phone". */
@Composable
private fun SourceFeedback(state: SettingsUiState) {
    val context = LocalContext.current
    val result = state.testResult
    val (text, good) = when {
        state.validationError != null -> state.validationError to false
        result is SourceTestResult.Ok -> stringResource(
            R.string.settings_test_ok,
            formatCount(result.live),
            formatCount(result.movies),
            formatCount(result.series),
        ) to true
        result is SourceTestResult.Failed -> when (result.reason) {
            SourceTestResult.Reason.BadLogin -> stringResource(R.string.settings_test_bad_login)
            SourceTestResult.Reason.NotAPlaylist -> stringResource(R.string.settings_test_not_playlist)
            SourceTestResult.Reason.Network ->
                result.cause?.let { NetErrors.describe(context, it) } ?: stringResource(R.string.error_generic)
        } to false
        state.filledFromPhone && !state.testing -> stringResource(R.string.phone_setup_received) to true
        else -> return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(
            imageVector = if (good) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = if (good) IptvPalette.Success else IptvPalette.AccentSoft,
            modifier = Modifier.size(22.dp),
        )
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = IptvPalette.TextPrimary)
    }
}

/** End date and connection limit of the saved subscription, as far as the provider tells. */
@Composable
private fun AccountLine(account: XtreamAccount) {
    val now = remember(account) { System.currentTimeMillis() }
    val zone = java.time.ZoneId.systemDefault()
    val daysLeft = account.daysLeft(now, zone)
    val lines = buildList {
        account.expiresAt?.let {
            val date = java.time.Instant.ofEpochMilli(it).atZone(zone).format(AccountDateFormat)
            add(stringResource(if (it < now) R.string.account_expired else R.string.account_until, date))
        }
        account.maxConnections?.let { max ->
            val active = account.activeConnections
            add(
                if (active == null) pluralStringResource(R.plurals.account_connections, max, max)
                else pluralStringResource(R.plurals.account_connections_used, max, max, active),
            )
        }
    }
    Text(
        text = lines.joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium,
        color = if (daysLeft != null && daysLeft <= ACCOUNT_WARNING_DAYS) IptvPalette.AccentSoft else IptvPalette.TextSecondary,
    )
}

private val AccountDateFormat =
    java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale("nl", "NL"))
private const val ACCOUNT_WARNING_DAYS = 14L

@Composable
private fun PlaybackSection(state: SettingsUiState, vm: SettingsViewModel) {
    ChoiceRow(stringResource(R.string.settings_audio_lang_title), languageLabel(state.audioLanguage), onClick = vm::cycleAudioLanguage)
    ChoiceRow(stringResource(R.string.settings_subtitle_lang_title), languageLabel(state.subtitleLanguage), onClick = vm::cycleSubtitleLanguage)
    ChoiceRow(stringResource(R.string.settings_aspect_title), aspectLabel(state.playerAspect), onClick = vm::cycleAspect)
    SwitchRow(
        title = stringResource(R.string.settings_afr_title),
        body = stringResource(R.string.settings_afr_body),
        checked = state.frameRateMatching,
        onToggle = { vm.setFrameRateMatching(!state.frameRateMatching) },
    )
    SwitchRow(
        title = stringResource(R.string.settings_av_sync_title),
        body = stringResource(R.string.settings_av_sync_body),
        checked = state.hardwareAvSync,
        onToggle = { vm.setHardwareAvSync(!state.hardwareAvSync) },
    )
    SwitchRow(
        title = stringResource(R.string.settings_trailers_title),
        body = stringResource(R.string.settings_trailers_body),
        checked = state.trailersAutoplay,
        onToggle = { vm.setTrailersAutoplay(!state.trailersAutoplay) },
    )
    SwitchRow(
        title = stringResource(R.string.settings_start_channel_title),
        body = stringResource(R.string.settings_start_channel_body),
        checked = state.startOnLastChannel,
        onToggle = { vm.setStartOnLastChannel(!state.startOnLastChannel) },
    )
}

@Composable
private fun RefreshSection(state: SettingsUiState, vm: SettingsViewModel) {
    val never = stringResource(R.string.status_never)
    val lastRefresh = remember(state.lastRefreshAtMs) {
        if (state.lastRefreshAtMs == 0L) never
        else java.text.SimpleDateFormat("EEEE d MMMM 'om' HH:mm", java.util.Locale("nl", "NL"))
            .format(java.util.Date(state.lastRefreshAtMs))
    }
    Text(
        text = stringResource(R.string.settings_last_refresh, lastRefresh),
        style = MaterialTheme.typography.bodyMedium,
        color = IptvPalette.TextSecondary,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        AppButton(
            text = stringResource(if (state.refreshing) R.string.status_refreshing else R.string.settings_refresh_now),
            icon = Icons.Filled.Refresh,
            onClick = vm::refreshNow,
        )
        if (state.refreshing) Spinner()
    }
    if (state.refreshError != null && !state.refreshing) {
        Text(state.refreshError, style = MaterialTheme.typography.bodyMedium, color = IptvPalette.AccentSoft)
    }
    Spacer(Modifier.height(8.dp))
    SwitchRow(
        title = stringResource(R.string.settings_auto_refresh_title),
        body = stringResource(R.string.settings_auto_refresh_body),
        checked = state.autoRefreshEnabled,
        onToggle = { vm.setAutoRefreshEnabled(!state.autoRefreshEnabled) },
    )
    AnimatedVisibility(visible = state.autoRefreshEnabled) {
        Row(
            modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppButton(stringResource(R.string.settings_auto_refresh_hour_prev), { vm.bumpAutoRefreshHour(-1) })
            Text(
                stringResource(R.string.settings_auto_refresh_hour, state.autoRefreshHour),
                style = MaterialTheme.typography.titleMedium,
                color = IptvPalette.TextPrimary,
            )
            AppButton(stringResource(R.string.settings_auto_refresh_hour_next), { vm.bumpAutoRefreshHour(1) })
        }
    }
}

@Composable
private fun ProfilesSection(
    state: SettingsUiState,
    pinRowFocus: FocusRequester,
    onOpenProfiles: () -> Unit,
    onChangePin: () -> Unit,
    onRemovePin: () -> Unit,
) {
    ChoiceRow(stringResource(R.string.profiles_manage), "", onClick = onOpenProfiles)
    ChoiceRow(
        title = stringResource(R.string.settings_pin_title),
        value = stringResource(if (state.parentalPinSet) R.string.settings_pin_set else R.string.settings_pin_unset),
        modifier = Modifier.focusRequester(pinRowFocus),
        onClick = onChangePin,
    )
    BodyText(stringResource(R.string.settings_pin_body))
    if (state.parentalPinSet) {
        AppButton(stringResource(R.string.settings_pin_remove), onRemovePin)
    }
}

@Composable
private fun AboutSection() {
    Text(
        text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = IptvPalette.TextPrimary,
    )
    if (UpdateCheck.isAvailable) UpdateRow()
    // The TMDB disclaimer wording is dictated by their API terms of use.
    listOf(
        R.string.about_open_source,
        R.string.about_tmdb_credit,
        R.string.about_tmdb_disclaimer,
        R.string.about_formuler_disclaimer,
    ).forEach { BodyText(stringResource(it)) }
}

@Composable
private fun UpdateRow() {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateCheck.Result?>(null) }
    AppButton(
        text = stringResource(if (checking) R.string.update_checking else R.string.update_check),
        onClick = {
            if (!checking) scope.launch {
                checking = true
                result = UpdateCheck.run()
                checking = false
            }
        },
    )
    when (val r = result) {
        null -> Unit
        UpdateCheck.Result.UpToDate -> BodyText(stringResource(R.string.update_none))
        UpdateCheck.Result.Failed -> BodyText(stringResource(R.string.update_failed))
        is UpdateCheck.Result.Newer -> {
            BodyText(stringResource(R.string.update_newer, r.version.versionName))
            if (r.version.notes.isNotBlank()) BodyText(r.version.notes)
        }
    }
}

@Composable
internal fun BodyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = IptvPalette.TextSecondary)
}

@Composable
internal fun Spinner() {
    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = IptvPalette.Accent)
}

private fun formatCount(n: Int): String =
    java.text.NumberFormat.getIntegerInstance(java.util.Locale("nl", "NL")).format(n)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceLift.copy(alpha = 0.85f),
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, 1.01f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    body: String?,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    SettingRow(onToggle, modifier) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            body?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = IptvPalette.TextSecondary)
            }
        }
        Spacer(Modifier.width(20.dp))
        SwitchVisual(checked)
    }
}

/** Track + thumb drawn in app colours; the whole row is the focus/click target. */
@Composable
private fun SwitchVisual(checked: Boolean) {
    val thumb by animateDpAsState(if (checked) 22.dp else 0.dp, tween(Motion.QUICK), label = "switch-thumb")
    val track by animateColorAsState(
        if (checked) IptvPalette.AccentStrong else IptvPalette.Outline,
        tween(Motion.QUICK),
        label = "switch-track",
    )
    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 26.dp)
            .background(track, RoundedCornerShape(999.dp))
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(thumb.roundToPx(), 0) }.size(20.dp).background(Color.White, CircleShape))
    }
}

@Composable
private fun ChoiceRow(title: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    SettingRow(onClick, modifier) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.titleSmall, color = IptvPalette.TextSecondary)
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = IptvPalette.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SegmentPill(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) IptvPalette.AccentStrong else IptvPalette.SurfaceLift,
            contentColor = if (selected) Color.White else IptvPalette.TextSecondary,
            focusedContainerColor = if (selected) IptvPalette.AccentStrong else FocusStyle.Fill,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun aspectLabel(value: String): String = stringResource(
    when (value) {
        "FILL" -> R.string.player_aspect_fill
        "ZOOM" -> R.string.player_aspect_zoom
        else -> R.string.player_aspect_fit
    },
)

@Composable
private fun languageLabel(code: String): String = when (code) {
    "" -> stringResource(R.string.settings_lang_none)
    "off" -> stringResource(R.string.settings_lang_off)
    else -> java.util.Locale(code).getDisplayLanguage(java.util.Locale("nl", "NL"))
        .replaceFirstChar { it.uppercase() }
}
