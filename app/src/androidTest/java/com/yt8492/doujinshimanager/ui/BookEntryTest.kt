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
    private lateinit var circles: CircleRepositoryImpl
    private lateinit var authors: AuthorRepositoryImpl
    private lateinit var tags: TagRepositoryImpl
    private lateinit var events: EventRepositoryImpl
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
        circles = CircleRepositoryImpl(db.circleQueries)
        authors = AuthorRepositoryImpl(db.authorQueries)
        tags = TagRepositoryImpl(db.tagQueries)
        events = EventRepositoryImpl(db.eventQueries)
        overrides = module {
            single { LibrarySortPreference() }
            single<DoujinshiRepository> { books }
            single<CircleRepository> { circles }
            single<AuthorRepository> { authors }
            single<TagRepository> { tags }
            single<EventRepository> { events }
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

    private fun openRegistration() {
        awaitText("ベッドの下")
        compose.onNodeWithContentDescription("同人誌を登録する").performClick()
        awaitText("登録")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("新しい本")
        closeSoftKeyboard()
    }

    private fun addTag(name: String) {
        val suggestion = compose.onNodeWithContentDescription("タグ「$name」を追加")
        suggestion.performScrollTo().performClick()
        suggestion.assertDoesNotExist()
        compose.onNode(hasText(name) and hasStateDescription("選択済み")).assertIsNotEnabled()
        compose.onNodeWithContentDescription("タグ「$name」を外す").assertExists()
    }

    private fun tagFilter(name: String): SemanticsNodeInteraction {
        val matcher = hasContentDescription("タグ「$name」で絞り込む")
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNode(matcher)
    }

    private fun selectSuggestion(field: SemanticsMatcher, name: String) {
        compose.onNode(hasSetTextAction() and field).performScrollTo().performTextInput(name)
        val option = hasText(name) and hasAnyAncestor(isPopup())
        compose.waitUntilExactlyOneExists(option, 10_000)
        compose.onNode(option).performClick()
        closeSoftKeyboard()
    }

    @Test
    fun registrationCanSelectAnExactTagBeyondTenPrefixMatches() {
        val tag = Tag.create("x%z")
        runBlocking {
            repeat(10) { tags.save(Tag.create("X%Z$it")) }
            tags.save(tag)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openRegistration()
            selectSuggestion(hasText("タグ"), tag.name)
            compose.onNodeWithText("登録").performClick()
            awaitText("ベッドの下")
            runBlocking { assertEquals(listOf(tag), books.search().list.single().tags) }
        }
    }

    @Test
    fun editingCanSelectAnExactCircleAndEventBeyondTenPrefixMatches() {
        val circle = Circle.create("x_z")
        val event = Event.create("x!", term = null)
        runBlocking {
            repeat(10) {
                circles.save(Circle.create("X_Z$it"))
                events.save(Event.create("X!$it", term = null))
            }
            books.save(first)
            books.save(second.copy(circle = circle, event = event))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            edit(first.title)
            selectSuggestion(hasText("サークル名"), circle.name)
            selectSuggestion(hasText("イベント名"), event.name)
            save()
            runBlocking {
                val saved = requireNotNull(books.get(first.id))
                assertEquals(circle, saved.circle)
                assertEquals(event, saved.event)
            }
        }
    }

    @Test
    fun searchCanSelectAnAuthorWithAnUnderscoreAfterTenSimilarNames() {
        val author = Author.create("X_Z")
        runBlocking {
            books.save(first.copy(authors = List(10) { Author.create("X${it}Z") }))
            books.save(second.copy(authors = listOf(author)))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitText(first.title)
            compose.onNodeWithContentDescription("同人誌を検索する").performClick()
            compose.onNodeWithContentDescription("絞り込み").performClick()
            selectSuggestion(hasContentDescription("絞り込む作者名"), author.name)
            compose.onNodeWithContentDescription("作者名の絞り込み「X_Z」を解除").assertExists()
            compose.onNodeWithContentDescription("絞り込みを閉じる").performClick()
            compose.waitUntilDoesNotExist(hasText(first.title), 10_000)
            awaitText(second.title)
        }
    }

    @Test
    fun registerWithBothSuggestionsAndAFreeTagReusesExistingTags() {
        val novel = Tag.create("小説")
        runBlocking { tags.save(novel) }
        ActivityScenario.launch(MainActivity::class.java).use {
            openRegistration()
            addTag("小説")
            addTag("漫画")
            compose.onNode(hasSetTextAction() and hasText("タグ")).performScrollTo().performTextInput("旅行記")
            closeSoftKeyboard()
            compose.onNodeWithContentDescription("タグを追加").performScrollTo().performClick()
            compose.onNodeWithContentDescription("タグ「旅行記」を外す").assertExists()
            runBlocking { assertEquals(listOf(novel), tags.getAll()) }
            compose.onNodeWithText("登録").performClick()
            awaitText("ベッドの下")
            runBlocking {
                val saved = books.search().list.single().tags
                assertEquals(listOf("小説", "漫画", "旅行記"), saved.map { it.name })
                assertEquals(novel, saved.first())
                assertEquals(3, tags.getAll().size)
            }
        }
    }

    @Test
    fun tappingTheSameSuggestionPositionTwiceDoesNotAddTheNextTag() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openRegistration()
            val novel = compose.onNodeWithContentDescription("タグ「小説」を追加")
            val manga = compose.onNodeWithContentDescription("タグ「漫画」を追加")
            novel.performScrollTo()
            val position = novel.fetchSemanticsNode().boundsInRoot.center
            val mangaPosition = manga.fetchSemanticsNode().boundsInRoot.center
            compose.onRoot().performTouchInput { click(position) }
            compose.onNodeWithContentDescription("タグ「小説」を外す").assertExists()
            compose.onRoot().performTouchInput { click(position) }
            assertEquals(mangaPosition, manga.fetchSemanticsNode().boundsInRoot.center)
            manga.assertIsEnabled()
            compose.onNodeWithText("登録").performClick()
            awaitText("ベッドの下")
            runBlocking {
                assertEquals(listOf("小説"), books.search().list.single().tags.map { it.name })
            }
        }
    }

    @Test
    fun removingTheOnlySuggestionAllowsRegistrationWithoutTags() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openRegistration()
            addTag("漫画")
            compose.onNodeWithContentDescription("タグ「漫画」を外す").performScrollTo().performClick()
            compose.onNodeWithContentDescription("タグ「漫画」を追加").assertExists()
            compose.onNodeWithText("登録").performClick()
            awaitText("ベッドの下")
            runBlocking {
                assertEquals(emptyList<Tag>(), books.search().list.single().tags)
                assertEquals(emptyList<Tag>(), tags.getAll())
            }
        }
    }

    @Test
    fun editingAnExistingBookKeepsFreeTagsAndEnablesOnlyMissingSuggestions() {
        val custom = Tag.create("創作")
        val manga = Tag.create("漫画")
        val novel = Tag.create("小説")
        runBlocking {
            books.save(first.copy(tags = listOf(custom, manga)))
            books.save(second.copy(tags = listOf(novel)))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            edit(first.title)
            compose.onNode(hasText("漫画") and hasStateDescription("選択済み")).assertIsNotEnabled()
            addTag("小説")
            compose.onNodeWithContentDescription("タグ「漫画」を外す").performScrollTo().performClick()
            compose.onNodeWithContentDescription("タグ「漫画」を追加").assertExists()
            save()
            runBlocking {
                assertEquals(listOf(custom, novel), books.get(first.id)?.tags)
                assertEquals(listOf(novel), books.get(second.id)?.tags)
                assertEquals(3, tags.getAll().size)
            }
        }
    }

    @Test
    fun detailAndSearchUseTheSameTagsAndCanFilterMixedBooks() {
        val novel = Tag(TagId("z"), "小説")
        val sameName = Tag(TagId("a"), "小説")
        val manga = Tag.create("漫画")
        val mixed = first.copy(id = DoujinshiId("mixed"), title = "合同誌", tags = listOf(sameName, manga))
        runBlocking {
            tags.save(novel)
            tags.save(sameName)
            books.save(first.copy(tags = listOf(novel)))
            books.save(second.copy(tags = listOf(manga)))
            books.save(mixed)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitText(first.title)
            compose.onNodeWithText(first.title).performClick()
            compose.onNodeWithText("小説").performClick()
            awaitText(mixed.title)
            compose.onNodeWithText(first.title).assertExists()
            compose.onNodeWithText(second.title).assertDoesNotExist()
            compose.onNodeWithContentDescription("絞り込み").performClick()
            val byManga = tagFilter("漫画")
            compose.onNode(hasText("小説") and hasStateDescription("選択済み")).assertIsNotEnabled()
            byManga.performScrollTo().performClick()
            compose.onNodeWithContentDescription("タグの絞り込み「漫画」を解除").assertExists()
            compose.onNodeWithContentDescription("絞り込みを閉じる").performClick()
            awaitText(mixed.title)
            compose.onNodeWithText(first.title).assertDoesNotExist()
            compose.onNodeWithText(second.title).assertDoesNotExist()
        }
    }

    @Test
    fun typedSuggestionsExcludeTheSelectedTagEvenWhenItsIdDiffers() {
        val novel = Tag(TagId("z"), "小説")
        runBlocking {
            tags.save(novel)
            tags.save(Tag(TagId("a"), "小説"))
            tags.save(Tag.create("小説集"))
            books.save(first.copy(tags = listOf(novel)))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitText(first.title)
            compose.onNodeWithText(first.title).performClick()
            compose.onNodeWithText("小説").performClick()
            awaitText(first.title)
            compose.onNodeWithContentDescription("絞り込み").performClick()
            compose.onNodeWithContentDescription("絞り込むタグ名").performScrollTo().performTextInput("小説")
            val inMenu = hasAnyAncestor(isPopup())
            val other = hasText("小説集") and inMenu
            compose.waitUntil(10_000) { compose.onAllNodes(other).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText("小説") and inMenu).assertDoesNotExist()
            compose.onNode(other).performClick()
            compose.onNodeWithContentDescription("タグの絞り込み「小説」を解除").assertExists()
            compose.onNodeWithContentDescription("タグの絞り込み「小説集」を解除").assertExists()
        }
    }

    @Test
    fun copyPickerOffersOnlySavedTagsAndKeepsTheSelectedBooksTags() {
        val novel = Tag(TagId("z"), "小説")
        val unused = Tag(TagId("a"), "小説")
        runBlocking {
            tags.save(novel)
            tags.save(unused)
            books.save(first.copy(tags = listOf(novel)))
            books.save(second)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openRegistration()
            compose.onNodeWithText("コピー").performClick()
            awaitText(second.title)
            compose.onNodeWithContentDescription("絞り込み").performClick()
            val byNovel = tagFilter("小説")
            compose.onNodeWithContentDescription("タグ「漫画」で絞り込む").assertDoesNotExist()
            byNovel.performScrollTo().performClick()
            compose.onNodeWithContentDescription("絞り込みを閉じる").performClick()
            awaitText(first.title)
            compose.onNodeWithText(second.title).assertDoesNotExist()
            compose.onNodeWithText(first.title).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(first.title) and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("タグ「小説」を外す").assertExists()
            compose.onNodeWithContentDescription("タグ「小説」を追加").assertDoesNotExist()
            compose.onNodeWithContentDescription("タグ「漫画」を追加").assertExists()
            runBlocking { assertEquals(setOf(novel, unused), tags.getAll().toSet()) }
        }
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
