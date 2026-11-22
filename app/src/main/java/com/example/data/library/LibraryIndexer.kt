package com.example.data.library

import com.example.model.DocumentChunk
import com.example.model.LibraryDocument
import com.example.model.RetrievedExcerpt
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

object LibraryIndexer {

    private val arabicDiacriticsRegex = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val splitNonWordRegex = Regex("[^\\p{L}\\p{Nd}_]+")

    fun normalizeToken(raw: String): String {
        val stripped = arabicDiacriticsRegex.replace(raw.lowercase(Locale.ROOT), "")
        return stripped
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .trim()
    }

    fun tokenize(text: String): Set<String> {
        return splitNonWordRegex
            .split(text)
            .asSequence()
            .map { normalizeToken(it) }
            .filter { it.length >= 2 }
            .toSet()
    }

    fun chunkDocument(doc: LibraryDocument, maxChunkChars: Int = 420, overlapChars: Int = 60): List<DocumentChunk> {
        val content = doc.fullContent.trim()
        if (content.isEmpty()) return emptyList()

        val rawBlocks = when (doc.extension.lowercase(Locale.ROOT)) {
            "json" -> chunkJsonContent(content, maxChunkChars)
            "csv" -> chunkCsvContent(content, maxChunkChars)
            else -> chunkPlainTextOrMarkdown(content, maxChunkChars, overlapChars)
        }

        return rawBlocks.mapIndexed { idx, block ->
            DocumentChunk(
                docId = doc.id,
                docName = doc.fileName,
                chunkIndex = idx,
                text = block,
                normalizedTokens = tokenize(block + " " + doc.fileName)
            )
        }
    }

    fun retrieveTopExcerpts(
        query: String,
        chunks: List<DocumentChunk>,
        enabledDocIds: Set<String>,
        maxExcerpts: Int = 3,
        maxTotalChars: Int = 1350
    ): List<RetrievedExcerpt> {
        val queryTokens = tokenize(query)
        if (queryTokens.isEmpty()) return emptyList()

        val normalizedQuery = normalizeToken(query)
        val scored = chunks
            .asSequence()
            .filter { it.docId in enabledDocIds }
            .mapNotNull { chunk ->
                val overlap = queryTokens.count { it in chunk.normalizedTokens }
                if (overlap == 0 && !normalizeToken(chunk.text).contains(normalizedQuery)) {
                    return@mapNotNull null
                }
                val exactPhraseBonus = if (normalizedQuery.length >= 4 && normalizeToken(chunk.text).contains(normalizedQuery)) 2.5 else 0.0
                val fileNameBonus = if (queryTokens.any { normalizeToken(chunk.docName).contains(it) }) 1.0 else 0.0
                val score = (overlap.toDouble() / queryTokens.size.coerceAtLeast(1)) * 3.0 + exactPhraseBonus + fileNameBonus
                RetrievedExcerpt(
                    docName = chunk.docName,
                    chunkIndex = chunk.chunkIndex,
                    text = chunk.text,
                    score = score
                )
            }
            .sortedByDescending { it.score }
            .toList()

        val result = mutableListOf<RetrievedExcerpt>()
        var charBudget = 0
        for (item in scored) {
            if (result.size >= maxExcerpts) break
            if (charBudget + item.text.length > maxTotalChars && result.isNotEmpty()) break
            result.add(item)
            charBudget += item.text.length
        }
        return result
    }

    private fun chunkPlainTextOrMarkdown(content: String, maxChars: Int, overlap: Int): List<String> {
        val paragraphs = content.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        val current = StringBuilder()

        for (para in paragraphs) {
            if (para.length > maxChars) {
                if (current.isNotEmpty()) {
                    result.add(current.toString().trim())
                    current.clear()
                }
                var start = 0
                while (start < para.length) {
                    val end = (start + maxChars).coerceAtMost(para.length)
                    result.add(para.substring(start, end).trim())
                    if (end == para.length) break
                    start = (end - overlap).coerceAtLeast(start + 1)
                }
            } else if (current.length + para.length + 2 > maxChars) {
                result.add(current.toString().trim())
                current.clear()
                current.append(para)
            } else {
                if (current.isNotEmpty()) current.append("\n\n")
                current.append(para)
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString().trim())
        }
        return result
    }

    private fun chunkCsvContent(content: String, maxChars: Int): List<String> {
        val lines = content.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val header = lines.first()
        val rows = lines.drop(1)
        if (rows.isEmpty()) return listOf(header)

        val chunks = mutableListOf<String>()
        val builder = StringBuilder(header)
        for (row in rows) {
            if (builder.length + row.length + 1 > maxChars && builder.length > header.length) {
                chunks.add(builder.toString())
                builder.clear()
                builder.append(header)
            }
            builder.append("\n").append(row)
        }
        if (builder.isNotEmpty()) chunks.add(builder.toString())
        return chunks
    }

    private fun chunkJsonContent(content: String, maxChars: Int): List<String> {
        return try {
            val trimmed = content.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                val chunks = mutableListOf<String>()
                val builder = StringBuilder()
                for (i in 0 until arr.length()) {
                    val entry = arr.get(i).toString()
                    if (builder.length + entry.length + 1 > maxChars && builder.isNotEmpty()) {
                        chunks.add(builder.toString())
                        builder.clear()
                    }
                    if (builder.isNotEmpty()) builder.append("\n")
                    builder.append(entry)
                }
                if (builder.isNotEmpty()) chunks.add(builder.toString())
                chunks
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val chunks = mutableListOf<String>()
                val builder = StringBuilder()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val pair = "\"$key\": ${obj.get(key)}"
                    if (builder.length + pair.length + 1 > maxChars && builder.isNotEmpty()) {
                        chunks.add(builder.toString())
                        builder.clear()
                    }
                    if (builder.isNotEmpty()) builder.append("\n")
                    builder.append(pair)
                }
                if (builder.isNotEmpty()) chunks.add(builder.toString())
                chunks
            } else {
                chunkPlainTextOrMarkdown(content, maxChars, 40)
            }
        } catch (_: Exception) {
            chunkPlainTextOrMarkdown(content, maxChars, 40)
        }
    }
}
