package com.aiagent.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import javax.inject.Singleton

/** A chat, or the private word list. [header] (title) and [payload] are ciphertext. */
@Entity(tableName = "documents")
class DocumentEntity(
    @PrimaryKey val id: String,
    val header: ByteArray,
    val payload: ByteArray,
    val updatedAt: Long,
    val remoteId: String? = null,
    val remoteRev: String? = null,
    val dirty: Boolean = true,
    val deleted: Boolean = false,
)

class DocumentHeader(
    val id: String,
    val header: ByteArray,
    val updatedAt: Long,
)

@Dao
interface DocumentDao {
    @Query("SELECT id, header, updatedAt FROM documents WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun headers(): Flow<List<DocumentHeader>>

    @Query("SELECT * FROM documents WHERE id = :id AND deleted = 0")
    fun observe(id: String): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun get(id: String): DocumentEntity?

    @Query("SELECT id FROM documents WHERE dirty = 1 AND deleted = 0")
    suspend fun dirtyIds(): List<String>

    @Query("SELECT id FROM documents WHERE deleted = 1")
    suspend fun deletedIds(): List<String>

    @Query("SELECT COUNT(*) FROM documents WHERE dirty = 1 OR deleted = 1")
    suspend fun pendingCount(): Int

    @Query("SELECT id FROM documents WHERE deleted = 0")
    suspend fun liveIds(): List<String>

    /** Same content under another key, so nothing else about the row changes. */
    @Query("UPDATE documents SET header = :header, payload = :payload WHERE id = :id AND deleted = 0")
    suspend fun replaceSealed(
        id: String,
        header: ByteArray,
        payload: ByteArray,
    )

    @Upsert
    suspend fun upsert(document: DocumentEntity)

    @Query("UPDATE documents SET deleted = 1, header = x'', payload = x'' WHERE id = :id")
    suspend fun markDeleted(id: String)

    @Query("UPDATE documents SET dirty = 1")
    suspend fun markAllDirty()

    /** Stays dirty if the document changed again while it was uploading. */
    @Query(
        "UPDATE documents SET remoteId = :remoteId, remoteRev = :rev, " +
            "dirty = CASE WHEN updatedAt = :uploadedAt THEN 0 ELSE 1 END WHERE id = :id",
    )
    suspend fun markUploaded(
        id: String,
        remoteId: String,
        rev: String,
        uploadedAt: Long,
    )

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun purge(id: String)

    @Query("DELETE FROM documents")
    suspend fun clear()
}

@Database(entities = [DocumentEntity::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun documents(): DocumentDao
}

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "aiagent.db").build()

    @Provides
    fun documents(database: AppDatabase): DocumentDao = database.documents()
}
