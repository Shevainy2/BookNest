package com.booknest.app.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.storage.bookFileDisplayName
import com.booknest.app.data.storage.bookFileExists
import com.booknest.app.data.storage.bookFileMimeType
import com.booknest.app.data.storage.isContentLocator
import com.booknest.app.data.storage.sharedFileDisplayName

/**
 * Opens the Android share sheet with the book file itself. The managed file stays in place.
 * Private files are exposed through [FileProvider]; files in the selected SAF folder use their
 * document URI directly. Either way the receiver only gets a temporary read grant.
 *
 * @return false when the file is missing, cannot be exposed by FileProvider, or no share
 * target could be opened. In that case the caller should show an error message.
 */
internal fun shareBookFile(context: Context, book: BookEntity): Boolean {
    if (book.filePath.isBlank()) return false
    if (!bookFileExists(context, book.filePath)) return false

    return try {
        val actualName = book.fileName?.takeIf { it.isNotBlank() }
            ?: bookFileDisplayName(context, book.filePath)
        val displayName = sharedFileDisplayName(actualName)
        val uri = if (isContentLocator(book.filePath)) {
            Uri.parse(book.filePath)
        } else {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.files",
                java.io.File(book.filePath),
                displayName
            )
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = bookFileMimeType(actualName)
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
