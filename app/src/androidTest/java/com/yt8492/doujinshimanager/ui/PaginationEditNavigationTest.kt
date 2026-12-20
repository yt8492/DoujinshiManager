package com.yt8492.doujinshimanager.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.shared.domain.model.*
import com.yt8492.doujinshimanager.shared.domain.repository.*
import com.yt8492.doujinshimanager.shared.infra.repository.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import androidx.navigation.compose.rememberNavController
import com.yt8492.doujinshimanager.ui.search.SearchPage
import com.yt8492.doujinshimanager.ui.lib.LibrarySortPreference
import android.os.Looper
import com.yt8492.doujinshimanager.ui.top.TopViewModel
import com.yt8492.doujinshimanager.ui.search.SearchViewModel
import com.yt8492.doujinshimanager.ui.circledetail.CircleDetailViewModel
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.core.context.unloadKoinModules
import org.koin.dsl.module
import java.util.Collections

@RunWith(AndroidJUnit4::class)
class PaginationEditNavigationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var driver: AndroidSqliteDriver
    private lateinit var repository: DoujinshiRepositoryImpl
    private lateinit var circles: CircleRepositoryImpl
    private lateinit var sortPreferences: SharedPreferences
    private val calls = Collections.synchronizedList(mutableListOf<Pair<Int, Int>>())
    private val target = DoujinshiId("book-100")
    private val circleA = Circle(CircleId("circle-a"), "Circle A")
    private val circleB = Circle(CircleId("circle-b"), "Circle B")
    @Volatile private var failNextSearch = false
    private lateinit var overrides: org.koin.core.module.Module

    @Before
    fun setUp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        sortPreferences = context.getSharedPreferences("test_library_sort", Context.MODE_PRIVATE)
        sortPreferences.edit().clear().apply()
        driver = AndroidSqliteDriver(Database.Schema, context, null)
        val db = Database(driver)
        repository = DoujinshiRepositoryImpl(db.doujinshiQueries)
        circles = CircleRepositoryImpl(db.circleQueries)
        circles.save(circleA); circles.save(circleB)
        for (i in 0..100) repository.save(Doujinshi(
            id = DoujinshiId("book-%03d".format(i)), title = "Book $i", circle = circleA,
            authors = emptyList(), tags = emptyList(), event = null, pubDate = null,
            imagePaths = emptyList(), createdAt = Instant.parse("2026-10-17T00:00:00Z"),
        ))
        val observed = object : DoujinshiRepository by repository {
            override suspend fun search(searchSpec: DoujinshiSearchSpec, page: Int, size: Int): DoujinshiSearchResult {
                check(Looper.myLooper() != Looper.getMainLooper()) { "SQLite search must run off the UI thread" }
                calls += page to size
                if (failNextSearch) { failNextSearch = false; throw IllegalStateException("temporary failure") }
                return repository.search(searchSpec, page, size)
            }
        }
        overrides = module {
            single { LibrarySortPreference.from(sortPreferences) }
            single<DoujinshiRepository> { observed }
            single<CircleRepository> { circles }
            single<AuthorRepository> { AuthorRepositoryImpl(db.authorQueries) }
            single<TagRepository> { TagRepositoryImpl(db.tagQueries) }
            single<EventRepository> { EventRepositoryImpl(db.eventQueries) }
        }
        loadKoinModules(overrides)
    }

    @After
    fun tearDown() { unloadKoinModules(overrides); driver.close() }

    private fun requests() = synchronized(calls) { calls.toList() }

    private fun start() {
        compose.setContent { MainApp() }
        awaitText("Book 100")
        compose.onNodeWithText("Book 100").assertIsDisplayed()
    }

    private fun startEdit() {
        start()
        compose.onNodeWithText("Book 100").performClick()
        compose.onNodeWithText("編集").performClick()
        awaitText("保存")
    }

    private fun saveEdit() {
        compose.onNodeWithText("保存").performClick()
        awaitText("この本のサークルを変更")
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun scrollTo(index: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
        compose.waitForIdle()
    }

    private fun reachSecondPage() {
        scrollTo(29)
        compose.waitUntil(10_000) { requests().any { it.first == 1 } }
        compose.waitForIdle()
    }

    private fun editTitle(old: String, new: String) {
        compose.onNodeWithText(old).performClick()
        compose.onNodeWithText("編集").performClick()
        compose.onNode(hasText(old) and hasSetTextAction()).performTextReplacement(new)
        compose.onNodeWithText("保存").performClick()
        // 編集画面にも同じタイトルがある。詳細に戻ってから、戻る操作がキーボードに消費されないようにする。
        awaitText("この本のサークルを変更")
        closeSoftKeyboard()
        compose.onAllNodesWithText(new).onFirst().assertIsDisplayed()
    }

    @Test
    fun detailCircleActionChangesAndClearsOnlyTheSelectedUnsetBook() {
        runBlocking {
            for (index in listOf(99, 100)) {
                val original = requireNotNull(repository.get(DoujinshiId("book-%03d".format(index))))
                repository.update(original.copy(circle = null))
            }
        }
        start()
        compose.onNodeWithText("Book 100").performClick()
        compose.onNodeWithText("未設定").assertIsDisplayed()
        compose.onNodeWithText("この本のサークルを変更").performClick()
        compose.onNodeWithText("この本のサークル").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("サークル名")).performTextInput("New circle")
        compose.onNodeWithText("保存").performClick()
        awaitText("New circle")
        compose.onNodeWithText("New circle").assertIsDisplayed()
        runBlocking {
            assertEquals("New circle", repository.get(DoujinshiId("book-100"))?.circle?.name)
            assertNull(repository.get(DoujinshiId("book-099"))?.circle)
        }
        compose.onNodeWithText("この本のサークルを変更").performClick()
        compose.onNodeWithContentDescription("サークル名「New circle」を外す").performClick()
        compose.onNodeWithText("保存").performClick()
        awaitText("この本のサークルを変更")
        compose.onNodeWithText("未設定").assertIsDisplayed()
        runBlocking {
            assertNull(repository.get(DoujinshiId("book-100"))?.circle)
            assertNull(repository.get(DoujinshiId("book-099"))?.circle)
            assertEquals(circleA, repository.get(DoujinshiId("book-098"))?.circle)
        }
    }

    @Test
    fun guideCanBeClosedAndOpenedAgainFromSettings() {
        start()
        compose.onNodeWithContentDescription("設定").performClick()
        repeat(2) {
            compose.onNodeWithText("使い方ガイド").performClick()
            compose.onNodeWithText("本を登録する").assertIsDisplayed()
            compose.onNodeWithText("登録した本を編集する").assertExists()
            compose.onNodeWithText("サークルを変更する").assertExists()
            compose.onNodeWithText("本を検索する").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("閉じる").performClick()
            compose.onNodeWithText("本を登録する").assertDoesNotExist()
        }
        compose.onNodeWithText("データのエクスポート").assertIsDisplayed()
        compose.onNodeWithText("データのインポート").assertIsDisplayed()
    }

    @Test
    fun registerAndCorrectAnAuthorWithoutOpeningTheGuide() {
        start()
        compose.onNodeWithContentDescription("同人誌を登録する").performClick()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Sample book")
        compose.onNode(hasSetTextAction() and hasText("作者名")).performTextInput("Alice")
        closeSoftKeyboard()
        compose.onNodeWithContentDescription("作者名を追加").performScrollTo().performClick()
        compose.onNodeWithContentDescription("作者名「Alice」を変更").performScrollTo().performClick()
        compose.onNodeWithText("変更する").assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasText("Alice")).performTextReplacement("Alicia")
        compose.onNodeWithText("変更する").performClick()
        closeSoftKeyboard()
        compose.onNodeWithContentDescription("作者名「Alicia」を外す").assertExists()
        compose.onNodeWithText("登録").performClick()
        awaitText("ベッドの下")
        runBlocking {
            val book = repository.search(DoujinshiSearchSpec(keyword = "Sample book")).list.single()
            assertEquals(listOf("Alicia"), book.authors.map { it.name })
        }
    }

    @Test
    fun changingAndRemovingSelectionsAffectsOnlyThisBookAndDeletionCanBeCancelled() {
        val author = Author(AuthorId("writer"), "Alice")
        val tag = Tag(TagId("tag"), "Travel")
        runBlocking {
            val db = Database(driver)
            AuthorRepositoryImpl(db.authorQueries).save(author)
            TagRepositoryImpl(db.tagQueries).save(tag)
            for (id in listOf("book-100", "book-099")) {
                val book = requireNotNull(repository.get(DoujinshiId(id)))
                repository.update(book.copy(authors = listOf(author), tags = listOf(tag)))
            }
        }
        startEdit()
        val change = compose.onNodeWithContentDescription("作者名「Alice」を変更")
        change.performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Alice")).performTextReplacement("Discarded")
        compose.onNodeWithText("キャンセル").performClick()
        closeSoftKeyboard()
        change.performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Alice")).performTextReplacement("Bob")
        compose.onNodeWithText("変更する").performClick()
        closeSoftKeyboard()
        compose.onNodeWithContentDescription("タグ「Travel」を外す").performScrollTo().performClick()
        compose.onNodeWithContentDescription("この本を削除").performClick()
        compose.onNodeWithText("この本を削除しますか？").assertIsDisplayed()
        compose.onNodeWithText("キャンセル").performClick()
        saveEdit()
        runBlocking {
            val edited = requireNotNull(repository.get(DoujinshiId("book-100")))
            assertEquals(listOf("Bob"), edited.authors.map { it.name })
            assertTrue(edited.tags.isEmpty())
            val other = requireNotNull(repository.get(DoujinshiId("book-099")))
            assertEquals(listOf(author), other.authors)
            assertEquals(listOf(tag), other.tags)
        }
    }

    @Test
    fun deleteConfirmationShowsTheStoredTitleEvenWhenTheDraftMatchesAnotherBook() {
        startEdit()
        compose.onNode(hasSetTextAction() and hasText("Book 100")).performTextReplacement("Book 99")
        closeSoftKeyboard()
        compose.onNodeWithContentDescription("この本を削除").performClick()
        compose.onNodeWithText("「Book 100」を蔵書から削除します。この操作は取り消せません。").assertIsDisplayed()
        compose.onNodeWithText("削除する").performClick()
        awaitText("ベッドの下")
        runBlocking {
            assertNull(repository.get(target))
            assertEquals("Book 99", repository.get(DoujinshiId("book-099"))?.title)
        }
    }

    @Test
    fun unchangedCircleWithSpacesKeepsItsOriginalId() {
        val spaced = Circle(CircleId("spaced-id"), " Circle B ")
        runBlocking {
            circles.save(spaced)
            repository.update(requireNotNull(repository.get(target)).copy(circle = spaced))
        }
        startEdit()
        compose.onNodeWithContentDescription("サークル名「 Circle B 」を変更").performClick()
        compose.onNode(hasSetTextAction() and hasText(" Circle B ")).assertIsDisplayed()
        compose.onNodeWithText("変更する").assertIsNotEnabled()
        compose.onNodeWithText("キャンセル").performClick()
        saveEdit()
        runBlocking { assertEquals(spaced, repository.get(target)?.circle) }
    }

    @Test
    fun eventDatesSurviveANameCorrection() {
        val dates = Period(LocalDate.parse("2026-12-30"), LocalDate.parse("2026-12-31"))
        correctEventName(dates)
        compose.onNodeWithText("2026/12/30 ~ 2026/12/31").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun singleDayEventSurvivesANameCorrection() {
        val day = LocalDate.parse("2026-12-30")
        correctEventName(Period(day, day))
        compose.onNodeWithText("2026/12/30").performScrollTo().assertIsDisplayed()
    }

    private fun correctEventName(dates: Period) {
        val oldEvent = Event.create("Tyo", dates)
        runBlocking {
            EventRepositoryImpl(Database(driver).eventQueries).save(oldEvent)
            repository.update(requireNotNull(repository.get(target)).copy(event = oldEvent))
        }
        startEdit()
        compose.onNodeWithContentDescription("イベント名「Tyo」を変更").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Tyo")).performTextReplacement("Tokyo")
        compose.onNodeWithText("変更する").performClick()
        closeSoftKeyboard()
        awaitText("決定")
        compose.onNodeWithText("決定").performClick()
        compose.onNodeWithContentDescription("イベント名「Tokyo」を外す").assertExists()
        saveEdit()
        runBlocking {
            val after = requireNotNull(repository.get(target)?.event)
            assertEquals("Tokyo", after.name)
            assertEquals(dates, after.term)
        }
    }

    @Test
    fun duplicateAuthorAndTagNamesCannotBeAddedEvenWithDifferentIds() {
        val author = Author(AuthorId("z"), "Alice")
        val tag = Tag(TagId("z"), "Travel")
        runBlocking {
            val db = Database(driver)
            val authors = AuthorRepositoryImpl(db.authorQueries)
            val tags = TagRepositoryImpl(db.tagQueries)
            authors.save(author)
            authors.save(Author(AuthorId("a"), author.name))
            tags.save(tag)
            tags.save(Tag(TagId("a"), tag.name))
            repository.update(requireNotNull(repository.get(target)).copy(authors = listOf(author), tags = listOf(tag)))
        }
        startEdit()
        for ((label, name) in listOf("作者名" to author.name, "タグ" to tag.name)) {
            val field = compose.onNode(hasSetTextAction() and hasText(label))
            field.performScrollTo().performTextInput(name)
            closeSoftKeyboard()
            compose.onNodeWithContentDescription("${label}を追加").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("この本にはすでに追加されています。").performScrollTo().assertIsDisplayed()
            field.performTextClearance()
            closeSoftKeyboard()
        }
        saveEdit()
        runBlocking {
            val saved = requireNotNull(repository.get(target))
            assertEquals(listOf(author), saved.authors)
            assertEquals(listOf(tag), saved.tags)
        }
    }

    @Test
    fun unsavedNameDoesNotAppearInSuggestions() {
        val old = Author.create("Alice")
        val authors = AuthorRepositoryImpl(Database(driver).authorQueries)
        runBlocking {
            authors.save(old)
            repository.update(requireNotNull(repository.get(target)).copy(authors = listOf(old)))
        }
        startEdit()
        compose.onNodeWithContentDescription("作者名「Alice」を変更").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Alice")).performTextReplacement("Discarded")
        compose.onNodeWithText("変更する").performClick()
        closeSoftKeyboard()
        compose.onNodeWithContentDescription("戻る").performClick()
        awaitText("この本のサークルを変更")
        runBlocking {
            assertEquals(listOf(old), repository.get(target)?.authors)
            assertTrue(authors.fuzzyFind("Discard").isEmpty())
        }
        compose.onNodeWithText("編集").performClick()
        compose.onNode(hasSetTextAction() and hasText("作者名")).performTextInput("Discard")
        compose.onNodeWithText("Discarded").assertDoesNotExist()
    }

    @Test
    fun clearingAnAuthorFilterShowsAllBooksAndKeepsTheAuthorOnTheBook() {
        val author = Author(AuthorId("writer"), "Alice")
        val id = DoujinshiId("book-100")
        runBlocking {
            AuthorRepositoryImpl(Database(driver).authorQueries).save(author)
            repository.update(requireNotNull(repository.get(id)).copy(authors = listOf(author)))
        }
        start()
        compose.onNodeWithText("Book 100").performClick()
        compose.onNodeWithText("Alice").performClick()
        compose.onNodeWithContentDescription("絞り込み").performClick()
        val clear = hasContentDescription("作者名の絞り込み「Alice」を解除")
        compose.waitUntil(10_000) { compose.onAllNodes(clear).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Book 99").assertDoesNotExist()
        compose.onNode(clear).performScrollTo().performClick()
        compose.onNode(clear).assertDoesNotExist()
        compose.onNodeWithContentDescription("絞り込みを閉じる").performClick()
        awaitText("Book 99")
        compose.onNodeWithText("Book 99").assertIsDisplayed()
        runBlocking { assertEquals(listOf(author), repository.get(id)?.authors) }
    }

    @Test
    fun registrationDefersThePickerSearchUntilCopyAndRetriesOffTheUiThread() {
        start()
        val before = requests()
        compose.onNodeWithContentDescription("同人誌を登録する").performClick()
        awaitText("コピー")
        compose.waitForIdle()
        assertEquals(before, requests())
        failNextSearch = true
        compose.onNodeWithText("コピー").performClick()
        awaitText("再試行")
        compose.onNodeWithText("再試行").performClick()
        awaitText("Book 100")
        assertEquals(listOf(0 to 30, 0 to 30), requests().drop(before.size))
        compose.onNodeWithText("Book 100").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasSetTextAction() and hasText("Book 100")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Circle A").assertIsDisplayed()
    }

    @Test
    fun sortingRestartsAtTheTopAndKeepsTheSelectedOrderAcrossScreens() {
        start()
        reachSecondPage()
        scrollTo(45)
        compose.onNodeWithContentDescription("並び替え").performClick()
        compose.onNodeWithText("登録日時（新しい順）").assertIsSelected()
        compose.onNodeWithText("タイトル（昇順）").performClick()
        awaitText("Book 0")
        compose.onNodeWithText("Book 0").assertIsDisplayed()
        assertEquals(DoujinshiSortKey.TITLE_ASC, LibrarySortPreference.from(sortPreferences).sortKey)

        scrollTo(12)
        compose.onNodeWithContentDescription("同人誌を検索する").performClick()
        awaitText("Book 0")
        compose.onNode(hasSetTextAction()).performTextInput("Book 1")
        closeSoftKeyboard()
        compose.onNodeWithContentDescription("並び替え").performClick()
        compose.onNodeWithText("タイトル（昇順）").assertIsSelected()
        compose.onNodeWithText("タイトル（降順）").performClick()
        awaitText("Book 19")
        compose.onNode(hasSetTextAction()).assertTextEquals("Book 1")
        compose.onNodeWithText("Book 19").assertIsDisplayed()
        pressBack()
        awaitText("Book 99")
        compose.onNodeWithText("Book 99").assertIsDisplayed()
        compose.onNodeWithContentDescription("並び替え").performClick()
        compose.onNodeWithText("タイトル（降順）").assertIsSelected()
        assertEquals(DoujinshiSortKey.TITLE_DESC, LibrarySortPreference.from(sortPreferences).sortKey)
    }

    @Test
    fun topLoadsAll101BooksFromInitiallyEmptyStateAndStopsAtTheEnd() {
        start()
        reachSecondPage()
        scrollTo(59); compose.waitUntil(10_000) { requests().any { it.first == 2 } }
        scrollTo(89); compose.waitUntil(10_000) { requests().any { it.first == 3 } }
        scrollTo(100)
        compose.onNodeWithText("Book 0").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(1, 2, 3), requests().map { it.first }.filter { it > 0 }) }
    }

    @Test
    fun topEditBeyondFirstPageRefreshesDetailAndReturnsToTheSameScrollAnchor() {
        start(); reachSecondPage(); scrollTo(45)
        val before = compose.onNodeWithText("Book 55").fetchSemanticsNode().boundsInRoot.top
        editTitle("Book 55", "Edited on page two")
        pressBack()
        awaitText("Edited on page two")
        compose.onNodeWithText("Edited on page two").assertIsDisplayed()
        val after = compose.onNodeWithText("Edited on page two").fetchSemanticsNode().boundsInRoot.top
        assertEquals(before, after, 2f)
        assertTrue(requests().any { it.second == 60 })
        scrollTo(59); compose.waitUntil(10_000) { requests().any { it.first == 2 } }
        scrollTo(89); compose.waitUntil(10_000) { requests().any { it.first == 3 } }
        scrollTo(100); compose.onNodeWithText("Book 0").assertIsDisplayed()
    }

    @Test
    fun searchEditKeepsTheFilterAndSecondPageScrollPosition() {
        start()
        compose.onNodeWithContentDescription("同人誌を検索する").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Book")
        compose.waitForIdle(); reachSecondPage(); scrollTo(45)
        val before = compose.onNodeWithText("Book 55").fetchSemanticsNode().boundsInRoot.top
        editTitle("Book 55", "Book updated")
        pressBack()
        awaitText("Book updated")
        compose.onNodeWithText("Book updated").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertTextEquals("Book")
        val after = compose.onNodeWithText("Book updated").fetchSemanticsNode().boundsInRoot.top
        assertEquals(before, after, 2f)
    }

    @Test
    fun changedCoverUriReachesTopSearchAndCircleBindings() = runBlocking(Dispatchers.Main) {
        withTimeout(15_000) {
            val id = DoujinshiId("book-055")
            val original = requireNotNull(repository.get(id))
            repository.update(original.copy(imagePaths = listOf("file:///old-cover.png")))
            val db = Database(driver)
            val top = TopViewModel(repository)
            val search = SearchViewModel(DoujinshiSearchSpec(), repository, circles,
                AuthorRepositoryImpl(db.authorQueries), TagRepositoryImpl(db.tagQueries), EventRepositoryImpl(db.eventQueries))
            val circle = CircleDetailViewModel(circleA.id, circles, repository)
            top.load()
            top.uiState.first { !it.refreshing && it.bindingModel.list.size == 30 }
            search.bindingModel.first { !it.refreshing && it.searchResult.size == 30 }
            circle.uiState.first { !it.refreshing && it.bindingModel.list.size == 30 }
            top.loadMore(); search.loadMore(); circle.loadMore()
            top.uiState.first { !it.loadingMore && it.bindingModel.list.size == 60 }
            search.bindingModel.first { !it.loadingMore && it.searchResult.size == 60 }
            circle.uiState.first { !it.loadingMore && it.bindingModel.list.size == 60 }
            assertEquals("file:///old-cover.png", top.uiState.value.bindingModel.list.first { it.id == id }.image.toString())
            repository.update(original.copy(imagePaths = listOf("file:///new-cover.png")))
            top.load(); search.refresh(); circle.load()
            top.uiState.first { !it.refreshing }
            search.bindingModel.first { !it.refreshing }
            circle.uiState.first { !it.refreshing }
            assertEquals("file:///new-cover.png", top.uiState.value.bindingModel.list.first { it.id == id }.image.toString())
            assertEquals("file:///new-cover.png", search.bindingModel.value.searchResult.first { it.id == id }.image.toString())
            assertEquals("file:///new-cover.png", circle.uiState.value.bindingModel.list.first { it.id == id }.image.toString())
        }
    }

    @Test
    fun failedAppendShowsRetryAndContinuesFromTheSamePage() {
        start()
        failNextSearch = true
        scrollTo(29)
        compose.waitUntil(10_000) { requests().any { it.first == 1 } }
        scrollTo(30)
        compose.onNodeWithText("再試行").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { requests().count { it.first == 1 } == 2 }
        compose.waitForIdle()
        scrollTo(30)
        compose.onNodeWithText("Book 70").assertIsDisplayed()
        compose.onNodeWithText("再試行").assertDoesNotExist()
    }

    @Test
    fun circleEditRemovesMovedBookAndKeepsSecondPageAnchor() {
        start()
        compose.onNodeWithText("Book 100").performClick()
        compose.onNodeWithText("Circle A").performClick()
        reachSecondPage(); scrollTo(45)
        val before = compose.onNodeWithText("Book 55").fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithText("Book 55").performClick()
        // Save a changed membership and cover while the real navigation stack is on detail.
        runBlocking {
            val book = requireNotNull(repository.get(DoujinshiId("book-054")))
            repository.update(book.copy(circle = circleB, imagePaths = listOf("file:///new-cover.png")))
        }
        compose.onNodeWithText("編集").performClick()
        compose.onNode(hasText("Book 55") and hasSetTextAction()).performTextReplacement("Circle book updated")
        compose.onNodeWithText("保存").performClick()
        awaitText("この本のサークルを変更")
        closeSoftKeyboard()
        pressBack()
        awaitText("サークル名を一括変更")
        awaitText("Circle book updated")
        compose.onNodeWithText("Circle book updated").assertIsDisplayed()
        compose.onNodeWithText("Book 54").assertDoesNotExist()
        val after = compose.onNodeWithText("Circle book updated").fetchSemanticsNode().boundsInRoot.top
        assertEquals(before, after, 2f)
        assertTrue(requests().any { it.second == 60 })
    }
    @Test
    fun searchMetadataFailureShowsRetryAndRecoversWithoutLosingTheFilter() {
        val db = Database(driver)
        val events = EventRepositoryImpl(db.eventQueries)
        val event = Event(EventId("selected-event"), "Selected event", null)
        runBlocking {
            events.save(event)
            val original = requireNotNull(repository.get(DoujinshiId("book-100")))
            repository.update(original.copy(event = event))
        }
        val failMetadata = java.util.concurrent.atomic.AtomicBoolean(true)
        val observed = object : EventRepository by events {
            override suspend fun getOrNull(id: EventId): Event? {
                check(Looper.myLooper() != Looper.getMainLooper())
                if (failMetadata.get()) error("temporary metadata failure")
                return events.getOrNull(id)
            }
        }
        val spec = DoujinshiSearchSpec(event = event.id)
        val vm = runBlocking(Dispatchers.Main) {
            SearchViewModel(spec, repository, circles, AuthorRepositoryImpl(db.authorQueries),
                TagRepositoryImpl(db.tagQueries), observed)
        }
        compose.setContent { SearchPage(spec, rememberNavController(), vm) }
        awaitText("再試行")
        compose.onNodeWithText("Book 100").assertIsDisplayed()
        failMetadata.set(false)
        compose.onNodeWithText("再試行").performClick()
        compose.waitUntil(10_000) { vm.bindingModel.value.event == event && vm.bindingModel.value.loadError == null }
        compose.onNodeWithText("再試行").assertDoesNotExist()
        compose.onNodeWithText("Book 100").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(DoujinshiId("book-100")), vm.bindingModel.value.searchResult.map { it.id }) }
    }

}
