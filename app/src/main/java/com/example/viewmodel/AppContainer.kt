package com.example.viewmodel

import android.content.Context
import com.example.data.db.AppDatabase
import com.example.data.kb.DenseVectorEngine
import com.example.data.kb.KbImporter
import com.example.data.kb.KbSqliteEngine
import com.example.data.prefs.SettingsStore
import com.example.data.review.ReviewImporter

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val settingsStore: SettingsStore = SettingsStore(appContext)
    val sqliteEngine: KbSqliteEngine = KbSqliteEngine()
    val kbImporter: KbImporter = KbImporter(appContext, sqliteEngine)
    val denseVectorEngine: DenseVectorEngine = DenseVectorEngine()
    val reviewImporter: ReviewImporter = ReviewImporter(appContext)
}
