package com.booknest.formats

import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Small fixture builders shared by the parser tests. All fixtures are generated in temp dirs. */
internal object TestFixtures {
    /** A valid 1x1 PNG. The parsers deliberately do not decode image pixels. */
    val PNG: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/p9sAAAAASUVORK5CYII="
    )

    /** Distinct bytes used where the parser only needs to store/pass through an image. */
    val COVER_JPEG: ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0x4A, 0x46,
        0x49, 0x46, 0x00, 0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0xFF.toByte(), 0xD9.toByte()
    )

    fun text(value: String): ByteArray = value.toByteArray(Charsets.UTF_8)

    fun newFile(folder: TemporaryFolder, relativePath: String): File {
        val file = File(folder.root, relativePath)
        file.parentFile?.mkdirs()
        return file
    }

    fun writeBytes(folder: TemporaryFolder, relativePath: String, bytes: ByteArray): File {
        val file = newFile(folder, relativePath)
        file.writeBytes(bytes)
        return file
    }

    fun writeText(folder: TemporaryFolder, relativePath: String, text: String): File =
        writeBytes(folder, relativePath, text(text))

    fun writeZip(
        file: File,
        entries: List<Pair<String, ByteArray>>,
        storedNames: Set<String> = emptySet()
    ): File {
        file.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            for ((name, bytes) in entries) {
                val entry = ZipEntry(name)
                if (name in storedNames) {
                    entry.method = ZipEntry.STORED
                    entry.size = bytes.size.toLong()
                    entry.compressedSize = bytes.size.toLong()
                    entry.crc = CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    fun zipBytes(
        folder: TemporaryFolder,
        relativePath: String,
        entries: List<Pair<String, ByteArray>>,
        storedNames: Set<String> = emptySet()
    ): File = writeZip(newFile(folder, relativePath), entries, storedNames)

    fun containerXml(opfPath: String): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
            "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">" +
            "<rootfiles><rootfile full-path=\"$opfPath\" media-type=\"application/oebps-package+xml\"/>" +
            "</rootfiles></container>"

    /** Builds an EPUB ZIP with a correct mimetype entry, container.xml and the supplied OPF. */
    fun writeEpub(
        folder: TemporaryFolder,
        relativePath: String,
        opf: String,
        entries: List<Pair<String, ByteArray>>,
        opfPath: String = "OEBPS/content.opf",
        includeContainer: Boolean = true,
        mimetype: String? = "application/epub+zip"
    ): File {
        val all = ArrayList<Pair<String, ByteArray>>()
        if (mimetype != null) all.add("mimetype" to text(mimetype))
        if (includeContainer) all.add("META-INF/container.xml" to text(containerXml(opfPath)))
        all.add(opfPath to text(opf))
        all.addAll(entries)
        return writeZip(newFile(folder, relativePath), all, storedNames = setOf("mimetype"))
    }
}
