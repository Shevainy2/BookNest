package com.booknest.formats

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipEncodingTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun minimalFb2(title: String): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
          <description>
            <title-info>
              <book-title>$title</book-title>
              <author><first-name>Иван</first-name><last-name>Петров</last-name></author>
              <lang>ru</lang>
            </title-info>
          </description>
          <body>
            <section>
              <title><p>Глава 1</p></title>
              <p>Текст главы.</p>
            </section>
          </body>
        </FictionBook>
    """.trimIndent()

    private fun legacyZip(name: String): java.io.File {
        val file = temp.newFile(name)
        ZipOutputStream(file.outputStream(), Charset.forName("IBM866")).use { zip ->
            zip.putNextEntry(ZipEntry("Книга (проверка) 1.fb2"))
            zip.write(minimalFb2("Книга в CP866").toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return file
    }

    @Test
    fun `fb2 zip with cp866 entry name is parsed through legacy charset fallback`() {
        val file = legacyZip("legacy.fb2.zip")
        val parsed = BookFormats.parse(file, BookFormat.FB2_ZIP)
        assertEquals("Книга в CP866", parsed.metadata.title)
        assertEquals(1, parsed.chapters.size)
    }

    @Test
    fun `content detection recognizes fb2 zip with non-utf8 entry name`() {
        val file = legacyZip("legacy-renamed.bin")
        assertEquals(BookFormat.FB2_ZIP, BookFormats.detect(file.name, file))
    }
}
