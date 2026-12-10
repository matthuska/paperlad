package io.github.matthuska.paperlad.work

import io.github.matthuska.paperlad.data.api.ApiResult
import io.github.matthuska.paperlad.data.api.ConsumptionTask
import io.github.matthuska.paperlad.data.api.TaskState

/** What to do after asking Paperless about a consumption task. */
sealed interface ConsumptionOutcome {
    data class Consumed(val documentId: Int?) : ConsumptionOutcome
    data class Rejected(val reason: String) : ConsumptionOutcome
    data object KeepWaiting : ConsumptionOutcome

    /** Stop checking; the upload stays "uploaded" with [note]. */
    data class GiveUp(val note: String) : ConsumptionOutcome
}

/**
 * Polling rules for consumption. Consuming usually takes seconds to a few
 * minutes (OCR); checks back off exponentially from 10 s, so [MAX_ATTEMPTS]
 * covers roughly 2–3 hours before giving up.
 */
object ConsumptionPolicy {
    const val MAX_ATTEMPTS = 10

    private val newDocumentId = Regex("""document id (\d+)""", RegexOption.IGNORE_CASE)

    fun decide(result: ApiResult<ConsumptionTask?>, attempt: Int, fileName: String): ConsumptionOutcome {
        val waitOrGiveUp = { note: String ->
            if (attempt < MAX_ATTEMPTS) ConsumptionOutcome.KeepWaiting else ConsumptionOutcome.GiveUp(note)
        }
        return when (result) {
            is ApiResult.Failure ->
                if (result.error.isTransient) {
                    waitOrGiveUp("Couldn't check whether Paperless processed it: ${result.error.message}")
                } else {
                    ConsumptionOutcome.GiveUp("Couldn't check whether Paperless processed it: ${result.error.message}")
                }
            is ApiResult.Success -> {
                val task = result.value
                when (task?.state) {
                    TaskState.SUCCESS -> ConsumptionOutcome.Consumed(
                        task.documentId ?: task.message?.let { newDocumentId.find(it)?.groupValues?.get(1)?.toIntOrNull() },
                    )
                    TaskState.FAILURE -> ConsumptionOutcome.Rejected(cleanReason(task.message, fileName))
                    TaskState.PENDING, TaskState.RUNNING, null -> waitOrGiveUp("Paperless hasn't finished processing it yet.")
                }
            }
        }
    }

    /** Paperless prefixes errors with the file name ("Scan x.pdf: Not consuming …"); drop that. */
    internal fun cleanReason(message: String?, fileName: String): String {
        var text = message?.trim().orEmpty()
        while (text.startsWith("$fileName:")) text = text.removePrefix("$fileName:").trim()
        return text.ifBlank { "Paperless couldn't process the file." }
    }
}
