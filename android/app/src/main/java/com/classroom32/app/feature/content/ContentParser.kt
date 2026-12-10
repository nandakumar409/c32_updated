package com.classroom32.app.feature.content

import com.classroom32.app.core.common.Ids
import com.classroom32.app.domain.planner.Graph
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

data class SyllabusRow(
    val examCode: String,
    val examName: String,
    val subject: String,
    val subjectImportance: Int,
    val topic: String,
    val estimatedMinutes: Int,
    val difficulty: Int,
    val prerequisites: List<String>
)

data class QuestionRow(
    val id: String,
    val examCode: String,
    val subject: String,
    val topic: String,
    val prompt: String,
    val options: List<Pair<String, String>>,
    val answer: String,
    val explanation: String,
    val source: String,
    val license: String,
    val verified: Boolean,
    val version: Int,
    /** SAMPLE, USER, AI or BUNDLED. */
    val origin: String
)

data class ParseResult<T>(val rows: List<T>, val errors: List<String>, val warnings: List<String>)

enum class ContentKind { SYLLABUS, QUESTIONS }

/** Outcome of checking a picked or bundled document before anything is saved. */
sealed interface DocCheck {
    data class Ok(val text: String, val json: Boolean) : DocCheck
    data class Rejected(val reason: String) : DocCheck
}

object ContentParser {
    const val MAX_BYTES = 512 * 1024
    const val MAX_ROWS = 5000
    const val MAX_PROMPT = 2000
    const val MAX_FIELD = 600

    private val unsafeScheme = Regex("(?i)\\b(javascript|vbscript|file|content|intent):\\S")
    private val controlChars = Regex("[\\p{Cntrl}&&[^\\n\\t]]")

    // ---- document level checks (size, signature, UTF-8) ---------------------------------------

    fun checkDocument(bytes: ByteArray): DocCheck {
        if (bytes.isEmpty()) return DocCheck.Rejected("The file is empty.")
        if (bytes.size > MAX_BYTES) return DocCheck.Rejected("The file is larger than ${MAX_BYTES / 1024} KB.")
        if (startsWith(bytes, 0x50, 0x4B, 0x03, 0x04) || startsWith(bytes, 0x50, 0x4B, 0x05, 0x06)) {
            return DocCheck.Rejected("Archives and Office files are not supported. Use plain CSV or JSON.")
        }
        if (startsWith(bytes, 0x25, 0x50, 0x44, 0x46)) return DocCheck.Rejected("PDF files are not supported. Use plain CSV or JSON.")
        if (startsWith(bytes, 0x1F, 0x8B) || startsWith(bytes, 0x7F, 0x45, 0x4C, 0x46) || startsWith(bytes, 0x4D, 0x5A)) {
            return DocCheck.Rejected("This file type is not supported. Use plain CSV or JSON.")
        }
        if (bytes.any { it.toInt() == 0 }) return DocCheck.Rejected("The file contains binary data.")
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            return DocCheck.Rejected("The file is not valid UTF-8 text.")
        }
        val clean = text.removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) return DocCheck.Rejected("The file is empty.")
        return DocCheck.Ok(clean, clean.startsWith("{") || clean.startsWith("["))
    }

    private fun startsWith(b: ByteArray, vararg sig: Int): Boolean =
        b.size >= sig.size && sig.indices.all { (b[it].toInt() and 0xFF) == sig[it] }

    // ---- CSV and JSON into maps ----------------------------------------------------------------

    /** Splits CSV text into rows. Returns null for the flag when a quote was never closed. */
    fun parseCsv(text: String): Pair<List<List<String>>, Boolean> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    sb.append(ch)
                }
            } else if (ch == '"') {
                inQuotes = true
            } else if (ch == ',') {
                row.add(sb.toString())
                sb.setLength(0)
            } else if (ch == '\n') {
                row.add(sb.toString())
                sb.setLength(0)
                rows.add(row)
                row = ArrayList()
            } else if (ch != '\r') {
                sb.append(ch)
            }
            i++
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) {
            row.add(sb.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotBlank() } } to inQuotes
    }

    fun csvToMaps(text: String): Pair<List<Map<String, String>>, List<String>> {
        val errors = ArrayList<String>()
        val (rows, unterminated) = parseCsv(text)
        if (unterminated) errors.add("A quoted value was never closed.")
        if (rows.isEmpty()) return emptyList<Map<String, String>>() to (errors + "No rows found.")
        val header = rows[0].map { it.trim().lowercase() }
        val maps = ArrayList<Map<String, String>>()
        for (n in 1 until rows.size) {
            val r = rows[n]
            if (r.size != header.size) {
                errors.add("Row ${n + 1}: expected ${header.size} columns but found ${r.size}.")
                continue
            }
            maps.add(header.indices.associate { header[it] to clean(r[it]) })
        }
        return maps to errors
    }

    fun jsonToMaps(text: String): Pair<List<Map<String, String>>, List<String>> {
        return try {
            val arr: JSONArray = if (text.trimStart().startsWith("[")) {
                JSONArray(text)
            } else {
                val obj = JSONObject(text)
                obj.optJSONArray("rows") ?: obj.optJSONArray("questions") ?: obj.optJSONArray("topics")
                    ?: return emptyList<Map<String, String>>() to listOf("JSON must be an array, or an object with a \"rows\" array.")
            }
            val maps = ArrayList<Map<String, String>>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i)
                if (o == null) {
                    return emptyList<Map<String, String>>() to listOf("Item ${i + 1} is not an object.")
                }
                val m = LinkedHashMap<String, String>()
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = o.opt(k)
                    if (k == "options" && v is JSONArray) {
                        for (j in 0 until minOf(v.length(), 5)) m["option_" + ('a' + j)] = clean(v.optString(j, ""))
                    } else if (v == null || v === JSONObject.NULL) {
                        m[k.trim().lowercase()] = ""
                    } else if (v is JSONArray && k.trim().lowercase() == "prerequisites") {
                        m["prerequisites"] = (0 until v.length()).joinToString(";") { v.optString(it, "") }
                    } else {
                        m[k.trim().lowercase()] = clean(v.toString())
                    }
                }
                maps.add(m)
            }
            maps to emptyList()
        } catch (e: JSONException) {
            emptyList<Map<String, String>>() to listOf("The JSON is not valid.")
        }
    }

    private fun clean(s: String): String = controlChars.replace(s, "").trim()

    fun detectKind(headers: Set<String>): ContentKind? = when {
        "prompt" in headers && "option_a" in headers -> ContentKind.QUESTIONS
        "topic" in headers && "exam_code" in headers && "prompt" !in headers -> ContentKind.SYLLABUS
        else -> null
    }

    // ---- syllabus -------------------------------------------------------------------------------

    fun toSyllabus(maps: List<Map<String, String>>): ParseResult<SyllabusRow> {
        val errors = ArrayList<String>()
        val warnings = ArrayList<String>()
        if (maps.size > MAX_ROWS) return ParseResult(emptyList(), listOf("More than $MAX_ROWS rows."), warnings)
        val rows = ArrayList<SyllabusRow>()
        maps.forEachIndexed { i, m ->
            val line = i + 2
            val code = m["exam_code"].orEmpty().uppercase()
            val subject = m["subject"].orEmpty()
            val topic = m["topic"].orEmpty()
            if (code.isBlank() || subject.isBlank() || topic.isBlank()) {
                errors.add("Row $line: exam_code, subject and topic are required.")
                return@forEachIndexed
            }
            if (!code.matches(Regex("[A-Z0-9_]{2,20}"))) {
                errors.add("Row $line: exam_code must be 2-20 letters, digits or underscores.")
                return@forEachIndexed
            }
            if (subject.length > MAX_FIELD || topic.length > MAX_FIELD) {
                errors.add("Row $line: a value is too long.")
                return@forEachIndexed
            }
            if (hasUnsafe(subject) || hasUnsafe(topic) || hasUnsafe(m["exam_name"].orEmpty())) {
                errors.add("Row $line: contains an unsupported link scheme.")
                return@forEachIndexed
            }
            val importance = (m["subject_importance"]?.toIntOrNull() ?: 3).coerceIn(1, 5)
            val minutes = (m["estimated_minutes"]?.toIntOrNull() ?: 45).coerceIn(5, 600)
            val difficulty = (m["difficulty"]?.toIntOrNull() ?: 3).coerceIn(1, 5)
            val prereqs = m["prerequisites"].orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }
            rows.add(SyllabusRow(code, m["exam_name"].orEmpty().ifBlank { code }, subject, importance, topic, minutes, difficulty, prereqs))
        }

        // Drop prerequisites that point to unknown topics, then reject any exam with a cycle.
        val cleaned = ArrayList<SyllabusRow>()
        val badExams = HashSet<String>()
        for ((code, group) in rows.groupBy { it.examCode }) {
            val byName = group.groupBy { it.topic }
            val edges = HashMap<String, List<String>>()
            val resolved = ArrayList<SyllabusRow>()
            for (r in group) {
                val keys = r.prerequisites.mapNotNull { name ->
                    val candidates = byName[name]
                    val chosen = candidates?.firstOrNull { it.subject == r.subject } ?: candidates?.firstOrNull()
                    if (chosen == null) {
                        warnings.add("$code / ${r.topic}: unknown prerequisite \"$name\" ignored.")
                        null
                    } else {
                        chosen.subject + "|" + chosen.topic
                    }
                }
                edges[r.subject + "|" + r.topic] = keys
                resolved.add(r.copy(prerequisites = keys.map { it.substringAfter('|') }))
            }
            if (Graph.hasCycle(edges.keys, edges)) {
                errors.add("$code: prerequisites contain a cycle. This exam was not loaded.")
                badExams.add(code)
            } else {
                cleaned.addAll(resolved)
            }
        }
        return ParseResult(cleaned.filter { it.examCode !in badExams }, errors, warnings)
    }

    // ---- questions ------------------------------------------------------------------------------

    fun toQuestions(maps: List<Map<String, String>>, defaultOrigin: String): ParseResult<QuestionRow> {
        val errors = ArrayList<String>()
        val warnings = ArrayList<String>()
        if (maps.size > MAX_ROWS) return ParseResult(emptyList(), listOf("More than $MAX_ROWS rows."), warnings)
        val rows = ArrayList<QuestionRow>()
        maps.forEachIndexed { i, m ->
            val line = i + 2
            val code = m["exam_code"].orEmpty().uppercase()
            val subject = m["subject"].orEmpty()
            val topic = m["topic"].orEmpty()
            val prompt = m["prompt"].orEmpty()
            if (code.isBlank() || subject.isBlank() || topic.isBlank() || prompt.isBlank()) {
                errors.add("Row $line: exam_code, subject, topic and prompt are required.")
                return@forEachIndexed
            }
            if (prompt.length > MAX_PROMPT) {
                errors.add("Row $line: prompt is longer than $MAX_PROMPT characters.")
                return@forEachIndexed
            }
            val options = ArrayList<Pair<String, String>>()
            for (label in listOf("a", "b", "c", "d", "e")) {
                val t = m["option_$label"].orEmpty().replace('\n', ' ')
                if (t.isNotBlank()) options.add(label.uppercase() to t)
            }
            if (options.size < 2) {
                errors.add("Row $line: at least two options are required.")
                return@forEachIndexed
            }
            if (options.any { it.second.length > MAX_FIELD }) {
                errors.add("Row $line: an option is too long.")
                return@forEachIndexed
            }
            val answer = m["answer"].orEmpty().trim().uppercase()
            if (options.none { it.first == answer }) {
                errors.add("Row $line: answer must be one of ${options.joinToString("/") { it.first }}.")
                return@forEachIndexed
            }
            val all = listOf(prompt, m["explanation"].orEmpty(), m["source"].orEmpty()) + options.map { it.second }
            if (all.any { hasUnsafe(it) }) {
                errors.add("Row $line: contains an unsupported link scheme.")
                return@forEachIndexed
            }
            var origin = m["origin"].orEmpty().uppercase().ifBlank { defaultOrigin }
            if (origin !in setOf("SAMPLE", "USER", "AI", "BUNDLED")) origin = defaultOrigin
            val source = m["source"].orEmpty()
            val license = m["license"].orEmpty()
            val claimsVerified = m["verification"].orEmpty().equals("VERIFIED", ignoreCase = true)
            var verified = claimsVerified
            if (claimsVerified && (source.isBlank() || license.isBlank())) {
                verified = false
                warnings.add("Row $line: marked VERIFIED but source or license is missing. Treated as unverified.")
            }
            if (origin == "SAMPLE" || origin == "AI") verified = false
            val id = m["id"].orEmpty().ifBlank { Ids.stable("q", code, prompt) }
            rows.add(
                QuestionRow(
                    id = id.take(80), examCode = code, subject = subject, topic = topic, prompt = prompt,
                    options = options, answer = answer, explanation = m["explanation"].orEmpty(),
                    source = source, license = license, verified = verified,
                    version = (m["version"]?.toIntOrNull() ?: 1).coerceAtLeast(1), origin = origin
                )
            )
        }
        return ParseResult(rows, errors, warnings)
    }

    private fun hasUnsafe(s: String): Boolean = unsafeScheme.containsMatchIn(s)

    // ---- one entry point for a validated text --------------------------------------------------------

    sealed interface Preview {
        data class Syllabus(val result: ParseResult<SyllabusRow>) : Preview
        data class Questions(val result: ParseResult<QuestionRow>) : Preview
        data class Invalid(val errors: List<String>) : Preview
    }

    fun preview(text: String, json: Boolean, defaultOrigin: String): Preview {
        val (maps, errors) = if (json) jsonToMaps(text) else csvToMaps(text)
        if (maps.isEmpty()) return Preview.Invalid(errors.ifEmpty { listOf("No rows found.") })
        val kind = detectKind(maps.first().keys)
            ?: return Preview.Invalid(listOf("Could not tell what this file contains. Use the templates in the content folder."))
        return when (kind) {
            ContentKind.SYLLABUS -> {
                val r = toSyllabus(maps)
                Preview.Syllabus(r.copy(errors = errors + r.errors))
            }
            ContentKind.QUESTIONS -> {
                val r = toQuestions(maps, defaultOrigin)
                Preview.Questions(r.copy(errors = errors + r.errors))
            }
        }
    }
}
