package io.github.matthuska.paperlad.data.api

import io.github.matthuska.paperlad.data.settings.ServerConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import java.io.File
import java.io.IOException
import java.net.UnknownServiceException
import java.util.concurrent.TimeUnit

/** What `GET /api/` tells us about the server. */
data class ServerInfo(
    /** API version the server speaks by default (X-Api-Version), e.g. 10. */
    val apiVersion: Int?,
    /** Paperless-ngx release (X-Version), e.g. "2.20.1". */
    val serverVersion: String?,
)

/**
 * Typed client for the Paperless-ngx REST API, for one server/token.
 * Each method maps to one endpoint; new features (documents, tags, search)
 * are new methods here plus their response types.
 *
 * No API version is pinned yet: the endpoints used so far behave the same in
 * API v9 and v10. Pin one (Accept: application/json; version=N) once we use
 * version-dependent endpoints such as /api/tasks/.
 */
class PaperlessApi(
    private val http: OkHttpClient,
    private val config: ServerConfig,
) {
    /** `GET /api/` with the token: checks the URL, the token and that it's Paperless. */
    suspend fun testConnection(): ApiResult<ServerInfo> {
        val request = authorized(endpoint("api/")).get().build()
        return call(request) { response ->
            val apiVersion = response.header("X-Api-Version")
            if (apiVersion == null) {
                ApiResult.Failure(ApiError.InvalidResponse("The server answered, but it doesn't look like Paperless-ngx."))
            } else {
                ApiResult.Success(ServerInfo(apiVersion.toIntOrNull(), response.header("X-Version")))
            }
        }
    }

    /**
     * `POST /api/documents/post_document/`: queues [file] for consumption.
     * Returns the consumption task's UUID.
     */
    suspend fun uploadDocument(file: File, title: String?): ApiResult<String> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("document", file.name, file.asRequestBody(PDF))
            .apply { if (!title.isNullOrBlank()) addFormDataPart("title", title.trim()) }
            .build()
        val request = authorized(endpoint("api/documents/post_document/")).post(body).build()
        return call(request) { response ->
            when (val taskId = parseTaskId(response.body.string())) {
                null -> ApiResult.Failure(ApiError.InvalidResponse("Upload accepted, but no task ID in the response."))
                else -> ApiResult.Success(taskId)
            }
        }
    }

    private fun endpoint(path: String) = config.baseUrl.resolve(path)
        ?: error("Cannot resolve $path against ${config.baseUrl}")

    private fun authorized(url: okhttp3.HttpUrl) = Request.Builder()
        .url(url)
        .header("Authorization", "Token ${config.token}")
        .header("Accept", "application/json")

    /** Runs [request]; 2xx responses go to [onSuccess], everything else becomes an [ApiError]. */
    private suspend fun <T> call(request: Request, onSuccess: (Response) -> ApiResult<T>): ApiResult<T> =
        try {
            http.newCall(request).executeAsync().use { response ->
                when {
                    response.isSuccessful -> onSuccess(response)
                    response.code == 401 || response.code == 403 -> ApiResult.Failure(ApiError.Unauthorized(response.code))
                    else -> ApiResult.Failure(ApiError.Http(response.code, errorDetail(response.body.string())))
                }
            }
        } catch (e: UnknownServiceException) {
            // Thrown when the network security config forbids plain HTTP to this host.
            if (e.message.orEmpty().contains("CLEARTEXT", ignoreCase = true)) {
                ApiResult.Failure(ApiError.CleartextBlocked(request.url.host))
            } else {
                ApiResult.Failure(ApiError.Network(e.message ?: e.javaClass.simpleName))
            }
        } catch (e: IOException) {
            ApiResult.Failure(ApiError.Network(e.message ?: e.javaClass.simpleName))
        }

    companion object {
        private val PDF = "application/pdf".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        /** A client tuned for large uploads over a possibly slow tailnet. Share one instance. */
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()

        /** post_document returns the UUID as a bare JSON string: "a1b2…". */
        internal fun parseTaskId(body: String): String? {
            val element = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return null
            val id = when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonObject -> element["task_id"]?.jsonPrimitive?.contentOrNull
                else -> null
            }
            return id?.takeIf { it.isNotBlank() }
        }

        /**
         * Paperless/DRF errors look like {"detail": "…"} or {"document": ["…"]}.
         * Flattens them into one readable line; falls back to the raw text.
         */
        internal fun errorDetail(body: String): String? {
            if (body.isBlank()) return null
            val element = runCatching { json.parseToJsonElement(body) }.getOrNull()
                ?: return body.trim().take(200)
            return flatten(element).joinToString("; ").ifBlank { null }?.take(300)
        }

        private fun flatten(element: JsonElement, key: String? = null): List<String> = when (element) {
            is JsonPrimitive -> listOfNotNull(
                element.contentOrNull?.let { if (key == null || key == "detail" || key == "error") it else "$key: $it" },
            )
            is JsonArray -> element.flatMap { flatten(it, key) }
            is JsonObject -> element.flatMap { (k, v) -> flatten(v, k) }
        }
    }
}
