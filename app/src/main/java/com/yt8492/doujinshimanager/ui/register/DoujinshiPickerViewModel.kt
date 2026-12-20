package com.yt8492.doujinshimanager.ui.register

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yt8492.doujinshimanager.shared.domain.model.Author
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.Event
import com.yt8492.doujinshimanager.shared.domain.model.Tag
import com.yt8492.doujinshimanager.shared.domain.repository.AuthorRepository
import com.yt8492.doujinshimanager.shared.domain.repository.CircleRepository
import com.yt8492.doujinshimanager.shared.domain.repository.DoujinshiRepository
import com.yt8492.doujinshimanager.shared.domain.repository.EventRepository
import com.yt8492.doujinshimanager.shared.domain.repository.TagRepository
import com.yt8492.doujinshimanager.ui.bindingmodel.DoujinshiBindingModel
import com.yt8492.doujinshimanager.ui.converter.BindingModelConverter
import com.yt8492.doujinshimanager.ui.converter.DoujinshiSearchSpecConverter
import com.yt8492.doujinshimanager.ui.lib.DoujinshiPager
import com.yt8492.doujinshimanager.ui.search.SearchBindingModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DoujinshiPickerViewModel(
    doujinshiRepository: DoujinshiRepository,
    private val circleRepository: CircleRepository,
    private val authorRepository: AuthorRepository,
    private val tagRepository: TagRepository,
    private val eventRepository: EventRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _bindingModel = MutableStateFlow(SearchBindingModel.empty())
    val bindingModel: StateFlow<SearchBindingModel> = _bindingModel.asStateFlow()

    private val _pickResult = MutableStateFlow<DoujinshiBindingModel?>(null)
    val pickResult: StateFlow<DoujinshiBindingModel?> = _pickResult.asStateFlow()

    private val _isShow = MutableStateFlow(false)
    val isShow: StateFlow<Boolean> = _isShow.asStateFlow()

    private var suggestJob: Job? = null
    private val pager = DoujinshiPager(viewModelScope, doujinshiRepository, ioDispatcher) { state ->
        _bindingModel.update {
            it.copy(
                searchResult = state.list.map(BindingModelConverter::convertToDoujinshiBindingModel),
                page = state.page,
                hasNextPage = state.hasNextPage,
                refreshing = state.refreshing,
                loadingMore = state.loadingMore,
                loadError = state.error,
            )
        }
    }

    fun showDialog() {
        if (_isShow.value) return
        _pickResult.value = null
        search(_bindingModel.value)
        _isShow.value = true
    }

    fun onDismissDialog() {
        pager.cancel()
        onDismissSuggest()
        _isShow.value = false
    }

    fun onClickItem(item: DoujinshiBindingModel) {
        onDismissDialog()
        _bindingModel.value = SearchBindingModel.empty()
        _pickResult.value = item
    }

    fun loadMore() = pager.loadMore()

    fun retry() = pager.retry()

    fun toggleShowSearchOption() {
        _bindingModel.update { it.copy(isShowSearchOptions = !it.isShowSearchOptions) }
    }

    fun onInputTitle(title: String) = changeFilter { it.copy(title = title) }

    fun onInputCircle(circle: String) {
        _bindingModel.update { it.copy(inputCircle = circle) }
        suggest({ circleRepository.fuzzyFind(circle) }) { copy(suggestedCircles = it) }
    }

    fun onSelectCircle(circle: Circle) = changeFilter { it.copy(circle = circle, inputCircle = "") }

    fun onDeleteCircle() = changeFilter { it.copy(circle = null) }

    fun onInputAuthor(author: String) {
        _bindingModel.update { it.copy(inputAuthor = author) }
        suggest({ authorRepository.fuzzyFind(author) }) { copy(suggestedAuthors = it) }
    }

    fun onSelectAuthor(author: Author) = changeFilter { it.copy(authors = it.authors + author, inputAuthor = "") }

    fun onDeleteAuthor(author: Author) = changeFilter { it.copy(authors = it.authors - author) }

    fun onInputTag(tag: String) {
        _bindingModel.update { it.copy(inputTag = tag) }
        suggest({ tagRepository.fuzzyFind(tag) }) { copy(suggestedTags = it) }
    }

    fun onSelectTag(tag: Tag) = changeFilter { it.copy(tags = it.tags + tag, inputTag = "") }

    fun onDeleteTag(tag: Tag) = changeFilter { it.copy(tags = it.tags - tag) }

    fun onInputEvent(event: String) {
        _bindingModel.update { it.copy(inputEvent = event) }
        suggest({ eventRepository.fuzzyFind(event) }) { copy(suggestedEvents = it) }
    }

    fun onSelectEvent(event: Event) = changeFilter { it.copy(event = event, inputEvent = "") }

    fun onDeleteEvent() = changeFilter { it.copy(event = null) }

    private fun changeFilter(change: (SearchBindingModel) -> SearchBindingModel) {
        onDismissSuggest()
        search(_bindingModel.updateAndGet(change))
    }

    private fun search(model: SearchBindingModel) {
        pager.refresh(DoujinshiSearchSpecConverter.convertToSearchSpec(model), reset = true)
    }

    private fun <T> suggest(
        load: suspend () -> List<T>,
        apply: SearchBindingModel.(List<T>) -> SearchBindingModel,
    ) {
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            val matches = withContext(ioDispatcher) { load() }
            _bindingModel.update { it.apply(matches) }
        }
    }

    fun onDismissSuggest() {
        suggestJob?.cancel()
        suggestJob = null
        _bindingModel.update {
            it.copy(
                suggestedCircles = emptyList(),
                suggestedAuthors = emptyList(),
                suggestedTags = emptyList(),
                suggestedEvents = emptyList(),
            )
        }
    }
}
