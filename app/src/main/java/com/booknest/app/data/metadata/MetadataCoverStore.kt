package com.booknest.app.data.metadata

import android.graphics.BitmapFactory
import com.booknest.app.data.repository.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloads a public cover URL into the app's covers directory. The bytes are validated as
 * a regular image before saving; the previous cover file is left alone until the database
 * row is updated successfully, and cleanup is handled by the caller.
 */
@Singleton
class MetadataCoverStore @Inject constructor(
    private val repository: LibraryRepository,
    private val httpClient: OkHttpClient
) {
    suspend fun saveFromUrl(url: String, bookId: String): String? = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return@withContext null
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.5")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                if (body.contentLength() > MAX_COVER_BYTES) return@use null
                val bytes = body.byteStream().readLimited(MAX_COVER_BYTES) ?: return@use null
                saveBytes(bytes, bookId)
            }
        }.getOrNull()
    }

    private fun saveBytes(bytes: ByteArray, bookId: String): String? {
        if (bytes.isEmpty() || bytes.size > MAX_COVER_BYTES) return null
        val extension = detectExtension(bytes) ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        if (options.outWidth > 8192 || options.outHeight > 8192) return null

        val safeId = bookId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(48).ifBlank { "book" }
        val target = File(repository.coversDir(), "cover_${safeId}_${System.currentTimeMillis()}.$extension")
        val temp = File(repository.coversDir(), ".${target.name}.tmp")
        return runCatching {
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target.takeIf { it.isFile }?.absolutePath
        }.getOrNull().also { if (it == null) runCatching { temp.delete() } }
    }

    private fun InputStream.readLimited(maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun detectExtension(bytes: ByteArray): String? = when {
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "jpg"
        bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        ) -> "png"
        bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
        else -> null
    }

    companion object {
        private const val MAX_COVER_BYTES = 12 * 1024 * 1024
    }
}
