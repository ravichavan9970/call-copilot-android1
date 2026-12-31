package com.callcopilot.app

import com.callcopilot.app.data.DocxTextExtractor
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxTextExtractorTest {

    @Test
    fun extractsParagraphsAndLineBreaksFromDocxZip() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p><w:r><w:t>Ravi Chavan</w:t></w:r></w:p>
                <w:p><w:r><w:t>Skills: Kotlin</w:t><w:br/><w:t>Jetpack Compose</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val bytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            out.toByteArray()
        }

        val extracted = DocxTextExtractor.extract(ByteArrayInputStream(bytes))
        assertEquals("Ravi Chavan\nSkills: Kotlin\nJetpack Compose", extracted)
    }

    @Test(expected = IllegalArgumentException::class)
    fun throwsHelpfulErrorWhenDocumentXmlIsMissing() {
        val bytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("word/styles.xml"))
                zip.write("<styles/>".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            out.toByteArray()
        }
        DocxTextExtractor.extract(ByteArrayInputStream(bytes))
    }
}
