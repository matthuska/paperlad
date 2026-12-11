package io.github.matthuska.paperlad.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.matthuska.paperlad.PaperladApp
import io.github.matthuska.paperlad.data.uploads.Upload
import io.github.matthuska.paperlad.data.uploads.UploadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Sends one queued scan to Paperless. WorkManager runs it when there's a
 * network, re-runs it after [Result.retry] with exponential backoff, and keeps
 * it scheduled across app restarts and reboots.
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val container = (context.applicationContext as PaperladApp).container
    private val dao = container.uploadDao
    private val notifications = container.notifications

    override suspend fun doWork(): Result {
        val upload = dao.get(inputData.getLong(KEY_UPLOAD_ID, -1)) ?: return Result.success() // removed meanwhile
        val attempt = runAttemptCount + 1
        val file = File(container.uploads.pendingDir, upload.fileName)

        if (!file.exists()) return fail(upload, attempt, "The scanned PDF is missing; please scan again.")
        val config = container.settings.currentServerConfig()
            ?: return fail(upload, attempt, "No Paperless server set up. Add it in Settings, then retry.")

        dao.setStatus(upload.id, UploadStatus.UPLOADING, error = null, attempts = attempt)
        val result = try {
            container.paperlessApi(config).uploadDocument(file, upload.title, upload.tagIds)
        } catch (e: CancellationException) {
            // Stopped by the system (e.g. network lost); WorkManager will run us again.
            withContext(NonCancellable) { dao.setStatus(upload.id, UploadStatus.QUEUED, null, attempt) }
            throw e
        }

        return when (val outcome = UploadPolicy.decide(result, attempt)) {
            is UploadOutcome.Success -> {
                dao.markUploaded(upload.id, outcome.taskId, attempt)
                file.delete()
                notifications.uploaded(upload)
                container.uploads.scheduleConsumptionCheck(upload.id)
                Result.success()
            }
            is UploadOutcome.Retry -> {
                dao.setStatus(upload.id, UploadStatus.QUEUED, outcome.reason, attempt)
                Result.retry()
            }
            is UploadOutcome.Fail -> fail(upload, attempt, outcome.reason)
        }
    }

    /** Expedited work runs as a short foreground service on Android 11 and older; this is its notification. */
    override suspend fun getForegroundInfo(): ForegroundInfo = notifications.uploadingForegroundInfo()

    private suspend fun fail(upload: Upload, attempt: Int, reason: String): Result {
        dao.setStatus(upload.id, UploadStatus.FAILED, reason, attempt)
        notifications.failed(upload, reason)
        return Result.failure()
    }

    companion object {
        const val KEY_UPLOAD_ID = "upload_id"
        const val TAG = "upload"
    }
}
