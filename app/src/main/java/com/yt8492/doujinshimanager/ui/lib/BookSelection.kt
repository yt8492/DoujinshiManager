package com.yt8492.doujinshimanager.ui.lib

import com.yt8492.doujinshimanager.shared.domain.model.Event
import com.yt8492.doujinshimanager.shared.domain.model.Period
import kotlinx.datetime.LocalDate

/** 同名の別IDがあっても、すでに選んだ項目とその表示順を優先する。 */
internal fun <T : Any> List<T>.addOrReplace(previous: T?, value: T, name: (T) -> String): List<T> = when {
    any { name(it) == name(value) } -> this
    previous == null -> this + value
    else -> map { if (it == previous) value else it }
}

internal fun createBookEvent(name: String, start: LocalDate?, end: LocalDate?, previous: Event?): Event {
    val term = if (start == null) previous?.term else Period(start, end ?: start)
    return Event.create(name, term)
}
