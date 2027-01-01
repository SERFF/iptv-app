package nl.vanvrouwerff.iptv.data.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import nl.vanvrouwerff.iptv.data.backup.BackupPreferences

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context, private val secrets: SecretBox = KeystoreBox()) {

    /** Every preference write re-emits the whole store; only pass on values that changed. */
    private fun <T> pref(read: (Preferences) -> T): Flow<T> =
        context.dataStore.data.map { read(it) }.distinctUntilChanged()

    val sourceState: Flow<SourceState> = pref(::storedSource)
        .map { it?.read(secrets) ?: SourceState.None }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    /** Null without a source, and also when its login can't be read (see [sourceState]). */
    val sourceConfig: Flow<SourceConfig?> = sourceState.map { (it as? SourceState.Ready)?.config }

    private fun storedSource(prefs: Preferences): StoredSource? = when (prefs[TYPE]) {
        TYPE_M3U -> StoredSource(isM3u = true, plain = prefs[M3U_URL], sealed = prefs[M3U_URL_SEALED])
        TYPE_XTREAM -> StoredSource(
            isM3u = false,
            host = prefs[XT_HOST]?.trim().orEmpty(),
            username = prefs[XT_USER].orEmpty(),
            plain = prefs[XT_PASS],
            sealed = prefs[XT_PASS_SEALED],
        )
        else -> null
    }

    /** Seals a login that an earlier version stored readable. It stays as it was if that fails. */
    suspend fun sealSecrets() {
        val before = context.dataStore.data.first()
        if (before[M3U_URL] == null && before[XT_PASS] == null) return
        withContext(Dispatchers.IO) {
            context.dataStore.edit { prefs ->
                prefs[M3U_URL]?.let { prefs.putSecret(M3U_URL, M3U_URL_SEALED, it) }
                prefs[XT_PASS]?.let { prefs.putSecret(XT_PASS, XT_PASS_SEALED, it) }
            }
        }
    }

    /** Without a working keystore the secret is kept readable: the app must go on working. */
    private fun MutablePreferences.putSecret(
        plainKey: Preferences.Key<String>,
        sealedKey: Preferences.Key<String>,
        secret: String,
    ) {
        val sealed = secrets.seal(secret)
        if (sealed != null) {
            this[sealedKey] = sealed
            remove(plainKey)
        } else {
            this[plainKey] = secret
            remove(sealedKey)
        }
    }

    /** True once no stored stream address holds a login any more. */
    val addressesHidden: Flow<Boolean> = pref { it[ADDRESSES_HIDDEN] ?: false }

    suspend fun markAddressesHidden() {
        context.dataStore.edit { prefs -> prefs[ADDRESSES_HIDDEN] = true }
    }

    val playlistEtag: Flow<String?> = pref { it[PLAYLIST_ETAG] }
    val playlistLastModified: Flow<String?> = pref { it[PLAYLIST_LAST_MODIFIED] }

    /**
     * Currently-active profile. Defaults to the built-in "default" profile seeded by
     * the database; anything the app reads before the user has picked a different profile
     * points at that one, so behaviour is identical to the pre-profile build.
     */
    val activeProfileId: Flow<String> =
        pref { it[ACTIVE_PROFILE_ID] ?: DEFAULT_PROFILE_ID }

    suspend fun setActiveProfile(id: String) {
        context.dataStore.edit { prefs -> prefs[ACTIVE_PROFILE_ID] = id }
    }

    /**
     * Per-profile last-watched channel id. Each profile gets its own key so switching
     * profiles instantly swaps the hero banner without a single read of the others'
     * history. Returns null for profiles that have never played anything.
     */
    fun lastWatchedChannelId(profileId: String): Flow<String?> =
        pref { it[lastWatchedKey(profileId)] }

    suspend fun setLastWatched(profileId: String, channelId: String) {
        context.dataStore.edit { prefs -> prefs[lastWatchedKey(profileId)] = channelId }
    }

    /**
     * Per-profile recent search queries, newest first, capped to RECENT_SEARCHES_MAX.
     * Stored as a single \n-separated string — DataStore Preferences has no list
     * primitive and Proto DataStore would be overkill for five strings per profile.
     */
    fun recentSearches(profileId: String): Flow<List<String>> =
        pref { prefs ->
            prefs[recentSearchesKey(profileId)]
                ?.split('\n')
                ?.filter { it.isNotBlank() }
                ?: emptyList()
        }

    suspend fun pushRecentSearch(profileId: String, query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        val key = recentSearchesKey(profileId)
        context.dataStore.edit { prefs ->
            val existing = prefs[key]
                ?.split('\n')
                ?.filter { it.isNotBlank() && !it.equals(q, ignoreCase = true) }
                ?: emptyList()
            prefs[key] = (listOf(q) + existing).take(RECENT_SEARCHES_MAX).joinToString("\n")
        }
    }

    suspend fun clearRecentSearches(profileId: String) {
        context.dataStore.edit { prefs -> prefs.remove(recentSearchesKey(profileId)) }
    }

    /** Live channels this profile really watched, latest first. */
    fun recentChannelIds(profileId: String): Flow<List<String>> =
        pref { prefs -> prefs[recentChannelsKey(profileId)]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList() }

    suspend fun pushRecentChannel(profileId: String, channelId: String) {
        val key = recentChannelsKey(profileId)
        context.dataStore.edit { prefs ->
            val others = prefs[key]?.split('\n')?.filter { it.isNotBlank() && it != channelId } ?: emptyList()
            prefs[key] = (listOf(channelId) + others).take(RECENT_CHANNELS_MAX).joinToString("\n")
        }
    }

    /** The settings that belong in a backup: nothing about the source, the PIN or this device's state. */
    suspend fun exportPreferences(): BackupPreferences {
        val stored = context.dataStore.data.first().asMap().mapKeys { it.key.name }.filterKeys(::isBackedUp)
        return BackupPreferences(
            strings = stored.filterValues { it is String }.mapValues { it.value as String },
            numbers = stored.filterValues { it is Int }.mapValues { it.value as Int },
            switches = stored.filterValues { it is Boolean }.mapValues { it.value as Boolean },
        )
    }

    /** Puts back [saved]; a file can only touch what [exportPreferences] would have written. */
    suspend fun importPreferences(saved: BackupPreferences, activeProfile: String) {
        context.dataStore.edit { prefs ->
            prefs.asMap().keys.filter { isBackedUp(it.name) }.forEach { prefs.remove(it) }
            saved.strings.forEach { (name, value) -> if (name in BACKED_UP_STRINGS || hasBackedUpPrefix(name)) prefs[stringPreferencesKey(name)] = value }
            saved.numbers.forEach { (name, value) -> if (name in BACKED_UP_NUMBERS) prefs[intPreferencesKey(name)] = value }
            saved.switches.forEach { (name, value) -> if (name in BACKED_UP_SWITCHES) prefs[booleanPreferencesKey(name)] = value }
            prefs[ACTIVE_PROFILE_ID] = activeProfile
            // The country filter may be another one now, so the whole list has to be fetched again.
            prefs.remove(PLAYLIST_ETAG); prefs.remove(PLAYLIST_LAST_MODIFIED)
        }
    }

    private fun isBackedUp(name: String) =
        name in BACKED_UP_STRINGS || name in BACKED_UP_NUMBERS || name in BACKED_UP_SWITCHES || hasBackedUpPrefix(name)

    private fun hasBackedUpPrefix(name: String) = BACKED_UP_PREFIXES.any(name::startsWith)

    /** Drop every per-profile key when a profile is deleted — no orphan prefs. */
    suspend fun wipeProfilePrefs(profileId: String) {
        context.dataStore.edit { prefs ->
            prefs.remove(lastWatchedKey(profileId))
            prefs.remove(recentSearchesKey(profileId))
            prefs.remove(recentChannelsKey(profileId))
        }
    }

    private fun lastWatchedKey(profileId: String) =
        stringPreferencesKey("last_watched_id::$profileId")

    private fun recentChannelsKey(profileId: String) =
        stringPreferencesKey("recent_channels::$profileId")

    private fun recentSearchesKey(profileId: String) =
        stringPreferencesKey("recent_searches::$profileId")

    /** See [nl.vanvrouwerff.iptv.player.SoundRefusal]. */
    val soundRefusal: Flow<String?> = pref { it[SOUND_REFUSAL] }

    suspend fun setSoundRefusal(value: String) {
        context.dataStore.edit { prefs -> prefs[SOUND_REFUSAL] = value }
    }

    /** Epoch millis of the last successful catalogue refresh. 0 = never. */
    val lastRefreshSuccessAt: Flow<Long> = pref { it[LAST_REFRESH_AT] ?: 0L }

    suspend fun markRefreshSuccess(nowMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs -> prefs[LAST_REFRESH_AT] = nowMs }
    }

    val lastEpgRefreshAt: Flow<Long> = pref { it[LAST_EPG_REFRESH_AT] ?: 0L }

    suspend fun markEpgRefresh(nowMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs -> prefs[LAST_EPG_REFRESH_AT] = nowMs }
    }

    /** Chosen order within categories, per kind of content. */
    fun categorySort(type: String): Flow<String?> = pref { it[categorySortKey(type)] }

    suspend fun setCategorySort(type: String, value: String) {
        context.dataStore.edit { prefs -> prefs[categorySortKey(type)] = value }
    }

    private fun categorySortKey(type: String) = stringPreferencesKey("category_sort::$type")

    /** Fingerprint of the source the stored catalogue came from; null before the first refresh. */
    val catalogueSource: Flow<String?> = pref { it[CATALOGUE_SOURCE] }

    suspend fun setCatalogueSource(fingerprint: String) {
        context.dataStore.edit { prefs -> prefs[CATALOGUE_SOURCE] = fingerprint }
    }

    /** Version of the catalogue format stored in Room; below the app's version forces a full reload. */
    val catalogueVersion: Flow<Int> = pref { it[CATALOGUE_VERSION] ?: 0 }

    suspend fun setCatalogueVersion(version: Int) {
        context.dataStore.edit { prefs -> prefs[CATALOGUE_VERSION] = version }
    }

    /**
     * Epoch millis of the last time the user picked a profile (cold start picker or the
     * "Wisselen van profiel" shortcut). Used to gate the cold-start profile picker —
     * within [PROFILE_SESSION_WINDOW_MS] of the last pick the picker is skipped and the
     * app boots straight into Channels.
     */
    val lastProfileSessionAt: Flow<Long> =
        pref { it[LAST_PROFILE_SESSION_AT] ?: 0L }

    suspend fun setLastProfileSessionAt(nowMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs -> prefs[LAST_PROFILE_SESSION_AT] = nowMs }
    }

    /**
     * Automatic nightly refresh. Disabled by default so we don't silently burn the user's
     * bandwidth if they never open Instellingen. Hour is 0..23 in local time; minutes are
     * always :00 — a single knob is enough and avoids a fiddly minute-picker on the remote.
     */
    val autoRefreshEnabled: Flow<Boolean> =
        pref { it[AUTO_REFRESH_ENABLED] ?: false }

    val autoRefreshHour: Flow<Int> =
        pref { (it[AUTO_REFRESH_HOUR] ?: DEFAULT_AUTO_REFRESH_HOUR).coerceIn(0, 23) }

    /** Hero trailers start by themselves after a short idle; users on slow boxes can opt out. */
    val trailersAutoplay: Flow<Boolean> =
        pref { it[TRAILERS_AUTOPLAY] ?: true }

    suspend fun setTrailersAutoplay(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[TRAILERS_AUTOPLAY] = enabled }
    }

    /** Open the app on the channel watched last, like a television does. */
    val startOnLastChannel: Flow<Boolean> =
        pref { it[START_ON_LAST_CHANNEL] ?: false }

    suspend fun setStartOnLastChannel(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[START_ON_LAST_CHANNEL] = enabled }
    }

    /** True when a parental PIN protects Instellingen and the other profiles. */
    val parentalPinSet: Flow<Boolean> = pref { it[PIN_HASH] != null || !it[PARENTAL_PIN].isNullOrEmpty() }

    /** Stores a salted hash of [pin]; blank removes the PIN. */
    suspend fun setParentalPin(pin: String) {
        val hash = if (pin.isBlank()) null else withContext(Dispatchers.Default) { PinLock.hash(pin) }
        context.dataStore.edit { prefs ->
            prefs.remove(PARENTAL_PIN)
            prefs.remove(PIN_FAILURES)
            prefs.remove(PIN_LOCKED_UNTIL)
            if (hash == null) prefs.remove(PIN_HASH) else prefs[PIN_HASH] = hash
        }
    }

    /** Checks [pin], counting wrong attempts across restarts so a child can't keep guessing. */
    suspend fun verifyPin(pin: String, now: Long = System.currentTimeMillis()): PinResult {
        val prefs = context.dataStore.data.first()
        val lockedFor = (prefs[PIN_LOCKED_UNTIL] ?: 0L) - now
        if (lockedFor > 0L) return PinResult.Locked(lockedFor)
        // Builds before this one stored the PIN itself; replace it by a hash on first use.
        val legacy = prefs[PARENTAL_PIN]?.takeIf { it.isNotEmpty() }
        val correct = withContext(Dispatchers.Default) {
            if (legacy != null) legacy == pin else prefs[PIN_HASH]?.let { PinLock.matches(pin, it) } ?: true
        }
        if (correct) {
            if (legacy != null) setParentalPin(pin)
            else context.dataStore.edit { it.remove(PIN_FAILURES); it.remove(PIN_LOCKED_UNTIL) }
            return PinResult.Correct
        }
        val failures = (prefs[PIN_FAILURES] ?: 0) + 1
        val lockMs = PinLock.lockMs(failures)
        context.dataStore.edit {
            it[PIN_FAILURES] = failures
            if (lockMs > 0L) it[PIN_LOCKED_UNTIL] = now + lockMs
        }
        return if (lockMs > 0L) PinResult.Locked(lockMs)
        else PinResult.Wrong(attemptsLeft = PinLock.FREE_ATTEMPTS - failures)
    }

    /** Tunneled playback: the video hardware keeps audio and video in sync. */
    val hardwareAvSync: Flow<Boolean> =
        pref { it[HARDWARE_AV_SYNC] ?: true }

    suspend fun setHardwareAvSync(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[HARDWARE_AV_SYNC] = enabled }
    }

    /** Switch the display refresh rate to the stream's frame rate while playing. */
    val frameRateMatching: Flow<Boolean> =
        pref { it[FRAME_RATE_MATCHING] ?: true }

    suspend fun setFrameRateMatching(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[FRAME_RATE_MATCHING] = enabled }
    }

    /** Player defaults. Aspect: "FIT" | "FILL" | "ZOOM". Languages: ISO 639-1, "" = no preference. */
    val playerAspect: Flow<String> = pref { it[PLAYER_ASPECT] ?: "FIT" }
    val preferredAudioLanguage: Flow<String> = pref { it[AUDIO_LANGUAGE] ?: "" }
    /** "" = no preference, "off" = subtitles off by default, else an ISO 639-1 code. */
    val preferredSubtitleLanguage: Flow<String> = pref { it[SUBTITLE_LANGUAGE] ?: "" }

    suspend fun setPlayerAspect(value: String) {
        context.dataStore.edit { prefs -> prefs[PLAYER_ASPECT] = value }
    }

    suspend fun setPreferredAudioLanguage(value: String) {
        context.dataStore.edit { prefs -> prefs[AUDIO_LANGUAGE] = value }
    }

    suspend fun setPreferredSubtitleLanguage(value: String) {
        context.dataStore.edit { prefs -> prefs[SUBTITLE_LANGUAGE] = value }
    }

    suspend fun setAutoRefreshEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[AUTO_REFRESH_ENABLED] = enabled }
    }

    suspend fun setAutoRefreshHour(hour: Int) {
        context.dataStore.edit { prefs -> prefs[AUTO_REFRESH_HOUR] = hour.coerceIn(0, 23) }
    }

    /**
     * Comma-separated country/language codes matched against Xtream category prefixes
     * ("┃NL┃ …", "|UK| …"). Blank = keep the whole catalogue.
     */
    val categoryFilter: Flow<String> =
        pref { it[CATEGORY_FILTER] ?: DEFAULT_CATEGORY_FILTER }

    /** Language codes in order of preference, for titles that exist in several languages. */
    suspend fun preferredLanguages(): List<String> =
        (listOf("NL") + categoryFilter.first().uppercase().split(',', ';', ' ')).filter { it.isNotBlank() }.distinct()

    suspend fun setCategoryFilter(raw: String) {
        context.dataStore.edit { prefs ->
            prefs[CATEGORY_FILTER] = raw.trim()
            prefs.remove(PLAYLIST_ETAG); prefs.remove(PLAYLIST_LAST_MODIFIED)
        }
    }

    suspend fun saveM3u(url: String) = withContext<Unit>(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            prefs[TYPE] = TYPE_M3U
            prefs.putSecret(M3U_URL, M3U_URL_SEALED, url.trim())
            prefs.remove(XT_HOST); prefs.remove(XT_USER); prefs.remove(XT_PASS); prefs.remove(XT_PASS_SEALED)
            prefs.remove(PLAYLIST_ETAG); prefs.remove(PLAYLIST_LAST_MODIFIED)
        }
    }

    suspend fun saveXtream(host: String, username: String, password: String) = withContext<Unit>(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            prefs[TYPE] = TYPE_XTREAM
            prefs[XT_HOST] = host.trim().trimEnd('/')
            prefs[XT_USER] = username.trim()
            prefs.putSecret(XT_PASS, XT_PASS_SEALED, password)
            prefs.remove(M3U_URL); prefs.remove(M3U_URL_SEALED)
            prefs.remove(PLAYLIST_ETAG); prefs.remove(PLAYLIST_LAST_MODIFIED)
        }
    }

    suspend fun savePlaylistValidators(etag: String?, lastModified: String?) {
        context.dataStore.edit { prefs ->
            if (etag != null) prefs[PLAYLIST_ETAG] = etag else prefs.remove(PLAYLIST_ETAG)
            if (lastModified != null) prefs[PLAYLIST_LAST_MODIFIED] = lastModified
            else prefs.remove(PLAYLIST_LAST_MODIFIED)
        }
    }

    private companion object {
        val TYPE = stringPreferencesKey("source_type")
        val M3U_URL = stringPreferencesKey("m3u_url")
        val XT_HOST = stringPreferencesKey("xt_host")
        val XT_USER = stringPreferencesKey("xt_user")
        val XT_PASS = stringPreferencesKey("xt_pass")
        val XT_PASS_SEALED = stringPreferencesKey("xt_pass_sealed")
        val M3U_URL_SEALED = stringPreferencesKey("m3u_url_sealed")
        val ADDRESSES_HIDDEN = booleanPreferencesKey("addresses_hidden")
        val PLAYLIST_ETAG = stringPreferencesKey("playlist_etag")
        val PLAYLIST_LAST_MODIFIED = stringPreferencesKey("playlist_last_modified")
        val LAST_REFRESH_AT = longPreferencesKey("last_refresh_at")
        val LAST_EPG_REFRESH_AT = longPreferencesKey("last_epg_refresh_at")
        val CATALOGUE_VERSION = intPreferencesKey("catalogue_version")
        val LAST_PROFILE_SESSION_AT = longPreferencesKey("last_profile_session_at")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val AUTO_REFRESH_ENABLED = booleanPreferencesKey("auto_refresh_enabled")
        val START_ON_LAST_CHANNEL = booleanPreferencesKey("start_on_last_channel")
        val TRAILERS_AUTOPLAY = booleanPreferencesKey("trailers_autoplay")
        val SOUND_REFUSAL = stringPreferencesKey("sound_refusal")
        val HARDWARE_AV_SYNC = booleanPreferencesKey("hardware_av_sync")
        val PARENTAL_PIN = stringPreferencesKey("parental_pin")
        val PIN_HASH = stringPreferencesKey("parental_pin_hash")
        val PIN_FAILURES = intPreferencesKey("parental_pin_failures")
        val PIN_LOCKED_UNTIL = longPreferencesKey("parental_pin_locked_until")
        val CATALOGUE_SOURCE = stringPreferencesKey("catalogue_source")
        val FRAME_RATE_MATCHING = booleanPreferencesKey("frame_rate_matching")
        val PLAYER_ASPECT = stringPreferencesKey("player_aspect")
        val AUDIO_LANGUAGE = stringPreferencesKey("audio_language")
        val SUBTITLE_LANGUAGE = stringPreferencesKey("subtitle_language")
        val AUTO_REFRESH_HOUR = intPreferencesKey("auto_refresh_hour")
        val CATEGORY_FILTER = stringPreferencesKey("category_filter")
        // A name with the wrong kind of value would crash every reader, hence one list per kind.
        val BACKED_UP_STRINGS = setOf(PLAYER_ASPECT, AUDIO_LANGUAGE, SUBTITLE_LANGUAGE, CATEGORY_FILTER).map { it.name }.toSet()
        val BACKED_UP_NUMBERS = setOf(AUTO_REFRESH_HOUR.name)
        val BACKED_UP_SWITCHES =
            setOf(AUTO_REFRESH_ENABLED, START_ON_LAST_CHANNEL, TRAILERS_AUTOPLAY, HARDWARE_AV_SYNC, FRAME_RATE_MATCHING).map { it.name }.toSet()
        val BACKED_UP_PREFIXES = listOf("last_watched_id::", "recent_channels::", "recent_searches::", "category_sort::")
        const val TYPE_M3U = "m3u"
        const val TYPE_XTREAM = "xtream"
        const val RECENT_SEARCHES_MAX = 6
        const val RECENT_CHANNELS_MAX = 12
        const val DEFAULT_PROFILE_ID = "default"
        const val DEFAULT_AUTO_REFRESH_HOUR = 3
        const val DEFAULT_CATEGORY_FILTER = "NL, UK, US, USA, EN"
    }
}
