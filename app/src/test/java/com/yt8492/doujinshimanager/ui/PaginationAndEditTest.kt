package com.yt8492.doujinshimanager.ui

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.shared.domain.model.*
import com.yt8492.doujinshimanager.shared.domain.repository.DoujinshiRepository
import com.yt8492.doujinshimanager.shared.domain.repository.TagRepository
import com.yt8492.doujinshimanager.shared.infra.repository.*
import com.yt8492.doujinshimanager.ui.circledetail.CircleDetailViewModel
import com.yt8492.doujinshimanager.ui.detail.DetailViewModel
import com.yt8492.doujinshimanager.ui.edit.EditViewModel
import com.yt8492.doujinshimanager.ui.lib.DoujinshiLoadError
import com.yt8492.doujinshimanager.ui.lib.DoujinshiPageState
import com.yt8492.doujinshimanager.ui.lib.DoujinshiPager
import com.yt8492.doujinshimanager.ui.lib.LibrarySortPreference
import com.yt8492.doujinshimanager.ui.lib.PopBackDestination
import com.yt8492.doujinshimanager.ui.register.DoujinshiPickerViewModel
import com.yt8492.doujinshimanager.ui.register.RegisterViewModel
import com.yt8492.doujinshimanager.ui.search.SearchViewModel
import com.yt8492.doujinshimanager.ui.top.TopViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PaginationAndEditTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var db: Database
    private lateinit var repository: DoujinshiRepositoryImpl
    private lateinit var circles: CircleRepositoryImpl
    private lateinit var authors: AuthorRepositoryImpl
    private lateinit var tags: TagRepositoryImpl
    private lateinit var events: EventRepositoryImpl
    private val circleA = Circle(CircleId("circle-a"), "Circle A")
    private val circleB = Circle(CircleId("circle-b"), "Circle B")
    private val eventA = Event(EventId("event-a"), "Event A", null)
    private val eventB = Event(EventId("event-b"), "Event B", null)

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.create(driver)
        db = Database(driver)
        repository = DoujinshiRepositoryImpl(db.doujinshiQueries)
        circles = CircleRepositoryImpl(db.circleQueries)
        authors = AuthorRepositoryImpl(db.authorQueries)
        tags = TagRepositoryImpl(db.tagQueries)
        events = EventRepositoryImpl(db.eventQueries)
    }

    @After
    fun tearDown() { driver.close(); Dispatchers.resetMain() }

    private fun book(index: Int) = Doujinshi(
        id = DoujinshiId("book-%03d".format(index)), title = "Book $index", circle = null,
        authors = emptyList(), tags = emptyList(), event = null, pubDate = null,
        imagePaths = emptyList(), createdAt = Instant.parse("2026-10-17T00:00:00Z"),
    )

    private suspend fun seed(count: Int) {
        // Insert out of ID order with equal timestamps: ordering must not depend on row insertion.
        ((0 until count).filter { it % 2 == 0 } + (0 until count).filter { it % 2 == 1 })
            .forEach { repository.save(book(it)) }
    }

    private fun search(spec: DoujinshiSearchSpec = DoujinshiSearchSpec(), repo: DoujinshiRepository = repository) =
        SearchViewModel(spec, repo, circles, authors, tags, events, Dispatchers.Main)

    private fun edit(id: DoujinshiId) = EditViewModel(id, circles, authors, tags, events, repository)

    @Test
    fun repositoryPaginates101TiedTimestampsWithoutMissingOrDuplicateBooks() = runTest {
        seed(101)
        val results = (0..3).map { repository.search(page = it) }
        assertEquals(listOf(30, 30, 30, 11), results.map { it.list.size })
        assertEquals(listOf(true, true, true, false), results.map { it.hasNextPage })
        assertEquals((100 downTo 0).map { book(it).id }, results.flatMap { it.list }.map { it.id })
        assertTrue(repository.search(page = 4).list.isEmpty())
    }

    @Test
    fun allSortOrdersApplyBeforePaginationWithUnsetFieldsLast() = runTest {
        circles.save(circleA)
        circles.save(circleB)
        val early = LocalDate.parse("2025-01-01")
        val late = LocalDate.parse("2026-01-01")
        val middle = Instant.parse("2026-10-17T00:00:00.500Z")
        val newest = Instant.parse("2026-10-18T00:00:00Z")
        repository.save(book(0).copy(title = "Book b", circle = circleB, pubDate = early, createdAt = middle))
        repository.save(book(1).copy(title = "Book A", pubDate = late, createdAt = newest))
        repository.save(book(2).copy(title = "Book C", circle = circleA))
        repository.save(book(3).copy(title = "Book b", circle = circleB, pubDate = early, createdAt = middle))
        repository.save(book(4).copy(title = "Other", createdAt = newest))

        val orders = mapOf(
            DoujinshiSortKey.CREATED_DESC to listOf(1, 3, 0, 2),
            DoujinshiSortKey.CREATED_ASC to listOf(2, 3, 0, 1),
            DoujinshiSortKey.TITLE_ASC to listOf(1, 3, 0, 2),
            DoujinshiSortKey.TITLE_DESC to listOf(2, 3, 0, 1),
            DoujinshiSortKey.CIRCLE_ASC to listOf(2, 3, 0, 1),
            DoujinshiSortKey.CIRCLE_DESC to listOf(3, 0, 2, 1),
            DoujinshiSortKey.PUB_ASC to listOf(3, 0, 1, 2),
            DoujinshiSortKey.PUB_DESC to listOf(1, 3, 0, 2),
        )
        for (key in DoujinshiSortKey.entries) {
            val spec = DoujinshiSearchSpec(keyword = "Book", sortKey = key)
            val first = repository.search(spec, page = 0, size = 2)
            val second = repository.search(spec, page = 1, size = 2)
            assertTrue(first.hasNextPage)
            assertFalse(second.hasNextPage)
            assertEquals(key.name, orders.getValue(key).map { book(it).id }, (first.list + second.list).map { it.id })
        }
    }

    @Test
    fun saveStoresUtcTimestampsWithNineFractionalDigits() = runTest {
        val cases = listOf(
            "2024-08-13T00:00:00+09:00" to "2024-08-12T15:00:00.000000000Z",
            "2024-08-12T15:00:00.123Z" to "2024-08-12T15:00:00.123000000Z",
            "2024-08-12T15:00:00.000001Z" to "2024-08-12T15:00:00.000001000Z",
            "2024-08-12T15:00:00.123456789Z" to "2024-08-12T15:00:00.123456789Z",
        )
        cases.forEachIndexed { index, (input, expected) ->
            val item = book(index).copy(createdAt = Instant.parse(input))
            repository.save(item)
            assertEquals(expected, db.doujinshiQueries.findById(item.id.value).executeAsOne().created_at)
        }
    }

    @Test
    fun registrationSortRespectsSubMillisecondTimestampsAndLegacyOffsets() = runTest {
        val instants = listOf(
            "2024-08-12T14:59:59.999999999Z",
            "2024-08-13T00:00:00+09:00", // 初期のDBマイグレーションで使われた形式
            "2024-08-12T15:00:00Z",
            "2024-08-12T10:00:00.000000001-05:00",
            "2024-08-12T15:00:00.000001Z",
            "2024-08-13T00:00:00.000001001+09:00",
            "2024-08-12T16:00:00Z",
            "2024-08-12T16:00:00.000001Z",
            "2024-08-12T16:00:00.000002Z",
            "2024-08-12T16:00:00.000002001Z",
        ).map(Instant::parse)
        instants.forEachIndexed { index, instant ->
            repository.save(book(index).copy(createdAt = instant))
        }
        for (key in listOf(DoujinshiSortKey.CREATED_ASC, DoujinshiSortKey.CREATED_DESC)) {
            val order = if (key == DoujinshiSortKey.CREATED_ASC) {
                compareBy<Int> { instants[it] }
            } else {
                compareByDescending<Int> { instants[it] }
            }
            val expected = instants.indices.sortedWith(order.thenByDescending { it })
            for (keyword in listOf(null, "Book")) {
                val spec = DoujinshiSearchSpec(keyword = keyword, sortKey = key)
                val rows = (0..instants.lastIndex / 2).flatMap { repository.search(spec, page = it, size = 2).list }
                assertEquals(expected.map { book(it).id }, rows.map { it.id })
                assertEquals(expected.map { instants[it] }, rows.map { it.createdAt })
            }
        }
    }

    @Test
    fun tagFilterOptionsUseExactSavedTagsAndRefreshWhenReopened() = runTest {
        val search = search()
        val picker = DoujinshiPickerViewModel(repository, circles, authors, tags, events, Dispatchers.Main)
        assertTrue(search.tagFilterOptions.first().isEmpty())
        assertTrue(tags.getAll().isEmpty())

        val novel = Tag(TagId("a"), "小説")
        val manga = Tag.create("漫画")
        repeat(12) { tags.save(Tag.create("Other $it")) }
        tags.save(Tag.create("漫画研究"))
        tags.save(Tag(TagId("z"), "小説"))
        tags.save(novel)
        assertEquals(listOf(novel), search.tagFilterOptions.first())
        tags.save(manga)
        assertEquals(listOf(novel, manga), search.tagFilterOptions.first())
        assertEquals(listOf(novel, manga), picker.tagFilterOptions.first())
        assertEquals(16, tags.getAll().size)
    }

    @Test
    fun aSuggestionReadFailureDoesNotBlockSearchOrTheNextAttempt() = runTest {
        val manga = Tag.create("漫画")
        repository.save(book(0).copy(tags = listOf(manga)))
        var fail = true
        val flaky = object : TagRepository by tags {
            override suspend fun findByName(tagName: String): Tag? {
                if (fail) error("Tag lookup failed")
                return tags.findByName(tagName)
            }
        }
        val vm = SearchViewModel(DoujinshiSearchSpec(), repository, circles, authors, flaky, events, Dispatchers.Main)
        assertTrue(vm.tagFilterOptions.first().isEmpty())
        advanceUntilIdle()
        assertEquals(book(0).id, vm.bindingModel.value.searchResult.single().id)
        fail = false
        assertEquals(listOf(manga), vm.tagFilterOptions.first())
    }

    @Test
    fun tagFiltersMatchBothKindsOfBooksAndCombineWithOtherTags() = runTest {
        val novel = Tag.create("小説")
        val manga = Tag.create("漫画")
        val custom = Tag.create("創作")
        repository.save(book(0).copy(tags = listOf(novel, custom)))
        repository.save(book(1).copy(tags = listOf(manga)))
        repository.save(book(2).copy(tags = listOf(novel, manga)))
        repository.save(book(3))
        val vm = search()
        fun matches() = vm.bindingModel.value.searchResult.map { it.id }.toSet()
        vm.onSelectTag(novel)
        vm.onSelectTag(novel)
        advanceUntilIdle()
        assertEquals(listOf(novel), vm.bindingModel.value.tags)
        assertEquals(setOf(book(0).id, book(2).id), matches())
        vm.onSelectTag(manga)
        advanceUntilIdle()
        assertEquals(setOf(book(2).id), matches())
        vm.onDeleteTag(novel)
        advanceUntilIdle()
        assertEquals(setOf(book(1).id, book(2).id), matches())
        vm.onDeleteTag(manga)
        vm.onSelectTag(custom)
        advanceUntilIdle()
        assertEquals(setOf(book(0).id), matches())
        vm.onDeleteTag(custom)
        advanceUntilIdle()
        assertEquals(4, matches().size)
    }

    @Test
    fun tagSearchMatchesNamesAcrossIdsAndRequiresEveryRequestedTag() = runTest {
        val novel = Tag(TagId("a"), "小説")
        val otherNovel = Tag(TagId("z"), "小説")
        val manga = Tag.create("漫画")
        tags.save(novel)
        tags.save(otherNovel)
        repository.save(book(0).copy(tags = listOf(novel)))
        repository.save(book(1).copy(tags = listOf(otherNovel, manga)))
        repository.save(book(2).copy(tags = listOf(manga, Tag.create("小説集"))))
        repository.save(book(3).copy(tags = listOf(novel, otherNovel)))

        suspend fun matches(vararg filters: TagId) =
            repository.search(DoujinshiSearchSpec(tags = filters.toList())).list.map { it.id }

        val novels = listOf(book(3).id, book(1).id, book(0).id)
        assertEquals(novels, matches(novel.id))
        assertEquals(novels, matches(otherNovel.id))
        assertEquals(novels, matches(novel.id, otherNovel.id))
        assertEquals(listOf(book(1).id), matches(novel.id, manga.id))
        assertTrue(matches(novel.id, TagId("missing")).isEmpty())
        repository.delete(book(0).id)
        repository.delete(book(3).id)
        assertEquals(listOf(book(1).id), matches(novel.id))
        assertEquals(listOf(otherNovel, manga), repository.get(book(1).id)?.tags)
    }

    @Test
    fun sameNameCannotAddAnotherFilterInSearchOrCopyPicker() = runTest {
        val novel = Tag(TagId("a"), "小説")
        val otherNovel = Tag(TagId("z"), "小説")
        val manga = Tag.create("漫画")
        tags.save(novel)
        tags.save(otherNovel)
        repository.save(book(0).copy(tags = listOf(novel)))
        repository.save(book(1).copy(tags = listOf(otherNovel, manga)))
        repository.save(book(2).copy(tags = listOf(manga)))
        val search = search()
        val picker = DoujinshiPickerViewModel(repository, circles, authors, tags, events, Dispatchers.Main)
        picker.showDialog()
        search.onSelectTag(search.tagFilterOptions.first().first())
        picker.onSelectTag(picker.tagFilterOptions.first().first())
        advanceUntilIdle()
        search.onSelectTag(otherNovel)
        picker.onSelectTag(otherNovel)
        advanceUntilIdle()
        for (model in listOf(search.bindingModel.value, picker.bindingModel.value)) {
            assertEquals(listOf(novel), model.tags)
            assertEquals(listOf(book(1).id, book(0).id), model.searchResult.map { it.id })
        }
        search.onSelectTag(manga)
        picker.onSelectTag(manga)
        advanceUntilIdle()
        assertEquals(book(1).id, search.bindingModel.value.searchResult.single().id)
        assertEquals(book(1).id, picker.bindingModel.value.searchResult.single().id)
    }

    @Test
    fun pickerLoadsOnDemandAndDiscardsStalePagesAfterFilteringAndClosing() = runTest {
        seed(101)
        val controlled = ControlledRepository(repository)
        val picker = DoujinshiPickerViewModel(controlled, circles, authors, tags, events, Dispatchers.Main)
        advanceUntilIdle()
        assertTrue(controlled.calls.isEmpty())
        picker.showDialog()
        advanceUntilIdle()
        assertEquals(DoujinshiSearchSpec(), controlled.calls.single().first)
        val gate = CompletableDeferred<Unit>()
        controlled.gate = gate
        repeat(3) { picker.loadMore() }
        runCurrent()
        assertTrue(picker.bindingModel.value.loadingMore)
        picker.onInputTitle("Book 100")
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 0), controlled.calls.map { it.second })
        assertEquals(book(100).id, picker.bindingModel.value.searchResult.single().id)

        val pending = CompletableDeferred<Unit>()
        controlled.gate = pending
        picker.onInputTitle("Book 1")
        runCurrent()
        picker.onDismissDialog()
        pending.complete(Unit)
        advanceUntilIdle()
        assertFalse(picker.bindingModel.value.refreshing)
        assertTrue(picker.bindingModel.value.searchResult.isEmpty())
        controlled.fail = true
        picker.showDialog()
        advanceUntilIdle()
        assertEquals(DoujinshiLoadError.REFRESH, picker.bindingModel.value.loadError)
        picker.retry()
        advanceUntilIdle()
        assertEquals("Book 1", controlled.calls.last().first.keyword)
        picker.onItemPicked()
        assertTrue(picker.bindingModel.value.searchResult.isEmpty())
        assertFalse(picker.isShow.value)
        picker.showDialog()
        advanceUntilIdle()
        assertEquals(DoujinshiSearchSpec(), controlled.calls.last().first)
        assertEquals(30, picker.bindingModel.value.searchResult.size)
    }

    @Test
    fun changingSortDiscardsPendingAppendAndResetsOnlyWhenTheOrderChanges() = runTest {
        seed(101)
        val controlled = ControlledRepository(repository)
        val saved = mutableListOf<DoujinshiSortKey>()
        val preference = LibrarySortPreference { saved.add(it) }
        val vm = TopViewModel(controlled, Dispatchers.Main, preference)
        vm.load()
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        controlled.gate = gate
        vm.loadMore()
        runCurrent()

        vm.onSortChange(DoujinshiSortKey.TITLE_ASC)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        val sorted = (0..100).map(::book).sortedBy { it.title }
        assertEquals(0, vm.uiState.value.bindingModel.page)
        assertEquals(sorted.take(30).map { it.id }, vm.uiState.value.bindingModel.list.map { it.id })
        vm.loadMore()
        advanceUntilIdle()
        vm.onSortChange(DoujinshiSortKey.TITLE_ASC)
        advanceUntilIdle()
        assertEquals(listOf(DoujinshiSortKey.TITLE_ASC), saved)
        assertEquals(listOf(0, 1, 2, 0, 1), controlled.calls.map { it.second })
        assertEquals(sorted.take(60).map { it.id }, vm.uiState.value.bindingModel.list.map { it.id })
        vm.load()
        advanceUntilIdle()
        assertEquals(DoujinshiSortKey.TITLE_ASC, controlled.calls.last().first.sortKey)
        assertEquals(60, controlled.calls.last().third)
    }

    @Test
    fun sortIsSharedWithSearchAndPreservesFiltersAcrossRetryAndResume() = runTest {
        circles.save(circleA)
        for (i in 0..60) repository.save(book(i).copy(circle = circleA))
        repository.save(book(70))
        repository.save(book(71).copy(title = "Other", circle = circleA))
        val preference = LibrarySortPreference(DoujinshiSortKey.TITLE_ASC)
        val top = TopViewModel(repository, Dispatchers.Main, preference)
        top.load()
        advanceUntilIdle()
        top.loadMore()
        advanceUntilIdle()

        val spec = DoujinshiSearchSpec(keyword = "Book", circle = circleA.id)
        val controlled = ControlledRepository(repository)
        val search = SearchViewModel(spec, controlled, circles, authors, tags, events, Dispatchers.Main, preference)
        advanceUntilIdle()
        assertEquals(spec.copy(sortKey = DoujinshiSortKey.TITLE_ASC), controlled.calls.single().first)
        search.loadMore()
        advanceUntilIdle()
        controlled.fail = true
        search.onSortChange(DoujinshiSortKey.TITLE_DESC)
        advanceUntilIdle()
        assertEquals(DoujinshiLoadError.REFRESH, search.bindingModel.value.loadError)
        search.retry()
        advanceUntilIdle()
        assertEquals(0, search.bindingModel.value.page)
        assertEquals(30, search.bindingModel.value.searchResult.size)
        search.loadMore()
        advanceUntilIdle()
        search.refresh()
        advanceUntilIdle()
        assertEquals(spec.copy(sortKey = DoujinshiSortKey.TITLE_DESC), controlled.calls.last().first)
        val sorted = (0..60).map(::book).sortedByDescending { it.title }
        assertEquals(sorted.take(60).map { it.id }, search.bindingModel.value.searchResult.map { it.id })

        top.load()
        advanceUntilIdle()
        assertEquals(DoujinshiSortKey.TITLE_DESC, top.uiState.value.sortKey)
        assertEquals(0, top.uiState.value.bindingModel.page)
        assertEquals("Other", top.uiState.value.bindingModel.list.first().title)
    }

    @Test
    fun exactPageBoundariesAndEmptyDatabaseReportTheActualEnd() = runTest {
        for (count in listOf(0, 1, 29, 30, 31, 60, 90)) {
            repository.deleteAll()
            seed(count)
            val lastPage = ((count - 1).coerceAtLeast(0)) / 30
            val result = repository.search(page = lastPage)
            assertFalse("count=$count", result.hasNextPage)
            assertEquals(if (count == 0) 0 else (count - lastPage * 30), result.list.size)
        }
    }

    @Test
    fun searchHydratesAllRelationsAndKeepsTheFirstCoverAtPageBoundaries() = runTest {
        val author1 = Author(AuthorId("author-1"), "A1")
        val author2 = Author(AuthorId("author-2"), "A2")
        val tag1 = Tag(TagId("tag-1"), "T1")
        val tag2 = Tag(TagId("tag-2"), "T2")
        authors.save(author1); authors.save(author2); tags.save(tag1); tags.save(tag2)
        for (i in 0..30) repository.save(book(i).copy(
            authors = listOf(author1, author2), tags = listOf(tag1, tag2),
            imagePaths = listOf("cover-$i.png", "back-$i.png"),
        ))
        val result = repository.search(DoujinshiSearchSpec(authors = listOf(author1.id), tags = listOf(tag1.id, tag2.id)))
        assertEquals(30, result.list.size)
        result.list.forEach {
            assertEquals(setOf(author1, author2), it.authors.toSet())
            assertEquals(setOf(tag1, tag2), it.tags.toSet())
            assertEquals(listOf("cover-${it.title.substringAfter(' ')}.png", "back-${it.title.substringAfter(' ')}.png"), it.imagePaths)
        }
        assertEquals(1, repository.search(page = 1).list.size)
    }

    @Test
    fun editingReplacesOnlyTheChosenAssociationsAndKeepsOtherBooksIntact() = runTest {
        val first = Author(AuthorId("first"), "First")
        val second = Author(AuthorId("second"), "Second")
        val third = Author(AuthorId("third"), "Third")
        val tag = Tag(TagId("old"), "Original")
        val otherTag = Tag(TagId("other"), "Other")
        listOf(first, second, third).forEach { authors.save(it) }
        tags.save(tag)
        tags.save(otherTag)
        listOf(circleA, circleB).forEach { circles.save(it) }
        listOf(eventA, eventB).forEach { events.save(it) }
        val original = book(0).copy(
            authors = listOf(first, second), circle = circleA, tags = listOf(tag, otherTag), event = eventA,
        )
        val other = original.copy(id = book(1).id)
        repository.save(original)
        repository.save(other)
        val vm = edit(original.id)
        advanceUntilIdle()
        vm.onEnterAuthor(second, first.name)
        vm.onEnterTag(tag, "  ")
        advanceUntilIdle()
        assertEquals(original.authors, vm.bindingModel.value?.authors)
        assertEquals(original.tags, vm.bindingModel.value?.tags)
        vm.onEnterAuthor(first, third.name)
        vm.onEnterTag(tag, "Updated")
        vm.onChangeCircle(circleB.name)
        vm.onEnterEventName(eventB.name)
        advanceUntilIdle()
        assertEquals(original, repository.get(original.id))
        vm.onClickSave()
        advanceUntilIdle()
        val updated = requireNotNull(repository.get(original.id))
        assertEquals(listOf(third, second), updated.authors)
        assertEquals(listOf("Updated", "Other"), updated.tags.map { it.name })
        assertEquals(circleB, updated.circle)
        assertEquals(eventB, updated.event)
        assertEquals(other, repository.get(other.id))
    }

    @Test
    fun registrationTreatsWildcardsLiterallyAndCanCancelAnEventChange() = runTest {
        val vm = RegisterViewModel(circles, authors, tags, events, repository)
        authors.save(Author.create("ABC"))
        tags.save(Tag.create("ABC"))
        events.save(Event.create("ABC", term = null))
        events.save(eventA)
        vm.onInputTitle("New book")
        vm.onEnterAuthor(null, "A_C")
        vm.onEnterTag(null, "A%")
        vm.onSelectEvent(eventA)
        vm.onEnterEventName("A_C")
        advanceUntilIdle()
        assertTrue(vm.bindingModel.value.isShowEventDatePicker)
        vm.onDismiss()
        assertEquals(eventA, vm.bindingModel.value.event)
        assertTrue(vm.bindingModel.value.inputEvent.isEmpty())
        vm.onEnterAuthor(null, "A_C")
        vm.onEnterTag(null, "A%")
        advanceUntilIdle()
        vm.onClickRegister()
        advanceUntilIdle()
        val saved = repository.search().list.single()
        assertEquals("A_C", saved.authors.single().name)
        assertEquals("A%", saved.tags.single().name)
        assertEquals(eventA, saved.event)
    }

    @Test
    fun correctingAnEventNamePreservesItsDatesAndLeavesOtherBooksUnchanged() = runTest {
        val dates = Period(LocalDate.parse("2026-12-30"), LocalDate.parse("2026-12-31"))
        val original = eventA.copy(term = dates)
        events.save(original)
        val first = book(0).copy(event = original)
        val second = book(1).copy(event = original)
        repository.save(first)
        repository.save(second)
        val vm = edit(first.id)
        advanceUntilIdle()
        vm.onEnterEventName("Corrected")
        advanceUntilIdle()
        assertTrue(requireNotNull(vm.bindingModel.value).isShowEventDatePicker)
        vm.onEnterEventDate(null, null)
        advanceUntilIdle()
        vm.onClickSave()
        advanceUntilIdle()
        val saved = requireNotNull(repository.get(first.id)?.event)
        assertEquals("Corrected", saved.name)
        assertEquals(dates, saved.term)
        assertEquals(second, repository.get(second.id))
    }

    @Test
    fun registrationConfirmsOnlyChangesThatWouldReplaceEventDates() = runTest {
        val day = LocalDate.parse("2026-12-30")
        val original = Event.create("Original", day)
        val otherDay = Event.create("Other day", LocalDate.parse("2026-12-31"))
        val sameDay = Event.create("Same day", day)
        events.save(otherDay)
        events.save(sameDay)
        val vm = RegisterViewModel(circles, authors, tags, events, repository)
        vm.onSelectEvent(original)
        vm.onEnterEventName(otherDay.name)
        advanceUntilIdle()
        assertEquals(original, vm.bindingModel.value.event)
        assertEquals(otherDay, vm.bindingModel.value.pendingEventChange)
        vm.onDismiss()
        assertEquals(original, vm.bindingModel.value.event)
        assertNull(vm.bindingModel.value.pendingEventChange)

        vm.onEnterEventName(sameDay.name)
        advanceUntilIdle()
        assertEquals(sameDay, vm.bindingModel.value.event)
        assertNull(vm.bindingModel.value.pendingEventChange)
    }

    private suspend fun saveSuggestionName(name: String) {
        authors.save(Author.create(name))
        tags.save(Tag.create(name))
        circles.save(Circle.create(name))
        events.save(Event.create(name, term = null))
    }

    private suspend fun assertSuggestions(input: String, expected: List<String>) {
        assertEquals("Authors for $input", expected, authors.fuzzyFind(input).map { it.name })
        assertEquals("Tags for $input", expected, tags.fuzzyFind(input).map { it.name })
        assertEquals("Circles for $input", expected, circles.fuzzyFind(input).map { it.name })
        assertEquals("Events for $input", expected, events.fuzzyFind(input).map { it.name })
    }

    @Test
    fun suggestionsTreatLikeWildcardsAndTheEscapeCharacterLiterally() = runTest {
        repeat(10) { saveSuggestionName("X${it}Z") }
        saveSuggestionName("X_Z")
        assertSuggestions("X_Z", listOf("X_Z"))

        listOf("X_Z続", "X%Z", "X!Z", "X!%_Z", "AX_Z").forEach { saveSuggestionName(it) }
        assertSuggestions("X_", listOf("X_Z", "X_Z続"))
        assertSuggestions("X%", listOf("X%Z"))
        assertSuggestions("X!", listOf("X!%_Z", "X!Z"))
        assertSuggestions("X!%_", listOf("X!%_Z"))
    }

    @Test
    fun suggestionsPrioritizeExactNamesBeforeLimitingCaseInsensitivePrefixMatches() = runTest {
        val longerNames = List(10) { "ALICE$it" }
        longerNames.forEach { saveSuggestionName(it) }
        saveSuggestionName("alice")
        assertSuggestions("ali", longerNames)
        assertSuggestions("alice", listOf("alice") + longerNames.take(9))
    }

    @Test
    fun suggestionsAndTypedNamesChooseTheSameIdEvenBeyondTheSuggestionLimit() = runTest {
        for (i in 12 downTo 1) {
            val id = i.toString().padStart(2, '0')
            authors.save(Author(AuthorId(id), "Alice"))
            tags.save(Tag(TagId(id), "Travel"))
        }
        val travelogue = Tag.create("Travelogue")
        tags.save(travelogue)
        val vm = RegisterViewModel(circles, authors, tags, events, repository)
        vm.onEnterAuthor(null, "Alice")
        vm.onEnterTag(null, "Travel")
        advanceUntilIdle()
        assertEquals(vm.bindingModel.value.authors.single(), authors.fuzzyFind("Ali").first())
        assertEquals(listOf(vm.bindingModel.value.tags.single(), travelogue), tags.fuzzyFind("Tra"))
    }

    @Test
    fun draftsWithTheSameNewNamesShareIdsOnRegistrationAndEdit() = runTest {
        val original = book(0)
        repository.save(original)
        val edit = edit(original.id)
        advanceUntilIdle()
        val day = LocalDate.parse("2026-12-30")
        val drafts = List(2) { RegisterViewModel(circles, authors, tags, events, repository) }
        drafts.forEachIndexed { i, vm ->
            vm.onInputTitle("Draft $i")
            vm.onEnterAuthor(null, "Alice")
            vm.onEnterTag(null, "Travel")
            vm.onEnterEventName("Tokyo")
            vm.onSelectCircle(Circle.create("Circle"))
        }
        edit.onEnterAuthor(null, "Alice")
        edit.onEnterTag(null, "Travel")
        edit.onEnterEventName("Tokyo")
        edit.onSelectCircle(Circle.create("Circle"))
        advanceUntilIdle()
        drafts.forEach { it.onEnterEventDate(day, null) }
        edit.onEnterEventDate(day, null)
        assertTrue(authors.getAll().isEmpty())
        assertTrue(events.getAll().isEmpty())

        drafts.forEach {
            it.onClickRegister()
            advanceUntilIdle()
        }
        edit.onClickSave()
        advanceUntilIdle()
        val filter = DoujinshiSearchSpec(
            circle = circles.getAll().single().id,
            authors = listOf(authors.getAll().single().id),
            tags = listOf(tags.getAll().single().id),
            event = events.getAll().single().id,
        )
        assertEquals(setOf("Draft 0", "Draft 1", "Book 0"), repository.search(filter).list.map { it.title }.toSet())
    }

    @Test
    fun conflictingEventRegisteredAfterInputRollsBackUntilTheSwitchIsConfirmed() = runTest {
        val original = book(0)
        repository.save(original)
        val edit = edit(original.id)
        val register = RegisterViewModel(circles, authors, tags, events, repository)
        advanceUntilIdle()
        edit.onInputTitle("Edited")
        edit.onInputCircle("New circle")
        edit.onEnterEventName("Tokyo")
        register.onInputTitle("New")
        register.onEnterEventName("Tokyo")
        advanceUntilIdle()
        val day = LocalDate.parse("2026-12-30")
        edit.onEnterEventDate(day, null)
        register.onEnterEventDate(day, null)
        val existing = Event.create("Tokyo", term = null)
        repository.save(book(1).copy(event = existing))
        edit.onClickSave()
        register.onClickRegister()
        advanceUntilIdle()
        assertNull(edit.destination.value)
        assertNull(register.destination.value)
        assertEquals(original, repository.get(original.id))
        assertTrue(circles.getAll().isEmpty())
        assertEquals(2, repository.search().list.size)
        assertEquals(existing, edit.bindingModel.value?.pendingEventChange)
        assertEquals(existing, register.bindingModel.value.pendingEventChange)
        assertEquals(day, edit.bindingModel.value?.event?.term?.start)
        assertEquals(day, register.bindingModel.value.event?.term?.start)

        edit.onSelectEvent(existing)
        register.onSelectEvent(existing)
        edit.onClickSave()
        register.onClickRegister()
        advanceUntilIdle()
        assertEquals(listOf(existing), events.getAll())
        val found = repository.search(DoujinshiSearchSpec(event = existing.id)).list
        assertEquals(setOf("Edited", "New", "Book 1"), found.map { it.title }.toSet())
        assertEquals("New circle", repository.get(original.id)?.circle?.name)
    }

    @Test
    fun registeringOnlyTheStartDateCreatesASingleDayEvent() = runTest {
        val day = LocalDate.parse("2026-12-30")
        val vm = RegisterViewModel(circles, authors, tags, events, repository)
        vm.onInputTitle("Sample")
        vm.onEnterEventName("One day")
        advanceUntilIdle()
        vm.onEnterEventDate(day, null)
        advanceUntilIdle()
        assertTrue(events.getAll().isEmpty())
        vm.onClickRegister()
        advanceUntilIdle()
        assertEquals(Period(day, day), repository.search().list.single().event?.term)
    }

    @Test
    fun leavingAnEditWithoutSavingKeepsSuggestionsUnchanged() = runTest {
        val author = Author.create("Original author")
        val tag = Tag.create("Original tag")
        authors.save(author)
        tags.save(tag)
        events.save(eventA)
        val original = book(0).copy(authors = listOf(author), tags = listOf(tag), event = eventA)
        repository.save(original)
        val vm = edit(original.id)
        advanceUntilIdle()
        vm.onEnterAuthor(author, "Discarded author")
        vm.onEnterTag(tag, "Discarded tag")
        vm.onEnterEventName("Discarded event")
        advanceUntilIdle()
        vm.onEnterEventDate(null, null)
        advanceUntilIdle()
        vm.onBackPress()
        advanceUntilIdle()
        assertEquals(original, repository.get(original.id))
        assertEquals(listOf(author), authors.getAll())
        assertEquals(listOf(tag), tags.getAll())
        assertEquals(listOf(eventA), events.getAll())
    }

    @Test
    fun registrationPersistsOnlyTheFinalSelection() = runTest {
        val vm = RegisterViewModel(circles, authors, tags, events, repository)
        vm.onInputTitle("Sample")
        vm.onEnterAuthor(null, "Ailce")
        vm.onEnterTag(null, "Discarded")
        vm.onEnterEventName("Discarded")
        advanceUntilIdle()
        vm.onEnterEventDate(null, null)
        advanceUntilIdle()
        vm.onEnterAuthor(vm.bindingModel.value.authors.single(), "Alice")
        vm.onDeleteTag(vm.bindingModel.value.tags.single())
        vm.onDeleteEvent()
        advanceUntilIdle()
        assertTrue(authors.getAll().isEmpty())
        vm.onClickRegister()
        advanceUntilIdle()
        val saved = repository.search().list.single()
        assertEquals(listOf("Alice"), saved.authors.map { it.name })
        assertEquals(saved.authors, authors.getAll())
        assertTrue(tags.getAll().isEmpty())
        assertTrue(events.getAll().isEmpty())
    }

    @Test
    fun failedBookUpdateRollsBackAllNewSuggestions() = runTest {
        driver.execute(null, "PRAGMA foreign_keys=ON", 0)
        val original = book(0)
        repository.save(original)
        driver.execute(null, """
            CREATE TRIGGER fail_tag_link BEFORE INSERT ON doujinshis_tags
            BEGIN SELECT RAISE(ABORT, 'failed tag link'); END;
        """.trimIndent(), 0)
        val changed = original.copy(
            circle = circleA,
            event = eventA,
            authors = listOf(Author.create("New author")),
            tags = listOf(Tag.create("New tag")),
        )
        val failure = runCatching { repository.update(changed) }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("failed tag link"))
        assertEquals(original, repository.get(original.id))
        assertTrue(circles.getAll().isEmpty())
        assertTrue(events.getAll().isEmpty())
        assertTrue(authors.getAll().isEmpty())
        assertTrue(tags.getAll().isEmpty())
    }

    @Test
    fun duplicateNamesKeepTheSelectedIdsForBothInputAndSuggestions() = runTest {
        val author = Author(AuthorId("z"), "Alice")
        val sameAuthorName = Author(AuthorId("a"), author.name)
        val tag = Tag(TagId("z"), "Travel")
        val sameTagName = Tag(TagId("a"), tag.name)
        listOf(author, sameAuthorName).forEach { authors.save(it) }
        listOf(tag, sameTagName).forEach { tags.save(it) }
        val original = book(0).copy(authors = listOf(author), tags = listOf(tag))
        repository.save(original)
        val vm = edit(original.id)
        advanceUntilIdle()
        vm.onEnterAuthor(null, author.name)
        vm.onEnterTag(null, tag.name)
        advanceUntilIdle()
        vm.onSelectAuthor(sameAuthorName)
        vm.onSelectTag(sameTagName)
        vm.onClickSave()
        advanceUntilIdle()
        assertEquals(original, repository.get(original.id))

        val registration = RegisterViewModel(circles, authors, tags, events, repository)
        registration.onSelectAuthor(author)
        registration.onSelectTag(tag)
        registration.onEnterAuthor(null, author.name)
        registration.onEnterTag(null, tag.name)
        advanceUntilIdle()
        assertEquals(listOf(author), registration.bindingModel.value.authors)
        assertEquals(listOf(tag), registration.bindingModel.value.tags)
    }

    @Test
    fun editPersistsCircleAndEventChangesIncludingRemovingBoth() = runTest {
        circles.save(circleA); circles.save(circleB); events.save(eventA); events.save(eventB)
        val original = book(0).copy(circle = circleA, event = eventA)
        repository.save(original)
        val vm = edit(original.id); advanceUntilIdle()
        vm.onSelectCircle(circleB); vm.onSelectEvent(eventB); vm.onInputTitle("Updated")
        vm.onSelectImages(listOf("new-cover.png")); vm.onClickSave(); advanceUntilIdle()
        val changed = requireNotNull(repository.get(original.id))
        assertEquals(circleB, changed.circle); assertEquals(eventB, changed.event)
        assertEquals("Updated", changed.title); assertEquals(listOf("new-cover.png"), changed.imagePaths)
        assertEquals(original.createdAt, changed.createdAt)
        assertTrue(repository.search(DoujinshiSearchSpec(circle = circleA.id)).list.isEmpty())
        assertEquals(original.id, repository.search(DoujinshiSearchSpec(circle = circleB.id)).list.single().id)
        val reopened = edit(original.id); advanceUntilIdle()
        reopened.onDeleteEvent(); reopened.onDeleteCircle(); reopened.onClickSave(); advanceUntilIdle()
        assertNull(repository.get(original.id)?.event); assertNull(repository.get(original.id)?.circle)
        assertTrue(repository.search(DoujinshiSearchSpec(event = eventB.id)).list.isEmpty())
        assertFalse(circles.getAll().any { it.name.isBlank() })
    }

    @Test
    fun topReachesTheOldestOf101BooksAndIgnoresDuplicateAndTerminalRequests() = runTest {
        seed(101)
        val controlled = ControlledRepository(repository)
        val vm = TopViewModel(controlled, Dispatchers.Main)
        vm.load(); repeat(10) { vm.loadMore() }; advanceUntilIdle()
        assertEquals(30, vm.uiState.value.bindingModel.list.size)
        repeat(3) { repeat(10) { vm.loadMore() }; advanceUntilIdle() }
        assertEquals((100 downTo 0).map { book(it).id }, vm.uiState.value.bindingModel.list.map { it.id })
        repeat(10) { vm.loadMore() }; advanceUntilIdle()
        assertEquals(listOf(0, 1, 2, 3), controlled.calls.map { it.second })
        assertFalse(vm.uiState.value.bindingModel.hasNextPage)
    }

    @Test
    fun topRefreshKeepsThreeLoadedPagesAndUpdatesAnEditedBookBeyondTheFirstPage() = runTest {
        seed(101)
        val vm = TopViewModel(repository, Dispatchers.Main); vm.load(); advanceUntilIdle()
        repeat(2) { vm.loadMore(); advanceUntilIdle() }
        val before = vm.uiState.value.bindingModel
        val editedId = before.list[55].id
        repository.update(requireNotNull(repository.get(editedId)).copy(title = "Edited page two"))
        vm.load()
        assertEquals(90, vm.uiState.value.bindingModel.list.size)
        vm.loadMore(); advanceUntilIdle()
        val after = vm.uiState.value.bindingModel
        assertEquals(before.list.map { it.id }, after.list.map { it.id })
        assertEquals(2, after.page); assertEquals("Edited page two", after.list[55].title)
        vm.loadMore(); advanceUntilIdle()
        assertEquals(101, vm.uiState.value.bindingModel.list.size)
    }

    @Test
    fun searchUsesEveryInitialFilterForLoadMoreAndRefresh() = runTest {
        circles.save(circleA); circles.save(circleB); events.save(eventA)
        val author = Author(AuthorId("author"), "Author"); authors.save(author)
        val tag = Tag(TagId("tag"), "Tag"); tags.save(tag)
        val date = LocalDate.parse("2026-10-17")
        val spec = DoujinshiSearchSpec(keyword = "Book", circle = circleA.id, event = eventA.id,
            authors = listOf(author.id), tags = listOf(tag.id), pubTerm = Period(date, date))
        for (i in 0..100) repository.save(book(i).copy(circle = circleA, event = eventA,
            authors = listOf(author), tags = listOf(tag), pubDate = date))
        repository.save(book(200).copy(title = "Unrelated", circle = circleB))
        val controlled = ControlledRepository(repository)
        val vm = search(spec, controlled); advanceUntilIdle()
        assertEquals("Book", vm.bindingModel.value.title); assertEquals(circleA, vm.bindingModel.value.circle)
        assertEquals(listOf(author), vm.bindingModel.value.authors); assertEquals(listOf(tag), vm.bindingModel.value.tags)
        assertEquals(eventA, vm.bindingModel.value.event)
        vm.loadMore(); advanceUntilIdle()
        val removed = vm.bindingModel.value.searchResult[45].id
        repository.update(requireNotNull(repository.get(removed)).copy(circle = circleB))
        vm.refresh(); advanceUntilIdle()
        assertEquals(60, vm.bindingModel.value.searchResult.size)
        assertFalse(vm.bindingModel.value.searchResult.any { it.id == removed })
        assertTrue(controlled.calls.all { it.first == spec })
        assertEquals(listOf(30, 30, 60), controlled.calls.map { it.third })
        assertEquals(1, vm.bindingModel.value.page)
    }

    @Test
    fun circleRefreshRemovesMovedBookAndRefillsLoadedRange() = runTest {
        circles.save(circleA); circles.save(circleB)
        for (i in 0..100) repository.save(book(i).copy(circle = circleA))
        val vm = CircleDetailViewModel(circleA.id, circles, repository, Dispatchers.Main); advanceUntilIdle()
        vm.loadMore(); advanceUntilIdle()
        val removed = vm.uiState.value.bindingModel.list[45].id
        repository.update(requireNotNull(repository.get(removed)).copy(circle = circleB))
        vm.load(); vm.loadMore(); advanceUntilIdle()
        assertEquals(60, vm.uiState.value.bindingModel.list.size)
        assertFalse(vm.uiState.value.bindingModel.list.any { it.id == removed })
        assertEquals(1, vm.uiState.value.bindingModel.page)
        repeat(2) { vm.loadMore(); advanceUntilIdle() }
        assertEquals(100, vm.uiState.value.bindingModel.list.size)
        assertFalse(vm.uiState.value.bindingModel.hasNextPage)
    }

    @Test
    fun circleRenameRemainsVisibleWhenLoadingAnotherPage() = runTest {
        circles.save(circleA)
        for (i in 0..60) repository.save(book(i).copy(circle = circleA))
        val vm = CircleDetailViewModel(circleA.id, circles, repository, Dispatchers.Main); advanceUntilIdle()
        vm.onClickEdit(); vm.onInputName("Renamed circle"); vm.onClickSave(); advanceUntilIdle()
        vm.onConfirmRename(); advanceUntilIdle()
        vm.loadMore(); advanceUntilIdle()
        assertEquals(60, vm.uiState.value.bindingModel.list.size)
        assertTrue(vm.uiState.value.bindingModel.list.all { it.circleName == "Renamed circle" })
        vm.onClickEdit(); vm.onInputName("Unsaved name"); vm.load(); advanceUntilIdle()
        assertEquals("Unsaved name", vm.uiState.value.bindingModel.inputCircleName)
    }

    @Test
    fun detailReloadsSavedChangesAndReturnsAfterDeletion() = runTest {
        repository.save(book(0))
        val vm = DetailViewModel(book(0).id, repository); advanceUntilIdle()
        val changed = book(0).copy(title = "Edited", imagePaths = listOf("new-cover.png"))
        repository.update(changed); vm.load(); advanceUntilIdle()
        assertEquals(changed, vm.doujinshi.value)
        repository.delete(changed.id); vm.load(); advanceUntilIdle()
        assertNull(vm.doujinshi.value); assertSame(PopBackDestination, vm.destination.value)
    }

    @Test
    fun failedAppendCanBeRetriedWithoutAdvancingOrDuplicatingPages() = runTest {
        seed(61)
        val controlled = ControlledRepository(repository)
        val vm = TopViewModel(controlled, Dispatchers.Main); vm.load(); advanceUntilIdle()
        controlled.fail = true
        vm.loadMore(); advanceUntilIdle()
        assertEquals(DoujinshiLoadError.LOAD_MORE, vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.loadingMore); assertEquals(0, vm.uiState.value.bindingModel.page)
        vm.loadMore(); advanceUntilIdle()
        assertEquals(2, controlled.calls.size)
        vm.retry(); repeat(5) { vm.loadMore() }; advanceUntilIdle()
        assertEquals(60, vm.uiState.value.bindingModel.list.size)
        assertEquals(60, vm.uiState.value.bindingModel.list.distinctBy { it.id }.size)
        assertEquals(listOf(0, 1, 1), controlled.calls.map { it.second })
    }

    @Test
    fun failedRefreshRetainsLoadedRowsAndRetriesTheSameRange() = runTest {
        seed(101)
        val controlled = ControlledRepository(repository)
        val vm = TopViewModel(controlled, Dispatchers.Main); vm.load(); advanceUntilIdle(); vm.loadMore(); advanceUntilIdle()
        val before = vm.uiState.value.bindingModel
        controlled.fail = true; vm.load(); advanceUntilIdle()
        assertEquals(before, vm.uiState.value.bindingModel)
        assertFalse(vm.uiState.value.refreshing)
        assertEquals(DoujinshiLoadError.REFRESH, vm.uiState.value.loadError)
        vm.retry(); advanceUntilIdle()
        assertEquals(before, vm.uiState.value.bindingModel); assertNull(vm.uiState.value.loadError)
        assertEquals(listOf(30, 30, 60, 60), controlled.calls.map { it.third })
    }

    @Test
    fun refreshSupersedesAnInFlightAppendEvenIfItIgnoresCancellation() = runTest {
        seed(101)
        val controlled = ControlledRepository(repository)
        val vm = TopViewModel(controlled, Dispatchers.Main); vm.load(); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); controlled.gate = gate
        vm.loadMore(); runCurrent()
        assertTrue(vm.uiState.value.loadingMore)
        repository.update(book(100).copy(title = "Fresh"))
        vm.load(); advanceUntilIdle()
        assertEquals("Fresh", vm.uiState.value.bindingModel.list.first().title)
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(30, vm.uiState.value.bindingModel.list.size)
        assertEquals(0, vm.uiState.value.bindingModel.page)
        assertEquals("Fresh", vm.uiState.value.bindingModel.list.first().title)
        assertFalse(vm.uiState.value.loadingMore)
    }

    @Test
    fun rapidFilterChangeDiscardsOldSearchAndUsesNewFilterOnRetry() = runTest {
        seed(61)
        val controlled = ControlledRepository(repository)
        val vm = search(repo = controlled); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); controlled.gate = gate
        vm.onInputTitle("Book"); runCurrent()
        vm.onInputTitle("Book 1"); advanceUntilIdle()
        val latest = vm.bindingModel.value.searchResult
        assertTrue(latest.isNotEmpty()); assertTrue(latest.all { "Book 1" in it.title })
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(latest, vm.bindingModel.value.searchResult)
        assertEquals("Book 1", vm.bindingModel.value.title)
        controlled.fail = true; vm.refresh(); advanceUntilIdle()
        vm.retry(); advanceUntilIdle()
        assertEquals("Book 1", controlled.calls.last().first.keyword)
        assertEquals(latest, vm.bindingModel.value.searchResult)
    }

    @Test
    fun pagerPublishesUpdatedCoverAndDistinctRowsWithoutAndroidUriConversion() = runTest {
        repository.save(book(0).copy(imagePaths = listOf("old.png")))
        var state = DoujinshiPageState()
        val pager = DoujinshiPager(this, repository, Dispatchers.Main) { state = it }
        pager.refresh(); advanceUntilIdle()
        repository.update(book(0).copy(imagePaths = listOf("new.png")))
        pager.refresh(); advanceUntilIdle()
        assertEquals(listOf("new.png"), state.list.single().imagePaths)
    }

    private class ControlledRepository(private val delegate: DoujinshiRepository) : DoujinshiRepository by delegate {
        val calls = mutableListOf<Triple<DoujinshiSearchSpec, Int, Int>>()
        var fail = false
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun search(searchSpec: DoujinshiSearchSpec, page: Int, size: Int): DoujinshiSearchResult {
            calls += Triple(searchSpec, page, size)
            if (fail) { fail = false; throw IllegalStateException("temporary read failure") }
            val captured = delegate.search(searchSpec, page, size)
            gate?.let { gate = null; withContext(NonCancellable) { it.await() } }
            return captured
        }
    }
}
