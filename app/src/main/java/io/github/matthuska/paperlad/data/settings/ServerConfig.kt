package io.github.matthuska.paperlad.data.settings

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Where the Paperless server is and how to authenticate. */
data class ServerConfig(
    /** Normalised base URL, always ending in "/", e.g. http://paperless.tail1234.ts.net:8000/ */
    val baseUrl: HttpUrl,
    val token: String,
)

/** Result of checking what the user typed into the server URL field. */
sealed interface ServerUrlResult {
    data class Valid(val url: HttpUrl) : ServerUrlResult
    data class Invalid(val reason: String) : ServerUrlResult
}

/**
 * Turns user input into a base URL: trims whitespace, requires http(s)://,
 * and drops a trailing "/api" (people often paste the API root). A path
 * prefix is kept, for servers behind a reverse proxy at e.g. /paperless/.
 */
fun parseServerUrl(input: String): ServerUrlResult {
    val text = input.trim()
    if (text.isEmpty()) return ServerUrlResult.Invalid("Enter the server address")
    if (!text.startsWith("http://", ignoreCase = true) && !text.startsWith("https://", ignoreCase = true)) {
        return ServerUrlResult.Invalid("Start with http:// or https://")
    }
    val url = text.toHttpUrlOrNull() ?: return ServerUrlResult.Invalid("Not a valid address")

    val segments = url.pathSegments.filter { it.isNotEmpty() }.toMutableList()
    if (segments.lastOrNull().equals("api", ignoreCase = true)) segments.removeAt(segments.lastIndex)

    val normalised = url.newBuilder()
        .query(null)
        .fragment(null)
        .encodedPath("/" + segments.joinToString("") { "$it/" })
        .build()
    return ServerUrlResult.Valid(normalised)
}
