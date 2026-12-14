package com.example.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageUtils {
    private val bitmapCache = object : LruCache<String, ImageBitmap>(40) {}

    suspend fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 480,
        maxBase64Length: Int = 80000
    ): String? = withContext(Dispatchers.IO) {
        try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
            val origW = boundsOptions.outWidth
            val origH = boundsOptions.outHeight
            if (origW <= 0 || origH <= 0) return@withContext null

            var sampleSize = 1
            while (max(origW / sampleSize, origH / sampleSize) > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext null

            val scale = maxDimension.toFloat() / max(decoded.width, decoded.height).toFloat()
            val scaled = if (scale < 1f) {
                val targetW = max(1, (decoded.width * scale).roundToInt())
                val targetH = max(1, (decoded.height * scale).roundToInt())
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val outputStream = ByteArrayOutputStream()
            var quality = 78
            var encoded: String
            do {
                outputStream.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
                encoded = Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
                quality -= 12
            } while (encoded.length > maxBase64Length && quality >= 20)

            scaled.recycle()
            if (encoded.length > maxBase64Length) null else encoded
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64ToImageBitmap(base64: String): ImageBitmap? {
        if (base64.isBlank()) return null
        val key = base64.hashCode().toString() + "_" + base64.length
        bitmapCache.get(key)?.let { return it }
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val imageBitmap = bitmap.asImageBitmap()
            bitmapCache.put(key, imageBitmap)
            imageBitmap
        } catch (_: Exception) {
            null
        }
    }
}
