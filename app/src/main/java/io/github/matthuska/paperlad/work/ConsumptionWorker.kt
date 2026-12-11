package io.github.matthuska.paperlad.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.matthuska.paperlad.PaperladApp
import io.github.matthuska.paperlad.data.api.ApiResult
import io.github.matthuska.paperlad.data.uploads.UploadStatus

/**
 * Asks Paperless whether an uploaded file was consumed, and records the
 * outcome: CONSUMED (with the document id) or REJECTED (with the reason).
 * For a consumed document it also checks how much text Paperless's OCR
 * found, to point out scans that may be unreadable.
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

        val api = container.paperlessApi(config)
        val result = api.getTask(taskId)
        return when (val outcome = ConsumptionPolicy.decide(result, runAttemptCount + 1, upload.fileName)) {
            is ConsumptionOutcome.Consumed -> {
                // Best effort: if the text can't be fetched, don't warn.
                val lowText = outcome.documentId?.let { id ->
                    (api.getDocumentContent(id) as? ApiResult.Success)?.value?.let { TextCheck.isLowText(it, upload.pageCount) }
                } ?: false
                dao.markConsumed(upload.id, outcome.documentId, lowText)
                container.notifications.consumed(upload, lowText)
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
