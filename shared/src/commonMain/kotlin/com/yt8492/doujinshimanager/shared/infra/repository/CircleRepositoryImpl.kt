package com.yt8492.doujinshimanager.shared.infra.repository

import com.yt8492.doujinshimanager.database.CircleQueries
import com.yt8492.doujinshimanager.shared.domain.model.Circle
import com.yt8492.doujinshimanager.shared.domain.model.CircleId
import com.yt8492.doujinshimanager.shared.domain.repository.CircleRepository
import com.yt8492.doujinshimanager.shared.infra.converter.DBConverter

class CircleRepositoryImpl(
    private val queries: CircleQueries,
) : CircleRepository {
    override suspend fun fuzzyFind(circleName: String): List<Circle> {
        return queries.search(prefixPattern = likePrefixPattern(circleName), exactName = circleName)
            .executeAsList()
            .map {
                DBConverter.convertToModel(it)
            }
    }

    override suspend fun findByName(circleName: String): Circle? {
        return queries.findByName(circleName)
            .executeAsOneOrNull()
            ?.let {
                DBConverter.convertToModel(it)
            }
    }

    override suspend fun getOrNull(id: CircleId): Circle? =
        queries.find(id.value).executeAsOneOrNull()?.let(DBConverter::convertToModel)

    override suspend fun get(id: CircleId): Circle {
        return queries.find(id.value)
            .executeAsOne()
            .let {
                DBConverter.convertToModel(it)
            }
    }

    override suspend fun save(circle: Circle) {
        require(circle.name.isNotBlank()) { "Circle name must not be blank" }
        queries.transaction {
            queries.insert(circle.id.value, circle.name)
        }
    }

    override suspend fun update(circle: Circle) {
        require(circle.name.isNotBlank()) { "Circle name must not be blank" }
        queries.update(circle.name, circle.id.value)
    }

    override suspend fun getAll(): List<Circle> {
        return queries.getAll()
            .executeAsList()
            .map {
                DBConverter.convertToModel(it)
            }
    }

    override suspend fun deleteAll() {
        queries.deleteAll()
    }
}
