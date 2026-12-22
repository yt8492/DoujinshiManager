package com.yt8492.doujinshimanager.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yt8492.doujinshimanager.shared.domain.model.Author
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSortKey
import com.yt8492.doujinshimanager.shared.domain.model.Event
import com.yt8492.doujinshimanager.shared.domain.model.Tag
import com.yt8492.doujinshimanager.ui.bindingmodel.DoujinshiBindingModel
import com.yt8492.doujinshimanager.ui.component.DoujinshiListItem
import com.yt8492.doujinshimanager.ui.component.InputSection
import com.yt8492.doujinshimanager.ui.component.LibrarySortMenu
import com.yt8492.doujinshimanager.ui.component.PaginationEffect
import com.yt8492.doujinshimanager.ui.component.PaginationStatus
import com.yt8492.doujinshimanager.ui.component.SelectedValue
import com.yt8492.doujinshimanager.ui.component.TagSuggestionChips
import com.yt8492.doujinshimanager.ui.theme.DoujinshiManagerTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchTemplate(
    bindingModel: SearchBindingModel,
    tagFilterOptions: Flow<List<Tag>>,
    onInputTitle: (String) -> Unit,
    toggleShowSearchOption: () -> Unit,
    onInputCircle: (String) -> Unit,
    onSelectCircle: (Circle) -> Unit,
    onDeleteCircle: () -> Unit,
    onInputAuthor: (String) -> Unit,
    onSelectAuthor: (Author) -> Unit,
    onDeleteAuthor: (Author) -> Unit,
    onInputTag: (String) -> Unit,
    onSelectTag: (Tag) -> Unit,
    onDeleteTag: (Tag) -> Unit,
    onInputEvent: (String) -> Unit,
    onSelectEvent: (Event) -> Unit,
    onDeleteEvent: () -> Unit,
    onClickItem: (DoujinshiBindingModel) -> Unit,
    loadMore: () -> Unit,
    onDismiss: () -> Unit,
    onBackPress: () -> Unit,
    onRetry: () -> Unit = {},
    onSortChange: ((DoujinshiSortKey) -> Unit)? = null,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    TextField(
                        value = bindingModel.title,
                        onValueChange = onInputTitle,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                            )
                        },
                        placeholder = {
                            Text(text = "タイトル")
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackPress) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = "戻る",
                        )
                    }
                },
                actions = {
                    if (onSortChange != null) {
                        LibrarySortMenu(bindingModel.sortKey, onSortChange)
                    }
                    IconButton(onClick = toggleShowSearchOption) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = if (bindingModel.isShowSearchOptions) "絞り込みを閉じる" else "絞り込み",
                        )
                    }
                }
            )
        }
    ) { paddingValues ->  
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxWidth(),
        ) {
            if (bindingModel.isShowSearchOptions) {
                val filterTags by tagFilterOptions.collectAsStateWithLifecycle(initialValue = emptyList())
                SearchOptionSheet(
                    bindingModel = bindingModel,
                    filterTags = filterTags,
                    onInputCircle = onInputCircle,
                    onSelectCircle = onSelectCircle,
                    onDeleteCircle = onDeleteCircle,
                    onInputAuthor = onInputAuthor,
                    onSelectAuthor = onSelectAuthor,
                    onDeleteAuthor = onDeleteAuthor,
                    onInputTag = onInputTag,
                    onSelectTag = onSelectTag,
                    onDeleteTag = onDeleteTag,
                    onInputEvent = onInputEvent,
                    onSelectEvent = onSelectEvent,
                    onDeleteEvent = onDeleteEvent,
                    onDismiss = onDismiss,
                )
            }
            val listState = key(bindingModel.sortKey) { rememberLazyListState() }
            PaginationEffect(
                listState, bindingModel.searchResult.size, bindingModel.hasNextPage,
                !bindingModel.refreshing && !bindingModel.loadingMore && bindingModel.loadError == null, loadMore,
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
            ) {
                if (bindingModel.searchResult.isEmpty() && !bindingModel.refreshing && bindingModel.loadError == null) {
                    item {
                        Text(
                            text = "同人誌が見つかりませんでした",
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(16.dp)
                                .fillMaxWidth()
                        )
                    }
                }
                items(
                    items = bindingModel.searchResult,
                    key = { it.id.value }
                ) {
                    DoujinshiListItem(
                        item = it,
                        onClick = onClickItem,
                    )
                }
                // 初回の読み込み表示が末尾に移るとき、スクロール位置が追従しないようにする。
                item {
                    PaginationStatus(bindingModel.refreshing || bindingModel.loadingMore, bindingModel.loadError, onRetry)
                }
            }
        }
    }
}

@Composable
private fun SearchOptionSheet(
    bindingModel: SearchBindingModel,
    filterTags: List<Tag>,
    onInputCircle: (String) -> Unit,
    onSelectCircle: (Circle) -> Unit,
    onDeleteCircle: () -> Unit,
    onInputAuthor: (String) -> Unit,
    onSelectAuthor: (Author) -> Unit,
    onDeleteAuthor: (Author) -> Unit,
    onInputTag: (String) -> Unit,
    onSelectTag: (Tag) -> Unit,
    onDeleteTag: (Tag) -> Unit,
    onInputEvent: (String) -> Unit,
    onSelectEvent: (Event) -> Unit,
    onDeleteEvent: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        InputSection(label = "サークル名") {
            Box {
                if (bindingModel.circle != null) {
                    SelectedValue(
                        label = "サークル名の絞り込み",
                        text = bindingModel.circle.name,
                        onRemove = onDeleteCircle,
                    )
                } else {
                    OutlinedTextField(
                        value = bindingModel.inputCircle,
                        onValueChange = onInputCircle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                DropdownMenu(
                    expanded = bindingModel.suggestedCircles.isNotEmpty(),
                    onDismissRequest = onDismiss,
                    properties = PopupProperties(focusable = false),
                ) {
                    bindingModel.suggestedCircles.forEach { circle ->
                        DropdownMenuItem(
                            text = {
                                Text(text = circle.name)
                            },
                            onClick = {
                                onSelectCircle(circle)
                            }
                        )
                    }
                }
            }
        }
        InputSection(label = "作者名") {
            Column {
                Box {
                    OutlinedTextField(
                        value = bindingModel.inputAuthor,
                        onValueChange = onInputAuthor,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "絞り込む作者名" },
                    )
                    DropdownMenu(
                        expanded = bindingModel.suggestedAuthors.isNotEmpty(),
                        onDismissRequest = onDismiss,
                        properties = PopupProperties(focusable = false),
                    ) {
                        bindingModel.suggestedAuthors.forEach { author ->
                            DropdownMenuItem(
                                text = {
                                    Text(text = author.name)
                                },
                                onClick = {
                                    onSelectAuthor(author)
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bindingModel.authors.forEach { author ->
                        SelectedValue(
                            label = "作者名の絞り込み",
                            text = author.name,
                            onRemove = { onDeleteAuthor(author) },
                        )
                    }
                }
            }
        }
        InputSection(label = "タグ") {
            val quickTags = if (bindingModel.inputTag.isEmpty()) filterTags else emptyList()
            val suggestions = bindingModel.suggestedTags.filterNot { tag ->
                bindingModel.hasTag(tag) || quickTags.any { it.name == tag.name }
            }
            Column {
                Box {
                    OutlinedTextField(
                        value = bindingModel.inputTag,
                        onValueChange = onInputTag,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "絞り込むタグ名" },
                    )
                    DropdownMenu(
                        expanded = suggestions.isNotEmpty(),
                        onDismissRequest = onDismiss,
                        properties = PopupProperties(focusable = false),
                    ) {
                        suggestions.forEach { tag ->
                            DropdownMenuItem(
                                text = {
                                    Text(text = tag.name)
                                },
                                onClick = {
                                    onSelectTag(tag)
                                }
                            )
                        }
                    }
                }
                if (quickTags.isNotEmpty()) {
                    TagSuggestionChips(
                        options = quickTags,
                        name = Tag::name,
                        isSelected = bindingModel::hasTag,
                        actionLabel = { "タグ「$it」で絞り込む" },
                        onClick = onSelectTag,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bindingModel.tags.forEach { tag ->
                        SelectedValue(
                            label = "タグの絞り込み",
                            text = tag.name,
                            onRemove = { onDeleteTag(tag) },
                        )
                    }
                }
            }
        }
        InputSection(label = "イベント") {
            Box {
                if (bindingModel.event != null) {
                    SelectedValue(
                        label = "イベント名の絞り込み",
                        text = bindingModel.event.name,
                        onRemove = onDeleteEvent,
                    )
                } else {
                    OutlinedTextField(
                        value = bindingModel.inputEvent,
                        onValueChange = onInputEvent,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                DropdownMenu(
                    expanded = bindingModel.suggestedEvents.isNotEmpty(),
                    onDismissRequest = onDismiss,
                    properties = PopupProperties(focusable = false),
                ) {
                    bindingModel.suggestedEvents.forEach { event ->
                        DropdownMenuItem(
                            text = {
                                Text(text = event.name)
                            },
                            onClick = {
                                onSelectEvent(event)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun SearchTemplatePreview() {
    DoujinshiManagerTheme {
        SearchTemplate(
            tagFilterOptions = emptyFlow(),
            bindingModel = SearchBindingModel.empty().copy(
                title = "道草屋",
                isShowSearchOptions = true,
            ),
            onInputTitle = {},
            toggleShowSearchOption = {},
            onInputCircle = {},
            onSelectCircle = {},
            onDeleteCircle = {},
            onInputAuthor = {},
            onSelectAuthor = {},
            onDeleteAuthor = {},
            onInputTag = {},
            onSelectTag = {},
            onDeleteTag = {},
            onInputEvent = {},
            onSelectEvent = {},
            onDeleteEvent = {},
            onDismiss = {},
            onClickItem = {},
            loadMore = {},
            onBackPress = {},
        )
    }
}
