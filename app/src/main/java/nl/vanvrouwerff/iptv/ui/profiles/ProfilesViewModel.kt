package nl.vanvrouwerff.iptv.ui.profiles

import nl.vanvrouwerff.iptv.ui.components.AvatarArt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.data.AdultContent
import nl.vanvrouwerff.iptv.data.ContentFilter
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.db.IptvDatabase
import nl.vanvrouwerff.iptv.data.db.ProfileEntity

/** Palette presented in the "new profile" form. Kept short — fewer choices, less paralysis. */
val ProfileColorChoices: List<Int> = listOf(
    0xFFE53935.toInt(), // red
    0xFFFB8C00.toInt(), // orange
    0xFFFDD835.toInt(), // yellow
    0xFF43A047.toInt(), // green
    0xFF1E88E5.toInt(), // blue
    0xFF8E24AA.toInt(), // purple
    0xFF6D4C41.toInt(), // brown
    0xFF546E7A.toInt(), // slate
)

/** Avatar choices; null keeps the colour + initial tile. */
val ProfileEmojiChoices: List<String?> = AvatarArt.choices + listOf(
    null, "😀", "😎", "🦊", "🐼", "🦁", "🐸", "🦄", "⚽", "🎮", "🎬", "🌟",
)

data class ProfileRow(
    val id: String,
    val name: String,
    val colorArgb: Int,
    val avatarEmoji: String?,
    val isKids: Boolean,
    val allowedCategories: Set<String>,
    val isActive: Boolean,
    val isDefault: Boolean,
)

data class ProfilesUiState(
    val loading: Boolean = true,
    val profiles: List<ProfileRow> = emptyList(),
    val editing: EditingState? = null,
)

data class EditingState(
    /** null = creating a new profile; non-null = editing an existing profile. */
    val id: String?,
    val name: String,
    val colorArgb: Int,
    val avatarEmoji: String? = null,
    val isKids: Boolean = false,
    /** See [ContentFilter]; empty = no choice made. */
    val allowedCategories: Set<String> = emptySet(),
) {
    val isNew: Boolean get() = id == null
}

class ProfilesViewModel : ViewModel() {

    private val app = IptvApp.get()
    private val profileDao = app.database.profileDao()
    private val settings = app.settings

    private val _state = MutableStateFlow(ProfilesUiState())
    val state: StateFlow<ProfilesUiState> = _state.asStateFlow()

    private val activeIdFlow: StateFlow<String> = settings.activeProfileId.stateIn(
        viewModelScope, SharingStarted.Eagerly, IptvDatabase.DEFAULT_PROFILE_ID,
    )

    init {
        viewModelScope.launch {
            combine(
                profileDao.observeProfiles(),
                activeIdFlow,
            ) { profiles, activeId ->
                profiles.map { p ->
                    ProfileRow(
                        id = p.id,
                        name = p.name,
                        colorArgb = p.colorArgb,
                        avatarEmoji = p.avatarEmoji,
                        isKids = p.isKids,
                        allowedCategories = ContentFilter.parse(p.allowedCategories),
                        isActive = p.id == activeId,
                        isDefault = p.id == IptvDatabase.DEFAULT_PROFILE_ID,
                    )
                }
            }.collect { rows ->
                _state.update { it.copy(loading = false, profiles = rows) }
            }
        }
    }

    fun setParentalPin(pin: String) {
        viewModelScope.launch { settings.setParentalPin(pin) }
    }

    fun select(id: String) {
        viewModelScope.launch { settings.setActiveProfile(id) }
    }

    fun startCreating(defaultName: String) {
        // Pre-fill a sensible name so Save produces a profile even if the user doesn't
        // touch the text field — previously a blank name silently aborted the save and
        // the "added profile" never materialised.
        val used = _state.value.profiles.map { it.name.trim() }.toSet()
        val name = generateSequence(1) { it + 1 }
            .map { defaultName.format(it) }
            .first { it !in used }
        val usedColors = _state.value.profiles.map { it.colorArgb }.toSet()
        val color = ProfileColorChoices.firstOrNull { it !in usedColors }
            ?: ProfileColorChoices.first()
        _state.update {
            it.copy(
                editing = EditingState(
                    id = null,
                    name = name,
                    colorArgb = color,
                    avatarEmoji = AvatarArt.firstUnused(_state.value.profiles.map { row -> row.avatarEmoji }),
                ),
            )
        }
    }

    fun startEditing(id: String) {
        val row = _state.value.profiles.firstOrNull { it.id == id } ?: return
        _state.update {
            it.copy(
                editing = EditingState(
                    id = row.id,
                    name = row.name,
                    colorArgb = row.colorArgb,
                    avatarEmoji = row.avatarEmoji,
                    isKids = row.isKids,
                    allowedCategories = row.allowedCategories,
                ),
            )
        }
    }

    fun cancelEditing() {
        _state.update { it.copy(editing = null) }
    }

    fun updateDraftName(name: String) {
        _state.update { it.copy(editing = it.editing?.copy(name = name)) }
    }

    fun updateDraftColor(argb: Int) {
        _state.update { it.copy(editing = it.editing?.copy(colorArgb = argb)) }
    }

    fun updateDraftEmoji(emoji: String?) {
        _state.update { it.copy(editing = it.editing?.copy(avatarEmoji = emoji)) }
    }

    fun updateDraftKids(kids: Boolean) {
        _state.update { it.copy(editing = it.editing?.copy(isKids = kids)) }
    }

    /** Categories to choose from per type. Adult ones are not offered: a kids profile never shows them. */
    val categories: StateFlow<Map<ContentType, List<String>>> = combine(
        ContentType.entries.map { type ->
            app.database.channelDao().observeGroupTitlesByType(type.name).map { titles ->
                type to titles.filterNotNull().filterNot(AdultContent::isAdultCategory)
            }
        },
    ) { it.toMap() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun toggleDraftCategory(type: ContentType, category: String) {
        val key = ContentFilter.key(type, category)
        _state.update { s ->
            val draft = s.editing ?: return@update s
            val allowed = if (key in draft.allowedCategories) draft.allowedCategories - key else draft.allowedCategories + key
            s.copy(editing = draft.copy(allowedCategories = allowed))
        }
    }

    fun clearDraftCategories() {
        _state.update { it.copy(editing = it.editing?.copy(allowedCategories = emptySet())) }
    }

    fun saveEditing() {
        val draft = _state.value.editing ?: return
        val name = draft.name.trim()
        if (name.isBlank()) return
        viewModelScope.launch {
            if (draft.isNew) {
                // Generate a stable id from the current time; two profiles created in the
                // same millisecond get a suffix so the PK stays unique.
                val base = "p-${System.currentTimeMillis()}"
                val existing = profileDao.allProfiles()
                val existingIds = existing.map { it.id }.toSet()
                val id = generateSequence(0) { it + 1 }
                    .map { if (it == 0) base else "$base-$it" }
                    .first { it !in existingIds }
                val sortIndex = (existing.maxOfOrNull { it.sortIndex } ?: 0) + 1
                profileDao.upsert(
                    ProfileEntity(
                        id = id,
                        name = name,
                        colorArgb = draft.colorArgb,
                        sortIndex = sortIndex,
                        createdAt = System.currentTimeMillis(),
                        avatarEmoji = draft.avatarEmoji,
                        isKids = draft.isKids,
                        allowedCategories = ContentFilter.format(draft.allowedCategories),
                    ),
                )
            } else {
                // Use upsert (REPLACE) instead of the targeted UPDATE rename() to keep the
                // edit path identical to the create path — Room's REPLACE strategy regenerates
                // the row, which sidesteps any mismatch we might otherwise see between
                // observeProfiles' cached snapshot and the actual row. Preserve sortIndex and
                // createdAt from the stored row so the list ordering stays stable.
                val stored = profileDao.getProfile(draft.id!!) ?: return@launch
                profileDao.upsert(
                    stored.copy(
                        name = name,
                        colorArgb = draft.colorArgb,
                        avatarEmoji = draft.avatarEmoji,
                        isKids = draft.isKids,
                        allowedCategories = ContentFilter.format(draft.allowedCategories),
                    ),
                )
            }
            _state.update { it.copy(editing = null) }
        }
    }

    /**
     * Delete a profile, its favorites/progress/episodes, and its per-profile prefs.
     * Refuses to delete the built-in default profile — the app requires at least one
     * profile to be present, and forbidding deletion of the default makes that invariant
     * trivial to enforce.
     */
    fun delete(id: String) {
        if (id == IptvDatabase.DEFAULT_PROFILE_ID) return
        viewModelScope.launch {
            // If the profile being deleted is currently active, swap the active id to the
            // default first so nothing reads from a now-gone profile during cascade.
            if (activeIdFlow.value == id) {
                settings.setActiveProfile(IptvDatabase.DEFAULT_PROFILE_ID)
            }
            profileDao.deleteCascade(id)
            settings.wipeProfilePrefs(id)
        }
    }
}
