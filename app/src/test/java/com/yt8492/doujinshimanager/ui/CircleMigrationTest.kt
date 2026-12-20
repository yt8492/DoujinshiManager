package com.yt8492.doujinshimanager.ui

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.shared.domain.model.*
import com.yt8492.doujinshimanager.shared.infra.repository.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CircleMigrationTest {
    @Test
    fun versionTwoMigrationMatchesKotlinWhitespaceAndPreservesEveryBookRelation() = runBlocking {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            driver.execute(null, "PRAGMA foreign_keys=ON", 0)
            // Recreate the v2 schema without the index introduced in v4.
            Database.Schema.create(driver)
            driver.execute(null, "DROP INDEX doujinshi_recent", 0)
            val db = Database(driver)
            val books = DoujinshiRepositoryImpl(db.doujinshiQueries)
            val circles = CircleRepositoryImpl(db.circleQueries)
            val author = Author(AuthorId("author"), "Author")
            val tag = Tag(TagId("tag"), "Tag")
            val event = Event(EventId("event"), "Event", null)
            AuthorRepositoryImpl(db.authorQueries).save(author)
            TagRepositoryImpl(db.tagQueries).save(tag)
            EventRepositoryImpl(db.eventQueries).save(event)
            val whitespace = (0..0xffff).map(Int::toChar).filter(Char::isWhitespace)
            val names = listOf("") + whitespace.map(Char::toString) +
                listOf(whitespace.joinToString(""), " サークル ", "Named", "\u200b")
            val originals = names.mapIndexed { index, name ->
                val circle = Circle(CircleId("circle-$index"), name)
                db.circleQueries.insert(circle.id.value, circle.name)
                Doujinshi(
                    DoujinshiId("book-$index"), "Book $index", circle, listOf(author), listOf(tag), event,
                    LocalDate(2025, 8, 7), listOf("cover-$index.png", "back-$index.png"),
                    Instant.fromEpochSeconds(index.toLong()),
                ).also { books.save(it) }
            }
            assertEquals(4L, Database.Schema.version)
            db.transaction { Database.Schema.migrate(driver, 2, Database.Schema.version) }
            originals.forEach { original ->
                val expected = if (original.circle!!.name.isBlank()) original.copy(circle = null) else original
                assertEquals(expected, books.get(original.id))
            }
            assertEquals(names.count(String::isNotBlank), circles.getAll().size)
            assertEquals(originals.size, books.search(size = 100).list.size)
            val brokenForeignKey = driver.executeQuery(null, "PRAGMA foreign_key_check", {
                QueryResult.Value(it.next().value)
            }, 0).value
            assertFalse(brokenForeignKey)
        }
    }
}
