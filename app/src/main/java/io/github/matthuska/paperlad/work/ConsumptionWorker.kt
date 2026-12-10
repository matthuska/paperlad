package io.github.matthuska.paperlad.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.matthuska.paperlad.PaperladApp
import io.github.matthuska.paperlad.data.uploads.UploadStatus

/**
 * Asks Paperless whether an uploaded file was consumed, and records the
 * outcome: CONSUMED (with the document id) or REJECTED (with the reason).
 * Returns [Result.retry] while Paperless is still working on it.
 */
class ConsumptionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val container = (context.applicationContext as PaperladApp).container
    private val dao = container.uploadDao

    override suspend fun doWork(): Result {
        val upload = dao.get(inputData.getLong(KEY_UPLOAD_ID, -1)) ?: return Result.success()
        val taskId = upload.taskId
        if (upload.status != UploadStatus.UPLOADED || taskId == null) return Result.success()
        val config = container.settings.currentServerConfig() ?: return Result.success()

        val result = container.paperlessApi(config).getTask(taskId)
        return when (val outcome = ConsumptionPolicy.decide(result, runAttemptCount + 1, upload.fileName)) {
            is ConsumptionOutcome.Consumed -> {
                dao.markConsumed(upload.id, outcome.documentId)
                container.notifications.consumed(upload)
                Result.success()
            }
            is ConsumptionOutcome.Rejected -> {
                dao.markRejected(upload.id, outcome.reason)
                container.notifications.rejected(upload, outcome.reason)
                Result.success()
            }
            ConsumptionOutcome.KeepWaiting -> Result.retry()
            is ConsumptionOutcome.GiveUp -> {
                dao.noteUnconfirmed(upload.id, outcome.note)
                Result.success()
            }
        }
    }

    companion object {
        const val KEY_UPLOAD_ID = "upload_id"
        const val TAG = "consumption"
    }
}
