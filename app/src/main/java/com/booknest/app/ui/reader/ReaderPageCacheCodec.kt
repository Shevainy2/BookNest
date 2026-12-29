package com.booknest.app.ui.reader

import androidx.compose.ui.unit.dp
import com.booknest.formats.BlockType
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Versioned binary encoding for paginated chapters. It is deliberately independent of the
 * Compose measurement objects: a cached chapter only contains already laid-out page items.
 * Any malformed/truncated file is treated as a cache miss by [read].
 */
internal object ReaderPageCacheCodec {
    private const val MAGIC = 0x424E5043 // "BNPC"
    private const val VERSION = 1
    private const val MAX_PAGES = 5_000
    private const val MAX_ITEMS_PER_PAGE = 20_000
    private const val MAX_STRING_BYTES = 2_000_000

    fun write(out: OutputStream, pages: List<ReaderPage>) {
        val data = DataOutputStream(out)
        data.writeInt(MAGIC)
        data.writeInt(VERSION)
        data.writeInt(pages.size)
        for (page in pages) {
            data.writeInt(page.chapterIndex)
            writeString(data, page.chapterTitle)
            data.writeInt(page.items.size)
            for (item in page.items) {
                when (item) {
                    is PageItem.TextItem -> {
                        data.writeByte(0)
                        data.writeInt(item.blockIndex)
                        data.writeFloat(item.gapAfter.value)
                        data.writeInt(item.start)
                        data.writeInt(item.end)
                        writeString(data, item.text)
                        writeString(data, item.type.name)
                        data.writeBoolean(item.firstInBlock)
                        data.writeBoolean(item.blockEnded)
                    }
                    is PageItem.ImageItem -> {
                        data.writeByte(1)
                        data.writeInt(item.blockIndex)
                        data.writeFloat(item.gapAfter.value)
                        writeString(data, item.mediaKey)
                        data.writeInt(item.widthPx)
                        data.writeInt(item.heightPx)
                    }
                    is PageItem.SeparatorItem -> {
                        data.writeByte(2)
                        data.writeInt(item.blockIndex)
                        data.writeFloat(item.gapAfter.value)
                    }
                }
            }
        }
        data.flush()
    }

    fun read(input: InputStream): List<ReaderPage>? {
        return try {
            val data = DataInputStream(input)
            if (data.readInt() != MAGIC || data.readInt() != VERSION) return null
            val pageCount = data.readInt()
            if (pageCount < 0 || pageCount > MAX_PAGES) return null
            val pages = ArrayList<ReaderPage>(pageCount)
            repeat(pageCount) {
                val chapterIndex = data.readInt()
                val chapterTitle = readString(data) ?: return null
                val itemCount = data.readInt()
                if (itemCount < 0 || itemCount > MAX_ITEMS_PER_PAGE) return null
                val items = ArrayList<PageItem>(itemCount)
                repeat(itemCount) {
                    val kind = data.readUnsignedByte()
                    val blockIndex = data.readInt()
                    val gapAfter = data.readFloat().dp
                    val item = when (kind) {
                        0 -> {
                            val start = data.readInt()
                            val end = data.readInt()
                            val text = readString(data) ?: return null
                            val typeName = readString(data) ?: return null
                            val type = BlockType.valueOf(typeName)
                            val firstInBlock = data.readBoolean()
                            val blockEnded = data.readBoolean()
                            PageItem.TextItem(
                                blockIndex, start, end, text, type, firstInBlock, gapAfter, blockEnded
                            )
                        }
                        1 -> {
                            val mediaKey = readString(data) ?: return null
                            val widthPx = data.readInt()
                            val heightPx = data.readInt()
                            PageItem.ImageItem(blockIndex, mediaKey, widthPx, heightPx, gapAfter)
                        }
                        2 -> PageItem.SeparatorItem(blockIndex, gapAfter)
                        else -> return null
                    }
                    items += item
                }
                pages += ReaderPage(chapterIndex, chapterTitle, items)
            }
            pages
        } catch (_: Exception) {
            null
        }
    }

    private fun writeString(data: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        data.writeInt(bytes.size)
        data.write(bytes)
    }

    private fun readString(data: DataInputStream): String? {
        val size = data.readInt()
        if (size < 0 || size > MAX_STRING_BYTES) return null
        val bytes = ByteArray(size)
        data.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}
