package io.github.matthuska.paperlad.data.api

import io.github.matthuska.paperlad.data.settings.ServerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.util.concurrent.TimeUnit

/** Where Paperless is with consuming an uploaded file. */
enum class TaskState { PENDING, RUNNING, SUCCESS, FAILURE }

/** A consumption task from `/api/tasks/`. */
data class ConsumptionTask(
    val state: TaskState,
    /** Paperless's result text, e.g. "Success. New document id 42 created" or why it failed. */
    val message: String?,
    /** The created document, once [state] is SUCCESS. */
    val documentId: Int?,
)

/** A Paperless tag. [color] is a hex colour like "#a6cee3" (API v2+). */
@Serializable
data class Tag(
    val id: Int,
    val name: String,
    val color: String? = null,
)

/** One page of a paginated list endpoint. */
@Serializable
private data class Page<T>(
    val results: List<T>,
    val next: String? = null,
)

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
 * No API version is pinned: servers currently support v9 and v10 and answer
 * 406 to versions they don't know, so pinning either would lock out some
 * servers. The one version-dependent endpoint (/api/tasks/) is parsed in both
 * shapes instead.
 */
class PaperlessApi(
    private val http: OkHttpClient,
    private val config: ServerConfig,
) {
    /**
     * `GET /api/profile/` with the token: checks the URL, the token and that it's
     * Paperless (the version headers). The profile is readable by every user,
     * whatever their permissions. Not `/api/`: since Paperless 3.x that redirects
     * to the HTML API docs, which answer a JSON request with 406.
     */
    suspend fun testConnection(): ApiResult<ServerInfo> {
        val request = authorized(endpoint("api/profile/")).get().build()
        return call(request) { response ->
            val apiVersion = response.header("X-Api-Version")
            if (apiVersion == null) {
                ApiResult.Failure(ApiError.InvalidResponse("The server answered, but it doesn't look like Paperless-ngx."))
            } else {
                ApiResult.Success(ServerInfo(apiVersion.toIntOrNull(), response.header("X-Version")))
            }
        }
    }

    /** `GET /api/documents/<id>/`, only the OCR text: what Paperless could read in the document. */
    suspend fun getDocumentContent(documentId: Int): ApiResult<String> {
        val url = endpoint("api/documents/$documentId/").newBuilder().addQueryParameter("fields", "id,content").build()
        return call(authorized(url).get().build()) { response ->
            val content = runCatching {
                json.parseToJsonElement(response.body.string()).jsonObject["content"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            if (content == null) ApiResult.Failure(ApiError.InvalidResponse("No text in the document response.")) else ApiResult.Success(content)
        }
    }

    /**
     * `POST /api/documents/post_document/`: queues [file] for consumption.
     * Returns the consumption task's UUID.
     */
    suspend fun uploadDocument(file: File, title: String?, tagIds: List<Int> = emptyList()): ApiResult<String> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("document", file.name, file.asRequestBody(mediaTypeFor(file.name)))
            .apply { if (!title.isNullOrBlank()) addFormDataPart("title", title.trim()) }
            // Paperless takes several tags as the same field repeated.
            .apply { tagIds.forEach { addFormDataPart("tags", it.toString()) } }
            .build()
        val request = authorized(endpoint("api/documents/post_document/")).post(body).build()
        return call(request) { response ->
            when (val taskId = parseTaskId(response.body.string())) {
                null -> ApiResult.Failure(ApiError.InvalidResponse("Upload accepted, but no task ID in the response."))
                else -> ApiResult.Success(taskId)
            }
        }
    }

    /**
     * `GET /api/tags/`: all tags, sorted by name. Walks the pages by number
     * rather than following `next`, which behind a TLS-terminating proxy
     * often points at http:// instead of https://.
     */
    suspend fun getTags(): ApiResult<List<Tag>> {
        val tags = mutableListOf<Tag>()
        var page = 1
        while (true) {
            val url = endpoint("api/tags/").newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("page_size", TAG_PAGE_SIZE.toString())
                .addQueryParameter("ordering", "name")
                .build()
            val result = call(authorized(url).get().build()) { response ->
                runCatching { json.decodeFromString<Page<Tag>>(response.body.string()) }
                    .fold(
                        onSuccess = { ApiResult.Success(it) },
                        onFailure = { ApiResult.Failure(ApiError.InvalidResponse("Couldn't read the tag list.")) },
                    )
            }
            when (result) {
                is ApiResult.Failure -> return result
                is ApiResult.Success -> {
                    tags += result.value.results
                    if (result.value.next == null || page >= MAX_TAG_PAGES) return ApiResult.Success(tags)
                    page++
                }
            }
        }
    }

    /**
     * `GET /api/tasks/?task_id=…`: the consumption task for an upload, or
     * null while Paperless doesn't list it yet.
     */
    suspend fun getTask(taskId: String): ApiResult<ConsumptionTask?> {
        val url = endpoint("api/tasks/").newBuilder().addQueryParameter("task_id", taskId).build()
        return call(authorized(url).get().build()) { response ->
            val body = response.body.string()
            val element = runCatching { json.parseToJsonElement(body) }.getOrNull()
            if (element == null) {
                ApiResult.Failure(ApiError.InvalidResponse("The tasks endpoint didn't return JSON."))
            } else {
                ApiResult.Success(parseTask(element, taskId))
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
                    else -> ApiResult.Failure(
                        ApiError.Http(response.code, errorDetail(response.body.string()), response.header("Server")),
                    )
                }
            }
        } catch (e: UnknownServiceException) {
            // Thrown when the network security config forbids plain HTTP to this host.
            if (e.message.orEmpty().contains("CLEARTEXT", ignoreCase = true)) {
                ApiResult.Failure(ApiError.CleartextBlocked(request.url.host))
            } else {
                ApiResult.Failure(ApiError.Network(e.message ?: e.javaClass.simpleName))
            }
        } catch (e: UnknownHostException) {
            ApiResult.Failure(ApiError.Network(unknownHostMessage(request.url.host)))
        } catch (e: IOException) {
            ApiResult.Failure(ApiError.Network(e.message ?: e.javaClass.simpleName))
        }

    companion object {
        /** Paperless checks the content itself; this just labels the part sensibly. */
        fun mediaTypeFor(fileName: String): MediaType = when (fileName.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "tif", "tiff" -> "image/tiff"
            "gif" -> "image/gif"
            else -> "application/octet-stream"
        }.toMediaType()
        private const val TAG_PAGE_SIZE = 250
        private const val MAX_TAG_PAGES = 40
        private val json = Json { ignoreUnknownKeys = true }

        /** A client tuned for large uploads over a possibly slow tailnet. Share one instance. */
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()

        /**
         * API v9 answers with a bare list of tasks, v10 with a paginated
         * `{"count": …, "results": [ … ]}`. The fields we need (`task_id`,
         * `status`, `result`, `related_document`) are the same in both.
         */
        internal fun parseTask(element: JsonElement, taskId: String): ConsumptionTask? {
            val tasks = when (element) {
                is JsonArray -> element
                is JsonObject -> element["results"] as? JsonArray ?: return null
                else -> return null
            }.filterIsInstance<JsonObject>()
            val task = tasks.firstOrNull { it.string("task_id") == taskId } ?: tasks.firstOrNull() ?: return null

            val state = when (task.string("status")?.uppercase()) {
                "SUCCESS" -> TaskState.SUCCESS
                "FAILURE", "REVOKED" -> TaskState.FAILURE
                "STARTED", "RETRY" -> TaskState.RUNNING
                else -> TaskState.PENDING // PENDING, RECEIVED, unknown
            }
            return ConsumptionTask(
                state = state,
                message = task.string("result")?.trim()?.ifBlank { null }?.take(500),
                // related_document is a string ("42") in current servers, a number in some.
                documentId = task.string("related_document")?.toIntOrNull(),
            )
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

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
        /** DNS lookup failed. For Tailscale names that almost always means the VPN doesn't cover us. */
        internal fun unknownHostMessage(host: String): String =
            if (host.endsWith(".ts.net")) {
                "Can't find $host. Check that Tailscale is connected and that paperlad isn't " +
                    "excluded from it (Tailscale → Settings → Split tunneling)."
            } else {
                "Can't find $host. Check the address and your connection."
            }

        private val HTML_TITLE = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val HTML_TAG = Regex("""<[^>]+>""")

        internal fun errorDetail(body: String): String? {
            if (body.isBlank()) return null
            // An HTML error page (proxy, web server): its title, or else its text.
            if (body.trimStart().startsWith("<")) {
                val title = HTML_TITLE.find(body)?.groupValues?.get(1)
                val text = (title ?: body.replace(HTML_TAG, " ")).replace(Regex("""\s+"""), " ").trim()
                return text.take(200).ifBlank { null }
            }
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
