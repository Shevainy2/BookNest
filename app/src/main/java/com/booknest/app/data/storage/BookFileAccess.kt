package com.booknest.app.data.storage

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.InputStream
import java.util.Locale

private const val FALLBACK_MIME = "application/octet-stream"
private val MANAGED_FILE_PREFIX = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}_"
)
private val ILLEGAL_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]")

internal fun isContentLocator(locator: String): Boolean = locator.startsWith("content://")

/**
 * MIME type of a managed book file. Compound extension `.fb2.zip` must be checked before
 * `.zip`, and the result is sent explicitly because Android has no built-in mapping for FB2.
 */
internal fun bookFileMimeType(fileName: String): String {
    val lower = fileName.trim().substringAfterLast('/').substringAfterLast('\\').lowercase(Locale.ROOT)
    return when {
        lower.endsWith(".fb2.zip") -> "application/zip"
        lower.endsWith(".fb2") -> "application/fb2+xml"
        lower.endsWith(".epub") -> "application/epub+zip"
        lower.endsWith(".pdf") -> "application/pdf"
        lower.endsWith(".txt") -> "text/plain"
        lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml") -> "text/html"
        lower.endsWith(".docx") ->
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        lower.endsWith(".zip") -> "application/zip"
        else -> FALLBACK_MIME
    }
}

/** Imported files are stored as `<uuid>_<original name>`; the UUID is not user-facing. */
internal fun sharedFileDisplayName(storedFileName: String): String {
    val name = storedFileName.trim().replace('\\', '/').substringAfterLast('/')
    return name.replaceFirst(MANAGED_FILE_PREFIX, "").ifBlank { name }.ifBlank { "book" }
}

/** Makes a file name safe for both the private folder and SAF document providers. */
internal fun safeBookFileName(name: String): String {
    val cleaned = name.substringAfterLast('/').substringAfterLast('\\')
        .replace(ILLEGAL_NAME_CHARS, "_")
        .trim().trimEnd('.', ' ')
    return cleaned.takeLast(96).ifBlank { "book.txt" }
}

/**
 * Best-effort file name derived from a locator without touching the provider. For external
 * document URIs this is only a fallback; the authoritative name is stored in BookEntity.fileName.
 */
internal fun fileNameHint(locator: String): String {
    if (!locator.startsWith("content://")) return File(locator).name
    val uri = runCatching { Uri.parse(locator) }.getOrNull() ?: return locator.substringAfterLast('/')
    return (uri.lastPathSegment ?: "").substringAfterLast('/').substringAfterLast('\\')
}

internal fun bookFileDisplayName(context: Context, locator: String): String {
    if (!isContentLocator(locator)) return File(locator).name
    val uri = runCatching { Uri.parse(locator) }.getOrNull() ?: return fileNameHint(locator)
    var queried: String? = null
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) queried = cursor.getString(0)
        }
    }
    queried?.takeIf { it.isNotBlank() }?.let { return it }
    val documentName = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
    return documentName?.takeIf { it.isNotBlank() } ?: fileNameHint(locator).ifBlank { "book" }
}

internal fun bookFileSize(context: Context, locator: String): Long? {
    if (!isContentLocator(locator)) {
        return File(locator).takeIf { it.isFile }?.length()
    }
    val uri = runCatching { Uri.parse(locator) }.getOrNull() ?: return null
    var queried: Long? = null
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) queried = cursor.getLong(0)
        }
    }
    if (queried != null) return queried
    return runCatching { DocumentFile.fromSingleUri(context, uri)?.takeIf { it.exists() }?.length() }.getOrNull()
}

internal fun bookFileExists(context: Context, locator: String): Boolean {
    if (locator.isBlank()) return false
    if (!isContentLocator(locator)) return runCatching { File(locator).isFile }.getOrDefault(false)
    return runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(locator), "r")?.use { true } ?: false
    }.getOrDefault(false)
}

internal fun openBookInputStream(context: Context, locator: String): InputStream? {
    return if (isContentLocator(locator)) {
        runCatching { context.contentResolver.openInputStream(Uri.parse(locator)) }.getOrNull()
    } else {
        runCatching { File(locator).inputStream() }.getOrNull()
    }
}

internal fun openBookFileDescriptor(
    context: Context,
    locator: String,
    mode: String = "r"
): ParcelFileDescriptor? {
    return if (isContentLocator(locator)) {
        runCatching { context.contentResolver.openFileDescriptor(Uri.parse(locator), mode) }.getOrNull()
    } else {
        val flags = if ('w' in mode) {
            ParcelFileDescriptor.MODE_READ_WRITE
        } else {
            ParcelFileDescriptor.MODE_READ_ONLY
        }
        runCatching { ParcelFileDescriptor.open(File(locator), flags) }.getOrNull()
    }
}
