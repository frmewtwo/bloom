package com.frmewtwo.bloom.artwork

import android.content.Context
import android.content.pm.PackageManager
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
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-flicker 3-tier artwork pipeline:
 *  L1: in-memory LruCache (synchronous frame-1 lookup)
 *  L2: Room DB cache (24h TTL keyed by pkg:versionCode or artwork SHA-256)
 *  L3: single-flight network resolution via bloom-api (500ms bounded wait)
 */
class ArtworkPipeline(
    private val context: Context,
    private val cacheDao: ArtworkCacheDao,
    val apiClient: BloomApiClient = BloomApiClient(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val l1Cache = LruCache<String, String>(256)
    private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()

    private val ttlMs = 24L * 60L * 60L * 1000L

    fun peekL1AppIcon(packageName: String): String? =
        l1Cache.get(appCacheKey(packageName))

    fun peekL1Key(key: String): String? = l1Cache.get(key)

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

    /**
     * Resolves an app icon with a bounded 500ms wait. Returns URL if ready immediately,
     * otherwise null while continuing resolution in the background and invoking [onLateReady].
     */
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
                        is IconFetchResult.NotFound -> uploadLocalAppIcon(packageName, apiBaseUrl, apiKey)
                        is IconFetchResult.Error -> null
                    }
                    if (!result.isNullOrEmpty()) {
                        persist(key, result, "app_icon")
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
            if (!late.isNullOrEmpty()) {
                onLateReady(late)
            }
        }
        return null
    }

    suspend fun resolveMediaArtwork(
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

        if (!allowBitmapUpload) return null

        val webpBytes = withContext(Dispatchers.Default) {
            when {
                bitmap != null -> BitmapProcessor.encodeMediaBitmapWebp(bitmap)
                uri != null -> BitmapProcessor.decodeUriToWebp(context.contentResolver, uri)
                else -> null
            }
        } ?: return null

        val hash = BitmapProcessor.sha256Hex(webpBytes)
        val key = "media:$hash"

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
                    val uploaded = apiClient.uploadImage(apiBaseUrl, webpBytes, "image/webp", apiKey)
                    if (!uploaded.isNullOrEmpty()) {
                        persist(key, uploaded, "media_upload")
                    }
                    uploaded
                } finally {
                    inFlight.remove(key)
                }
            }
        }

        val quick = withTimeoutOrNull(500L) { deferred.await() }
        if (!quick.isNullOrEmpty()) return quick

        scope.async {
            val late = deferred.await()
            if (!late.isNullOrEmpty()) {
                onLateReady(late)
            }
        }
        return null
    }

    private suspend fun uploadLocalAppIcon(
        packageName: String,
        apiBaseUrl: String,
        apiKey: String,
    ): String? {
        val bytes = withContext(Dispatchers.Default) {
            BitmapProcessor.encodeAppIconWebp(context.packageManager, packageName)
        } ?: return null
        return apiClient.uploadImage(apiBaseUrl, bytes, "image/webp", apiKey)
    }

    private suspend fun persist(key: String, url: String, source: String) {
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
