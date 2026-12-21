package com.yt8492.doujinshimanager.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.yt8492.doujinshimanager.shared.domain.model.Event
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import java.time.format.DateTimeFormatter

private val dateFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")

@Composable
internal fun <T> BookNameInput(
    label: String,
    input: String,
    onInput: (String) -> Unit,
    suggestions: List<T>,
    name: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    onAdd: ((String) -> Unit)? = null,
    onFocus: () -> Unit = {},
    duplicate: Boolean = false,
) {
    Box {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = onInput,
                label = { Text(label) },
                singleLine = true,
                isError = duplicate,
                supportingText = if (duplicate) {
                    { Text("この本にはすでに追加されています。") }
                } else null,
                modifier = Modifier.weight(1f).onFocusChanged { if (it.isFocused) onFocus() },
            )
            if (onAdd != null) {
                TextButton(
                    onClick = { onAdd(input) },
                    enabled = input.isNotBlank() && !duplicate,
                    modifier = Modifier.semantics { contentDescription = "${label}を追加" },
                ) { Text("追加") }
            }
        }
        DropdownMenu(
            expanded = suggestions.isNotEmpty(),
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = false),
        ) {
            suggestions.forEach { suggestion ->
                DropdownMenuItem(
                    text = { Text(name(suggestion)) },
                    onClick = { onSelect(suggestion) },
                )
            }
        }
    }
}

@Composable
internal fun <T> BookNamesField(
    label: String,
    selected: List<T>,
    input: String,
    onInput: (String) -> Unit,
    suggestions: List<T>,
    name: (T) -> String,
    onSelect: (T) -> Unit,
    onSubmit: (T?, String) -> Unit,
    onRemove: (T) -> Unit,
    onDismiss: () -> Unit,
    onFocus: () -> Unit = {},
    quickAddNames: List<String> = emptyList(),
) {
    val selectedNames = selected.map(name).toSet()
    val quickAdds = if (input.isEmpty()) quickAddNames else emptyList()
    Column {
        BookNameInput(
            label = label,
            input = input,
            onInput = onInput,
            suggestions = suggestions
                .filterNot { name(it) in selectedNames || name(it) in quickAdds }
                .distinctBy(name),
            name = name,
            onSelect = onSelect,
            onDismiss = onDismiss,
            onAdd = { onSubmit(null, it) },
            onFocus = onFocus,
            duplicate = input.isNotBlank() && input in selectedNames,
        )
        if (quickAdds.isNotEmpty()) {
            TagSuggestionChips(
                options = quickAdds,
                name = { it },
                isSelected = selectedNames::contains,
                actionLabel = { "$label「$it」を追加" },
                onClick = { onSubmit(null, it) },
            )
        }
        selected.forEach { item ->
            key(item) {
                Box(Modifier.padding(top = 6.dp)) {
                    EditableName(
                        label = label,
                        name = name(item),
                        onChange = { onSubmit(item, it) },
                        onRemove = { onRemove(item) },
                        alreadySelected = selectedNames::contains,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookEventField(
    event: Event?,
    input: String,
    suggestions: List<Event>,
    showDatePicker: Boolean,
    pendingEventChange: Event?,
    onInput: (String) -> Unit,
    onSelect: (Event) -> Unit,
    onSubmitName: (String) -> Unit,
    onSubmitDates: (LocalDate?, LocalDate?) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onFocus: () -> Unit = {},
) {
    if (event != null) {
        InputSection(label = "イベント") {
            EditableName(
                label = "イベント名",
                name = event.name,
                onRemove = onRemove,
                onChange = onSubmitName,
            )
        }
        if (pendingEventChange != null) {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("既存のイベントに切り替えますか？") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (event.name == pendingEventChange.name) {
                            Text("同名のイベントが別の開催日で登録されました。切り替えたあと、もう一度保存してください。")
                        } else {
                            Text("切り替えると、この本に表示される開催日が変わります。")
                        }
                        Text("変更前「${event.name}」\n${event.displayDates()}")
                        Text("変更後「${pendingEventChange.name}」\n${pendingEventChange.displayDates()}")
                    }
                },
                confirmButton = {
                    TextButton(onClick = { onSelect(pendingEventChange) }) { Text("切り替える") }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("キャンセル") }
                },
            )
        }
    } else {
        BookNameInput(
            label = "イベント名",
            input = input,
            onInput = onInput,
            suggestions = suggestions,
            name = { it.name },
            onSelect = onSelect,
            onDismiss = onDismiss,
            onAdd = onSubmitName,
            onFocus = onFocus,
        )
    }
    if (showDatePicker) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = event?.term?.start?.toPickerMillis(),
            initialSelectedEndDateMillis = event?.term?.end?.toPickerMillis(),
        )
        ModalBottomSheet(onDismissRequest = onDismiss) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("キャンセル") }
                TextButton(
                    onClick = {
                        onSubmitDates(
                            state.selectedStartDateMillis?.toPickerDate(),
                            state.selectedEndDateMillis?.toPickerDate(),
                        )
                    },
                ) {
                    val singleDay = state.selectedStartDateMillis != null && state.selectedEndDateMillis == null
                    Text(if (singleDay) "この1日で決定" else "決定")
                }
            }
            DateRangePicker(state = state)
        }
    }
}

private fun Event.displayDates(): String {
    val dates = term ?: return "開催日未設定"
    val start = dates.start.toJavaLocalDate().format(dateFormatter)
    if (dates.start == dates.end) return start
    return "$start ~ ${dates.end.toJavaLocalDate().format(dateFormatter)}"
}

// Material の日付選択は UTC の午前 0 時を返す。
private fun LocalDate.toPickerMillis(): Long = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

private fun Long.toPickerDate(): LocalDate =
    Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PublicationDateField(
    date: LocalDate?,
    initialDate: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    onRemove: () -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    InputSection(label = "発行日") {
        if (date == null) {
            OutlinedButton(onClick = { choosing = true }) { Text("選択") }
        } else {
            SelectedValue(
                label = "発行日",
                text = date.toJavaLocalDate().format(dateFormatter),
                onChange = { choosing = true },
                onRemove = onRemove,
            )
        }
    }
    if (choosing) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: initialDate)?.toPickerMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { choosing = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let {
                            onSelect(it.toPickerDate())
                        }
                        choosing = false
                    },
                ) { Text("決定") }
            },
            dismissButton = {
                TextButton(onClick = { choosing = false }) { Text("キャンセル") }
            },
        ) {
            DatePicker(state = state)
        }
    }
}
