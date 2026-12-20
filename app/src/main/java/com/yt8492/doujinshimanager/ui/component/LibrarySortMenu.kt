package com.yt8492.doujinshimanager.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSortKey

@Composable
internal fun LibrarySortMenu(
    sortKey: DoujinshiSortKey,
    onSortChange: (DoujinshiSortKey) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { stateDescription = sortKey.label },
        ) {
            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "並び替え")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DoujinshiSortKey.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = {
                        if (option == sortKey) Icon(Icons.Default.Check, contentDescription = null)
                    },
                    modifier = Modifier.semantics { selected = option == sortKey },
                    onClick = {
                        expanded = false
                        onSortChange(option)
                    },
                )
            }
        }
    }
}

private val DoujinshiSortKey.label: String
    get() = when (this) {
        DoujinshiSortKey.CREATED_DESC -> "登録日時（新しい順）"
        DoujinshiSortKey.CREATED_ASC -> "登録日時（古い順）"
        DoujinshiSortKey.TITLE_ASC -> "タイトル（昇順）"
        DoujinshiSortKey.TITLE_DESC -> "タイトル（降順）"
        DoujinshiSortKey.CIRCLE_ASC -> "サークル名（昇順）"
        DoujinshiSortKey.CIRCLE_DESC -> "サークル名（降順）"
        DoujinshiSortKey.PUB_DESC -> "発行日（新しい順）"
        DoujinshiSortKey.PUB_ASC -> "発行日（古い順）"
    }
