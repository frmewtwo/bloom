package com.frmewtwo.bloom.data.api

import com.frmewtwo.bloom.discord.PresenceValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
data class IconResponse(
    val url: String = "",
    val pkg: String = "",
    val cached: Boolean = false,
)

@Serializable
data class UploadResponse(
    val url: String = "",
    val id: String = "",
    val cached: Boolean = false,
)

sealed interface IconFetchResult {
    data class Found(val url: String, val cached: Boolean) : IconFetchResult
    data object NotFound : IconFetchResult
    data class Error(val detail: String) : IconFetchResult
}

/**
 * Client for `bloom-api` Cloudflare Worker edge API.
 * NEVER issues HEAD requests against `bloom-api` URLs (GET and POST only).
 */
class BloomApiClient(
    private val httpClient: OkHttpClient = defaultClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    @Volatile
    var lastStatus: String = "idle"
        private set

    fun parseIconJson(body: String): IconResponse? =
        runCatching { json.decodeFromString<IconResponse>(body) }.getOrNull()

    fun parseUploadJson(body: String): UploadResponse? =
        runCatching { json.decodeFromString<UploadResponse>(body) }.getOrNull()

    suspend fun checkHealth(baseUrl: String): String = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val req = Request.Builder()
            .url("$cleanBase/health")
            .get()
            .build()
        try {
            val start = System.currentTimeMillis()
            httpClient.newCall(req).execute().use { resp ->
                val ms = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty().take(100)
                lastStatus = "GET /health -> ${resp.code} (${ms}ms)"
                if (resp.isSuccessful) "HTTP ${resp.code} • ${ms}ms • $body"
                else "HTTP ${resp.code} • $body"
            }
        } catch (t: Throwable) {
            lastStatus = "GET /health -> err"
            "Error: ${t.message ?: "network_error"}"
        }
    }

    suspend fun fetchAppIcon(baseUrl: String, pkg: String): IconFetchResult = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val req = Request.Builder()
            .url("$cleanBase/icon/$pkg")
            .get()
            .build()
        try {
            httpClient.newCall(req).execute().use { resp ->
                lastStatus = "GET /icon/$pkg -> ${resp.code}"
                when (resp.code) {
                    200 -> {
                        val body = resp.body?.string().orEmpty()
                        val parsed = parseIconJson(body)
                        val validUrl = PresenceValidator.sanitizeImageUrl(parsed?.url)
                        if (validUrl.isNotEmpty()) {
                            IconFetchResult.Found(validUrl, parsed?.cached ?: false)
                        } else {
                            IconFetchResult.Error("invalid_url")
                        }
                    }
                    404 -> IconFetchResult.NotFound
                    else -> IconFetchResult.Error("http_${resp.code}")
                }
            }
        } catch (t: Throwable) {
            lastStatus = "GET /icon/$pkg -> err"
            IconFetchResult.Error(t.message ?: "network_error")
        }
    }

    suspend fun uploadImage(
        baseUrl: String,
        bytes: ByteArray,
        contentType: String = "image/webp",
        apiKey: String = "",
    ): String? = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val body = bytes.toRequestBody(contentType.toMediaType())
        val builder = Request.Builder()
            .url("$cleanBase/upload")
            .post(body)
        if (apiKey.isNotBlank()) {
            builder.header("X-Bloom-Key", apiKey.trim())
        }
        try {
            httpClient.newCall(builder.build()).execute().use { resp ->
                lastStatus = "POST /upload -> ${resp.code}"
                if (resp.code == 200 || resp.code == 201) {
                    val parsed = parseUploadJson(resp.body?.string().orEmpty())
                    PresenceValidator.sanitizeImageUrl(parsed?.url).ifEmpty { null }
                } else {
                    null
                }
            }
        } catch (t: Throwable) {
            lastStatus = "POST /upload -> err"
            null
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .build()
    }
}
