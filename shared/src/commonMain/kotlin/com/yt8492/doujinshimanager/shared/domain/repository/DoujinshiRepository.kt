package com.yt8492.doujinshimanager.shared.domain.repository

import com.yt8492.doujinshimanager.shared.domain.model.CircleId
import com.yt8492.doujinshimanager.shared.domain.model.Doujinshi
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiId
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSearchResult
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSearchSpec
import com.yt8492.doujinshimanager.shared.domain.model.Event

/** 入力後、開催日の異なる同名イベントが別の本で登録された。 */
class EventDateConflict(val existing: Event) : IllegalStateException()

interface DoujinshiRepository {
    suspend fun countByCircle(circleId: CircleId): Long

    suspend fun search(
        searchSpec: DoujinshiSearchSpec = DoujinshiSearchSpec(),
        page: Int = 0,
        size: Int = 30,
    ): DoujinshiSearchResult
    /** Returns null when the requested doujinshi no longer exists. */
    suspend fun get(id: DoujinshiId): Doujinshi?
    suspend fun save(doujinshi: Doujinshi)
    suspend fun update(doujinshi: Doujinshi)
    suspend fun delete(id: DoujinshiId)
    suspend fun deleteAll()
}
