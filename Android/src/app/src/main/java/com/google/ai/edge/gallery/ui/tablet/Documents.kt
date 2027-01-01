package com.google.ai.edge.gallery.ui.tablet

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import com.google.ai.edge.gallery.ui.llmchat.memoryUnlocked
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*

internal data class DocumentRequest(
    val name: String, val word: Boolean, val body: String = "",
    val previous: Boolean = false, val prompt: String? = null, val count: Int = 0
) {
    val filename get() = name.replace(Regex("[^\\p{L}\\p{N} _-]"), " ").trim().take(55)
        .ifBlank { "Document" } + if (word) ".docx" else ".txt"
}

internal fun documentRequest(input: String): DocumentRequest? {
    val text = input.trim().removeSuffix(".").replaceFirst(Regex("(?i)^please +"), "")
    Regex("""(?i)(?:open (?:microsoft )?word[, ]+(?:and |then )?)?(?:write|draft|create|generate) (?:me )?(?:an? )?(?:(\d+|five hundred)[ -]+words? )?(essay|report|article|story) (?:on|about) (.+)""")
        .matchEntire(text)?.let {
            val (length, kind, topic) = it.destructured
            val count = if (length.isEmpty()) 500 else length.toIntOrNull() ?: if (length.equals("five hundred", true)) 500 else -1
            return DocumentRequest(topic, true, prompt =
                "Write a complete $kind of approximately $count words about $topic. Return only the finished prose in paragraphs, without Markdown, preamble or invented references.", count=count)
        }
    Regex("""(?i)(?:create|make) (?:a )?(?:new )?(word document|document|text file|file|note) (?:called|named) (.+?)(?: (?:saying|containing|that says|and write) (.+))?""")
        .matchEntire(text)?.let {
            val (kind, name, body) = it.destructured
            return DocumentRequest(name, kind.endsWith("document", true), body)
        }
    Regex("""(?i)save (?:that|this|your last (?:answer|response)|your answer) (?:as|in|to) (?:a )?(?:new )?(word document|document|text file|file|note)(?: (?:called|named) (.+))?""")
        .matchEntire(text)?.let {
            return DocumentRequest(it.groupValues[2], it.groupValues[1].endsWith("document", true), previous=true)
        }
    return null
}

internal fun docx(body: String): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { zip ->
        fun entry(path: String, xml: String) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(xml.toByteArray())
            zip.closeEntry()
        }
        entry("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
        entry("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
        val paragraphs = body.lines().joinToString("") { line ->
            val escaped = line.filter { it >= ' ' || it == '\t' }.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
            """<w:p><w:r><w:t xml:space="preserve">$escaped</w:t></w:r></w:p>"""
        }
        entry("word/document.xml", """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paragraphs<w:sectPr/></w:body></w:document>""")
    }
    return bytes.toByteArray()
}

internal suspend fun Context.createDocument(
    request: DocumentRequest, lastAnswer: String?, generate: suspend (String) -> String
): String {
    if (!memoryUnlocked()) return "Unlock the tablet first."
    if (request.prompt != null && request.count !in 1..800) return "Please choose between one and eight hundred words."
    val body = when {
        request.previous -> lastAnswer?.takeIf { it.isNotBlank() } ?: return "There's no chat answer to save."
        request.prompt != null -> generate(request.prompt).trim().ifEmpty { return "I couldn't draft that. Nothing was saved." }
        else -> request.body
    }
    if (!memoryUnlocked()) return "The tablet locked. Nothing was saved."
    val mime = if (request.word) "application/vnd.openxmlformats-officedocument.wordprocessingml.document" else "text/plain"
    val uri = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, request.filename)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/JARVIS")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val file = checkNotNull(contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            checkNotNull(contentResolver.openOutputStream(file)).use {
                it.write(if (request.word) docx(body) else body.toByteArray())
            }
            ensureActive()
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(contentResolver.update(file, values, null, null) == 1)
            file
        } catch (failure: Exception) {
            contentResolver.delete(file, null, null)
            throw failure
        }
    }
    val length = if (request.prompt == null) "" else " Draft length, ${Regex("\\S+").findAll(body).count()} words."
    val saved = "Saved in Downloads, JARVIS.$length"
    if (!request.word || !memoryUnlocked()) return saved
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    for (app in listOf("com.microsoft.office.word", "com.microsoft.office.officehubrow", null)) {
        try {
            startActivity(intent.setPackage(app))
            return saved
        } catch (_: android.content.ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            break
        }
    }
    return "$saved Open it from My Files."
}
