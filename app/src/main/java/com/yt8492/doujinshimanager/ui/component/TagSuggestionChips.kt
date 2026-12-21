package com.yt8492.doujinshimanager.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> TagSuggestionChips(
    options: List<T>,
    name: (T) -> String,
    isSelected: (T) -> Boolean,
    actionLabel: (String) -> String,
    onClick: (T) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { item ->
            val label = name(item)
            val selected = isSelected(item)
            key(label) {
                // 連続タップで隣のタグが選ばれないよう、選択後も同じ位置に残す。
                AssistChip(
                    enabled = !selected,
                    onClick = { onClick(item) },
                    label = { Text(label) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (selected) Icons.Default.Check else Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                    modifier = Modifier.semantics {
                        if (selected) stateDescription = "選択済み" else contentDescription = actionLabel(label)
                    },
                )
            }
        }
    }
}
