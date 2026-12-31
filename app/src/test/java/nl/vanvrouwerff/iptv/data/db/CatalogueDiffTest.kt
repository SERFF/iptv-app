package nl.vanvrouwerff.iptv.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CatalogueDiffTest {

    private fun row(id: String, sort: Int = 0, name: String = id, type: String = "MOVIE", addedAt: Long = 0L) =
        ChannelEntity(id, name, null, "Actie", "url/$id", null, sort, type, addedAt)

    private fun diff(
        stored: List<ChannelEntity>,
        incoming: List<ChannelEntity>,
        keep: List<String> = emptyList(),
        newSource: Boolean = false,
    ) = CatalogueDiff.Builder(incoming, keep, newSource).apply { stored.forEach(::stored) }.build(now = 99L)

    /** What the table holds after writing the difference, in the order the app reads it. */
    private fun apply(stored: List<ChannelEntity>, diff: CatalogueDiff): List<ChannelEntity> {
        val table = stored.associateBy { it.id }.toMutableMap()
        diff.remove.forEach(table::remove)
        diff.write.forEach { table[it.id] = it }
        return table.values.sortedBy { it.sortIndex }
    }

    private fun numbered(vararg ids: String) = ids.mapIndexed { i, id -> row(id, i) }

    @Test
    fun `the same catalogue writes nothing the second time`() {
        val first = apply(emptyList(), diff(emptyList(), numbered("a", "b", "c")))
        assertTrue(diff(first, numbered("a", "b", "c")).isEmpty)
    }

    @Test
    fun `a title in front only writes that title`() {
        val stored = apply(emptyList(), diff(emptyList(), numbered("a", "b", "c")))
        val change = diff(stored, numbered("new", "a", "b", "c"))
        assertEquals(listOf("new"), change.write.map { it.id })
        assertEquals(99L, change.write.single().addedAt)
        assertEquals(listOf("new", "a", "b", "c"), apply(stored, change).map { it.id })
    }

    @Test
    fun `changed, moved and removed titles`() {
        val stored = apply(emptyList(), diff(emptyList(), numbered("a", "b", "c", "d", "e")))
        val change = diff(stored, listOf(row("e"), row("a"), row("b", name = "B2"), row("d")))
        assertEquals(listOf("c"), change.remove)
        assertEquals(setOf("e", "b"), change.write.mapTo(HashSet()) { it.id })
        assertEquals(listOf("e", "a", "b", "d"), apply(stored, change).map { it.id })
    }

    @Test
    fun `a catalogue numbered without gaps is renumbered once`() {
        val old = numbered("a", "b", "c")
        val change = diff(old, numbered("a", "x", "b", "c"))
        val table = apply(old, change)
        assertEquals(listOf("a", "x", "b", "c"), table.map { it.id })
        assertEquals(1, diff(table, numbered("a", "x", "y", "b", "c")).write.size)
    }

    @Test
    fun `addedAt survives, and a first import or other source has nothing new`() {
        val stored = listOf(row("a", 1_024, addedAt = 7L))
        assertEquals(7L, diff(stored, listOf(row("a", name = "A2"))).write.single().addedAt)
        assertEquals(0L, diff(stored, listOf(row("a"), row("s", type = "SERIES"))).write.single { it.id == "s" }.addedAt)
        assertEquals(listOf(0L, 0L), diff(stored, listOf(row("a"), row("b")), newSource = true).write.map { it.addedAt })
    }

    @Test
    fun `types without an answer are left alone`() {
        val stored = listOf(row("m", 1_024), row("tv", 2_048, type = "TV"))
        val change = diff(stored, listOf(row("m2")), keep = listOf("TV"))
        assertEquals(listOf("m"), change.remove)
        assertEquals(listOf("m2"), change.write.map { it.id })
    }

    @Test
    fun `of a double id the last one counts`() {
        val table = apply(emptyList(), diff(emptyList(), listOf(row("a", name = "1"), row("b"), row("a", name = "2"))))
        assertEquals(listOf("b" to "b", "a" to "2"), table.map { it.id to it.name })
    }

    @Test
    fun `any series of updates ends in the provider's order`() {
        val random = Random(42)
        var table = emptyList<ChannelEntity>()
        repeat(300) {
            val ids = (table.map { it.id }.toMutableList()).apply {
                repeat(random.nextInt(4)) { if (isNotEmpty()) removeAt(random.nextInt(size)) }
                repeat(random.nextInt(6)) { add(random.nextInt(size + 1), "n${random.nextInt(1_000_000)}") }
                if (size > 3 && random.nextInt(5) == 0) add(random.nextInt(size), removeAt(random.nextInt(size)))
            }.distinct()
            table = apply(table, diff(table, ids.map { row(it) }))
            assertEquals(ids, table.map { it.id })
            assertEquals("positions are unique", ids.size, table.mapTo(HashSet()) { it.sortIndex }.size)
        }
    }
}
