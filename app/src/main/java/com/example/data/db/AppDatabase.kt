package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun kbDao(): KnowledgeBaseDao
    abstract fun savedSegmentDao(): SavedSegmentDao
    abstract fun scriptBuilderDao(): ScriptBuilderDao
    abstract fun reviewDao(): ReviewDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE topic_review_items ADD COLUMN scope TEXT NOT NULL DEFAULT 'seerah'")
                database.execSQL("ALTER TABLE topic_review_items ADD COLUMN cluster INTEGER NOT NULL DEFAULT -1")
                database.execSQL("ALTER TABLE topic_review_items ADD COLUMN statusReason TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE topic_review_items ADD COLUMN lowConfidence INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE topic_review_items ADD COLUMN possibleDuplicateWithJson TEXT NOT NULL DEFAULT '[]'")
                database.execSQL("ALTER TABLE topic_review_items ADD COLUMN editorialAngle TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE topic_review_items ADD COLUMN reelValue TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "kb_search_local.db"
                ).addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
