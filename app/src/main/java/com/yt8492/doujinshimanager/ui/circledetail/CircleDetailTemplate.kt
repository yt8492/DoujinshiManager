package com.yt8492.doujinshimanager.ui.circledetail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yt8492.doujinshimanager.ui.bindingmodel.DoujinshiBindingModel
import com.yt8492.doujinshimanager.ui.component.DoujinshiListItem
import com.yt8492.doujinshimanager.ui.component.PaginationEffect
import com.yt8492.doujinshimanager.ui.component.PaginationStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CircleDetailTemplate(
    uiState: CircleDetailUiState,
    loadMore: () -> Unit,
    onClickEdit: () -> Unit,
    onInputName: (String) -> Unit,
    onClickSave: () -> Unit,
    onConfirmRename: () -> Unit,
    onCancelRename: () -> Unit,
    onClickItem: (DoujinshiBindingModel) -> Unit,
    onClickBack: () -> Unit,
    onRetry: () -> Unit = {},
) {
    val bindingModel = uiState.bindingModel
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = bindingModel.circle.name)
                },
                actions = {
                    if (bindingModel.isEditMode) {
                        IconButton(
                            onClick = onClickSave,
                            enabled = uiState.canSave,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = "保存",
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClickBack,
                        enabled = !uiState.busy,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = "戻る",
                        )
                    }
                },
            )
        },
    ) { padding ->
        val listState = rememberLazyListState()
        PaginationEffect(
            listState, bindingModel.list.size, bindingModel.hasNextPage,
            uiState.canLoadMore, loadMore,
        )
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (bindingModel.isEditMode) {
                val error = when {
                    bindingModel.inputCircleName.isBlank() -> "サークル名を入力してください"
                    uiState.countError -> "影響する冊数の確認に失敗しました。もう一度保存してください"
                    uiState.saveError -> "サークル名の保存に失敗しました"
                    else -> null
                }
                OutlinedTextField(
                    value = bindingModel.inputCircleName,
                    onValueChange = onInputName,
                    label = { Text("サークル名") },
                    singleLine = true,
                    enabled = uiState.canInputName,
                    isError = error != null,
                    supportingText = {
                        Text(error ?: "このサークルに属するすべての本の表示名を変更します")
                    },
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                )
                if (uiState.checkingRename) {
                    Text("影響する冊数を確認しています…", modifier = Modifier.padding(horizontal = 16.dp))
                }
            } else {
                TextButton(onClick = onClickEdit, enabled = uiState.canEdit) {
                    Text("サークル名を一括変更")
                }
            }
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(bindingModel.list, key = { it.id.value }) {
                    DoujinshiListItem(item = it, onClick = onClickItem)
                }
                item(key = "pagination-status") {
                    PaginationStatus(uiState.refreshing || uiState.loadingMore, uiState.loadError, onRetry)
                }
            }
        }
    }
    uiState.renameConfirmation?.let { confirmation ->
        AlertDialog(
            onDismissRequest = onCancelRename,
            title = { Text("サークル名を一括変更") },
            text = {
                Text("${confirmation.oldName} → ${confirmation.newName}\nこのサークルに属する全${confirmation.bookCount}冊に反映されます。")
            },
            confirmButton = {
                TextButton(onClick = onConfirmRename) { Text("一括変更する") }
            },
            dismissButton = {
                TextButton(onClick = onCancelRename) { Text("キャンセル") }
            },
        )
    }
}
