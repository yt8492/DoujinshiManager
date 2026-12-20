package com.yt8492.doujinshimanager.ui.register

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraEnhance
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yt8492.doujinshimanager.shared.domain.model.Author
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.Event
import com.yt8492.doujinshimanager.shared.domain.model.Tag
import com.yt8492.doujinshimanager.ui.component.BookEventField
import com.yt8492.doujinshimanager.ui.component.BookNameInput
import com.yt8492.doujinshimanager.ui.component.BookNamesField
import com.yt8492.doujinshimanager.ui.component.EditableName
import com.yt8492.doujinshimanager.ui.component.InputSection
import com.yt8492.doujinshimanager.ui.component.PublicationDateField
import com.yt8492.doujinshimanager.ui.lib.suggestedTagNames
import com.yt8492.doujinshimanager.ui.theme.DoujinshiManagerTheme
import kotlinx.datetime.LocalDate
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterTemplate(
    bindingModel: RegisterBindingModel,
    onInputTitle: (String) -> Unit,
    onFocusCircle: () -> Unit,
    onInputCircle: (String) -> Unit,
    onSelectCircle: (Circle) -> Unit,
    onChangeCircle: (String) -> Unit,
    onDeleteCircle: () -> Unit,
    onFocusAuthor: () -> Unit,
    onInputAuthor: (String) -> Unit,
    onEnterAuthor: (Author?, String) -> Unit,
    onSelectAuthor: (Author) -> Unit,
    onDeleteAuthor: (Author) -> Unit,
    onFocusTag: () -> Unit,
    onInputTag: (String) -> Unit,
    onEnterTag: (Tag?, String) -> Unit,
    onSelectTag: (Tag) -> Unit,
    onDeleteTag: (Tag) -> Unit,
    onFocusEvent: () -> Unit,
    onInputEvent: (String) -> Unit,
    onEnterEventName: (String) -> Unit,
    onEnterEventDate: (LocalDate?, LocalDate?) -> Unit,
    onSelectEvent: (Event) -> Unit,
    onDeleteEvent: () -> Unit,
    onSelectPubDate: (LocalDate) -> Unit,
    onDeletePubDate: () -> Unit,
    onClickAddImage: () -> Unit,
    onClickTakePicture: () -> Unit,
    onDeleteImage: (String) -> Unit,
    onClickRegister: () -> Unit,
    onClickPick: () -> Unit,
    onDismiss: () -> Unit,
    onBackPress: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = "同人誌登録")
                },
                actions = {
                    TextButton(onClick = onClickPick) {
                        Text(text = "コピー")
                    }
                    TextButton(onClick = onClickRegister) {
                        Text(text = "登録")
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackPress) {
                        Icon(imageVector = Icons.AutoMirrored.Default.ArrowBack, contentDescription = "戻る")
                    }
                }
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .imePadding()
                .padding(horizontal = 16.dp)
                .fillMaxSize()
                .verticalScroll(
                    state = rememberScrollState(),
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            InputSection(label = "タイトル") {
                OutlinedTextField(
                    value = bindingModel.title,
                    onValueChange = onInputTitle,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
            InputSection(label = "サークル") {
                if (bindingModel.circle != null) {
                    EditableName(
                        label = "サークル名",
                        name = bindingModel.circle.name,
                        onRemove = onDeleteCircle,
                        onChange = onChangeCircle,
                    )
                } else {
                    BookNameInput(
                        label = "サークル名",
                        input = bindingModel.inputCircle,
                        onInput = onInputCircle,
                        onFocus = onFocusCircle,
                        suggestions = bindingModel.suggestedCircles,
                        name = { it.name },
                        onSelect = onSelectCircle,
                        onDismiss = onDismiss,
                    )
                }
                Text(
                    "空欄のままでも登録できます。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            BookNamesField(
                label = "作者名",
                selected = bindingModel.authors,
                input = bindingModel.inputAuthor,
                onInput = onInputAuthor,
                onFocus = onFocusAuthor,
                suggestions = bindingModel.suggestedAuthors,
                name = { it.name },
                onSelect = onSelectAuthor,
                onSubmit = onEnterAuthor,
                onRemove = onDeleteAuthor,
                onDismiss = onDismiss,
            )
            BookNamesField(
                label = "タグ",
                quickAddNames = suggestedTagNames,
                selected = bindingModel.tags,
                input = bindingModel.inputTag,
                onInput = onInputTag,
                onFocus = onFocusTag,
                suggestions = bindingModel.suggestedTags,
                name = { it.name },
                onSelect = onSelectTag,
                onSubmit = onEnterTag,
                onRemove = onDeleteTag,
                onDismiss = onDismiss,
            )
            BookEventField(
                event = bindingModel.event,
                input = bindingModel.inputEvent,
                suggestions = bindingModel.suggestedEvents,
                showDatePicker = bindingModel.isShowEventDatePicker,
                pendingEventChange = bindingModel.pendingEventChange,
                onInput = onInputEvent,
                onFocus = onFocusEvent,
                onSelect = onSelectEvent,
                onSubmitName = onEnterEventName,
                onSubmitDates = onEnterEventDate,
                onRemove = onDeleteEvent,
                onDismiss = onDismiss,
            )
            PublicationDateField(
                date = bindingModel.pubDate,
                initialDate = bindingModel.event?.term?.start,
                onSelect = onSelectPubDate,
                onRemove = onDeletePubDate,
            )
            InputSection(label = "画像") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(bindingModel.imagePaths) {
                        Box(
                            contentAlignment = Alignment.TopEnd,
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(File(it))
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .size(
                                        width = 128.dp,
                                        height = 96.dp,
                                    ),
                            )
                            IconButton(
                                onClick = {
                                    onDeleteImage(it)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cancel,
                                    contentDescription = "この本から画像を外す",
                                )
                            }
                        }
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .clickable {
                                    onClickAddImage()
                                }
                                .size(
                                    width = 128.dp,
                                    height = 96.dp,
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "追加",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .clickable {
                                    onClickTakePicture()
                                }
                                .size(
                                    width = 128.dp,
                                    height = 96.dp,
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraEnhance,
                                contentDescription = "撮影",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun RegisterTemplatePreview() {
    DoujinshiManagerTheme(darkTheme = true) {
        RegisterTemplate(
            bindingModel = RegisterBindingModel.empty()
                .copy(
                    title = "hoge",
                    circle = Circle.create("hoge"),
                    inputAuthor = "hoge",
                    suggestedAuthors = listOf(
                        Author.create("hoge"),
                        Author.create("hogehoge"),
                    ),
                    authors = listOf(
                        Author.create("hoge"),
                    )
                ),
            onInputTitle = {},
            onFocusCircle = {},
            onInputCircle = {},
            onSelectCircle = {},
            onChangeCircle = {},
            onDeleteCircle = {},
            onFocusAuthor = {},
            onInputAuthor = {},
            onEnterAuthor = { _, _ -> },
            onSelectAuthor = {},
            onDeleteAuthor = {},
            onFocusTag = {},
            onInputTag = {},
            onEnterTag = { _, _ -> },
            onSelectTag = {},
            onDeleteTag = {},
            onFocusEvent = {},
            onInputEvent = {},
            onEnterEventName = {},
            onEnterEventDate = { _, _ -> },
            onSelectEvent = {},
            onDeleteEvent = {},
            onSelectPubDate = {},
            onDeletePubDate = {},
            onClickAddImage = {},
            onClickTakePicture = {},
            onDeleteImage = {},
            onClickRegister = {},
            onClickPick = {},
            onDismiss = {},
            onBackPress = {},
        )
    }
}
