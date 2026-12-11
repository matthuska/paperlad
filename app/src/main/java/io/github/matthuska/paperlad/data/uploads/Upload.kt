package io.github.matthuska.paperlad.data.uploads

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

/** Where an upload is in its life. Stored by name, so only ever append new values. */
enum class UploadStatus {
    /** Saved locally, waiting for WorkManager (and the network). */
    QUEUED,

    /** The worker is sending it right now. */
    UPLOADING,

    /** Paperless accepted it and queued consumption ([Upload.taskId]). */
    UPLOADED,

    /** Gave up; [Upload.error] says why. The user can retry. */
    FAILED,

    /** Paperless consumed it into document [Upload.documentId]. */
    CONSUMED,

    /** Uploaded, but Paperless couldn't consume it (e.g. a duplicate); [Upload.error] says why. */
    REJECTED,
}

/** One scanned document on its way to Paperless: a row in the "recent uploads" list. */
@Entity(tableName = "uploads")
data class Upload(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Name of the PDF in the pending directory, also sent to Paperless as the filename. */
    val fileName: String,
    val title: String?,
    val pageCount: Int,
    val createdAt: Long,
    val status: UploadStatus = UploadStatus.QUEUED,
    /** Paperless consumption task UUID, once uploaded. */
    val taskId: String? = null,
    /** Last error: final for FAILED, or the reason for the pending retry while QUEUED. */
    val error: String? = null,
    val attempts: Int = 0,
    /** The Paperless document created from this upload (added in schema version 2). */
    val documentId: Int? = null,
    /** Paperless tag ids to assign (schema version 3). Stored as "1,5,9". */
    @ColumnInfo(defaultValue = "")
    val tagIds: List<Int> = emptyList(),
    /** Paperless consumed it, but its OCR found almost no text: maybe a bad scan. */
    @ColumnInfo(defaultValue = "0")
    val lowText: Boolean = false,
)

/** Teaches Room to store a list of ids as one text column. */
class Converters {
    @TypeConverter
    fun fromIds(ids: List<Int>): String = ids.joinToString(",")

    @TypeConverter
    fun toIds(text: String): List<Int> = text.split(",").mapNotNull { it.trim().toIntOrNull() }
}
