package com.frmewtwo.bloom.artwork

import android.content.ContentResolver
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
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
 * Safe software bitmap rasterization and compression:
 *  - 256x256 JPEG q84 for YouTube thumbnails & local media bitmaps
 *  - 256x256 PNG squircle for sideloaded/missing app icons
 */
object BitmapProcessor {
    const val TARGET_SIZE = 256
    const val JPEG_QUALITY = 84
    private const val INK_BACKDROP = 0xFF1C1C27.toInt()

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun encodeAppIconPng(pm: PackageManager, packageName: String): ByteArray? {
        return runCatching {
            val drawable = pm.getApplicationIcon(packageName)
            val bitmap = rasterizeIconSquircle(drawable, TARGET_SIZE)
            encodePng(bitmap).also { bitmap.recycle() }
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

    fun encodeMediaBitmapJpeg(source: Bitmap, quality: Int = JPEG_QUALITY): ByteArray? {
        return runCatching {
            val soft = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                source
            }
            val scaled = if (soft.width != TARGET_SIZE || soft.height != TARGET_SIZE) {
                val side = minOf(soft.width, soft.height)
                val square = Bitmap.createBitmap(soft, (soft.width - side) / 2, (soft.height - side) / 2, side, side)
                val scaled = Bitmap.createScaledBitmap(square, TARGET_SIZE, TARGET_SIZE, true)
                if (square !== soft && square !== scaled) square.recycle()
                scaled
            } else {
                soft
            }
            val bytes = encodeJpeg(scaled, quality)
            if (scaled !== soft && scaled !== source) scaled.recycle()
            if (soft !== source) soft.recycle()
            bytes
        }.getOrNull()
    }

    fun decodeUriToJpeg(resolver: ContentResolver, uri: Uri, quality: Int = JPEG_QUALITY): ByteArray? {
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
            encodeMediaBitmapJpeg(bitmap, quality).also { bitmap.recycle() }
        }.getOrNull()
    }

    fun encodeJpeg(bitmap: Bitmap, quality: Int = JPEG_QUALITY): ByteArray {
        val stream = ByteArrayOutputStream(16_384)
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        return stream.toByteArray()
    }

    fun encodePng(bitmap: Bitmap): ByteArray {
        val stream = ByteArrayOutputStream(32_768)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }
}
