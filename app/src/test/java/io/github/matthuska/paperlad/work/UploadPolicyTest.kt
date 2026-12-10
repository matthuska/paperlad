package io.github.matthuska.paperlad.work

import io.github.matthuska.paperlad.data.api.ApiError
import io.github.matthuska.paperlad.data.api.ApiResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadPolicyTest {
    private fun failure(error: ApiError) = ApiResult.Failure(error)

    @Test fun `success carries the task id`() =
        assertEquals(UploadOutcome.Success("t-1"), UploadPolicy.decide(ApiResult.Success("t-1"), attempt = 1))

    @Test fun `network errors are retried`() =
        assertEquals(UploadOutcome.Retry("offline"), UploadPolicy.decide(failure(ApiError.Network("offline")), attempt = 1))

    @Test fun `server errors are retried`() =
        assertTrue(UploadPolicy.decide(failure(ApiError.Http(502, null)), attempt = 3) is UploadOutcome.Retry)

    @Test fun `rate limiting is retried`() =
        assertTrue(UploadPolicy.decide(failure(ApiError.Http(429, null)), attempt = 1) is UploadOutcome.Retry)

    @Test fun `client errors fail at once`() {
        val outcome = UploadPolicy.decide(failure(ApiError.Http(400, "document: bad file")), attempt = 1)
        assertEquals(UploadOutcome.Fail("HTTP 400: document: bad file"), outcome)
    }

    @Test fun `bad token fails at once`() =
        assertTrue(UploadPolicy.decide(failure(ApiError.Unauthorized(401)), attempt = 1) is UploadOutcome.Fail)

    @Test fun `blocked cleartext fails at once`() =
        assertTrue(UploadPolicy.decide(failure(ApiError.CleartextBlocked("10.0.0.1")), attempt = 1) is UploadOutcome.Fail)

    @Test fun `transient errors give up after the last attempt`() {
        val last = UploadPolicy.MAX_ATTEMPTS
        assertTrue(UploadPolicy.decide(failure(ApiError.Network("x")), attempt = last - 1) is UploadOutcome.Retry)
        val outcome = UploadPolicy.decide(failure(ApiError.Network("offline")), attempt = last)
        assertEquals(UploadOutcome.Fail("Gave up after $last attempts. offline"), outcome)
    }
}
