package io.github.matthuska.paperlad.data.uploads

import androidx.room.Entity
import androidx.room.PrimaryKey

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
)
