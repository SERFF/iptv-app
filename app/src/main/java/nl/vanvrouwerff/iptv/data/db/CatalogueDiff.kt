package nl.vanvrouwerff.iptv.data.db

/**
 * What a refresh really changes. A catalogue of tens of thousands of rows is nearly the same
 * every day; writing only the differences saves the box minutes of disk work, and screens that
 * watch the table aren't told to reload for nothing.
 */
class CatalogueDiff(
    /** New or changed rows. */
    val write: List<ChannelEntity>,
    /** Ids that are gone. */
    val remove: List<String>,
) {
    val isEmpty: Boolean get() = write.isEmpty() && remove.isEmpty()

    /**
     * Takes the stored rows one by one, so the old catalogue never has to be in memory as a whole.
     *
     * @param keepTypes types this refresh has nothing usable for; their rows stay as they are.
     * @param newSource a different catalogue rather than an update, so nothing counts as new.
     */
    class Builder(
        incoming: List<ChannelEntity>,
        private val keepTypes: Collection<String> = emptyList(),
        private val newSource: Boolean = false,
    ) {
        // Of a double id the last one counts, as it does when Room writes them one after another.
        private val byId = LinkedHashMap<String, ChannelEntity>(incoming.size * 2).apply {
            incoming.forEach { remove(it.id); put(it.id, it) }
        }
        private val previous = HashMap<String, Stored>(byId.size * 2)
        private val remove = ArrayList<String>()
        private val knownTypes = HashSet<String>()

        fun stored(row: ChannelEntity) {
            knownTypes += row.type
            if (row.type in keepTypes) return
            val next = byId[row.id]
            if (next == null) remove += row.id
            else previous[row.id] = Stored(row.sortIndex, row.addedAt, sameContent(row, next))
        }

        fun build(now: Long): CatalogueDiff {
            val order = placeInOrder(byId.keys.map { previous[it]?.sortIndex })
            val write = ArrayList<ChannelEntity>()
            byId.values.forEachIndexed { i, next ->
                val old = previous[next.id]
                val addedAt = when {
                    // On the very first import nothing is "new" either, or the rail with new
                    // titles would list an arbitrary slice of the catalogue.
                    newSource || next.type !in knownTypes -> 0L
                    old != null -> old.addedAt
                    else -> now
                }
                if (old == null || !old.sameContent || old.sortIndex != order[i] || old.addedAt != addedAt) {
                    write += next.copy(sortIndex = order[i], addedAt = addedAt)
                }
            }
            return CatalogueDiff(write, remove)
        }
    }

    private class Stored(val sortIndex: Int, val addedAt: Long, val sameContent: Boolean)

    companion object {
        /** Room between two neighbours, so a new title can go in between without moving the rest. */
        internal const val STEP = 1_024

        private fun sameContent(a: ChannelEntity, b: ChannelEntity): Boolean =
            a.copy(sortIndex = 0, addedAt = 0L) == b.copy(sortIndex = 0, addedAt = 0L)

        /**
         * Ascending positions for a list of which some already have one ([current], null = new).
         * As many as possible keep theirs; the others go in between. Without enough room
         * everything is numbered anew.
         */
        internal fun placeInOrder(current: List<Int?>): IntArray {
            val result = IntArray(current.size)
            val keep = longestAscending(current)
            var i = 0
            var before: Long = -1L
            while (i < current.size) {
                if (keep[i]) {
                    result[i] = current[i]!!
                    before = result[i].toLong()
                    i++
                    continue
                }
                var end = i
                while (end < current.size && !keep[end]) end++
                val count = end - i
                val after = if (end < current.size) current[end]!!.toLong() else before + (count + 1L) * STEP
                if (after - before <= count || after > Int.MAX_VALUE) return IntArray(current.size) { renumbered(it, current.size) }
                for (k in 0 until count) result[i + k] = (before + (after - before) * (k + 1) / (count + 1)).toInt()
                before = result[end - 1].toLong()
                i = end
            }
            return result
        }

        private fun renumbered(index: Int, size: Int): Int {
            val step = minOf(STEP.toLong(), Int.MAX_VALUE.toLong() / (size + 1L)).coerceAtLeast(1L)
            return ((index + 1L) * step).toInt()
        }

        /** Marks the longest strictly ascending run of positions (not necessarily neighbours). */
        private fun longestAscending(values: List<Int?>): BooleanArray {
            val tails = ArrayList<Int>()
            val link = IntArray(values.size) { -1 }
            values.forEachIndexed { i, v ->
                if (v == null) return@forEachIndexed
                var lo = 0
                var hi = tails.size
                while (lo < hi) {
                    val mid = (lo + hi) ushr 1
                    if (values[tails[mid]]!! < v) lo = mid + 1 else hi = mid
                }
                link[i] = if (lo > 0) tails[lo - 1] else -1
                if (lo == tails.size) tails += i else tails[lo] = i
            }
            val keep = BooleanArray(values.size)
            var at = tails.lastOrNull() ?: -1
            while (at >= 0) {
                keep[at] = true
                at = link[at]
            }
            return keep
        }
    }
}
