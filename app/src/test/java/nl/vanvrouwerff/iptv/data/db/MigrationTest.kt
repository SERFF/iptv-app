package nl.vanvrouwerff.iptv.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/**
 * Runs the real migrations on a real SQLite, starting from the schemas Room exported. No device
 * needed. Versions before the first exported schema can't be tested this way.
 */
class MigrationTest {

    private val schemas = File("schemas/nl.vanvrouwerff.iptv.data.db.IptvDatabase")
    private val versions = schemas.listFiles()!!.mapNotNull { it.nameWithoutExtension.toIntOrNull() }.sorted()
    private val latest = versions.last()
    private val open = mutableListOf<Connection>()

    @After
    fun close() = open.forEach { it.close() }

    @Test
    fun `every exported version ends up with today's schema`() {
        val expected = schemaOf(create(latest))
        versions.dropLast(1).forEach { from ->
            assertEquals("from version $from", expected, schemaOf(migrate(create(from), from)))
        }
    }

    @Test
    fun `there is a migration for every step up to the version of the app`() {
        val steps = IptvDatabase.MIGRATIONS.map { it.startVersion to it.endVersion }
        assertEquals((2 until latest).map { it to it + 1 }, steps)
    }

    @Test
    fun `profiles, favourites and positions survive from the oldest version`() {
        val from = versions.first()
        val db = create(from)
        db.exec("INSERT INTO profiles (id, name, colorArgb, sortIndex, createdAt) VALUES ('default','Hoofdprofiel',1,0,5), ('kind','Kind',2,1,6)")
        db.exec("INSERT INTO favorites (profileId, channelId, addedAt) VALUES ('default','xt-live:1',10), ('kind','xt-vod:2',20)")
        db.exec("INSERT INTO watchlist (profileId, channelId, addedAt) VALUES ('kind','xt-vod:3',30)")
        db.exec("INSERT INTO watch_progress VALUES ('kind','xt-vod:2',1000,9000,40)")
        db.exec(
            "INSERT INTO watched_episodes VALUES ('kind','xt-episode:7','xt-series:1','Serie',1,2,'Deel','url',NULL,60,50)",
        )
        migrate(db, from)
        assertEquals(listOf("default|Hoofdprofiel|0|", "kind|Kind|0|"), db.rows("SELECT id, name, isKids, allowedCategories FROM profiles ORDER BY id"))
        assertEquals(
            "the old watch list has become part of the favourites",
            listOf("default|xt-live:1|10|10", "kind|xt-vod:2|20|20", "kind|xt-vod:3|30|30"),
            db.rows("SELECT profileId, channelId, addedAt, position FROM favorites ORDER BY channelId"),
        )
        assertEquals(listOf("kind|xt-vod:2|1000|9000|40"), db.rows("SELECT * FROM watch_progress"))
        assertEquals(listOf("kind|xt-episode:7|2"), db.rows("SELECT profileId, episodeId, episodeNumber FROM watched_episodes"))
    }

    @Test
    fun `what the version on the TV holds survives`() {
        val db = create(17)
        db.exec("INSERT INTO profiles (id, name, colorArgb, sortIndex, createdAt, isKids) VALUES ('default','A',1,0,5,0), ('kind','B',2,1,6,1)")
        db.exec("INSERT INTO channels (id, name, sortIndex, type, addedAt, archiveDays) VALUES ('xt-live:1','NPO 1',0,'TV',9,7)")
        db.exec("INSERT INTO favorites (profileId, channelId, addedAt, position) VALUES ('default','xt-live:1',10,3)")
        db.exec("INSERT INTO reminders VALUES ('xt-live:1',100,200,'Journaal','NPO 1')")
        migrate(db, 17)
        assertEquals(listOf("xt-live:1|NPO 1|9|7|0.0|0"), db.rows("SELECT id, name, addedAt, archiveDays, rating, providerAddedAt FROM channels"))
        assertEquals(listOf("default|0", "kind|1"), db.rows("SELECT id, isKids FROM profiles ORDER BY id"))
        assertEquals(listOf("default|xt-live:1|3"), db.rows("SELECT profileId, channelId, position FROM favorites"))
        assertEquals(listOf("default|Journaal", "kind|Journaal"), db.rows("SELECT profileId, title FROM reminders ORDER BY profileId"))
    }

    @Test
    fun `tidying up spares recent positions and finished titles`() {
        val db = create(latest)
        db.exec("INSERT INTO watch_progress VALUES ('p','oud-half',10,100,1), ('p','oud-gezien',100,100,1), ('p','nieuw-half',10,100,900)")
        db.exec(
            "INSERT INTO watched_episodes VALUES ('p','oud-half','s','S',1,1,'x','u',NULL,1,1), " +
                "('p','oud-gezien','s','S',1,2,'x','u',NULL,1,1), ('p','nieuw-half','s','S',1,3,'x','u',NULL,1,1)",
        )
        db.exec(query("deleteAbandonedProgress").replace(":before", "500"))
        db.exec(query("deleteOrphanedEpisodes").replace(":before", "500"))
        assertEquals(listOf("nieuw-half", "oud-gezien"), db.rows("SELECT channelId FROM watch_progress ORDER BY channelId"))
        assertEquals(listOf("nieuw-half", "oud-gezien"), db.rows("SELECT episodeId FROM watched_episodes ORDER BY episodeId"))
    }

    /** The SQL of a DAO function, read from its source: Room keeps no annotation to look at. */
    private fun query(function: String): String {
        val source = File("src/main/java/nl/vanvrouwerff/iptv/data/db/ChannelDao.kt").readText()
        val annotation = source.substringBefore("suspend fun $function(").substringAfterLast("@Query(")
        return Regex("\"([^\"]*)\"").findAll(annotation).joinToString("") { it.groupValues[1] }.also { assertTrue(it.startsWith("DELETE")) }
    }

    private fun create(version: Int): Connection {
        val db = DriverManager.getConnection("jdbc:sqlite::memory:").also(open::add)
        val database = Json.parseToJsonElement(File(schemas, "$version.json").readText()).jsonObject.getValue("database").jsonObject
        database.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
            val table = entity.text("tableName")
            db.exec(entity.text("createSql").replace("\${TABLE_NAME}", table))
            entity["indices"]?.jsonArray?.forEach { db.exec(it.jsonObject.text("createSql").replace("\${TABLE_NAME}", table)) }
        }
        return db
    }

    private fun migrate(db: Connection, from: Int): Connection {
        val support = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)) { _, method, args ->
            check(method.name == "execSQL" && args.size == 1) { "Not supported in this test: ${method.name}" }
            db.exec(args[0] as String)
        } as SupportSQLiteDatabase
        IptvDatabase.MIGRATIONS.filter { it.startVersion >= from }.forEach { it.migrate(support) }
        return db
    }

    /** The things Room checks when it opens a database: columns, primary keys and indices. */
    private fun schemaOf(db: Connection): Map<String, Set<String>> =
        db.rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'").associateWith { table ->
            val columns = db.rows("SELECT name, type, \"notnull\", pk FROM pragma_table_info('$table')")
            val indices = db.rows("SELECT name, \"unique\" FROM pragma_index_list('$table') WHERE origin = 'c'").map { index ->
                index + db.rows("SELECT name FROM pragma_index_info('${index.substringBefore('|')}')")
            }
            (columns + indices).toSet()
        }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun Connection.exec(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    private fun Connection.rows(sql: String): List<String> = createStatement().use { statement ->
        statement.executeQuery(sql).use { rs ->
            buildList {
                while (rs.next()) add((1..rs.metaData.columnCount).joinToString("|") { rs.getString(it).orEmpty() })
            }
        }
    }
}
