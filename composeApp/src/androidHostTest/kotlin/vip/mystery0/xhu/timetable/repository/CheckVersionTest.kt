package vip.mystery0.xhu.timetable.repository

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import vip.mystery0.xhu.timetable.model.response.ClientVersion
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CheckVersionTest {
    private val logWriters = Logger.config.logWriterList
    private val version = ClientVersion.EMPTY.copy(versionName = "3.0", versionCode = 42)
    private val published = mutableListOf<ClientVersion>()
    private var status = 200
    private var body = Json.encodeToString(version)
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json() }
        engine {
            addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("test response")
                    .header("Content-Type", "application/json")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }
    }

    @BeforeTest
    fun disableLogcat() {
        Logger.setLogWriters(emptyList())
    }

    @AfterTest
    fun closeClient() {
        client.close()
        Logger.setLogWriters(logWriters)
    }

    private suspend fun check(
        enabled: Boolean = true,
        online: Boolean = true,
        bypassIgnore: Boolean = true,
        ignored: Set<String> = emptySet(),
        request: suspend () -> HttpResponse = { client.get("https://example.invalid/version") },
    ) = checkForVersion(
        enabled = enabled,
        isOnline = { online },
        bypassIgnore = bypassIgnore,
        request = request,
        ignoredVersions = { ignored },
        publish = { published.add(it) },
    )

    @Test
    fun disabledAndOfflineSkipRequestsAndLeavePreviousVersionAlone() = runBlocking {
        val noRequest: suspend () -> HttpResponse = { error("不应请求服务器") }
        assertEquals(CheckVersionResult.Disabled, check(enabled = false, online = false, request = noRequest))
        assertEquals(CheckVersionResult.Disabled, check(enabled = false, request = noRequest))
        assertEquals(CheckVersionResult.Offline, check(online = false, request = noRequest))
        assertTrue(published.isEmpty())
    }

    @Test
    fun manualCheckFindsIgnoredVersionAndAutomaticCheckHonorsExactKey() = runBlocking {
        val ignored = setOf("3.0-42")
        assertEquals(CheckVersionResult.Found(version), check(ignored = ignored))
        assertEquals(CheckVersionResult.UpToDate, check(bypassIgnore = false, ignored = ignored))
        assertEquals(CheckVersionResult.Found(version), check(bypassIgnore = false, ignored = setOf("3.0-41")))
        assertEquals(listOf(version, ClientVersion.EMPTY, version), published)
    }

    @Test
    fun noContentClearsThePublishedVersion() = runBlocking {
        status = 204
        body = ""
        assertEquals(CheckVersionResult.UpToDate, check())
        assertEquals(listOf(ClientVersion.EMPTY), published)
    }

    @Test
    fun httpAndDecodingAndTransportFailuresLeavePreviousVersionAlone() = runBlocking {
        status = 503
        assertTrue(assertIs<CheckVersionResult.Failed>(check()).message.contains("503"))
        status = 200
        body = "{"
        assertTrue(assertIs<CheckVersionResult.Failed>(check()).message.isNotBlank())
        assertEquals(CheckVersionResult.Failed("连接中断"), check { throw IOException("连接中断") })
        assertTrue(published.isEmpty())
    }

    @Test
    fun cancellationPropagatesWithoutPublishing() = runBlocking {
        val cancellation = CancellationException("cancelled")
        assertSame(cancellation, assertFailsWith<CancellationException> { check { throw cancellation } })
        assertTrue(published.isEmpty())
    }
}
