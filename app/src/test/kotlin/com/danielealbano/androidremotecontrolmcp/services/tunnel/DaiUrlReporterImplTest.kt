package com.danielealbano.androidremotecontrolmcp.services.tunnel

import android.util.Log
import com.danielealbano.androidremotecontrolmcp.data.repository.PairedDeviceRepository
import com.danielealbano.androidremotecontrolmcp.mcp.pairing.DaiEndpointLink
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

@DisplayName("DaiUrlReporter")
class DaiUrlReporterImplTest {
    private lateinit var server: MockWebServer
    private val repository = mockk<PairedDeviceRepository>()

    @BeforeEach
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any<String>(), any<String>()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        server = MockWebServer()
        server.start(InetAddress.getLoopbackAddress(), 0)
    }

    @AfterEach
    fun tearDown() {
        server.close()
        unmockkStatic(Log::class)
    }

    private fun link(
        url: String = "http://127.0.0.1:${server.port}/dai",
        reportKey: String = "report-key",
    ) = DaiEndpointLink(deviceId = "pd-1", did = "did:key:zDai", url = url, reportKey = reportKey)

    private fun response(code: Int = 200): MockResponse =
        MockResponse
            .Builder()
            .code(code)
            .body("{}")
            .build()

    @Test
    @DisplayName("posts the new base URL with the per-device report key")
    fun postsBaseUrl() =
        runTest {
            coEvery { repository.getDaiLinks() } returns listOf(link())
            server.enqueue(response())

            DaiUrlReporterImpl(repository).report("https://new-tunnel.trycloudflare.com")

            val recorded = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("/dai/mobile/report", recorded.url.encodedPath)
            assertEquals("Bearer report-key", recorded.headers["Authorization"])
            val body = Json.parseToJsonElement(requireNotNull(recorded.body).utf8()).jsonObject
            assertEquals("did:key:zDai", body["did"]?.jsonPrimitive?.content)
            assertEquals("https://new-tunnel.trycloudflare.com", body["base_url"]?.jsonPrimitive?.content)
        }

    @Test
    @DisplayName("does nothing when no dai link exists")
    fun doesNothingWithoutLink() =
        runTest {
            coEvery { repository.getDaiLinks() } returns emptyList()

            DaiUrlReporterImpl(repository).report("https://new-tunnel.trycloudflare.com")

            assertEquals(0, server.requestCount)
        }

    @Test
    @DisplayName("retries a 5xx response before reporting the next link")
    fun retriesServerError() =
        runTest {
            coEvery { repository.getDaiLinks() } returns listOf(link(reportKey = "first"))
            server.enqueue(response(503))
            server.enqueue(response(200))

            DaiUrlReporterImpl(repository).report("https://new-tunnel.trycloudflare.com")

            assertEquals(2, server.requestCount)
            val first = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            val second = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("Bearer first", first.headers["Authorization"])
            assertEquals("Bearer first", second.headers["Authorization"])
        }

    @Test
    @DisplayName("stops retrying a 401 rejection")
    fun doesNotRetryClientError() =
        runTest {
            coEvery { repository.getDaiLinks() } returns listOf(link())
            server.enqueue(response(401))

            DaiUrlReporterImpl(repository).report("https://new-tunnel.trycloudflare.com")

            assertEquals(1, server.requestCount)
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        }
}
