package io.github.matthuska.paperlad.work

import io.github.matthuska.paperlad.data.api.ApiError
import io.github.matthuska.paperlad.data.api.ApiResult
import io.github.matthuska.paperlad.data.api.ConsumptionTask
import io.github.matthuska.paperlad.data.api.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsumptionPolicyTest {
    private val file = "Scan 2026-12-10 10-00-00 ab12.pdf"

    private fun task(state: TaskState, message: String? = null, doc: Int? = null) =
        ApiResult.Success(ConsumptionTask(state, message, doc))

    @Test fun `success gives the document id`() =
        assertEquals(ConsumptionOutcome.Consumed(42), ConsumptionPolicy.decide(task(TaskState.SUCCESS, doc = 42), 1, file))

    @Test fun `document id falls back to the result text`() {
        val outcome = ConsumptionPolicy.decide(task(TaskState.SUCCESS, "Success. New document id 314 created"), 1, file)
        assertEquals(ConsumptionOutcome.Consumed(314), outcome)
    }

    @Test fun `failure is a rejection with a readable reason`() {
        val outcome = ConsumptionPolicy.decide(
            task(TaskState.FAILURE, "$file: Not consuming $file: It is a duplicate of Gas bill (#12)"),
            1,
            file,
        )
        assertEquals(ConsumptionOutcome.Rejected("Not consuming $file: It is a duplicate of Gas bill (#12)"), outcome)
    }

    @Test fun `pending, running and not-yet-listed keep waiting`() {
        assertEquals(ConsumptionOutcome.KeepWaiting, ConsumptionPolicy.decide(task(TaskState.PENDING), 1, file))
        assertEquals(ConsumptionOutcome.KeepWaiting, ConsumptionPolicy.decide(task(TaskState.RUNNING), 3, file))
        assertEquals(ConsumptionOutcome.KeepWaiting, ConsumptionPolicy.decide(ApiResult.Success(null), 2, file))
    }

    @Test fun `gives up after the last attempt`() {
        val outcome = ConsumptionPolicy.decide(task(TaskState.RUNNING), ConsumptionPolicy.MAX_ATTEMPTS, file)
        assertTrue(outcome is ConsumptionOutcome.GiveUp)
    }

    @Test fun `network errors keep waiting, auth errors give up`() {
        assertEquals(
            ConsumptionOutcome.KeepWaiting,
            ConsumptionPolicy.decide(ApiResult.Failure(ApiError.Network("offline")), 1, file),
        )
        assertTrue(ConsumptionPolicy.decide(ApiResult.Failure(ApiError.Unauthorized(401)), 1, file) is ConsumptionOutcome.GiveUp)
    }
}
