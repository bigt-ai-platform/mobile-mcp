package com.danielealbano.androidremotecontrolmcp.services.tunnel

import android.util.Log
import com.danielealbano.androidremotecontrolmcp.data.repository.PairedDeviceRepository
import com.danielealbano.androidremotecontrolmcp.mcp.pairing.DaiEndpointLink
import com.danielealbano.androidremotecontrolmcp.services.tunnel.arctunnel.ArcTunnelHttp
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Pushes the current public tunnel URL to every dai instance this phone was paired with. */
interface DaiUrlReporter {
    suspend fun report(baseUrl: String)
}

/**
 * Reports [baseUrl] to each stored dai link with `POST {daiUrl}/mobile/report`, authenticated by
 * the per-device report key minted at pair time. A link is removed on the phone only by revoking
 * or losing its paired device; an HTTP 401/404 just stops that link's attempt.
 */
@Singleton
class DaiUrlReporterImpl
    @Inject
    constructor(
        private val pairedDeviceRepository: PairedDeviceRepository,
    ) : DaiUrlReporter {
        private val client by lazy {
            OkHttpClient
                .Builder()
                .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
                .readTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
                .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
                .build()
        }
        private val json = Json { encodeDefaults = true }

        override suspend fun report(baseUrl: String) {
            val links = pairedDeviceRepository.getDaiLinks()
            if (links.isEmpty()) return
            for (link in links) {
                send(link, baseUrl)
            }
        }

        private suspend fun send(
            link: DaiEndpointLink,
            baseUrl: String,
        ) {
            val request =
                Request
                    .Builder()
                    .url("${link.url.trimEnd('/')}/mobile/report")
                    .header("Authorization", "Bearer ${link.reportKey}")
                    .post(
                        json
                            .encodeToString(DaiReportPayload.serializer(), DaiReportPayload(link.did, baseUrl))
                            .toRequestBody(JSON),
                    ).build()
            var lastError: String? = null
            for (attempt in 0..RETRY_DELAYS_MS.size) {
                try {
                    val (status, _) = ArcTunnelHttp.await(client.newCall(request))
                    when {
                        status == HTTP_OK -> {
                            Log.i(TAG, "Reported tunnel URL to dai device ${link.deviceId}")
                            return
                        }

                        status in HTTP_CLIENT_ERROR_MIN..HTTP_CLIENT_ERROR_MAX -> {
                            Log.w(TAG, "dai rejected tunnel URL report (HTTP $status)")
                            return
                        }

                        else -> {
                            lastError = "HTTP $status"
                        }
                    }
                } catch (e: IOException) {
                    lastError = e.javaClass.simpleName
                }
                if (attempt < RETRY_DELAYS_MS.size) delay(RETRY_DELAYS_MS[attempt])
            }
            Log.w(TAG, "Failed to report tunnel URL to dai: ${lastError ?: "unknown"}")
        }

        @Serializable
        private data class DaiReportPayload(
            val did: String,
            @SerialName("base_url") val baseUrl: String,
        )

        private companion object {
            const val TAG = "MCP:DaiUrlReporter"
            const val CONNECT_TIMEOUT_S = 10L
            const val CALL_TIMEOUT_S = 20L
            const val HTTP_OK = 200
            const val HTTP_CLIENT_ERROR_MIN = 400
            const val HTTP_CLIENT_ERROR_MAX = 499
            val RETRY_DELAYS_MS = listOf(1_000L, 2_000L)
            val JSON = "application/json".toMediaType()
        }
    }
