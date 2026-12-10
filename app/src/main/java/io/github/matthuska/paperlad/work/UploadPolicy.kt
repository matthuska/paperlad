package io.github.matthuska.paperlad.work

import io.github.matthuska.paperlad.data.api.ApiResult

/** What the worker should do after one upload attempt. */
sealed interface UploadOutcome {
    data class Success(val taskId: String) : UploadOutcome
    data class Retry(val reason: String) : UploadOutcome
    data class Fail(val reason: String) : UploadOutcome
}

/**
 * Retry rules, kept apart from Android so they're easy to test: transient
 * errors (network, 5xx, …) are retried with WorkManager's backoff up to
 * [MAX_ATTEMPTS] (30 s doubling ≈ 2 hours in total); anything else fails at once.
 */
object UploadPolicy {
    const val MAX_ATTEMPTS = 8

    /** [attempt] is 1 for the first try. */
    fun decide(result: ApiResult<String>, attempt: Int): UploadOutcome = when (result) {
        is ApiResult.Success -> UploadOutcome.Success(result.value)
        is ApiResult.Failure -> {
            val error = result.error
            when {
                !error.isTransient -> UploadOutcome.Fail(error.message)
                attempt < MAX_ATTEMPTS -> UploadOutcome.Retry(error.message)
                else -> UploadOutcome.Fail("Gave up after $attempt attempts. ${error.message}")
            }
        }
    }
}
