package com.yt8492.doujinshimanager.ui.lib

import com.yt8492.doujinshimanager.shared.domain.model.Tag
import com.yt8492.doujinshimanager.shared.domain.repository.TagRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal val suggestedTagNames = listOf("小説", "漫画")

/** 絞り込みを開くたびに、登録済みのタグだけを通常の入力と同じ完全一致で探す。 */
internal fun TagRepository.tagFilterOptions(dispatcher: CoroutineDispatcher): Flow<List<Tag>> = flow {
    emit(suggestedTagNames.mapNotNull { findByName(it) })
}.flowOn(dispatcher).catch { error ->
    if (error is CancellationException || error !is Exception) throw error
    Napier.w("Failed to load tag suggestions", error)
    emit(emptyList())
}
