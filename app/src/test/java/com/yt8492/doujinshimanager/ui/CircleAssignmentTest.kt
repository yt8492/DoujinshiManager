package com.yt8492.doujinshimanager.ui

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.shared.domain.model.*
import com.yt8492.doujinshimanager.shared.domain.repository.CircleRepository
import com.yt8492.doujinshimanager.shared.infra.repository.*
import com.yt8492.doujinshimanager.ui.edit.EditViewModel
import com.yt8492.doujinshimanager.ui.register.RegisterViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CircleAssignmentTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var db: Database
    private lateinit var circles: CircleRepositoryImpl
    private lateinit var books: DoujinshiRepositoryImpl
    private val blankNames = listOf("", " ", "　", "\t\n\r", "\u00a0", " \t　\n")

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.create(driver)
        db = Database(driver)
        circles = CircleRepositoryImpl(db.circleQueries)
        books = DoujinshiRepositoryImpl(db.doujinshiQueries)
    }

    @After
    fun tearDown() {
        driver.close()
        Dispatchers.resetMain()
    }

    private fun register(repository: CircleRepository = circles) = RegisterViewModel(
        repository, AuthorRepositoryImpl(db.authorQueries), TagRepositoryImpl(db.tagQueries),
        EventRepositoryImpl(db.eventQueries), books,
    )

    private fun edit(id: DoujinshiId, repository: CircleRepository = circles) = EditViewModel(
        id, repository, AuthorRepositoryImpl(db.authorQueries), TagRepositoryImpl(db.tagQueries),
        EventRepositoryImpl(db.eventQueries), books,
    )

    private fun book(index: Int, circle: Circle? = null) = Doujinshi(
        DoujinshiId("book-$index"), "Book $index", circle, emptyList(), emptyList(), null, null,
        emptyList(), Instant.parse("2026-10-18T00:00:00Z"),
    )

    @Test
    fun blankRegistrationAndEditingNeverLookUpOrCreateCircles() = runTest {
        val checked = object : CircleRepository by circles {
            override suspend fun findByName(circleName: String): Circle? {
                check(circleName.isNotBlank()) { "Blank input must not be resolved" }
                return circles.findByName(circleName)
            }
        }
        blankNames.forEachIndexed { index, name ->
            val registration = register(checked)
            registration.onInputTitle("Registered $index")
            registration.onInputCircle(name)
            registration.onClickRegister()
            advanceUntilIdle()
            val saved = books.search().list.single { it.title == "Registered $index" }
            assertNull(saved.circle)
            val editing = edit(saved.id, checked)
            advanceUntilIdle()
            editing.onInputCircle(name)
            editing.onClickSave()
            advanceUntilIdle()
            assertNull(books.get(saved.id)?.circle)
        }
        assertTrue(circles.getAll().isEmpty())
        assertEquals(blankNames.size, books.search().list.size)
    }

    @Test
    fun assigningOneUnsetBookAndRemovingItNeverChangesAnotherBook() = runTest {
        val first = book(0)
        val second = book(1)
        books.save(first)
        books.save(second)
        val editing = edit(first.id)
        advanceUntilIdle()
        editing.onInputCircle(" 新しいサークル ")
        editing.onClickSave()
        advanceUntilIdle()
        val changed = requireNotNull(books.get(first.id))
        assertEquals(" 新しいサークル ", changed.circle?.name)
        assertEquals(first.copy(circle = changed.circle), changed)
        assertEquals(second, books.get(second.id))

        val reopened = edit(first.id)
        advanceUntilIdle()
        reopened.onInputCircle("stale input")
        advanceUntilIdle()
        reopened.onDeleteCircle()
        assertEquals("", reopened.bindingModel.value?.inputCircle)
        assertTrue(reopened.bindingModel.value!!.suggestedCircles.isEmpty())
        reopened.onClickSave()
        advanceUntilIdle()
        assertEquals(first, books.get(first.id))
        assertEquals(second, books.get(second.id))
        assertEquals(changed.circle, circles.get(changed.circle!!.id))
    }

    @Test
    fun exactLookupTreatsWildcardsLiterallyAndChoosesTheFirstDuplicateId() = runTest {
        val wildcard = Circle(CircleId("wildcard"), "%_サークル")
        val other = Circle(CircleId("other"), "別サークル")
        val first = Circle(CircleId("a"), "同名")
        val last = Circle(CircleId("z"), "同名")
        listOf(other, last, wildcard, first).forEach { circles.save(it) }
        assertEquals(wildcard, circles.findByName(wildcard.name))
        assertNull(circles.findByName("%"))
        assertNull(circles.findByName("_"))
        assertEquals(first, circles.findByName("同名"))

        val registration = register()
        registration.onInputTitle("Literal input")
        registration.onInputCircle(wildcard.name)
        registration.onClickRegister()
        advanceUntilIdle()
        assertEquals(wildcard, books.search().list.single().circle)
    }

    @Test
    fun selectedCircleIdWinsOverDuplicateNameResolution() = runTest {
        val first = Circle(CircleId("a"), "同名")
        val selected = Circle(CircleId("z"), "同名")
        circles.save(first)
        circles.save(selected)
        val registration = register()
        registration.onSelectCircle(selected)
        registration.onClickRegister()
        advanceUntilIdle()
        val saved = books.search().list.single()
        assertEquals(selected, saved.circle)

        val editing = edit(saved.id)
        advanceUntilIdle()
        editing.onDeleteCircle()
        editing.onInputCircle(first.name)
        editing.onClickSave()
        advanceUntilIdle()
        assertEquals(first, books.get(saved.id)?.circle)
        val reopened = edit(saved.id)
        advanceUntilIdle()
        reopened.onSelectCircle(selected)
        reopened.onClickSave()
        advanceUntilIdle()
        assertEquals(selected, books.get(saved.id)?.circle)
        assertEquals(2, circles.getAll().size)
    }

    @Test
    fun repositoriesRejectBlankNamesWithoutChangingExistingNames() = runTest {
        val original = Circle(CircleId("original"), "Original")
        circles.save(original)
        blankNames.forEach { name ->
            try {
                circles.save(Circle.create(name))
                fail("Blank circle was inserted")
            } catch (_: IllegalArgumentException) { }
            try {
                circles.update(original.copy(name = name))
                fail("Circle was renamed to blank")
            } catch (_: IllegalArgumentException) { }
        }
        assertEquals(listOf(original), circles.getAll())
    }

    @Test
    fun cancelledSuggestionsCannotRestoreChoicesAfterClearingOrSelecting() = runTest {
        val circle = Circle(CircleId("circle"), "Circle")
        circles.save(circle)
        books.save(book(0, circle))
        val gates = mutableListOf<CompletableDeferred<Unit>>()
        val controlled = object : CircleRepository by circles {
            override suspend fun fuzzyFind(circleName: String): List<Circle> {
                val gate = CompletableDeferred<Unit>().also { gates += it }
                withContext(NonCancellable) { gate.await() }
                return listOf(circle)
            }
        }
        val registration = register(controlled)
        registration.onInputCircle("Circle")
        runCurrent()
        registration.onDeleteCircle()
        gates.last().complete(Unit)
        advanceUntilIdle()
        assertEquals("", registration.bindingModel.value.inputCircle)
        assertTrue(registration.bindingModel.value.suggestedCircles.isEmpty())

        val editing = edit(book(0).id, controlled)
        advanceUntilIdle()
        editing.onDeleteCircle()
        editing.onInputCircle("Circle")
        runCurrent()
        editing.onSelectCircle(circle)
        gates.last().complete(Unit)
        advanceUntilIdle()
        assertEquals(circle, editing.bindingModel.value?.circle)
        assertEquals("", editing.bindingModel.value?.inputCircle)
        assertTrue(editing.bindingModel.value!!.suggestedCircles.isEmpty())
    }
}
