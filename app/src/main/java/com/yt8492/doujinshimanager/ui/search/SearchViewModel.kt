package com.yt8492.doujinshimanager.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yt8492.doujinshimanager.shared.domain.model.Author
import com.yt8492.doujinshimanager.shared.domain.model.AuthorId
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.CircleId
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSearchSpec
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSortKey
import com.yt8492.doujinshimanager.shared.domain.model.Event
import com.yt8492.doujinshimanager.shared.domain.model.EventId
import com.yt8492.doujinshimanager.shared.domain.model.Tag
import com.yt8492.doujinshimanager.shared.domain.model.TagId
import com.yt8492.doujinshimanager.shared.domain.repository.AuthorRepository
import com.yt8492.doujinshimanager.shared.domain.repository.CircleRepository
import com.yt8492.doujinshimanager.shared.domain.repository.DoujinshiRepository
import com.yt8492.doujinshimanager.shared.domain.repository.EventRepository
import com.yt8492.doujinshimanager.shared.domain.repository.TagRepository
import com.yt8492.doujinshimanager.ui.bindingmodel.DoujinshiBindingModel
import com.yt8492.doujinshimanager.ui.converter.BindingModelConverter
import com.yt8492.doujinshimanager.ui.converter.DoujinshiSearchSpecConverter
import com.yt8492.doujinshimanager.ui.detail.DetailDestination
import com.yt8492.doujinshimanager.ui.lib.Destination
import com.yt8492.doujinshimanager.ui.lib.DoujinshiLoadError
import com.yt8492.doujinshimanager.ui.lib.DoujinshiPager
import com.yt8492.doujinshimanager.ui.lib.LibrarySortPreference
import com.yt8492.doujinshimanager.ui.lib.PopBackDestination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchViewModel(
    initialSearchSpec: DoujinshiSearchSpec,
    private val doujinshiRepository: DoujinshiRepository,
    private val circleRepository: CircleRepository,
    private val authorRepository: AuthorRepository,
    private val tagRepository: TagRepository,
    private val eventRepository: EventRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val sortPreference: LibrarySortPreference = LibrarySortPreference(initialSearchSpec.sortKey),
) : ViewModel() {
    private val _bindingModel = MutableStateFlow(SearchBindingModel.empty().copy(
        title = initialSearchSpec.keyword.orEmpty(),
        circle = initialSearchSpec.circle?.let { Circle(it, "") },
        authors = initialSearchSpec.authors.map { Author(it, "") },
        tags = initialSearchSpec.tags.map { Tag(it, "") },
        event = initialSearchSpec.event?.let { Event(it, "", null) },
        pubTerm = initialSearchSpec.pubTerm,
        sortKey = sortPreference.sortKey,
    ))
    val bindingModel: StateFlow<SearchBindingModel> = _bindingModel.asStateFlow()

    private val _destination = MutableStateFlow<Destination?>(null)
    val destination: StateFlow<Destination?> = _destination.asStateFlow()

    private var suggestJob: Job? = null

    private var metadataJob: Job? = null
    private var metadataGeneration = 0
    private var requestedMetadata: FilterSelection? = null
    private var metadataFailed = false
    private var pageError: DoujinshiLoadError? = null

    private val pager = DoujinshiPager(viewModelScope, doujinshiRepository, ioDispatcher) { state ->
        pageError = state.error
        _bindingModel.update {
            it.copy(
                searchResult = state.list.map(BindingModelConverter::convertToDoujinshiBindingModel),
                page = state.page,
                hasNextPage = state.hasNextPage,
                refreshing = state.refreshing,
                loadingMore = state.loadingMore,
                loadError = currentLoadError(),
            )
        }
    }

    init {
        pager.refresh(initialSearchSpec.copy(sortKey = sortPreference.sortKey))
        loadFilterMetadata()
    }

    fun refresh() {
        loadFilterMetadata(force = true)
        if (sortPreference.sortKey != _bindingModel.value.sortKey) {
            applySort(sortPreference.sortKey)
        } else {
            pager.refresh()
        }
    }

    fun onSortChange(sortKey: DoujinshiSortKey) {
        if (sortKey == _bindingModel.value.sortKey) return
        sortPreference.sortKey = sortKey
        applySort(sortKey)
    }

    private fun applySort(sortKey: DoujinshiSortKey) {
        search(_bindingModel.updateAndGet { it.copy(sortKey = sortKey) })
    }

    fun retry() {
        if (metadataFailed) loadFilterMetadata(force = true)
        pager.retry()
    }

    private fun currentLoadError() = pageError ?: if (metadataFailed) {
        DoujinshiLoadError.REFRESH
    } else null

    private data class FilterSelection(
        val circle: CircleId?, val authors: List<AuthorId>, val tags: List<TagId>, val event: EventId?,
    )

    private fun metadataSelection(model: SearchBindingModel) = FilterSelection(
        model.circle?.id, model.authors.map { it.id }, model.tags.map { it.id }, model.event?.id,
    )

    private fun loadFilterMetadata(force: Boolean = false) {
        val snapshot = _bindingModel.value
        val selection = metadataSelection(snapshot)
        if (!force && requestedMetadata == selection && !metadataFailed) return
        val token = ++metadataGeneration
        metadataJob?.cancel()
        requestedMetadata = selection
        metadataFailed = false
        _bindingModel.update { it.copy(loadError = currentLoadError()) }
        metadataJob = viewModelScope.launch {
            try {
                val resolved = withContext(ioDispatcher) {
                    snapshot.copy(
                        circle = snapshot.circle?.let { circleRepository.getOrNull(it.id) ?: it.copy(name = "不明なサークル") },
                        authors = snapshot.authors.map { authorRepository.getOrNull(it.id) ?: it.copy(name = "不明な著者") },
                        tags = snapshot.tags.map { tagRepository.getOrNull(it.id) ?: it.copy(name = "不明なタグ") },
                        event = snapshot.event?.let { eventRepository.getOrNull(it.id) ?: it.copy(name = "不明なイベント") },
                    )
                }
                currentCoroutineContext().ensureActive()
                if (token != metadataGeneration) return@launch
                _bindingModel.update { current ->
                    current.copy(
                        circle = resolved.circle?.takeIf { it.id == current.circle?.id } ?: current.circle,
                        authors = current.authors.map { item -> resolved.authors.find { it.id == item.id } ?: item },
                        tags = current.tags.map { item -> resolved.tags.find { it.id == item.id } ?: item },
                        event = resolved.event?.takeIf { it.id == current.event?.id } ?: current.event,
                        loadError = currentLoadError(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == metadataGeneration && selection == metadataSelection(_bindingModel.value)) {
                    metadataFailed = true
                    _bindingModel.update { it.copy(loadError = currentLoadError()) }
                }
            }
        }
    }

    fun onInputTitle(title: String) {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    title = title,
                )
            }
            search(new)
        }
    }

    fun toggleShowSearchOption() {
        _bindingModel.update {
            it.copy(
                isShowSearchOptions = !it.isShowSearchOptions,
            )
        }
    }

    fun onInputCircle(circle: String) {
        _bindingModel.update {
            it.copy(
                inputCircle = circle,
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            _bindingModel.update {
                it.copy(
                    suggestedCircles = circleRepository.fuzzyFind(circle),
                )
            }
        }
    }

    fun onSelectCircle(circle: Circle) {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    circle = circle,
                    inputCircle = "",
                    suggestedCircles = listOf(),
                )
            }
            search(new)
        }
    }

    fun onDeleteCircle() {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    circle = null,
                )
            }
            search(new)
        }
    }

    fun onInputAuthor(author: String) {
        _bindingModel.update {
            it.copy(
                inputAuthor = author
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            _bindingModel.update {
                it.copy(
                    suggestedAuthors = authorRepository.fuzzyFind(author),
                )
            }
        }
    }

    fun onSelectAuthor(author: Author) {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    authors = it.authors + author,
                    inputAuthor = "",
                    suggestedAuthors = listOf(),
                )
            }
            search(new)
        }
    }

    fun onDeleteAuthor(author: Author) {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    authors = it.authors - author,
                )
            }
            search(new)
        }
    }

    fun onInputTag(tag: String) {
        _bindingModel.update {
            it.copy(
                inputTag = tag
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            _bindingModel.update {
                it.copy(
                    suggestedTags = tagRepository.fuzzyFind(tag),
                )
            }
        }
    }

    fun onSelectTag(tag: Tag) {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    tags = it.tags + tag,
                    inputTag = "",
                    suggestedTags = listOf(),
                )
            }
            search(new)
        }
    }

    fun onDeleteTag(tag: Tag) {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    tags = it.tags - tag,
                )
            }
            search(new)
        }
    }

    fun onInputEvent(event: String) {
        _bindingModel.update {
            it.copy(
                inputEvent = event,
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            _bindingModel.update {
                it.copy(
                    suggestedEvents = eventRepository.fuzzyFind(event),
                )
            }
        }
    }

    fun onSelectEvent(event: Event) {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    event = event,
                    inputEvent = "",
                    suggestedEvents = listOf(),
                )
            }
            search(new)
        }
    }

    fun onDeleteEvent() {
        viewModelScope.launch {
            val new = _bindingModel.updateAndGet {
                it.copy(
                    event = null,
                )
            }
            search(new)
        }
    }

    fun onClickItem(item: DoujinshiBindingModel) {
        _destination.value = DetailDestination(item.id.value)
    }

    fun loadMore() {
        if (!metadataFailed) pager.loadMore()
    }

    fun onDismiss() {
        suggestJob?.cancel()
        suggestJob = null
        _bindingModel.update {
            it.copy(
                suggestedCircles = listOf(),
                suggestedAuthors = listOf(),
                suggestedTags = listOf(),
                suggestedEvents = listOf(),
            )
        }
    }

    fun onBackPress() {
        _destination.value = PopBackDestination
    }

    fun onCompleteNavigation() {
        _destination.value = null
    }

    private fun search(bindingModel: SearchBindingModel) {
        loadFilterMetadata()
        pager.refresh(DoujinshiSearchSpecConverter.convertToSearchSpec(bindingModel), reset = true)
    }
}
