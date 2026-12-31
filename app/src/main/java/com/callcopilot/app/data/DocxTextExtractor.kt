package com.callcopilot.app.data

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

object DocxTextExtractor {
    private const val DOCUMENT_XML_PATH = "word/document.xml"
    private const val MAX_XML_BYTES = 5 * 1024 * 1024 // 5 MB safety limit

    fun extract(inputStream: InputStream): String {
        val xmlBytes = readDocumentXml(inputStream)
            ?: throw IllegalArgumentException("This DOCX file does not contain readable document text.")
        return parseWordXml(xmlBytes)
    }

    private fun readDocumentXml(inputStream: InputStream): ByteArray? {
        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.equals(DOCUMENT_XML_PATH, ignoreCase = true)) {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = zip.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_XML_BYTES) {
                            throw IllegalArgumentException("DOCX content is too large to parse on device.")
                        }
                        out.write(buffer, 0, read)
                    }
                    return out.toByteArray()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return null
    }

    internal fun parseWordXml(xmlBytes: ByteArray): String {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isValidating = false
        safeSetFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true)
        safeSetFeature(factory, "http://xml.org/sax/features/external-general-entities", false)
        safeSetFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false)

        val result = StringBuilder()
        val handler = object : DefaultHandler() {
            private var inTextNode = false

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?
            ) {
                when (qName?.substringAfter(':')) {
                    "t" -> inTextNode = true
                    "tab" -> result.append('\t')
                    "br", "cr" -> result.append('\n')
                    "tr" -> if (result.isNotEmpty() && !result.endsWith("\n")) result.append('\n')
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inTextNode) {
                    result.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (qName?.substringAfter(':')) {
                    "t" -> inTextNode = false
                    "p" -> if (result.isNotEmpty() && !result.endsWith("\n")) result.append('\n')
                    "tc" -> result.append("  ")
                }
            }
        }

        factory.newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
        return normalizeExtractedText(result.toString())
    }

    private fun safeSetFeature(factory: SAXParserFactory, name: String, value: Boolean) {
        try {
            factory.setFeature(name, value)
        } catch (_: Exception) {
            // Android's Expat SAX parser does not support every Xerces feature flag.
        }
    }

    internal fun normalizeExtractedText(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
