package com.yt8492.doujinshimanager.di

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yt8492.doujinshimanager.Constants
import com.yt8492.doujinshimanager.database.Database
import com.yt8492.doujinshimanager.ui.lib.LibrarySortPreference
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val infraModule = module {
    single {
        LibrarySortPreference.from(androidContext().getSharedPreferences("library", Context.MODE_PRIVATE))
    }
    factory<SqlDriver> {
        AndroidSqliteDriver(Database.Schema, androidContext(), Constants.databaseName)
    }
}
