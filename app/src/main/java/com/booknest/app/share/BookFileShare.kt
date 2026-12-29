package com.booknest.app.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import java.io.File
import java.util.Locale

private const val FALLBACK_MIME = "application/octet-stream"
private val MANAGED_FILE_PREFIX = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}_"
)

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

/**
 * Imported files are stored as `<uuid>_<original name>`. The storage prefix is an
 * implementation detail and must not leak into the file name offered by the share sheet.
 */
internal fun sharedFileDisplayName(storedFileName: String): String {
    val name = storedFileName.trim().replace('\\', '/').substringAfterLast('/')
    return name.replaceFirst(MANAGED_FILE_PREFIX, "").ifBlank { name }.ifBlank { "book" }
}

/**
 * Opens the Android share sheet with the book file itself. The managed file stays in
 * place; receivers get a temporary read grant through [FileProvider].
 *
 * @return false when the file is missing, cannot be exposed by FileProvider, or no share
 * target could be opened. In that case the caller should show an error message.
 */
internal fun shareBookFile(context: Context, book: BookEntity): Boolean {
    if (book.filePath.isBlank()) return false
    val file = File(book.filePath)
    if (!file.isFile) return false

    return try {
        val displayName = sharedFileDisplayName(file.name)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            file,
            displayName
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = bookFileMimeType(file.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, book.title)
            // ClipData carries the read grant through the chooser to the receiving app.
            clipData = ClipData.newUri(context.contentResolver, displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, context.getString(R.string.share_file)).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        true
    } catch (_: Exception) {
        false
    }
}
