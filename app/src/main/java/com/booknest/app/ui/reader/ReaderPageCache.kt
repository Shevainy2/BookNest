package com.booknest.app.ui.reader

import android.content.Context
import androidx.compose.ui.text.intl.LocaleList
import com.booknest.app.data.local.ChapterEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/** Everything that can change the pagination of one chapter is part of this key. */
internal fun readerPageCacheKey(
    layoutSignature: String,
    chapter: ChapterEntity,
    imageDims: Map<String, ImageDimensions>,
    hyphenationLocale: LocaleList?
): String = "$layoutSignature|${chapter.chapterIndex}|" +
    "${chapter.blocksJson.length}:${chapter.blocksJson.hashCode()}|" +
    "${imageDims.hashCode()}|${hyphenationLocale?.joinToString(",") { it.toLanguageTag() }.orEmpty()}"

/**
 * Bounded LRU cache of paginated chapters. The page layout depends on typography, viewport,
 * chapter content, image sizes and hyphenation, so callers include all of those in the key.
 * Cached lists are immutable snapshots: the reader copies them into its own mutable pager list.
 *
 * Ready chapters are also written to `filesDir/reader_pages` so a book reopened after the
 * process was killed does not have to be paginated again. Disk reads and writes run off the
 * main thread; [get] is the cheap in-memory lookup used during composition.
 */
object ReaderPageCache {
    internal const val MAX_ENTRIES = 6
    internal const val MAX_TOTAL_PAGES = 2_500
    private const val MAX_DISK_FILES = 12
    private const val MAX_DISK_BYTES = 12L * 1024 * 1024
    private const val CACHE_EXTENSION = ".bnpages"

    private val entries = object : LinkedHashMap<String, List<ReaderPage>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ReaderPage>>?): Boolean = false
    }
    private var totalPages = 0
    @Volatile
    private var cacheDir: File? = null
    private val diskLock = Any()

    @Synchronized
    fun init(context: Context) {
        cacheDir = File(context.applicationContext.filesDir, "reader_pages").apply { mkdirs() }
    }

    /** Directory hook used by tests and by any future custom cache location. */
    @Synchronized
    internal fun initDirectory(directory: File?) {
        cacheDir = directory?.apply { mkdirs() }
    }

    /** Synchronous in-memory lookup. Does not touch the disk. */
    @Synchronized
    fun get(key: String): List<ReaderPage>? = entries[key]

    /** Memory lookup first, then a background read from the persistent cache. */
    suspend fun load(key: String): List<ReaderPage>? {
        get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            get(key) ?: readFromDisk(key)?.also { putMemory(key, it) }
        }
    }

    /**
     * Stores pages in memory and, when [init] was called, persists them to disk. Callers on
     * the UI path wrap this in [Dispatchers.IO] because encoding a large chapter is measurable.
     */
    fun put(key: String, pages: List<ReaderPage>) {
        if (pages.isEmpty() || pages.size > MAX_TOTAL_PAGES) return
        putMemory(key, pages)
        cacheDir?.let { persistToDisk(it, key, pages) }
    }

    @Synchronized
    private fun putMemory(key: String, pages: List<ReaderPage>) {
        entries.remove(key)?.let { totalPages -= it.size }
        entries[key] = pages.toList()
        totalPages += pages.size
        val iterator = entries.entries.iterator()
        while (iterator.hasNext() && (entries.size > MAX_ENTRIES || totalPages > MAX_TOTAL_PAGES)) {
            val eldest = iterator.next()
            totalPages -= eldest.value.size
            iterator.remove()
        }
    }

    private fun persistToDisk(directory: File, key: String, pages: List<ReaderPage>) {
        val target = File(directory, fileName(key))
        val temp = File(directory, target.name + ".tmp")
        synchronized(diskLock) {
            runCatching {
                if (!directory.isDirectory) directory.mkdirs()
                FileOutputStream(temp).use { ReaderPageCacheCodec.write(it, pages) }
                if (target.exists() && !target.delete()) {
                    temp.delete()
                    return
                }
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return
                }
                pruneDisk(directory)
            }.onFailure { temp.delete() }
        }
    }

    private fun readFromDisk(key: String): List<ReaderPage>? {
        val directory = cacheDir ?: return null
        val file = File(directory, fileName(key))
        if (!file.isFile) return null
        synchronized(diskLock) {
            if (!file.isFile) return null
            val pages = runCatching {
                FileInputStream(file).use { ReaderPageCacheCodec.read(it) }
            }.getOrNull()
            if (pages == null || pages.isEmpty() || pages.size > MAX_TOTAL_PAGES) {
                file.delete()
                return null
            }
            file.setLastModified(System.currentTimeMillis())
            return pages
        }
    }

    private fun pruneDisk(directory: File) {
        val files = directory.listFiles { file ->
            file.isFile && file.name.endsWith(CACHE_EXTENSION)
        }?.sortedByDescending { it.lastModified() } ?: return
        var keptBytes = 0L
        files.forEachIndexed { index, file ->
            val keep = index < MAX_DISK_FILES && keptBytes + file.length() <= MAX_DISK_BYTES
            if (keep) keptBytes += file.length() else file.delete()
        }
    }

    private fun fileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
        return hex + CACHE_EXTENSION
    }

    @Synchronized
    internal fun clearMemory() {
        entries.clear()
        totalPages = 0
    }

    @Synchronized
    fun clear() {
        entries.clear()
        totalPages = 0
        val directory = cacheDir ?: return
        synchronized(diskLock) {
            directory.listFiles()?.filter { file ->
                file.isFile && (file.name.endsWith(CACHE_EXTENSION) || file.name.endsWith(".tmp"))
            }?.forEach { it.delete() }
        }
    }
}
