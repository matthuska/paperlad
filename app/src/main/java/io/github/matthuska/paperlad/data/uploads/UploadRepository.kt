package io.github.matthuska.paperlad.data.uploads

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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

/**
 * Files copied into app-private storage, waiting for the user to confirm:
 * one PDF from the scanner, or what another app shared.
 */
data class PendingUpload(
    val files: List<File>,
    /** Pages in a scan; 0 for shared files, whose page count we don't know. */
    val pageCount: Int = 0,
    /** 1-based numbers of scanned pages that look blurry; empty until checked, or if all are fine. */
    val blurryPages: List<Int> = emptyList(),
) {
    val isScan: Boolean get() = pageCount > 0
}

/** Result of taking in shared files: what can be uploaded, and how many weren't PDFs or images. */
data class SharedImport(val pending: PendingUpload?, val skipped: Int)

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
    suspend fun importScan(source: Uri, pageCount: Int): PendingUpload = withContext(Dispatchers.IO) {
        val file = File(pendingDir, "Scan ${timestamp()} ${UUID.randomUUID().toString().take(4)}.pdf")
        copy(source, file)
        PendingUpload(listOf(file), pageCount)
    }

    /**
     * Copies files shared from another app right away: the permission to read
     * them only lasts while our activity is open. Skips anything Paperless
     * wouldn't take. Throws [IOException] if a supported file can't be read.
     */
    suspend fun importShared(sources: List<Uri>): SharedImport = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val files = mutableListOf<File>()
        try {
            for (uri in sources) {
                val name = displayName(uri)
                val extension = SharedFiles.extensionFor(resolver.getType(uri), name) ?: continue
                val file = SharedFiles.targetFile(pendingDir, name, extension, fallbackName = "Shared ${timestamp()}")
                copy(uri, file)
                files += file
            }
        } catch (e: IOException) {
            files.forEach { it.delete() }
            throw e
        } catch (e: SecurityException) {
            files.forEach { it.delete() }
            throw IOException("No permission to read the shared file", e)
        }
        SharedImport(files.takeIf { it.isNotEmpty() }?.let { PendingUpload(it) }, skipped = sources.size - files.size)
    }

    private fun copy(source: Uri, target: File) {
        val input = context.contentResolver.openInputStream(source) ?: throw IOException("Cannot read $source")
        try {
            input.use { from -> target.outputStream().use { to -> from.copyTo(to) } }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        } ?: uri.lastPathSegment

    private fun timestamp() = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT).format(Date())

    suspend fun discard(pending: PendingUpload) = withContext(Dispatchers.IO) { pending.files.forEach { it.delete() } }

    /**
     * Records one upload per file and hands them to WorkManager. The title only
     * applies to a single file; several files keep their own names. Returns the ids.
     */
    suspend fun enqueue(pending: PendingUpload, title: String?, tagIds: List<Int> = emptyList()): List<Long> {
        val now = System.currentTimeMillis()
        val ids = pending.files.map { file ->
            dao.insert(
                Upload(
                    fileName = file.name,
                    title = if (pending.files.size == 1) title?.trim()?.ifBlank { null } else null,
                    pageCount = pending.pageCount,
                    createdAt = now,
                    tagIds = tagIds,
                ),
            ).also { schedule(it, ExistingWorkPolicy.KEEP) }
        }
        dao.pruneUploaded(keep = RECENT_LIMIT)
        return ids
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
