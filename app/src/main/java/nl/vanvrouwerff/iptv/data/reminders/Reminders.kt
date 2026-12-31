package nl.vanvrouwerff.iptv.data.reminders

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nl.vanvrouwerff.iptv.data.Channel
import nl.vanvrouwerff.iptv.data.ContentFilter
import nl.vanvrouwerff.iptv.data.ContentType
import nl.vanvrouwerff.iptv.data.Viewer
import nl.vanvrouwerff.iptv.data.db.ChannelDao
import nl.vanvrouwerff.iptv.data.db.ChannelEntity
import nl.vanvrouwerff.iptv.data.db.ReminderEntity

/**
 * Programme reminders of the active profile: stored in Room, checked while the app runs, and
 * surfaced as a prompt [LEAD_MS] before the programme starts.
 */
class Reminders(
    private val dao: ChannelDao,
    private val scope: CoroutineScope,
    private val viewer: StateFlow<Viewer?>,
) {

    private val _due = MutableStateFlow<ReminderEntity?>(null)
    /** The reminder to show now, or null. Cleared by [dismiss]. */
    val due: StateFlow<ReminderEntity?> = _due.asStateFlow()

    private val checking = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    val all: Flow<List<ReminderEntity>> = viewer.flatMapLatest { v ->
        if (v == null) flowOf(emptyList()) else dao.observeReminders(v.profileId)
    }

    fun start() {
        scope.launch {
            viewer.collectLatest {
                // A prompt that is still up belongs to the previous profile.
                checking.withLock { _due.value = null }
                while (true) {
                    runCatching { check(System.currentTimeMillis()) }
                    delay(CHECK_INTERVAL_MS)
                }
            }
        }
    }

    private suspend fun check(now: Long) = checking.withLock {
        dao.deleteRemindersBefore(now - STALE_AFTER_MS)
        val current = viewer.value ?: return@withLock
        if (_due.value != null) return@withLock
        val waiting = dao.dueReminders(current.profileId, dueBy = now + LEAD_MS, notBefore = now - STALE_AFTER_MS)
        val next = firstAllowed(waiting, current.filter, dao::getChannelById)
        if (viewer.value == current) _due.value = next
    }

    /** Sets a reminder, or removes it when one already exists. Returns true when it is now set. */
    suspend fun toggle(channel: Channel, title: String, startMs: Long, stopMs: Long, existing: Boolean): Boolean {
        val profileId = viewer.filterNotNull().first().profileId
        return if (existing) {
            dao.deleteReminder(profileId, channel.id, startMs)
            false
        } else {
            dao.insertReminder(ReminderEntity(profileId, channel.id, startMs, stopMs, title, channel.name))
            true
        }
    }

    fun dismiss(reminder: ReminderEntity) {
        _due.compareAndSet(reminder, null)
        scope.launch {
            dao.deleteReminder(reminder.profileId, reminder.channelId, reminder.startMs)
            check(System.currentTimeMillis())
        }
    }

    companion object {
        const val LEAD_MS = 60_000L
        private const val CHECK_INTERVAL_MS = 15_000L
        private const val STALE_AFTER_MS = 10L * 60_000L

        /**
         * The first reminder this viewer may see. In a kids profile one for a hidden channel, or for
         * a channel we can't look up, is passed over, so it doesn't hold up the ones after it.
         */
        internal suspend fun firstAllowed(
            waiting: List<ReminderEntity>,
            filter: ContentFilter,
            channelOf: suspend (String) -> ChannelEntity?,
        ): ReminderEntity? {
            if (!filter.isKids) return waiting.firstOrNull()
            for (reminder in waiting) {
                val channel = channelOf(reminder.channelId) ?: continue
                if (filter.allows(ContentType.TV, channel.groupTitle)) return reminder
            }
            return null
        }
    }
}
