package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface KnowledgeBaseDao {
    @Query("SELECT * FROM knowledge_bases ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<KnowledgeBaseEntity>>

    @Query("SELECT * FROM knowledge_bases ORDER BY importedAt DESC")
    suspend fun getAll(): List<KnowledgeBaseEntity>

    @Query("SELECT * FROM knowledge_bases WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): KnowledgeBaseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(kb: KnowledgeBaseEntity)

    @Query("DELETE FROM knowledge_bases WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE knowledge_bases SET embeddingsPath = :embPath, embeddingsMetaPath = :metaPath WHERE id = :id")
    suspend fun updateEmbeddings(id: String, embPath: String?, metaPath: String?)
}

@Dao
interface SavedSegmentDao {
    @Query("SELECT * FROM saved_segments ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SavedSegmentEntity>>

    @Query("SELECT * FROM saved_segments WHERE isFavorite = 1 OR note != '' ORDER BY updatedAt DESC")
    fun observeFavoritesAndNotes(): Flow<List<SavedSegmentEntity>>

    @Query("SELECT * FROM saved_segments WHERE savedKey = :key LIMIT 1")
    suspend fun getByKey(key: String): SavedSegmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SavedSegmentEntity)

    @Query("DELETE FROM saved_segments WHERE savedKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("SELECT * FROM collections ORDER BY createdAt DESC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: Long)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId")
    suspend fun deleteCollectionLinks(collectionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addItemToCollection(link: CollectionItemCrossRef)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND savedKey = :savedKey")
    suspend fun removeItemFromCollection(collectionId: Long, savedKey: String)

    @Query("SELECT * FROM collection_items")
    fun observeAllCollectionLinks(): Flow<List<CollectionItemCrossRef>>

    @Query(
        """
        SELECT s.* FROM saved_segments s
        INNER JOIN collection_items ci ON s.savedKey = ci.savedKey
        WHERE ci.collectionId = :collectionId
        ORDER BY ci.addedAt DESC
        """
    )
    suspend fun getSegmentsForCollection(collectionId: Long): List<SavedSegmentEntity>
}

@Dao
interface ScriptBuilderDao {
    @Query("SELECT * FROM script_items ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<ScriptItemEntity>>

    @Query("SELECT * FROM script_items ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<ScriptItemEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM script_items")
    suspend fun getMaxOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ScriptItemEntity): Long

    @Update
    suspend fun update(item: ScriptItemEntity)

    @Update
    suspend fun updateAll(items: List<ScriptItemEntity>)

    @Query("DELETE FROM script_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM script_items")
    suspend fun clearAll()
}

@Dao
interface ReviewDao {
    @Query("SELECT * FROM topic_review_sessions ORDER BY importedAt DESC")
    fun observeTopicSessions(): Flow<List<TopicReviewSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTopicSession(session: TopicReviewSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTopicItems(items: List<TopicReviewItemEntity>)

    @Query("SELECT * FROM topic_review_items WHERE sessionId = :sessionId ORDER BY rowIndex ASC")
    fun observeTopicItems(sessionId: Long): Flow<List<TopicReviewItemEntity>>

    @Query("SELECT * FROM topic_review_items WHERE sessionId = :sessionId ORDER BY rowIndex ASC")
    suspend fun getTopicItems(sessionId: Long): List<TopicReviewItemEntity>

    @Query("UPDATE topic_review_items SET decision = :decision, reviewerNote = :note WHERE id = :itemId")
    suspend fun updateTopicDecision(itemId: Long, decision: String, note: String)

    @Query("DELETE FROM topic_review_items WHERE sessionId = :sessionId")
    suspend fun deleteTopicItemsBySession(sessionId: Long)

    @Query("DELETE FROM topic_review_sessions WHERE id = :sessionId")
    suspend fun deleteTopicSession(sessionId: Long)

    // Gold-set
    @Query("SELECT * FROM gold_set_sessions ORDER BY importedAt DESC")
    fun observeGoldSetSessions(): Flow<List<GoldSetSessionEntity>>

    @Query("SELECT * FROM gold_set_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getGoldSetSession(sessionId: Long): GoldSetSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoldSetSession(session: GoldSetSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoldSetRows(rows: List<GoldSetRowEntity>)

    @Query("SELECT * FROM gold_set_rows WHERE sessionId = :sessionId ORDER BY rowIndex ASC")
    fun observeGoldSetRows(sessionId: Long): Flow<List<GoldSetRowEntity>>

    @Query("SELECT * FROM gold_set_rows WHERE sessionId = :sessionId ORDER BY rowIndex ASC")
    suspend fun getGoldSetRows(sessionId: Long): List<GoldSetRowEntity>

    @Query("UPDATE gold_set_rows SET score = :score WHERE id = :rowId")
    suspend fun updateGoldSetScore(rowId: Long, score: String)

    @Query("DELETE FROM gold_set_rows WHERE sessionId = :sessionId")
    suspend fun deleteGoldSetRowsBySession(sessionId: Long)

    @Query("DELETE FROM gold_set_sessions WHERE id = :sessionId")
    suspend fun deleteGoldSetSession(sessionId: Long)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}
