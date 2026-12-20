package com.yt8492.doujinshimanager.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yt8492.doujinshimanager.shared.domain.model.Author
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.Doujinshi
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiId
import com.yt8492.doujinshimanager.shared.domain.model.Event
import com.yt8492.doujinshimanager.shared.domain.model.Tag
import com.yt8492.doujinshimanager.shared.domain.repository.AuthorRepository
import com.yt8492.doujinshimanager.shared.domain.repository.CircleRepository
import com.yt8492.doujinshimanager.shared.domain.repository.DoujinshiRepository
import com.yt8492.doujinshimanager.shared.domain.repository.EventDateConflict
import com.yt8492.doujinshimanager.shared.domain.repository.EventRepository
import com.yt8492.doujinshimanager.shared.domain.repository.TagRepository
import com.yt8492.doujinshimanager.ui.converter.BindingModelConverter
import com.yt8492.doujinshimanager.ui.lib.Destination
import com.yt8492.doujinshimanager.ui.lib.PopBackDestination
import com.yt8492.doujinshimanager.ui.lib.addOrReplace
import com.yt8492.doujinshimanager.ui.lib.createBookEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

class EditViewModel(
    private val id: DoujinshiId,
    private val circleRepository: CircleRepository,
    private val authorRepository: AuthorRepository,
    private val tagRepository: TagRepository,
    private val eventRepository: EventRepository,
    private val doujinshiRepository: DoujinshiRepository,
) : ViewModel() {
    private val _bindingModel = MutableStateFlow<EditBindingModel?>(null)
    val bindingModel: StateFlow<EditBindingModel?> = _bindingModel.asStateFlow()

    private val _destination = MutableStateFlow<Destination?>(null)
    val destination: StateFlow<Destination?> = _destination.asStateFlow()

    private var suggestJob: Job? = null
    
    init {
        viewModelScope.launch {
            val doujinshi = doujinshiRepository.get(id)
            if (doujinshi == null) {
                _destination.value = PopBackDestination
                return@launch
            }
            _bindingModel.value = BindingModelConverter.convertToEditBindingModel(doujinshi)
        }
    }

    fun onInputTitle(value: String) {
        _bindingModel.update {
            it?.copy(
                title = value,
            )
        }
    }

    fun onInputCircle(value: String) {
        _bindingModel.update {
            it?.copy(
                inputCircle = value,
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            val suggestions = circleRepository.fuzzyFind(value)
            coroutineContext.ensureActive()
            _bindingModel.update {
                it?.copy(
                    suggestedCircles = suggestions,
                )
            }
        }
    }

    fun onSelectCircle(circle: Circle) {
        suggestJob?.cancel()
        suggestJob = null
        _bindingModel.update {
            it?.copy(
                circle = circle,
                inputCircle = "",
                suggestedCircles = emptyList(),
            )
        }
    }

    fun onDeleteCircle() = onChangeCircle("")

    fun onChangeCircle(name: String) {
        suggestJob?.cancel()
        suggestJob = null
        _bindingModel.update {
            it?.copy(
                circle = null,
                inputCircle = name,
                suggestedCircles = emptyList(),
            )
        }
    }

    fun onInputAuthor(value: String) {
        _bindingModel.update {
            it?.copy(
                inputAuthor = value,
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            _bindingModel.update {
                it?.copy(
                    suggestedAuthors = authorRepository.fuzzyFind(value),
                )
            }
        }
    }

    fun onEnterAuthor(previous: Author?, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val author = authorRepository.findByName(name) ?: Author.create(name)
            selectAuthor(author, previous)
        }
    }

    fun onSelectAuthor(author: Author) = selectAuthor(author, null)

    private fun selectAuthor(author: Author, previous: Author?) {
        suggestJob?.cancel()
        _bindingModel.update {
            it?.copy(
                authors = it.authors.addOrReplace(previous, author, Author::name),
                inputAuthor = if (previous == null) "" else it.inputAuthor,
                suggestedAuthors = emptyList(),
            )
        }
    }

    fun onDeleteAuthor(author: Author) {
        _bindingModel.update {
            it?.copy(
                authors = it.authors - author,
            )
        }
    }

    fun onInputTag(value: String) {
        _bindingModel.update {
            it?.copy(
                inputTag = value,
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            _bindingModel.update {
                it?.copy(
                    suggestedTags = tagRepository.fuzzyFind(value),
                )
            }
        }
    }

    fun onEnterTag(previous: Tag?, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val tag = tagRepository.findByName(name) ?: Tag.create(name)
            selectTag(tag, previous)
        }
    }

    fun onSelectTag(tag: Tag) = selectTag(tag, null)

    private fun selectTag(tag: Tag, previous: Tag?) {
        suggestJob?.cancel()
        _bindingModel.update {
            it?.copy(
                tags = it.tags.addOrReplace(previous, tag, Tag::name),
                inputTag = if (previous == null) "" else it.inputTag,
                suggestedTags = emptyList(),
            )
        }
    }

    fun onDeleteTag(tag: Tag) {
        _bindingModel.update {
            it?.copy(
                tags = it.tags - tag,
            )
        }
    }

    fun onInputEvent(value: String) {
        _bindingModel.update {
            it?.copy(
                inputEvent = value,
            )
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            _bindingModel.update {
                it?.copy(
                    suggestedEvents = eventRepository.fuzzyFind(value)
                )
            }
        }
    }

    fun onEnterEventName(eventName: String) {
        if (eventName.isBlank()) return
        suggestJob?.cancel()
        viewModelScope.launch {
            val event = eventRepository.findByName(eventName)
            val current = _bindingModel.value?.event
            if (event == null) {
                _bindingModel.update {
                    it?.copy(
                        inputEvent = eventName,
                        suggestedEvents = emptyList(),
                        isShowEventDatePicker = true,
                    )
                }
            } else if (current != null && current.term != event.term) {
                confirmEventChange(event)
            } else {
                onSelectEvent(event)
            }
        }
    }

    private fun confirmEventChange(event: Event) {
        _bindingModel.update {
            it?.copy(pendingEventChange = event, suggestedEvents = emptyList())
        }
    }

    fun onEnterEventDate(start: LocalDate?, end: LocalDate?) {
        val current = _bindingModel.value ?: return
        if (!current.isShowEventDatePicker) return
        onSelectEvent(createBookEvent(current.inputEvent, start, end, current.event))
    }

    fun onSelectEvent(event: Event) {
        suggestJob?.cancel()
        _bindingModel.update {
            it?.copy(
                event = event,
                inputEvent = "",
                suggestedEvents = emptyList(),
                isShowEventDatePicker = false,
                pendingEventChange = null,
            )
        }
    }

    fun onDeleteEvent() {
        suggestJob?.cancel()
        _bindingModel.update {
            it?.copy(
                event = null,
                inputEvent = "",
                suggestedEvents = emptyList(),
                pendingEventChange = null,
            )
        }
    }

    fun onSelectPubDate(value: LocalDate?) {
        _bindingModel.update {
            it?.copy(
                pubDate = value,
            )
        }
    }

    fun onDeletePubDate() {
        _bindingModel.update {
            it?.copy(
                pubDate = null,
            )
        }
    }

    fun onSelectImages(paths: List<String>) {
        _bindingModel.update {
            it?.copy(
                imagePaths = it.imagePaths + paths,
            )
        }
    }

    fun onDeleteImage(path: String) {
        _bindingModel.update {
            it?.copy(
                imagePaths = it.imagePaths - path,
            )
        }
    }

    fun onClickSave() {
        suggestJob?.cancel()
        suggestJob = null
        val current = _bindingModel.value ?: return
        if (current.pendingEventChange != null) return
        viewModelScope.launch {
            val circle = current.circle ?: current.inputCircle.takeIf { it.isNotBlank() }?.let { name ->
                circleRepository.findByName(name) ?: Circle.create(name)
            }
            val doujinshi = Doujinshi(
                id = current.id,
                title = current.title,
                circle = circle,
                authors = current.authors,
                tags = current.tags,
                event = current.event,
                pubDate = current.pubDate,
                imagePaths = current.imagePaths,
                createdAt = current.createdAt,
            )
            try {
                doujinshiRepository.update(doujinshi)
            } catch (conflict: EventDateConflict) {
                confirmEventChange(conflict.existing)
                return@launch
            }
            _destination.value = PopBackDestination
        }
    }

    fun onClickDelete() {
        suggestJob?.cancel()
        suggestJob = null
        viewModelScope.launch {
            doujinshiRepository.delete(id)
            _destination.value = PopBackDestination
        }
    }

    fun onDismiss() {
        suggestJob?.cancel()
        suggestJob = null
        _bindingModel.update {
            it?.copy(
                suggestedCircles = listOf(),
                suggestedAuthors = listOf(),
                suggestedTags = listOf(),
                suggestedEvents = listOf(),
                inputEvent = if (it.event == null) it.inputEvent else "",
                isShowEventDatePicker = false,
                pendingEventChange = null,
            )
        }
    }

    fun onBackPress() {
        suggestJob?.cancel()
        suggestJob = null
        _destination.value = PopBackDestination
    }

    fun onCompleteNavigation() {
        _destination.value = null
    }
}
