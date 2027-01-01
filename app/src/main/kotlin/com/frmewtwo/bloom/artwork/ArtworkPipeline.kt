package com.frmewtwo.bloom.artwork

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.frmewtwo.bloom.data.api.BloomApiClient
import com.frmewtwo.bloom.data.api.IconFetchResult
import com.frmewtwo.bloom.data.db.ArtworkCacheDao
import com.frmewtwo.bloom.data.db.ArtworkCacheEntity
import com.frmewtwo.bloom.discord.PresenceValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Universal zero-flicker 3-tier artwork pipeline:
 *  - Music tracks (LastWave, Spotify, YTM, Apple Music, local players):
 *      L1 LruCache -> L2 Room (30d TTL `t:<title>|<artist>`) -> iTunes Search (600x600bb.jpg)
 *      -> Deezer (cover_xl ?: cover_big) -> local bitmap JPEG q84 upload to bloom-api
 *  - YouTube / Video:
 *      local bitmap JPEG q84 upload to bloom-api (24h TTL by SHA-256) -> GET /icon/{pkg} fallback
 *  - App Icons:
 *      L1 -> L2 -> bloom-api GET /icon/{pkg} -> 404 fallback 256px PNG upload
 */
class ArtworkPipeline(
    private val context: Context,
    private val cacheDao: ArtworkCacheDao,
    val apiClient: BloomApiClient = BloomApiClient(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val l1Cache = LruCache<String, String>(512)
    private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()
    private val catalogHttp = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    private val appTtlMs = 24L * 60L * 60L * 1000L
    private val musicTtlMs = 30L * 24L * 60L * 60L * 1000L

    fun peekL1AppIcon(packageName: String): String? =
        l1Cache.get(appCacheKey(packageName))

    fun peekL1Music(title: String, artist: String): String? =
        l1Cache.get(MusicArtworkResolver.cacheKey(title, artist))

    suspend fun clearCaches() {
        l1Cache.evictAll()
        cacheDao.clearAll()
    }

    suspend fun getCachedAppIcon(packageName: String): String? {
        val key = appCacheKey(packageName)
        l1Cache.get(key)?.let { return it }
        val row = cacheDao.get(key) ?: return null
        if (row.expiresAtMs < System.currentTimeMillis()) return null
        val valid = PresenceValidator.sanitizeImageUrl(row.url)
        if (valid.isNotEmpty()) {
            l1Cache.put(key, valid)
            return valid
        }
        return null
    }

    suspend fun resolveAppIcon(
        packageName: String,
        apiBaseUrl: String,
        apiKey: String,
        onLateReady: (String) -> Unit,
    ): String? {
        getCachedAppIcon(packageName)?.let { return it }

        val key = appCacheKey(packageName)
        val deferred = inFlight.computeIfAbsent(key) {
            scope.async {
                try {
                    val result = when (val fetched = apiClient.fetchAppIcon(apiBaseUrl, packageName)) {
                        is IconFetchResult.Found -> fetched.url
                        is IconFetchResult.NotFound -> uploadLocalAppIconPng(packageName, apiBaseUrl, apiKey)
                        is IconFetchResult.Error -> null
                    }
                    if (!result.isNullOrEmpty()) {
                        persist(key, result, "app_icon", appTtlMs)
                    }
                    result
                } finally {
                    inFlight.remove(key)
                }
            }
        }

        val quick = withTimeoutOrNull(1_200L) { deferred.await() }
        if (!quick.isNullOrEmpty()) return quick

        scope.async {
            val late = deferred.await()
            if (!late.isNullOrEmpty()) onLateReady(late)
        }
        return null
    }

    /**
     * Resolves music track album art via iTunes Search API -> Deezer API -> optional local JPEG upload.
     * Cached for 30 days under normalized `t:<title>|<artist>`.
     */
    suspend fun resolveMusicArtwork(
        title: String,
        artist: String,
        directUrl: String?,
        bitmap: Bitmap?,
        uri: Uri?,
        apiBaseUrl: String,
        apiKey: String,
        allowBitmapUpload: Boolean,
        onLateReady: (String) -> Unit,
    ): String? {
        val sanitizedDirect = PresenceValidator.sanitizeImageUrl(directUrl)
        if (sanitizedDirect.isNotEmpty()) return sanitizedDirect

        val key = MusicArtworkResolver.cacheKey(title, artist)
        l1Cache.get(key)?.let { return it }
        cacheDao.get(key)?.let { row ->
            if (row.expiresAtMs >= System.currentTimeMillis()) {
                val valid = PresenceValidator.sanitizeImageUrl(row.url)
                if (valid.isNotEmpty()) {
                    l1Cache.put(key, valid)
                    return valid
                }
            }
        }

        val deferred = inFlight.computeIfAbsent(key) {
            scope.async {
                try {
                    val fromItunes = queryItunes(title, artist)
                    val fromCatalog = fromItunes ?: queryDeezer(title, artist)
                    val resolved = fromCatalog ?: if (allowBitmapUpload) {
                        uploadMediaJpeg(bitmap, uri, apiBaseUrl, apiKey)
                    } else null

                    if (!resolved.isNullOrEmpty()) {
                        persist(
                            key = key,
                            url = resolved,
                            source = if (fromItunes != null) "itunes" else if (fromCatalog != null) "deezer" else "bloom_api_jpeg",
                            ttlMs = if (fromCatalog != null) musicTtlMs else appTtlMs,
                        )
                    }
                    resolved
                } finally {
                    inFlight.remove(key)
                }
            }
        }

        val quick = withTimeoutOrNull(1_500L) { deferred.await() }
        if (!quick.isNullOrEmpty()) return quick

        scope.async {
            val late = deferred.await()
            if (!late.isNullOrEmpty()) onLateReady(late)
        }
        return null
    }

    /**
     * Uploads YouTube / local video thumbnail as 256x256 JPEG q84 to bloom-api (24h TTL keyed by SHA-256).
     */
    suspend fun uploadVideoThumbnailJpeg(
        bitmap: Bitmap?,
        uri: Uri?,
        apiBaseUrl: String,
        apiKey: String,
        precomputedBytes: ByteArray? = null,
    ): String? {
        val jpegBytes = precomputedBytes ?: withContext(Dispatchers.Default) {
            when {
                bitmap != null -> BitmapProcessor.encodeMediaBitmapJpeg(bitmap)
                uri != null -> BitmapProcessor.decodeUriToJpeg(context.contentResolver, uri)
                else -> null
            }
        } ?: return null

        val key = "yt:${BitmapProcessor.sha256Hex(jpegBytes)}"
        l1Cache.get(key)?.let { return it }
        cacheDao.get(key)?.let { row ->
            if (row.expiresAtMs >= System.currentTimeMillis()) {
                val valid = PresenceValidator.sanitizeImageUrl(row.url)
                if (valid.isNotEmpty()) {
                    l1Cache.put(key, valid)
                    return valid
                }
            }
        }

        val uploaded = apiClient.uploadImage(apiBaseUrl, jpegBytes, "image/jpeg", apiKey)
        if (!uploaded.isNullOrEmpty()) {
            persist(key, uploaded, "youtube_jpeg", appTtlMs)
        }
        return uploaded
    }

    private suspend fun queryItunes(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(MusicArtworkResolver.buildItunesUrl(title, artist))
                .get()
                .build()
            catalogHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                MusicArtworkResolver.parseItunesArtworkUrl(resp.body?.string().orEmpty(), title, artist)
            }
        }.getOrNull()
    }

    private suspend fun queryDeezer(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(MusicArtworkResolver.buildDeezerUrl(title, artist))
                .get()
                .build()
            catalogHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                MusicArtworkResolver.parseDeezerArtworkUrl(resp.body?.string().orEmpty(), title, artist)
            }
        }.getOrNull()
    }

    private suspend fun uploadMediaJpeg(
        bitmap: Bitmap?,
        uri: Uri?,
        apiBaseUrl: String,
        apiKey: String,
    ): String? {
        val bytes = withContext(Dispatchers.Default) {
            when {
                bitmap != null -> BitmapProcessor.encodeMediaBitmapJpeg(bitmap)
                uri != null -> BitmapProcessor.decodeUriToJpeg(context.contentResolver, uri)
                else -> null
            }
        } ?: return null
        return apiClient.uploadImage(apiBaseUrl, bytes, "image/jpeg", apiKey)
    }

    private suspend fun uploadLocalAppIconPng(
        packageName: String,
        apiBaseUrl: String,
        apiKey: String,
    ): String? {
        val bytes = withContext(Dispatchers.Default) {
            BitmapProcessor.encodeAppIconPng(context.packageManager, packageName)
        } ?: return null
        return apiClient.uploadImage(apiBaseUrl, bytes, "image/png", apiKey)
    }

    private suspend fun persist(key: String, url: String, source: String, ttlMs: Long) {
        val valid = PresenceValidator.sanitizeImageUrl(url)
        if (valid.isEmpty()) return
        l1Cache.put(key, valid)
        cacheDao.upsert(
            ArtworkCacheEntity(
                cacheKey = key,
                url = valid,
                expiresAtMs = System.currentTimeMillis() + ttlMs,
                source = source,
            ),
        )
    }

    private fun appCacheKey(packageName: String): String {
        val versionCode = runCatching {
            val info = context.packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
            else @Suppress("DEPRECATION") info.versionCode.toLong()
        }.getOrDefault(0L)
        return "app:$packageName:$versionCode"
    }
}
