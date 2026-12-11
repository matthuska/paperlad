package io.github.matthuska.paperlad.data.api

import io.github.matthuska.paperlad.data.settings.ServerConfig
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.TimeUnit

class PaperlessApiTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val http = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After fun tearDown() = server.close()

    private fun api(token: String = "secret-token", prefix: String = "/") =
        PaperlessApi(http, ServerConfig(server.url(prefix), token))

    private fun response(code: Int, body: String = "", vararg headers: Pair<String, String>) =
        MockResponse.Builder().code(code).body(body).apply { headers.forEach { (k, v) -> addHeader(k, v) } }.build()

    private fun pdf() = tmp.newFile("scan.pdf").apply { writeBytes("%PDF-1.7 test".toByteArray()) }

    // --- testConnection ---------------------------------------------------

    @Test fun `testConnection sends token and reads version headers`() = runTest {
        server.enqueue(response(200, """{"documents":"…"}""", "X-Api-Version" to "10", "X-Version" to "2.20.1"))

        val result = api().testConnection()

        assertEquals(ApiResult.Success(ServerInfo(10, "2.20.1")), result)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/profile/", request.url.encodedPath)
        assertEquals("Token secret-token", request.headers["Authorization"])
    }

    /** Paperless 3.x: `/api/` redirects to the HTML docs, which answer JSON requests with 406. */
    @Test fun `testConnection works with Paperless 3 and never asks api root`() = runTest {
        server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest) = when (request.url.encodedPath) {
                "/api/" -> MockResponse.Builder().code(302).addHeader("Location", "schema/view/").build()
                "/api/schema/view/" -> response(406, "406 Not Acceptable", "Server" to "granian")
                "/api/profile/" -> response(200, "{}", "X-Api-Version" to "10", "X-Version" to "3.5.1")
                else -> response(404)
            }
        }
        assertEquals(ApiResult.Success(ServerInfo(10, "3.5.1")), api().testConnection())
    }

    @Test fun `http errors name the server that sent them`() = runTest {
        server.enqueue(response(502, "<html><head><title>502 Bad Gateway</title></head><body>nginx</body></html>", "Server" to "nginx"))
        val error = (api().testConnection() as ApiResult.Failure).error
        assertEquals("HTTP 502 from nginx: 502 Bad Gateway", error.message)
    }

    @Test fun `testConnection respects a path prefix`() = runTest {
        server.enqueue(response(200, "{}", "X-Api-Version" to "9"))
        api(prefix = "/paperless/").testConnection()
        assertEquals("/paperless/api/profile/", server.takeRequest().url.encodedPath)
    }

    @Test fun `testConnection maps 401 to Unauthorized`() = runTest {
        server.enqueue(response(401, """{"detail":"Invalid token."}"""))
        assertEquals(ApiResult.Failure(ApiError.Unauthorized(401)), api().testConnection())
    }

    @Test fun `testConnection rejects a server that isn't Paperless`() = runTest {
        server.enqueue(response(200, "<html>router login</html>"))
        val error = (api().testConnection() as ApiResult.Failure).error
        assertTrue(error is ApiError.InvalidResponse)
    }

    @Test fun `unreachable server is a transient network error`() = runTest {
        val url = server.url("/")
        server.close()
        val result = PaperlessApi(http, ServerConfig(url, "t")).testConnection()
        val error = (result as ApiResult.Failure).error
        assertTrue(error is ApiError.Network)
        assertTrue(error.isTransient)
    }

    @Test fun `unknown host explains Tailscale for ts net names`() {
        assertTrue(PaperlessApi.unknownHostMessage("paperless.tail1.ts.net").contains("Split tunneling"))
        assertEquals(
            "Can't find paperless.example.org. Check the address and your connection.",
            PaperlessApi.unknownHostMessage("paperless.example.org"),
        )
    }

    @Test fun `errorDetail reduces HTML pages to their title or text`() {
        assertEquals("403 Forbidden", PaperlessApi.errorDetail("<html><title> 403\n Forbidden </title><body>x</body></html>"))
        assertEquals("Service down for maintenance", PaperlessApi.errorDetail("<h1>Service down</h1>\n<p>for maintenance</p>"))
        assertEquals("406 Not Acceptable", PaperlessApi.errorDetail("406 Not Acceptable"))
    }

    // --- getDocumentContent -----------------------------------------------

    @Test fun `getDocumentContent asks for the text only`() = runTest {
        server.enqueue(response(200, """{"id": 212, "content": "Tax assessment 2025\nAmount due"}"""))
        assertEquals(ApiResult.Success("Tax assessment 2025\nAmount due"), api().getDocumentContent(212))
        val url = server.takeRequest().url
        assertEquals("/api/documents/212/", url.encodedPath)
        assertEquals("id,content", url.queryParameter("fields"))
    }

    @Test fun `getDocumentContent without content is invalid`() = runTest {
        server.enqueue(response(200, """{"id": 212}"""))
        assertTrue((api().getDocumentContent(212) as ApiResult.Failure).error is ApiError.InvalidResponse)
    }

    // --- uploadDocument ---------------------------------------------------

    @Test fun `upload posts multipart document and title and returns task id`() = runTest {
        server.enqueue(response(200, "\"0f8fad5b-d9cb-469f-a165-70867728950e\""))

        val result = api().uploadDocument(pdf(), title = "  Gas bill  ")

        assertEquals(ApiResult.Success("0f8fad5b-d9cb-469f-a165-70867728950e"), result)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/documents/post_document/", request.url.encodedPath)
        assertEquals("Token secret-token", request.headers["Authorization"])
        assertTrue(request.headers["Content-Type"]!!.startsWith("multipart/form-data"))
        val body = request.body!!.utf8()
        assertTrue(body.contains("""name="document"; filename="scan.pdf""""))
        assertTrue(body.contains("Content-Type: application/pdf"))
        assertTrue(body.contains("%PDF-1.7 test"))
        // The title part, trimmed: headers, blank line, value.
        assertTrue(Regex("""name="title"\r\n(?:[^\r\n]+\r\n)*\r\nGas bill\r\n""").containsMatchIn(body))
    }

    @Test fun `upload omits blank title`() = runTest {
        server.enqueue(response(200, "\"abc\""))
        api().uploadDocument(pdf(), title = " ")
        assertTrue(!server.takeRequest().body!!.utf8().contains("name=\"title\""))
    }

    @Test fun `upload 400 is permanent and carries the server's reason`() = runTest {
        server.enqueue(response(400, """{"document":["File type text/plain not supported"]}"""))
        val error = (api().uploadDocument(pdf(), null) as ApiResult.Failure).error
        assertEquals(ApiError.Http(400, "document: File type text/plain not supported"), error)
        assertTrue(!error.isTransient)
    }

    @Test fun `upload 503 is transient`() = runTest {
        server.enqueue(response(503, "Service Unavailable"))
        val error = (api().uploadDocument(pdf(), null) as ApiResult.Failure).error
        assertEquals(ApiError.Http(503, "Service Unavailable"), error)
        assertTrue(error.isTransient)
    }

    @Test fun `upload 403 maps to Unauthorized`() = runTest {
        server.enqueue(response(403, """{"detail":"You do not have permission to perform this action."}"""))
        assertEquals(ApiResult.Failure(ApiError.Unauthorized(403)), api().uploadDocument(pdf(), null))
    }

    @Test fun `upload sends each tag as a repeated field`() = runTest {
        server.enqueue(response(200, "\"abc\""))
        api().uploadDocument(pdf(), title = null, tagIds = listOf(3, 14))
        val body = server.takeRequest().body!!.utf8()
        val tagValues = Regex("""name="tags"\r\n(?:[^\r\n]+\r\n)*\r\n(\d+)\r\n""").findAll(body).map { it.groupValues[1] }.toList()
        assertEquals(listOf("3", "14"), tagValues)
    }

    @Test fun `upload labels a shared image by its extension`() = runTest {
        server.enqueue(response(200, "\"abc\""))
        val photo = tmp.newFile("Receipt.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) }
        api().uploadDocument(photo, title = null)
        val body = server.takeRequest().body!!.utf8()
        assertTrue(body.contains("""filename="Receipt.jpg""""))
        assertTrue(body.contains("Content-Type: image/jpeg"))
    }

    @Test fun `mediaTypeFor covers Paperless's image types`() {
        assertEquals("application/pdf", PaperlessApi.mediaTypeFor("a.PDF").toString())
        assertEquals("image/png", PaperlessApi.mediaTypeFor("a.png").toString())
        assertEquals("image/tiff", PaperlessApi.mediaTypeFor("a.tif").toString())
        assertEquals("application/octet-stream", PaperlessApi.mediaTypeFor("a").toString())
    }

    // --- getTags ----------------------------------------------------------

    @Test fun `getTags walks all pages by number`() = runTest {
        server.enqueue(
            response(
                200,
                """{"count": 3, "next": "http://wrong-scheme/api/tags/?page=2", "results": [
                    {"id": 1, "name": "Bills", "color": "#a6cee3", "document_count": 5},
                    {"id": 2, "name": "Car"}]}""",
            ),
        )
        server.enqueue(response(200, """{"count": 3, "next": null, "results": [{"id": 9, "name": "Tax", "color": "#ff0000"}]}"""))

        val result = api().getTags()

        assertEquals(
            ApiResult.Success(listOf(Tag(1, "Bills", "#a6cee3"), Tag(2, "Car", null), Tag(9, "Tax", "#ff0000"))),
            result,
        )
        val first = server.takeRequest().url
        assertEquals("/api/tags/", first.encodedPath)
        assertEquals("1", first.queryParameter("page"))
        assertEquals("name", first.queryParameter("ordering"))
        assertEquals("2", server.takeRequest().url.queryParameter("page"))
    }

    @Test fun `getTags passes errors through`() = runTest {
        server.enqueue(response(401, ""))
        assertEquals(ApiResult.Failure(ApiError.Unauthorized(401)), api().getTags())
    }

    // --- getTask ----------------------------------------------------------

    @Test fun `getTask queries by task id and parses the v9 list`() = runTest {
        server.enqueue(
            response(
                200,
                """[{"id": 5, "task_id": "abc", "status": "SUCCESS", "result": "Success. New document id 42 created",
                    "related_document": "42", "task_file_name": "scan.pdf"}]""",
            ),
        )
        val result = api().getTask("abc")
        assertEquals(ApiResult.Success(ConsumptionTask(TaskState.SUCCESS, "Success. New document id 42 created", 42)), result)
        val request = server.takeRequest()
        assertEquals("/api/tasks/", request.url.encodedPath)
        assertEquals("abc", request.url.queryParameter("task_id"))
    }

    @Test fun `getTask parses the paginated v10 shape`() = runTest {
        server.enqueue(
            response(
                200,
                """{"count": 1, "next": null, "previous": null, "results": [{"task_id": "abc", "status": "FAILURE",
                    "result": "scan.pdf: Not consuming scan.pdf: It is a duplicate of Bill (#3)", "related_document": null,
                    "task_type": "consume_file", "trigger_source": "api_upload"}]}""",
            ),
        )
        val task = (api().getTask("abc") as ApiResult.Success).value!!
        assertEquals(TaskState.FAILURE, task.state)
        assertEquals(null, task.documentId)
        assertTrue(task.message!!.contains("duplicate"))
    }

    @Test fun `getTask returns null while the task isn't listed`() = runTest {
        server.enqueue(response(200, "[]"))
        assertEquals(ApiResult.Success(null), api().getTask("abc"))
    }

    @Test fun `getTask maps running states`() {
        fun state(status: String) = PaperlessApi.parseTask(
            kotlinx.serialization.json.Json.parseToJsonElement("""[{"task_id": "t", "status": "$status"}]"""),
            "t",
        )?.state
        assertEquals(TaskState.PENDING, state("PENDING"))
        assertEquals(TaskState.RUNNING, state("STARTED"))
        assertEquals(TaskState.RUNNING, state("RETRY"))
        assertEquals(TaskState.FAILURE, state("REVOKED"))
        assertEquals(TaskState.PENDING, state("SOMETHING_NEW"))
    }

    // --- parsing helpers --------------------------------------------------

    @Test fun `parseTaskId accepts bare string and object forms`() {
        assertEquals("abc", PaperlessApi.parseTaskId("\"abc\""))
        assertEquals("abc", PaperlessApi.parseTaskId("""{"task_id":"abc"}"""))
        assertEquals(null, PaperlessApi.parseTaskId("not json"))
        assertEquals(null, PaperlessApi.parseTaskId("\"\""))
    }

    @Test fun `errorDetail flattens DRF errors`() {
        assertEquals("Invalid token.", PaperlessApi.errorDetail("""{"detail":"Invalid token."}"""))
        assertEquals("title: too long; tags: bad id", PaperlessApi.errorDetail("""{"title":["too long"],"tags":["bad id"]}"""))
        assertEquals(null, PaperlessApi.errorDetail(""))
    }
}
