package com.frmewtwo.bloom.ui.animation

import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Off-thread artwork palette extractor using Coil + AndroidX Palette with LRU caching.
 * Never blocks the UI thread or runs on every recomposition.
 */
object BloomArtworkPaletteCache {
    private val cache = LruCache<String, Int>(48)

    fun get(url: String): Color? = cache.get(url)?.let { Color(it) }

    fun put(url: String, color: Color) {
        cache.put(url, color.toArgb())
    }
}

@Composable
fun rememberArtworkAccentColor(
    imageUrl: String,
    enabled: Boolean,
    fallback: Color,
): Color {
    val context = LocalContext.current
    var extracted by remember(imageUrl, enabled) {
        mutableStateOf(
            if (enabled && imageUrl.isNotBlank()) BloomArtworkPaletteCache.get(imageUrl) ?: fallback
            else fallback,
        )
    }

    LaunchedEffect(imageUrl, enabled) {
        if (!enabled || imageUrl.isBlank()) {
            extracted = fallback
            return@LaunchedEffect
        }
        BloomArtworkPaletteCache.get(imageUrl)?.let {
            extracted = it
            return@LaunchedEffect
        }
        val color = withContext(Dispatchers.IO) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                val req = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .allowHardware(false)
                    .size(96)
                    .build()
                val res = loader.execute(req) as? SuccessResult ?: return@runCatching null
                val bitmap = res.image.toBitmap()
                val palette = Palette.from(bitmap).maximumColorCount(12).generate()
                val argb = palette.getVibrantColor(
                    palette.getMutedColor(
                        palette.getDominantColor(fallback.toArgb()),
                    ),
                )
                Color(argb)
            }.getOrNull()
        }
        if (color != null) {
            BloomArtworkPaletteCache.put(imageUrl, color)
            extracted = color
        } else {
            extracted = fallback
        }
    }

    return extracted
}
