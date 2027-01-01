package com.frmewtwo.bloom.artwork

import android.content.ContentResolver
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * Pure Android bitmap rasterization and WebP compression utilities for 256x256 artwork.
 */
object BitmapProcessor {
    const val TARGET_SIZE = 256
    private const val WEBP_QUALITY = 78
    private const val INK_BACKDROP = 0xFF251D32.toInt()

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun encodeAppIconWebp(pm: PackageManager, packageName: String): ByteArray? {
        return runCatching {
            val drawable = pm.getApplicationIcon(packageName)
            val bitmap = rasterizeIconSquircle(drawable, TARGET_SIZE)
            encodeWebp(bitmap).also { bitmap.recycle() }
        }.getOrNull()
    }

    fun rasterizeIconSquircle(drawable: Drawable, size: Int = TARGET_SIZE): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val clipPath = Path().apply {
            val radius = size * 0.24f
            addRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        if (drawable is AdaptiveIconDrawable) {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK_BACKDROP }
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)
            val pad = (size * 0.14f).toInt()
            drawable.setBounds(pad, pad, size - pad, size - pad)
            drawable.draw(canvas)
        }
        canvas.restore()
        return out
    }

    fun encodeMediaBitmapWebp(source: Bitmap): ByteArray? {
        return runCatching {
            val soft = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                source
            }
            val scaled = if (soft.width != TARGET_SIZE || soft.height != TARGET_SIZE) {
                Bitmap.createScaledBitmap(soft, TARGET_SIZE, TARGET_SIZE, true)
            } else {
                soft
            }
            val bytes = encodeWebp(scaled)
            if (scaled !== soft && scaled !== source) scaled.recycle()
            if (soft !== source) soft.recycle()
            bytes
        }.getOrNull()
    }

    fun decodeUriToWebp(resolver: ContentResolver, uri: Uri): ByteArray? {
        return runCatching {
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                    decoder.setTargetSize(TARGET_SIZE, TARGET_SIZE)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                @Suppress("DEPRECATION")
                android.provider.MediaStore.Images.Media.getBitmap(resolver, uri)
            }
            encodeMediaBitmapWebp(bitmap).also { bitmap.recycle() }
        }.getOrNull()
    }

    fun encodeWebp(bitmap: Bitmap): ByteArray {
        val stream = ByteArrayOutputStream(16_384)
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        bitmap.compress(format, WEBP_QUALITY, stream)
        return stream.toByteArray()
    }
}
