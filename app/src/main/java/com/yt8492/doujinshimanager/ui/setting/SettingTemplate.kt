package com.yt8492.doujinshimanager.ui.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingTemplate(
    onClickBack: () -> Unit,
    onClickExportData: () -> Unit,
    onClickImportData: () -> Unit,
) {
    var showGuide by rememberSaveable { mutableStateOf(false) }
    if (showGuide) {
        GuideDialog(onClose = { showGuide = false })
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = "設定")
                },
                navigationIcon = {
                    IconButton(onClick = onClickBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "戻る",
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .padding(16.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingItem("使い方ガイド") { showGuide = true }
            SettingItem("データのエクスポート", onClickExportData)
            SettingItem("データのインポート", onClickImportData)
        }
    }
}

@Composable
private fun SettingItem(label: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun GuideDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("使い方ガイド") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                GuideSection(
                    "本を登録する",
                    "一覧の右下の「＋」を押し、タイトルを入力します。作者やタグは候補から選ぶか、名前を入力して「追加」を押します。「小説」と「漫画」は両方付けても、どちらも付けなくても構いません。最後に右上の「登録」を押します。",
                )
                GuideSection(
                    "登録した本を編集する",
                    "本を開いて「編集」を押します。作者名などを直すときは「変更」、この本から外すときは「外す」を選び、最後に「保存」を押します。",
                )
                GuideSection(
                    "サークルを変更する",
                    "1冊だけなら、本の詳細で「この本のサークルを変更」を押します。同じサークルの全冊を直すには、サークル名を押して「サークル名を一括変更」を選びます。",
                )
                GuideSection(
                    "本を検索する",
                    "一覧の虫眼鏡を押すと、タイトルで検索できます。右上の絞り込みで作者やタグを指定します。「小説」と「漫画」を両方選ぶと、両方のタグが付いた本が表示されます。",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text("閉じる") }
        },
    )
}

@Composable
private fun GuideSection(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        Text(description)
    }
}
