package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        KnowledgeBaseEntity::class,
        SavedSegmentEntity::class,
        CollectionEntity::class,
        CollectionItemCrossRef::class,
        ScriptItemEntity::class,
        TopicReviewSessionEntity::class,
        TopicReviewItemEntity::class,
        GoldSetSessionEntity::class,
        GoldSetRowEntity::class,
        SearchHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun kbDao(): KnowledgeBaseDao
    abstract fun savedSegmentDao(): SavedSegmentDao
    abstract fun scriptBuilderDao(): ScriptBuilderDao
    abstract fun reviewDao(): ReviewDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "kb_search_local.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
