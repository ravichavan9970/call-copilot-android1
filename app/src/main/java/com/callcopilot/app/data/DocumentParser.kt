package com.callcopilot.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.InputStream

data class ParsedDocument(
    val displayName: String,
    val extension: String,
    val text: String
)

object DocumentParser {
    private const val MAX_FILE_BYTES = 15L * 1024L * 1024L // 15 MB
    private const val MAX_STORED_CHARS = 120_000

    fun parseFromUri(context: Context, uri: Uri): ParsedDocument {
        val resolver = context.contentResolver
        val displayName = queryDisplayName(context, uri) ?: "Uploaded document"
        val mimeType = resolver.getType(uri).orEmpty().lowercase()
        val ext = inferExtension(displayName, mimeType)

        resolver.openInputStream(uri)?.use { rawStream ->
            val text = when (ext) {
                "pdf" -> extractPdf(rawStream)
                "docx" -> DocxTextExtractor.extract(rawStream)
                "txt", "md", "csv" -> extractPlainText(rawStream)
                else -> throw IllegalArgumentException(
                    "Unsupported file type (.$ext). Please upload a PDF, DOCX, TXT, or MD file."
                )
            }
            val cleaned = DocxTextExtractor.normalizeExtractedText(text)
            if (cleaned.isBlank()) {
                val hint = if (ext == "pdf") {
                    "No selectable text was found. Scanned image-only PDFs are not supported yet—export as a text PDF or DOCX."
                } else {
                    "The selected document appears to be empty."
                }
                throw IllegalArgumentException(hint)
            }
            val bounded = if (cleaned.length > MAX_STORED_CHARS) {
                cleaned.take(MAX_STORED_CHARS)
            } else {
                cleaned
            }
            return ParsedDocument(displayName = displayName, extension = ext, text = bounded)
        } ?: throw IllegalArgumentException("Could not open the selected file.")
    }

    private fun extractPdf(inputStream: InputStream): String {
        val bytes = readBounded(inputStream)
        PDDocument.load(bytes).use { doc ->
            if (doc.isEncrypted) {
                throw IllegalArgumentException("This PDF is password-protected. Please unlock it first.")
            }
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
            }
            return stripper.getText(doc)
        }
    }

    private fun extractPlainText(inputStream: InputStream): String {
        val bytes = readBounded(inputStream)
        return String(bytes, Charsets.UTF_8)
    }

    private fun readBounded(inputStream: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = inputStream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_FILE_BYTES) {
                throw IllegalArgumentException("File is larger than 15 MB. Please upload a smaller document.")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    internal fun inferExtension(displayName: String, mimeType: String): String {
        val fromName = displayName.substringAfterLast('.', "").lowercase()
        if (fromName in setOf("pdf", "docx", "txt", "md", "csv")) return fromName
        return when {
            mimeType.contains("pdf") -> "pdf"
            mimeType.contains("wordprocessingml") -> "docx"
            mimeType.contains("markdown") -> "md"
            mimeType.contains("csv") -> "csv"
            mimeType.startsWith("text/") -> "txt"
            else -> fromName.ifBlank { "unknown" }
        }
    }
}
