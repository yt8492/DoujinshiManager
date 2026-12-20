package com.yt8492.doujinshimanager.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yt8492.doujinshimanager.MainActivity
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.shared.domain.model.*
import com.yt8492.doujinshimanager.shared.domain.repository.*
import com.yt8492.doujinshimanager.shared.infra.repository.*
import com.yt8492.doujinshimanager.ui.lib.LibrarySortPreference
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.core.context.unloadKoinModules
import org.koin.core.module.Module
import org.koin.dsl.module

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class BookEntryTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var driver: AndroidSqliteDriver
    private lateinit var books: DoujinshiRepositoryImpl
    private lateinit var authors: AuthorRepositoryImpl
    private lateinit var overrides: Module
    private val first = Doujinshi.create(
        title = "First book", circle = null, authors = emptyList(), tags = emptyList(),
        event = null, pubDate = null, imagePaths = emptyList(),
    )
    private val second = first.copy(id = DoujinshiId("second"), title = "Second book")

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        driver = AndroidSqliteDriver(Database.Schema, context, null)
        val db = Database(driver)
        books = DoujinshiRepositoryImpl(db.doujinshiQueries)
        authors = AuthorRepositoryImpl(db.authorQueries)
        overrides = module {
            single { LibrarySortPreference() }
            single<DoujinshiRepository> { books }
            single<CircleRepository> { CircleRepositoryImpl(db.circleQueries) }
            single<AuthorRepository> { authors }
            single<TagRepository> { TagRepositoryImpl(db.tagQueries) }
            single<EventRepository> { EventRepositoryImpl(db.eventQueries) }
        }
        loadKoinModules(overrides)
    }

    @After
    fun tearDown() {
        unloadKoinModules(overrides)
        driver.close()
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun edit(title: String) {
        awaitText(title)
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithText("編集").performClick()
        awaitText("保存")
    }

    private fun save() {
        compose.onNodeWithText("保存").performClick()
        awaitText("この本のサークルを変更")
        closeSoftKeyboard()
    }

    private fun correctEventName() {
        compose.onNodeWithContentDescription("イベント名「Tokoy」を変更").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Tokoy")).performTextReplacement("Tokyo")
        compose.onNodeWithText("変更する").performClick()
        closeSoftKeyboard()
    }

    @Test
    fun changingToAnExistingEventWithoutDatesRequiresConfirmation() {
        val dates = Period(LocalDate.parse("2026-12-30"), LocalDate.parse("2026-12-31"))
        val original = Event.create("Tokoy", dates)
        val existing = Event.create("Tokyo", term = null)
        runBlocking {
            books.save(first.copy(event = original))
            books.save(second.copy(event = existing))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            edit(first.title)
            correctEventName()
            awaitText("切り替える")
            compose.onNodeWithText("変更前「Tokoy」\n2026/12/30 ~ 2026/12/31").assertExists()
            compose.onNodeWithText("変更後「Tokyo」\n開催日未設定").assertExists()
            compose.onNodeWithText("キャンセル").performClick()
            compose.onNodeWithContentDescription("イベント名「Tokoy」を外す").assertExists()
            correctEventName()
            awaitText("切り替える")
            compose.onNodeWithText("切り替える").performClick()
            compose.onNodeWithContentDescription("イベント名「Tokyo」を外す").assertExists()
            save()
            runBlocking {
                assertEquals(existing, books.get(first.id)?.event)
                assertEquals(existing, books.get(second.id)?.event)
            }
        }
    }

    @Test
    fun eventConflictDuringSaveKeepsTheDraftUntilSavedAgain() {
        val original = first.copy(event = Event.create("Tokoy", LocalDate.parse("2026-12-30")))
        val existing = Event.create("Tokyo", LocalDate.parse("2026-12-31"))
        runBlocking { books.save(original) }
        ActivityScenario.launch(MainActivity::class.java).use {
            edit(first.title)
            correctEventName()
            awaitText("決定")
            compose.onNodeWithText("決定").performClick()
            compose.onNodeWithContentDescription("イベント名「Tokyo」を外す").assertExists()

            // 編集中のイベント名が、別の本で先に登録される。
            runBlocking { books.save(second.copy(event = existing)) }
            compose.onNodeWithText("保存").performClick()
            awaitText("切り替える")
            compose.onNodeWithText("もう一度保存してください", substring = true).assertExists()
            compose.onNodeWithText("変更前「Tokyo」\n2026/12/30").assertExists()
            compose.onNodeWithText("変更後「Tokyo」\n2026/12/31").assertExists()
            compose.onNodeWithText("切り替える").performClick()
            runBlocking { assertEquals(original, books.get(first.id)) }
            save()
            runBlocking { assertEquals(existing, books.get(first.id)?.event) }
        }
    }

    @Test
    fun editsAfterCopySurviveActivityRecreation() {
        runBlocking { books.save(first.copy(authors = listOf(Author.create("Alice")))) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitText(first.title)
            compose.onNodeWithContentDescription("同人誌を登録する").performClick()
            awaitText("コピー")
            compose.onNodeWithText("コピー").performClick()
            awaitText(first.title)
            compose.onNodeWithText(first.title).performClick()
            val changeAuthor = compose.onNodeWithContentDescription("作者名「Alice」を変更")
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("作者名「Alice」を変更").fetchSemanticsNodes().isNotEmpty()
            }
            changeAuthor.performScrollTo().performClick()
            compose.onNode(hasSetTextAction() and hasText("Alice")).performTextReplacement("Alicia")
            compose.onNodeWithText("変更する").performClick()
            closeSoftKeyboard()
            compose.onNode(hasSetTextAction() and hasText(first.title)).performTextReplacement("New title")
            closeSoftKeyboard()

            scenario.recreate()
            awaitText("登録")
            compose.onNodeWithContentDescription("作者名「Alicia」を変更").assertExists()
            compose.onNode(hasSetTextAction() and hasText("New title")).assertExists()
            compose.onNodeWithText("登録").performClick()
            awaitText("ベッドの下")
            awaitText("New title")
            runBlocking {
                assertEquals("Alice", books.get(first.id)?.authors?.single()?.name)
                assertEquals("Alicia", books.search().list.single { it.title == "New title" }.authors.single().name)
            }
        }
    }

    @Test
    fun tappingASuggestionAndAddingTheSameNameUseTheSameAuthor() {
        val canonical = Author(AuthorId("a"), "Alice")
        runBlocking {
            authors.save(Author(AuthorId("z"), "Alice"))
            authors.save(canonical)
            books.save(first)
            books.save(second)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            edit(first.title)
            compose.onNode(hasSetTextAction() and hasText("作者名")).performTextInput("Alice")
            compose.onNode(hasText("Alice") and !hasSetTextAction()).performClick()
            closeSoftKeyboard()
            save()
            pressBack()
            edit(second.title)
            compose.onNode(hasSetTextAction() and hasText("作者名")).performTextInput("Alice")
            compose.onNodeWithContentDescription("作者名を追加").performClick()
            closeSoftKeyboard()
            save()
            runBlocking {
                val filter = DoujinshiSearchSpec(authors = listOf(canonical.id))
                assertEquals(setOf(first.id, second.id), books.search(filter).list.map { it.id }.toSet())
            }
        }
    }
}
