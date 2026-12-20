package com.yt8492.doujinshimanager.shared.infra.repository

import com.yt8492.doujinshimanager.database.DoujinshiQueries
import com.yt8492.doujinshimanager.database.Find
import com.yt8492.doujinshimanager.shared.domain.model.Author
import com.yt8492.doujinshimanager.shared.domain.model.AuthorId
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.CircleId
import com.yt8492.doujinshimanager.shared.domain.model.Doujinshi
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiId
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSearchResult
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSearchSpec
import com.yt8492.doujinshimanager.shared.domain.model.Event
import com.yt8492.doujinshimanager.shared.domain.model.EventId
import com.yt8492.doujinshimanager.shared.domain.model.Period
import com.yt8492.doujinshimanager.shared.domain.model.Tag
import com.yt8492.doujinshimanager.shared.domain.model.TagId
import com.yt8492.doujinshimanager.shared.domain.repository.DoujinshiRepository
import com.yt8492.doujinshimanager.shared.domain.repository.EventDateConflict
import com.yt8492.doujinshimanager.shared.infra.converter.DBConverter
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

class DoujinshiRepositoryImpl(
    private val doujinshiQueries: DoujinshiQueries,
) : DoujinshiRepository {
    override suspend fun countByCircle(circleId: CircleId): Long =
        doujinshiQueries.countByCircle(circleId.value).executeAsOne()

    override suspend fun search(searchSpec: DoujinshiSearchSpec, page: Int, size: Int): DoujinshiSearchResult {
        return doujinshiQueries.transactionWithResult {
            val limit = size.toLong() + 1
            val offset = page.toLong() * size
            val query = if (searchSpec == DoujinshiSearchSpec()) {
                doujinshiQueries.findRecent(limit, offset, ::Find)
            } else {
                doujinshiQueries.find(
                    keywordQuery = searchSpec.keyword?.let { "%$it%" },
                    circleId = searchSpec.circle?.value,
                    eventId = searchSpec.event?.value,
                    authorsIsEmpty = searchSpec.authors.isEmpty(),
                    authorIds = searchSpec.authors.map { it.value },
                    tagsIsEmpty = searchSpec.tags.isEmpty(),
                    tagIds = searchSpec.tags.map { it.value },
                    tagsCount = searchSpec.tags.distinct().size.toLong(),
                    startDate = searchSpec.pubTerm?.start?.toString(),
                    endDate = searchSpec.pubTerm?.end?.toString(),
                    sortKey = searchSpec.sortKey.name,
                    limit = limit,
                    offset = offset,
                )
            }
            val rows = query.executeAsList()
            val visible = rows.take(size)
            val chunks = visible.map { it.id }.chunked(900)
            val authors = chunks.flatMap { doujinshiQueries.findAuthorsForBooks(it).executeAsList() }
                .groupBy { it.doujinshi_id }
            val tags = chunks.flatMap { doujinshiQueries.findTagsForBooks(it).executeAsList() }
                .groupBy { it.doujinshi_id }
            val images = chunks.flatMap { doujinshiQueries.findImagesForBooks(it).executeAsList() }
                .groupBy { it.doujinshi_id }
            DoujinshiSearchResult(
                list = visible.map { row ->
                    Doujinshi(
                        id = DoujinshiId(row.id),
                        title = row.title,
                        circle = row.circleId?.let { Circle(CircleId(it), requireNotNull(row.circleName)) },
                        event = row.eventId?.let {
                            Event(EventId(it), requireNotNull(row.eventName),
                                if (row.start_at != null && row.end_at != null) {
                                    Period(LocalDate.parse(row.start_at), LocalDate.parse(row.end_at))
                                } else null,
                            )
                        },
                        authors = authors[row.id].orEmpty().map { Author(AuthorId(it.author_id), it.author_name) }.distinct(),
                        tags = tags[row.id].orEmpty().map { Tag(TagId(it.tag_id), it.tag_name) }.distinct(),
                        imagePaths = images[row.id].orEmpty().map { it.image_path }.distinct(),
                        pubDate = row.pub_date?.let(LocalDate::parse),
                        createdAt = Instant.parse(row.created_at),
                    )
                },
                hasNextPage = rows.size > size,
            )
        }
    }

    override suspend fun get(id: DoujinshiId): Doujinshi? {
        val doujinshis = doujinshiQueries.findById(id.value).executeAsList()
        val doujinshi = doujinshis.firstOrNull() ?: return null
        return Doujinshi(
            id = DoujinshiId(doujinshi.id),
            title = doujinshi.title,
            circle = if (doujinshi.id_ != null && doujinshi.name != null) {
                Circle(
                    id = CircleId(doujinshi.id_),
                    name = doujinshi.name,
                )
            } else {
                null
            },
            event = if (doujinshi.id__ != null && doujinshi.name_ != null) {
                Event(
                    id = EventId(doujinshi.id__),
                    name = doujinshi.name_,
                    term = if (doujinshi.start_at != null && doujinshi.end_at != null) {
                        Period(
                            start = LocalDate.parse(doujinshi.start_at),
                            end = LocalDate.parse(doujinshi.end_at)
                        )
                    } else {
                        null
                    },
                )
            } else {
                null
            },
            authors = doujinshis.mapNotNull {
                if (it.id____ != null && it.name__ != null) {
                    Author(
                        id = AuthorId(it.id____),
                        name = it.name__,
                    )
                } else {
                    null
                }
            }.distinct(),
            tags = doujinshis.mapNotNull {
                if (it.id______ != null && it.name___ != null) {
                    Tag(
                        id = TagId(it.id______),
                        name = it.name___,
                    )
                } else {
                    null
                }
            }.distinct(),
            pubDate = doujinshi.pub_date?.let {
                LocalDate.parse(it)
            },
            imagePaths = doujinshis.mapNotNull {
                it.image_path
            }.distinct(),
            createdAt = Instant.parse(doujinshi.created_at),
        )
    }

    // 文字列順と時系列が一致するよう、3.sqm と同じ UTC・小数9桁で保存する。
    private fun Instant.toDatabaseTimestamp(): String {
        val seconds = toString().removeSuffix("Z").substringBefore('.')
        val fraction = nanosecondsOfSecond.toString().padStart(9, '0')
        return "$seconds.${fraction}Z"
    }

    override suspend fun save(doujinshi: Doujinshi) {
        doujinshiQueries.transaction {
            doujinshiQueries.insertDoujinshi(
                id = doujinshi.id.value,
                title = doujinshi.title,
                circle_id = doujinshi.circle?.let(::resolveCircleId),
                event_id = doujinshi.event?.let(::resolveEventId),
                pub_date = doujinshi.pubDate?.toString(),
                created_at = doujinshi.createdAt.toDatabaseTimestamp(),
            )
            insertAuthors(doujinshi)
            insertTags(doujinshi)
            doujinshi.imagePaths.forEach {
                doujinshiQueries.insertDoujinshiImages(
                    doujinshi_id = doujinshi.id.value,
                    image_path = it,
                )
            }
        }
    }

    private fun resolveCircleId(circle: Circle): String {
        val id = circle.id.value
        if (circle.name.isBlank()) return id
        return doujinshiQueries.resolveCircleId(id, circle.name).executeAsOneOrNull()
            ?: id.also { doujinshiQueries.insertCircle(it, circle.name) }
    }

    private fun resolveEventId(event: Event): String {
        val existing = doujinshiQueries.resolveEvent(event.id.value, event.name)
            .executeAsOneOrNull()?.let(DBConverter::convertToModel)
        if (existing != null) {
            if (existing.id != event.id && existing.term != event.term) {
                throw EventDateConflict(existing)
            }
            return existing.id.value
        }
        doujinshiQueries.insertEvent(
            id = event.id.value,
            name = event.name,
            start_at = event.term?.start?.toString(),
            end_at = event.term?.end?.toString(),
        )
        return event.id.value
    }

    private fun insertAuthors(doujinshi: Doujinshi) {
        doujinshi.authors.forEach { author ->
            val id = doujinshiQueries.resolveAuthorId(author.id.value, author.name).executeAsOneOrNull()
                ?: author.id.value.also { doujinshiQueries.insertAuthor(it, author.name) }
            doujinshiQueries.insertDoujinshisAuthors(
                doujinshi_id = doujinshi.id.value,
                author_id = id,
            )
        }
    }

    private fun insertTags(doujinshi: Doujinshi) {
        doujinshi.tags.forEach { tag ->
            val id = doujinshiQueries.resolveTagId(tag.id.value, tag.name).executeAsOneOrNull()
                ?: tag.id.value.also { doujinshiQueries.insertTag(it, tag.name) }
            doujinshiQueries.insertDoujinshisTags(
                doujinshi_id = doujinshi.id.value,
                tag_id = id,
            )
        }
    }

    override suspend fun update(doujinshi: Doujinshi) {
        val saved = get(doujinshi.id) ?: return
        val addedImages = doujinshi.imagePaths - saved.imagePaths
        val removedImages = saved.imagePaths - doujinshi.imagePaths
        doujinshiQueries.transaction {
            doujinshiQueries.updateDoujinshi(
                id = doujinshi.id.value,
                title = doujinshi.title,
                circle_id = doujinshi.circle?.let(::resolveCircleId),
                event_id = doujinshi.event?.let(::resolveEventId),
                pub_date = doujinshi.pubDate?.toString(),
            )
            // 中間テーブルの挿入順で表示するため、変更のあった項目はこの本の分だけ並べ直す。
            if (saved.authors != doujinshi.authors) {
                doujinshiQueries.deleteDoujinshiAuthorsByDoujinshiId(doujinshi.id.value)
                insertAuthors(doujinshi)
            }
            if (saved.tags != doujinshi.tags) {
                doujinshiQueries.deleteDoujinshiTagsByDoujinshiId(doujinshi.id.value)
                insertTags(doujinshi)
            }
            removedImages.forEach {
                doujinshiQueries.removeDoujinshiImages(
                    doujinshi_id = doujinshi.id.value,
                    image_path = it,
                )
            }
            addedImages.forEach {
                doujinshiQueries.insertDoujinshiImages(
                    doujinshi_id = doujinshi.id.value,
                    image_path = it,
                )
            }
        }
    }

    override suspend fun delete(id: DoujinshiId) {
        doujinshiQueries.transaction {
            doujinshiQueries.deleteDoujinshiAuthorsByDoujinshiId(id.value)
            doujinshiQueries.deleteDoujinshiTagsByDoujinshiId(id.value)
            doujinshiQueries.deleteDoujinshiImagesByDoujinshiId(id.value)
            doujinshiQueries.deleteDoujinshiById(id.value)
        }
    }

    override suspend fun deleteAll() {
        doujinshiQueries.transaction {
            doujinshiQueries.deleteAllDoujinshiAuthors()
            doujinshiQueries.deleteAllDoujinshiTags()
            doujinshiQueries.deleteAllDoujinshiImages()
            doujinshiQueries.deleteAllDoujinshis()
        }
    }
}
