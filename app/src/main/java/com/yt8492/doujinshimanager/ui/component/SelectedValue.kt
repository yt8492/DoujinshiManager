package com.yt8492.doujinshimanager.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SelectedValue(
    label: String,
    text: String,
    onRemove: () -> Unit,
    onChange: (() -> Unit)? = null,
) {
    val removeLabel = if (onChange == null) "解除" else "外す"
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
        ) {
            Text(text, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            if (onChange != null) {
                TextButton(
                    onClick = onChange,
                    modifier = Modifier.semantics { contentDescription = "${label}「${text}」を変更" },
                ) { Text("変更") }
            }
            TextButton(
                onClick = onRemove,
                modifier = Modifier.semantics { contentDescription = "${label}「${text}」を${removeLabel}" },
            ) { Text(removeLabel) }
        }
    }
}

@Composable
internal fun EditableName(
    label: String,
    name: String,
    onRemove: () -> Unit,
    onChange: (String) -> Unit,
    alreadySelected: (String) -> Boolean = { false },
) {
    var draft by rememberSaveable(name) { mutableStateOf<String?>(null) }
    SelectedValue(label, name, onRemove, onChange = { draft = name })
    val input = draft ?: return
    val duplicate = input != name && alreadySelected(input)
    AlertDialog(
        onDismissRequest = { draft = null },
        title = { Text("${label}を変更") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("この本だけに反映されます。")
                OutlinedTextField(
                    value = input,
                    onValueChange = { draft = it },
                    label = { Text(label) },
                    singleLine = true,
                    isError = duplicate,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (duplicate) {
                    Text("この本にはすでに追加されています。", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = input.isNotBlank() && input != name && !duplicate,
                onClick = {
                    draft = null
                    onChange(input)
                },
            ) { Text("変更する") }
        },
        dismissButton = {
            TextButton(onClick = { draft = null }) { Text("キャンセル") }
        },
    )
}
