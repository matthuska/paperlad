package io.github.matthuska.paperlad.data.api

/** Outcome of a Paperless API call: a value, or an [ApiError] the UI/worker can act on. */
sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val error: ApiError) : ApiResult<Nothing>
}

/**
 * Everything that can go wrong, grouped by what the caller should do about it.
 * [isTransient] errors are worth retrying later; the rest need the user.
 */
sealed interface ApiError {
    val message: String
    val isTransient: Boolean

    /** Couldn't reach the server (offline, Tailscale down, DNS, timeout). */
    data class Network(override val message: String) : ApiError {
        override val isTransient = true
    }

    /** Plain HTTP to a host the network security config doesn't allow. */
    data class CleartextBlocked(val host: String) : ApiError {
        override val message = "Plain HTTP isn't allowed to $host. Use https://, or the full *.ts.net name."
        override val isTransient = false
    }

    /** 401/403: wrong or revoked token. */
    data class Unauthorized(val code: Int) : ApiError {
        override val message = "The server rejected the API token (HTTP $code)."
        override val isTransient = false
    }

    /**
     * Any other HTTP error; 5xx, 408 and 429 are transient, other 4xx are permanent.
     * [server] is the response's Server header, which tells Paperless apart from a
     * proxy in front of it when something unexpected answers.
     */
    data class Http(val code: Int, val detail: String?, val server: String? = null) : ApiError {
        override val message = "HTTP $code" + (server?.let { " from $it" } ?: "") + (detail?.let { ": $it" } ?: "")
        override val isTransient = code >= 500 || code == 408 || code == 429
    }

    /** The server answered, but not like Paperless-ngx does. */
    data class InvalidResponse(override val message: String) : ApiError {
        override val isTransient = false
    }
}
