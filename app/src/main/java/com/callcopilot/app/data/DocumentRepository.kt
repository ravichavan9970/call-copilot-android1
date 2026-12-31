package com.callcopilot.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class DocumentRepository(private val context: Context) {
    private val docsDir: File = File(context.filesDir, "documents").apply { mkdirs() }
    private val indexFile: File = File(docsDir, "index.json")

    suspend fun listDocuments(): List<DocumentItem> = withContext(Dispatchers.IO) {
        readIndex().sortedByDescending { it.addedAtMillis }
    }

    suspend fun addDocumentFromUri(uri: Uri): DocumentItem = withContext(Dispatchers.IO) {
        val parsed = DocumentParser.parseFromUri(context, uri)
        val id = UUID.randomUUID().toString()
        val contentFile = File(docsDir, "$id.txt")
        contentFile.writeText(parsed.text, Charsets.UTF_8)

        val item = DocumentItem(
            id = id,
            name = parsed.displayName,
            extension = parsed.extension,
            charCount = parsed.text.length,
            wordCount = countWords(parsed.text),
            isActive = true,
            addedAtMillis = System.currentTimeMillis(),
            preview = parsed.text.take(400)
        )
        val updated = readIndex().toMutableList().apply { add(0, item) }
        writeIndex(updated)
        item
    }

    suspend fun toggleActive(docId: String, active: Boolean): List<DocumentItem> = withContext(Dispatchers.IO) {
        val updated = readIndex().map { doc ->
            if (doc.id == docId) doc.copy(isActive = active) else doc
        }
        writeIndex(updated)
        updated.sortedByDescending { it.addedAtMillis }
    }

    suspend fun deleteDocument(docId: String): List<DocumentItem> = withContext(Dispatchers.IO) {
        File(docsDir, "$docId.txt").delete()
        val updated = readIndex().filterNot { it.id == docId }
        writeIndex(updated)
        updated.sortedByDescending { it.addedAtMillis }
    }

    suspend fun readDocumentText(docId: String): String = withContext(Dispatchers.IO) {
        val file = File(docsDir, "$docId.txt")
        if (file.exists()) file.readText(Charsets.UTF_8) else ""
    }

    suspend fun getActiveDocumentsContent(): List<ActiveDocContent> = withContext(Dispatchers.IO) {
        readIndex()
            .filter { it.isActive }
            .mapNotNull { doc ->
                val file = File(docsDir, "${doc.id}.txt")
                if (!file.exists()) return@mapNotNull null
                val text = file.readText(Charsets.UTF_8)
                if (text.isBlank()) null else ActiveDocContent(name = doc.name, content = text)
            }
    }

    private fun readIndex(): List<DocumentItem> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val array = JSONArray(indexFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        DocumentItem(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            extension = obj.optString("extension", "txt"),
                            charCount = obj.optInt("charCount", 0),
                            wordCount = obj.optInt("wordCount", 0),
                            isActive = obj.optBoolean("isActive", true),
                            addedAtMillis = obj.optLong("addedAtMillis", 0L),
                            preview = obj.optString("preview", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeIndex(items: List<DocumentItem>) {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("extension", item.extension)
                    put("charCount", item.charCount)
                    put("wordCount", item.wordCount)
                    put("isActive", item.isActive)
                    put("addedAtMillis", item.addedAtMillis)
                    put("preview", item.preview)
                }
            )
        }
        indexFile.writeText(array.toString(), Charsets.UTF_8)
    }

    private fun countWords(text: String): Int {
        return text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }
}
