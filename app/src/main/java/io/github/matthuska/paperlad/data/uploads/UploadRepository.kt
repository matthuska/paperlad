package io.github.matthuska.paperlad.data.uploads

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.matthuska.paperlad.work.ConsumptionWorker
import io.github.matthuska.paperlad.work.UploadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/** A scanned PDF copied into app-private storage, waiting for the user to confirm. */
data class PendingScan(val file: File, val pageCount: Int)

/**
 * Owns the upload queue: the pending PDFs on disk, their rows in the
 * database and the WorkManager jobs that send them.
 */
class UploadRepository(
    private val context: Context,
    private val dao: UploadDao,
    private val workManager: WorkManager,
) {
    /** PDFs live here (app-private, not the cache) until Paperless has them. */
    val pendingDir: File get() = File(context.filesDir, "pending").apply { mkdirs() }

    fun recentUploads(limit: Int = RECENT_LIMIT): Flow<List<Upload>> = dao.observeRecent(limit)

    /**
     * Copies the scanner's PDF out of its temporary location. The name becomes
     * Paperless's default title when the user doesn't give one.
     */
    suspend fun importScan(source: Uri, pageCount: Int): PendingScan = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT).format(Date())
        val file = File(pendingDir, "Scan $stamp ${UUID.randomUUID().toString().take(4)}.pdf")
        val input = context.contentResolver.openInputStream(source) ?: throw IOException("Cannot read $source")
        input.use { from -> file.outputStream().use { to -> from.copyTo(to) } }
        PendingScan(file, pageCount)
    }

    suspend fun discard(scan: PendingScan) = withContext(Dispatchers.IO) { scan.file.delete() }

    /** Records the upload and hands it to WorkManager. Returns the upload's id. */
    suspend fun enqueue(scan: PendingScan, title: String?, tagIds: List<Int> = emptyList()): Long {
        val id = dao.insert(
            Upload(
                fileName = scan.file.name,
                title = title?.trim()?.ifBlank { null },
                pageCount = scan.pageCount,
                createdAt = System.currentTimeMillis(),
                tagIds = tagIds,
            ),
        )
        schedule(id, ExistingWorkPolicy.KEEP)
        dao.pruneUploaded(keep = RECENT_LIMIT)
        return id
    }

    /** Sends a failed upload again, starting a fresh round of attempts. */
    suspend fun retry(id: Long) {
        dao.setStatus(id, UploadStatus.QUEUED, error = null, attempts = 0)
        schedule(id, ExistingWorkPolicy.REPLACE)
    }

    /** Forgets an upload and deletes its PDF if it's still here. */
    suspend fun remove(id: Long) {
        workManager.cancelUniqueWork(workName(id))
        workManager.cancelUniqueWork("consume-$id")
        dao.get(id)?.let { withContext(Dispatchers.IO) { File(pendingDir, it.fileName).delete() } }
        dao.delete(id)
    }

    /** Deletes PDFs no upload refers to (e.g. the app died while the title dialog was open). */
    suspend fun deleteOrphanedFiles(olderThanMillis: Long = TimeUnit.HOURS.toMillis(1)) {
        val keep = dao.pendingFileNames().toSet()
        val cutoff = System.currentTimeMillis() - olderThanMillis
        withContext(Dispatchers.IO) {
            pendingDir.listFiles()
                ?.filter { it.name !in keep && it.lastModified() < cutoff }
                ?.forEach { it.delete() }
        }
    }

    private fun schedule(id: Long, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_UPLOAD_ID to id))
            // Only run with a network; WorkManager waits (and survives reboots) until then.
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            // 30 s, 1 min, 2 min, … between attempts after a transient failure.
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            // Ask to run right away (user-initiated); fall back to normal work if the quota is used up.
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(UploadWorker.TAG)
            .build()
        workManager.enqueueUniqueWork(workName(id), policy, request)
    }

    /**
     * After a successful upload: ask Paperless, with growing pauses, whether
     * it consumed the file. Not urgent, so normal (not expedited) work.
     */
    fun scheduleConsumptionCheck(id: Long, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        val request = OneTimeWorkRequestBuilder<ConsumptionWorker>()
            .setInputData(workDataOf(ConsumptionWorker.KEY_UPLOAD_ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(5, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(ConsumptionWorker.TAG)
            .build()
        workManager.enqueueUniqueWork("consume-$id", policy, request)
    }

    /**
     * At app start: make sure every unconfirmed upload has a check scheduled,
     * e.g. uploads from before this feature existed. KEEP leaves running checks alone.
     */
    suspend fun resumeConsumptionChecks() {
        dao.awaitingConsumption().forEach { scheduleConsumptionCheck(it, ExistingWorkPolicy.KEEP) }
    }

    private fun workName(id: Long) = "upload-$id"

    companion object {
        const val RECENT_LIMIT = 30
    }
}
