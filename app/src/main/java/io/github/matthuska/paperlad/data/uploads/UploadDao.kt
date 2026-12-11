package io.github.matthuska.paperlad.data.uploads

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Room turns these annotated functions into SQL at compile time (checked against the schema). */
@Dao
interface UploadDao {
    @Query("SELECT * FROM uploads ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<Upload>>

    @Query("SELECT * FROM uploads WHERE id = :id")
    suspend fun get(id: Long): Upload?

    /** Uploads whose PDF should still be on disk. */
    @Query("SELECT fileName FROM uploads WHERE status IN ('QUEUED', 'UPLOADING', 'FAILED')")
    suspend fun pendingFileNames(): List<String>

    /** Uploads whose consumption hasn't been confirmed or given up on. */
    @Query("SELECT id FROM uploads WHERE status = 'UPLOADED' AND error IS NULL AND taskId IS NOT NULL")
    suspend fun awaitingConsumption(): List<Long>

    @Insert
    suspend fun insert(upload: Upload): Long

    @Query("UPDATE uploads SET status = :status, error = :error, attempts = :attempts WHERE id = :id")
    suspend fun setStatus(id: Long, status: UploadStatus, error: String?, attempts: Int)

    @Query("UPDATE uploads SET status = 'UPLOADED', taskId = :taskId, error = NULL, attempts = :attempts WHERE id = :id")
    suspend fun markUploaded(id: Long, taskId: String, attempts: Int)

    @Query("UPDATE uploads SET status = 'CONSUMED', documentId = :documentId, lowText = :lowText, error = NULL WHERE id = :id")
    suspend fun markConsumed(id: Long, documentId: Int?, lowText: Boolean)

    @Query("UPDATE uploads SET status = 'REJECTED', error = :reason WHERE id = :id")
    suspend fun markRejected(id: Long, reason: String)

    /** Leaves the upload UPLOADED but notes why consumption wasn't confirmed. */
    @Query("UPDATE uploads SET error = :note WHERE id = :id AND status = 'UPLOADED'")
    suspend fun noteUnconfirmed(id: Long, note: String)

    @Query("DELETE FROM uploads WHERE id = :id")
    suspend fun delete(id: Long)

    /** Keeps the history short: drops finished uploads beyond the newest [keep]. */
    @Query(
        "DELETE FROM uploads WHERE status IN ('UPLOADED', 'CONSUMED', 'REJECTED') AND id NOT IN " +
            "(SELECT id FROM uploads ORDER BY createdAt DESC, id DESC LIMIT :keep)",
    )
    suspend fun pruneUploaded(keep: Int)
}
