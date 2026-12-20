package com.yt8492.doujinshimanager.ui

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.db.use
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yt8492.doujinshimanager.Constants
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.shared.domain.model.*
import com.yt8492.doujinshimanager.shared.infra.repository.*
import com.yt8492.doujinshimanager.ui.setting.ExportService
import com.yt8492.doujinshimanager.ui.setting.ImportService
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CircleMigrationTest {
    private lateinit var base: Context
    private lateinit var root: File
    // v2 and v3 have the same tables and lack the index introduced in v4.
    private fun legacySchema(versionNumber: Long) = object : SqlSchema<QueryResult.Value<Unit>> by Database.Schema {
        override val version = versionNumber
        override fun create(driver: SqlDriver): QueryResult.Value<Unit> {
            Database.Schema.create(driver)
            driver.execute(null, "DROP INDEX doujinshi_recent", 0)
            return QueryResult.Value(Unit)
        }
    }
    private val versionTwo = legacySchema(2L)

    @Before
    fun setUp() {
        base = InstrumentationRegistry.getInstrumentation().targetContext
        root = File(base.cacheDir, "circle-migration-${UUID.randomUUID()}").apply { mkdirs() }
    }

    @After
    fun tearDown() { root.deleteRecursively() }

    private fun context(name: String) = IsolatedContext(base, File(root, name))

    private fun open(context: Context, schema: SqlSchema<QueryResult.Value<Unit>> = Database.Schema) =
        AndroidSqliteDriver(schema, context, Constants.databaseName, callback = object : AndroidSqliteDriver.Callback(schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
            }
        })

    private suspend fun seed(context: Context, rejectDelete: Boolean = false): List<Doujinshi> {
        val blank = Circle(CircleId("blank"), " \t　\n")
        val named = Circle(CircleId("named"), " Named circle ")
        val author = Author(AuthorId("author"), "Author")
        val tag = Tag(TagId("tag"), "Tag")
        val event = Event(EventId("event"), "Event", Period(LocalDate(2025, 8, 7), LocalDate(2025, 8, 8)))
        val images = File(context.filesDir, Constants.imagesDirectoryName).apply { mkdirs() }
        return open(context, versionTwo).use { driver ->
            val db = Database(driver)
            db.circleQueries.insert(blank.id.value, blank.name)
            CircleRepositoryImpl(db.circleQueries).save(named)
            AuthorRepositoryImpl(db.authorQueries).save(author)
            TagRepositoryImpl(db.tagQueries).save(tag)
            EventRepositoryImpl(db.eventQueries).save(event)
            val books = DoujinshiRepositoryImpl(db.doujinshiQueries)
            val originals = (0..2).map { index ->
                val cover = File(images, "cover-$index.png").apply { writeText("cover $index") }
                val back = File(images, "back-$index.png").apply { writeText("back $index") }
                Doujinshi(
                    DoujinshiId("book-$index"), "Book $index", if (index == 2) named else blank,
                    listOf(author), listOf(tag), event, LocalDate(2025, 8, 7),
                    listOf(cover.path, back.path), Instant.fromEpochSeconds(index.toLong()),
                ).also { books.save(it) }
            }
            assertEquals(2L, version(driver))
            if (rejectDelete) driver.execute(null, """
                CREATE TRIGGER reject_circle_delete BEFORE DELETE ON circles
                BEGIN SELECT RAISE(ABORT, 'injected migration failure'); END;
            """.trimIndent(), 0)
            originals
        }
    }

    private fun version(driver: AndroidSqliteDriver): Long? = driver.executeQuery(null, "PRAGMA user_version", {
        it.next()
        QueryResult.Value(it.getLong(0))
    }, 0).value

    private suspend fun assertUpgraded(context: Context, originals: List<Doujinshi>, imported: Boolean = false) {
        open(context).use { driver ->
            val db = Database(driver)
            val books = DoujinshiRepositoryImpl(db.doujinshiQueries)
            originals.forEach { original ->
                val expectedImages = if (imported) original.imagePaths.map {
                    File(File(context.filesDir, Constants.imagesDirectoryName), File(it).name).path
                } else original.imagePaths
                val expected = original.copy(
                    circle = original.circle?.takeUnless { it.name.isBlank() },
                    imagePaths = expectedImages,
                )
                assertEquals(expected, books.get(original.id))
                expectedImages.forEach { path ->
                    val file = File(path)
                    assertTrue(file.isFile)
                    assertEquals(if (file.name.startsWith("cover")) "cover ${original.id.value.last()}" else "back ${original.id.value.last()}", file.readText())
                }
            }
            assertEquals(Database.Schema.version, version(driver))
            assertEquals(3, books.search().list.size)
            assertEquals(listOf(originals.last().circle), CircleRepositoryImpl(db.circleQueries).getAll())
            assertFalse(driver.executeQuery(null, "PRAGMA foreign_key_check", {
                QueryResult.Value(it.next().value)
            }, 0).value)
        }
    }

    @Test
    fun normalDatabaseOpenMigratesVersionTwoWithoutLosingRelations() = runBlocking {
        val context = context("normal")
        val originals = seed(context)
        assertUpgraded(context, originals)
        assertUpgraded(context, originals) // Reopening must not repeat or damage the migration.
    }

    @Test
    fun versionThreeUpgradePreservesNanosecondsAndOrdersEqualInstantsById() = runBlocking {
        val context = context("timestamps")
        val times = listOf(
            "2024-08-13T00:00:00+09:00",
            "2024-08-12T15:00:00.000001Z",
            "2024-08-12T15:00:00Z",
            "2024-08-12T10:00:00.000000001-05:00",
            "2024-08-12T14:59:59.999999999Z",
            "2024-08-13T00:00:00.000001001+09:00",
        )
        open(context, legacySchema(3L)).use { driver ->
            // Bypass the current insert query to store the original v3 strings.
            times.forEachIndexed { index, timestamp ->
                driver.execute(null, "INSERT INTO doujinshis(id, title, created_at) VALUES (?, 'Book', ?)", 2) {
                    bindString(0, index.toString())
                    bindString(1, timestamp)
                }
            }
            assertEquals(3L, version(driver))
        }
        open(context).use { driver ->
            val books = DoujinshiRepositoryImpl(Database(driver).doujinshiQueries)
            val newest = books.search().list
            assertEquals(listOf("5", "1", "3", "2", "0", "4"), newest.map { it.id.value })
            newest.forEach { assertEquals(Instant.parse(times[it.id.value.toInt()]), it.createdAt) }
            val oldest = books.search(DoujinshiSearchSpec(sortKey = DoujinshiSortKey.CREATED_ASC)).list
            assertEquals(listOf("4", "2", "0", "3", "1", "5"), oldest.map { it.id.value })
            assertEquals(Database.Schema.version, version(driver))
        }
    }

    @Test
    fun importingAnActualVersionTwoBackupAppliesTheSameMigration() = runBlocking {
        val source = context("source")
        val originals = seed(source)
        val zip = File(root, "version-two.zip")
        ExportService(source).export(Uri.fromFile(zip)).getOrThrow()
        val target = context("imported")
        ImportService(target).importData(Uri.fromFile(zip)).getOrThrow()
        assertUpgraded(target, originals, imported = true)
    }

    @Test
    fun failedUpgradeRollsBackDetachmentAndCanBeRetried() = runBlocking {
        val context = context("rollback")
        val originals = seed(context, rejectDelete = true)
        try {
            open(context).use { Database(it).circleQueries.getAll().executeAsList() }
            fail("Upgrade should fail at the injected delete trigger")
        } catch (_: SQLiteException) { }
        open(context, versionTwo).use { driver ->
            val books = DoujinshiRepositoryImpl(Database(driver).doujinshiQueries)
            assertEquals(2L, version(driver))
            originals.forEach { assertEquals(it, books.get(it.id)) }
            driver.execute(null, "DROP TRIGGER reject_circle_delete", 0)
        }
        assertUpgraded(context, originals)
    }

    /** All DB and image writes stay in a disposable directory, away from the installed library. */
    private class IsolatedContext(base: Context, private val directory: File) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(directory, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(directory, "no-backup").apply { mkdirs() }
        override fun getDatabasePath(name: String): File = File(directory, "databases/${File(name).name}").apply {
            parentFile!!.mkdirs()
        }
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase =
            SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, errorHandler: DatabaseErrorHandler?): SQLiteDatabase =
            SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, errorHandler)
        override fun deleteDatabase(name: String): Boolean = SQLiteDatabase.deleteDatabase(getDatabasePath(name))
    }
}
