package com.yt8492.doujinshimanager.ui.lib

import android.content.SharedPreferences
import androidx.core.content.edit
import com.yt8492.doujinshimanager.shared.domain.model.DoujinshiSortKey

class LibrarySortPreference(
    initial: DoujinshiSortKey = DoujinshiSortKey.CREATED_DESC,
    private val persist: (DoujinshiSortKey) -> Unit = {},
) {
    var sortKey = initial
        set(value) {
            if (field == value) return
            field = value
            persist(value)
        }

    companion object {
        private const val KEY = "library_sort_key"

        fun from(preferences: SharedPreferences): LibrarySortPreference {
            val saved = preferences.getString(KEY, null)
            val initial = DoujinshiSortKey.entries.find { it.name == saved }
                ?: DoujinshiSortKey.CREATED_DESC
            return LibrarySortPreference(initial) { key ->
                preferences.edit { putString(KEY, key.name) }
            }
        }
    }
}
