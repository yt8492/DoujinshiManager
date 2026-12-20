package com.yt8492.doujinshimanager.ui.top

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSortKey
import com.yt8492.doujinshimanager.ui.bindingmodel.DoujinshiBindingModel
import com.yt8492.doujinshimanager.ui.component.DoujinshiListItem
import com.yt8492.doujinshimanager.ui.component.LibrarySortMenu
import com.yt8492.doujinshimanager.ui.component.PaginationEffect
import com.yt8492.doujinshimanager.ui.component.PaginationStatus
import com.yt8492.doujinshimanager.ui.lib.DoujinshiLoadError

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopTemplate(
    bindingModel: TopBindingModel,
    sortKey: DoujinshiSortKey,
    onSortChange: (DoujinshiSortKey) -> Unit,
    loadMore: () -> Unit,
    onClickItem: (DoujinshiBindingModel) -> Unit,
    onClickSearch: () -> Unit,
    onClickAddDoujinshi: () -> Unit,
    onClickSetting: () -> Unit,
    refreshing: Boolean = false,
    loadingMore: Boolean = false,
    loadError: DoujinshiLoadError? = null,
    onRetry: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = "ベッドの下")
                },
                actions = {
                    LibrarySortMenu(sortKey, onSortChange)
                    IconButton(
                        onClick = onClickSearch,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "同人誌を検索する",
                        )
                    }
                    IconButton(
                        onClick = onClickSetting,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "設定",
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onClickAddDoujinshi) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "同人誌を登録する",
                )
            }
        }
    ) { paddingValues ->
        val listState = key(sortKey) { rememberLazyListState() }
        PaginationEffect(
            listState, bindingModel.list.size, bindingModel.hasNextPage,
            !refreshing && !loadingMore && loadError == null, loadMore,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxWidth()
        ) {
            if (bindingModel.list.isEmpty() && !refreshing && loadError == null) {
                item {
                    Text(
                        text = "同人誌が登録されていません",
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxWidth()
                    )
                }
            }
            items(
                items = bindingModel.list,
                key = { it.id.value }
            ) {
                DoujinshiListItem(
                    item = it,
                    onClick = onClickItem,
                )
            }
            // 初回の読み込み表示が末尾に移るとき、スクロール位置が追従しないようにする。
            item {
                PaginationStatus(refreshing || loadingMore, loadError, onRetry)
            }
        }
    }
}
