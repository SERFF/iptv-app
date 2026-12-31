package nl.vanvrouwerff.iptv.ui.profiles

import androidx.compose.foundation.shape.CircleShape
import androidx.tv.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import nl.vanvrouwerff.iptv.ui.components.AvatarArt
import nl.vanvrouwerff.iptv.ui.components.ProfileAvatar
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.vanvrouwerff.iptv.ui.components.PivotColumn
import nl.vanvrouwerff.iptv.ui.components.PivotRow
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.res.pluralStringResource
import nl.vanvrouwerff.iptv.data.ContentFilter
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.DisplayNames
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.AppIconButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.components.TvTextField
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.tvFocus
import nl.vanvrouwerff.iptv.ui.parental.NewPinPrompt
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.avatarTextColor

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ProfilesScreen(
    onBack: () -> Unit,
    onPicked: () -> Unit,
    vm: ProfilesViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    var pendingDelete by remember { mutableStateOf<ProfileRow?>(null) }
    // Deeper handlers (editing, delete confirmation) register later and win over this one.
    BackHandler(enabled = true, onBack = onBack)
    val activeFocus = remember { FocusRequester() }
    // A kids profile without a PIN keeps nobody out, so saving the first one asks for it.
    val settings = nl.vanvrouwerff.iptv.IptvApp.get().settings
    val pinSet by settings.parentalPinSet.collectAsState(initial = true)
    var choosingPin by remember { mutableStateOf(false) }
    var pickingCategories by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading, state.editing == null, pendingDelete == null, choosingPin) {
        if (!state.loading && state.editing == null && pendingDelete == null && !choosingPin) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { activeFocus.requestFocus() }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 48.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.profiles_title),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            color = IptvPalette.TextPrimary,
                            fontWeight = FontWeight.Black,
                        ),
                    )
                    Spacer(Modifier.weight(1f))
                    AppButton(text = stringResource(R.string.detail_back), onClick = onBack)
                }

                Text(
                    text = stringResource(R.string.profiles_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = IptvPalette.TextSecondary,
                )

                val defaultNameFormat = stringResource(R.string.profiles_default_new_name)
                val editing = state.editing
                if (editing != null && pickingCategories) {
                    val categories by vm.categories.collectAsState()
                    BackHandler(enabled = true) { pickingCategories = false }
                    CategoryPickPanel(
                        categories = categories,
                        allowed = editing.allowedCategories,
                        onToggle = vm::toggleDraftCategory,
                        onClear = vm::clearDraftCategories,
                        onDone = { pickingCategories = false },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                } else if (editing != null) {
                    // Edit mode takes over the body: hiding the PivotColumn avoids the
                    // focus tug-of-war where the lazy column kept D-pad focus trapped on
                    // the "Add profile" / "Rename" button that opened the panel, so the
                    // user could never reach Save.
                    BackHandler(enabled = true, onBack = vm::cancelEditing)
                    EditingPanel(
                        editing = editing,
                        onName = vm::updateDraftName,
                        onColor = vm::updateDraftColor,
                        onEmoji = vm::updateDraftEmoji,
                        onKids = vm::updateDraftKids,
                        onPickCategories = { pickingCategories = true },
                        onCancel = vm::cancelEditing,
                        onSave = {
                            choosingPin = editing.isKids && !pinSet
                            vm.saveEditing()
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                } else if (pendingDelete != null) {
                    val target = pendingDelete!!
                    BackHandler(enabled = true) { pendingDelete = null }
                    DeleteConfirmPanel(
                        name = target.name,
                        onCancel = { pendingDelete = null },
                        onConfirm = {
                            vm.delete(target.id)
                            pendingDelete = null
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                } else {
                    PivotColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.profiles, key = { it.id }) { row ->
                            ProfileRowCard(
                                row = row,
                                focusRequester = activeFocus.takeIf { row.isActive },
                                onSelect = {
                                    vm.select(row.id)
                                    onPicked()
                                },
                                onEdit = { vm.startEditing(row.id) },
                                onDelete = if (row.isDefault) null else ({ pendingDelete = row }),
                            )
                        }
                        item(key = "__new__") {
                            AddProfileButton(onClick = { vm.startCreating(defaultNameFormat) })
                        }
                    }
                }
            }
        if (choosingPin) {
            NewPinPrompt(
                onChosen = { pin ->
                    vm.setParentalPin(pin)
                    choosingPin = false
                },
                onCancel = { choosingPin = false },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileRowCard(
    row: ProfileRow,
    focusRequester: FocusRequester?,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    // The select surface, Rename, and Delete are siblings in a Row — not nested inside
    // one clickable parent. On Android TV a clickable tv.material3 Surface absorbs D-pad
    // focus as a single unit, which previously made the inline Rename/Delete buttons
    // unreachable: pressing OK on the card always fired onSelect and navigated away.
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            onClick = onSelect,
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = IptvPalette.SurfaceLift,
                contentColor = IptvPalette.TextPrimary,
                focusedContainerColor = FocusStyle.Fill,
                focusedContentColor = IptvPalette.TextPrimary,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = Modifier
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.isFocused }
                .tvFocus(focused, shape),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(row.colorArgb)),
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(LocalContentColor provides avatarTextColor(Color(row.colorArgb))) {
                        ProfileAvatar(row.avatarEmoji, row.name, letterSize = MaterialTheme.typography.titleLarge.fontSize)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val tags = listOfNotNull(
                        stringResource(R.string.profiles_active).takeIf { row.isActive },
                        stringResource(R.string.profiles_kids_label).takeIf { row.isKids },
                    )
                    if (tags.isNotEmpty()) {
                        Text(
                            text = tags.joinToString("  ·  "),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (row.isActive) IptvPalette.Success else IptvPalette.TextSecondary,
                        )
                    }
                }
            }
        }
        AppIconButton(Icons.Filled.Edit, stringResource(R.string.profiles_rename), onEdit, size = 48.dp)
        if (onDelete != null) {
            AppIconButton(Icons.Filled.Delete, stringResource(R.string.profiles_delete), onDelete, size = 48.dp)
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AddProfileButton(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = IptvPalette.TextSecondary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape)
            .border(1.dp, IptvPalette.Outline, shape),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(IptvPalette.SurfaceLift),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.titleLarge.copy(
                        color = IptvPalette.TextSecondary,
                        fontWeight = FontWeight.Black,
                    ),
                )
            }
            Spacer(Modifier.width(16.dp))
            Text(
                text = stringResource(R.string.profiles_add),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun EditingPanel(
    editing: EditingState,
    onName: (String) -> Unit,
    onColor: (Int) -> Unit,
    onEmoji: (String?) -> Unit,
    onKids: (Boolean) -> Unit,
    onPickCategories: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Focus Save first (not the text field) for two reasons:
    // 1. The name is already pre-filled with a sensible default, so Save works
    //    immediately — one OK press and the profile is created / renamed.
    // 2. Focusing an OutlinedTextField on Android TV pops the IME over the panel,
    //    which both hides the Save button and confuses users who didn't intend
    //    to type anything.
    // Users who want to rename can D-pad up to reach the text field.
    val saveFocus = remember { FocusRequester() }
    // The wide rows are skipped by the default focus search, which prefers whatever sits
    // straight above or below the narrow buttons; so the way down and up is spelled out.
    val kidsFocus = remember { FocusRequester() }
    val categoriesFocus = remember { FocusRequester() }
    val hasColors = AvatarArt.drawable(editing.avatarEmoji) == null
    val downToKids = Modifier
        .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Down) kidsFocus.requestFocus() } }
        .focusGroup()
    val aboveButtons = if (editing.isKids) categoriesFocus else kidsFocus
    LaunchedEffect(editing.id ?: "__new__") {
        runCatching { saveFocus.requestFocus() }
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(IptvPalette.SurfaceLift.copy(alpha = 0.7f))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(
                if (editing.isNew) R.string.profiles_add else R.string.profiles_rename,
            ),
            style = MaterialTheme.typography.titleMedium.copy(
                color = IptvPalette.TextPrimary,
                fontWeight = FontWeight.SemiBold,
            ),
        )
        TvTextField(
            value = editing.name,
            onValueChange = onName,
            label = stringResource(R.string.profiles_name_label),
            capitalization = KeyboardCapitalization.Words,
            onDone = { runCatching { saveFocus.requestFocus() } },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.profiles_emoji_label),
            style = MaterialTheme.typography.labelMedium,
            color = IptvPalette.TextSecondary,
        )
        PivotRow(
            modifier = if (hasColors) Modifier else downToKids,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        ) {
            items(ProfileEmojiChoices, key = { it ?: "__none__" }) { emoji ->
                EmojiChip(
                    emoji = emoji,
                    selected = emoji == editing.avatarEmoji,
                    onClick = { onEmoji(emoji) },
                )
            }
        }
        // A figure covers the whole circle, so a colour would change nothing.
        if (hasColors) {
            Text(
                text = stringResource(R.string.profiles_color_label),
                style = MaterialTheme.typography.labelMedium,
                color = IptvPalette.TextSecondary,
            )
            PivotRow(modifier = downToKids, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(ProfileColorChoices, key = { it }) { argb ->
                    ColorSwatch(
                        argb = argb,
                        selected = argb == editing.colorArgb,
                        onClick = { onColor(argb) },
                    )
                }
            }
        }
        nl.vanvrouwerff.iptv.ui.settings.SwitchRow(
            title = stringResource(R.string.profiles_kids_label),
            body = stringResource(R.string.profiles_kids_body),
            checked = editing.isKids,
            onToggle = { onKids(!editing.isKids) },
            modifier = Modifier
                .focusRequester(kidsFocus)
                .focusProperties { down = if (editing.isKids) categoriesFocus else saveFocus },
        )
        if (editing.isKids) {
            AppButton(
                text = if (editing.allowedCategories.isEmpty()) stringResource(R.string.profiles_categories_all)
                else pluralStringResource(
                    R.plurals.profiles_categories_some, editing.allowedCategories.size, editing.allowedCategories.size,
                ),
                onClick = onPickCategories,
                modifier = Modifier
                    .focusRequester(categoriesFocus)
                    .focusProperties {
                        up = kidsFocus
                        down = saveFocus
                    },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton(
                text = stringResource(R.string.settings_save),
                onClick = onSave,
                tone = ButtonTone.Primary,
                enabled = editing.name.isNotBlank(),
                modifier = Modifier.focusRequester(saveFocus).focusProperties { up = aboveButtons },
            )
            AppButton(
                text = stringResource(R.string.profiles_delete_cancel),
                onClick = onCancel,
                modifier = Modifier.focusProperties { up = aboveButtons },
            )
        }
    }
}

/** Tick list of what a kids profile may see, per kind of content. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryPickPanel(
    categories: Map<ContentType, List<String>>,
    allowed: Set<String>,
    onToggle: (ContentType, String) -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var type by remember { mutableStateOf(ContentType.TV) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.profiles_categories_body),
            style = MaterialTheme.typography.bodyMedium,
            color = IptvPalette.TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ContentType.entries.forEach { option ->
                AppButton(
                    text = stringResource(
                        when (option) {
                            ContentType.TV -> R.string.tab_tv
                            ContentType.MOVIE -> R.string.tab_movies
                            ContentType.SERIES -> R.string.tab_series
                        },
                    ),
                    onClick = { type = option },
                    tone = if (option == type) ButtonTone.Primary else ButtonTone.Secondary,
                    modifier = if (option == ContentType.TV) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
            Spacer(Modifier.weight(1f))
            AppButton(
                text = stringResource(R.string.profiles_categories_clear),
                onClick = onClear,
                enabled = allowed.isNotEmpty(),
            )
            AppButton(text = stringResource(R.string.profiles_categories_done), onClick = onDone)
        }
        val listState = remember(type) { androidx.compose.foundation.lazy.LazyListState() }
        PivotColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(categories[type].orEmpty(), key = { it }) { category ->
                nl.vanvrouwerff.iptv.ui.settings.SwitchRow(
                    title = remember(category) { DisplayNames.category(category) },
                    body = null,
                    checked = ContentFilter.key(type, category) in allowed,
                    onToggle = { onToggle(type, category) },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ColorSwatch(argb: Int, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(argb),
            contentColor = Color.White,
            focusedContainerColor = Color(argb),
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        modifier = Modifier
            .size(40.dp)
            .then(
                if (selected)
                    Modifier.border(3.dp, IptvPalette.TextPrimary, RoundedCornerShape(999.dp))
                else Modifier,
            ),
    ) { Box(Modifier.fillMaxSize()) }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EmojiChip(emoji: String?, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val art = AvatarArt.drawable(emoji) != null
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceElevated,
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = Modifier
            .height(56.dp)
            .then(if (emoji != null) Modifier.width(56.dp) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, CircleShape, 1.12f)
            .then(if (selected && !focused) Modifier.border(3.dp, IptvPalette.Accent, CircleShape) else Modifier),
    ) {
        if (art) {
            ProfileAvatar(emoji, "", letterSize = MaterialTheme.typography.titleMedium.fontSize)
        } else {
            Box(
                modifier = Modifier.padding(horizontal = if (emoji == null) 16.dp else 0.dp).fillMaxHeight().align(Alignment.Center),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = emoji ?: stringResource(R.string.profiles_emoji_none),
                    style = if (emoji == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DeleteConfirmPanel(
    name: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.profiles_delete_title, name),
            style = MaterialTheme.typography.headlineSmall.copy(
                color = IptvPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = stringResource(R.string.profiles_delete_body),
            style = MaterialTheme.typography.bodyMedium,
            color = IptvPalette.TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton(
                text = stringResource(R.string.profiles_delete_cancel),
                onClick = onCancel,
                modifier = Modifier.focusRequester(cancelFocus),
            )
            AppButton(text = stringResource(R.string.profiles_delete), onClick = onConfirm, tone = ButtonTone.Danger)
        }
    }
}
