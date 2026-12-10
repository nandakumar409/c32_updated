package com.classroom32.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.classroom32.app.AppContainer
import com.classroom32.app.core.common.rememberLoader
import com.classroom32.app.feature.content.ContentParser
import com.classroom32.app.feature.content.DocCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

@Composable
fun SyllabusScreen(c: AppContainer, nav: NavController) {
    val loader = rememberLoader(Unit) { c.repo.syllabus() }
    ScreenColumn("Syllabus and question bank") {
        LoadView(loader) { list ->
            if (list.isEmpty()) EmptyState("No syllabus is loaded.")
            list.forEach { v ->
                var open by remember(v.exam.id) { mutableStateOf(false) }
                InfoCard(v.exam.name) {
                    val total = v.questionCounts.values.sum()
                    Text(
                        if (total == 0) "No questions yet."
                        else "$total question(s): " + v.questionCounts.entries.joinToString { "${it.value} ${it.key}" }
                    )
                    Text("${v.subjects.size} subject(s), ${v.subjects.sumOf { it.second.size }} topic(s)")
                    OutlinedButton(onClick = { open = !open }) { Text(if (open) "Hide topics" else "Show topics") }
                    if (open) {
                        v.subjects.forEach { (subject, topics) ->
                            Text(subject.name, style = MaterialTheme.typography.titleSmall)
                            topics.forEach { t -> Text("  ${t.name}  (${t.estimatedMinutes} min, difficulty ${t.difficulty})") }
                        }
                    }
                }
            }
            InfoCard {
                Text("Add your own syllabus or questions in the content folder of the repository, or import one file in My Content.")
                OutlinedButton(onClick = { nav.navigate("mycontent") }) { Text("My Content") }
            }
        }
    }
}

private fun readCapped(input: InputStream, limit: Int): ByteArray {
    input.use { s ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() <= limit) {
            val n = s.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

@Composable
fun MyContentScreen(c: AppContainer, nav: NavController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<ContentParser.Preview?>(null) }
    var error by remember { mutableStateOf("") }
    var done by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    // ACTION_OPEN_DOCUMENT: one file, chosen by the user, temporary read access only.
    // The URI is used once inside this block and is never stored.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            error = ""
            done = ""
            preview = null
            val bytes = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openInputStream(uri)?.let { readCapped(it, ContentParser.MAX_BYTES) }
                } catch (e: Exception) {
                    null
                }
            }
            if (bytes == null) {
                error = "The file could not be read."
            } else {
                when (val check = ContentParser.checkDocument(bytes)) {
                    is DocCheck.Rejected -> error = check.reason
                    is DocCheck.Ok -> {
                        val p = ContentParser.preview(check.text, check.json, "USER")
                        if (p is ContentParser.Preview.Invalid) error = p.errors.take(5).joinToString("\n") else preview = p
                    }
                }
            }
            busy = false
        }
    }

    ScreenColumn("My Content") {
        InfoCard("Import one file") {
            Text("Choose a single CSV or JSON file with a syllabus or with questions. The app reads only that file, once, and keeps nothing but the validated rows. Templates are in the content folder of the repository.")
            Text("Questions count as verified only if the row says VERIFIED and also gives a source and a license.")
            Button(
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = { picker.launch(arrayOf("text/csv", "text/comma-separated-values", "application/json", "text/plain", "application/vnd.ms-excel")) }
            ) { Text("Choose a file") }
        }
        if (error.isNotEmpty()) InfoCard("Problem") { Text(error, color = MaterialTheme.colorScheme.error) }
        if (done.isNotEmpty()) InfoCard("Done") { Text(done) }

        when (val p = preview) {
            is ContentParser.Preview.Syllabus -> {
                val r = p.result
                InfoCard("Preview: syllabus") {
                    Text("${r.rows.size} topic(s) in ${r.rows.map { it.examCode }.distinct().size} exam(s).")
                    r.rows.take(3).forEach { Text("${it.examCode} / ${it.subject} / ${it.topic}") }
                    Issues(r.errors, r.warnings)
                    Button(
                        enabled = r.errors.isEmpty() && r.rows.isNotEmpty() && !busy,
                        onClick = {
                            scope.launch {
                                val rep = c.repo.importSyllabus(r.rows)
                                done = "Imported ${rep.imported} topic(s)."
                                preview = null
                            }
                        }
                    ) { Text("Import") }
                }
            }
            is ContentParser.Preview.Questions -> {
                val r = p.result
                InfoCard("Preview: questions") {
                    Text("${r.rows.size} question(s). Verified: ${r.rows.count { it.verified }}. Unverified: ${r.rows.count { !it.verified }}.")
                    r.rows.take(3).forEach { Text("${it.examCode} / ${it.topic}: ${it.prompt.take(80)}") }
                    Issues(r.errors, r.warnings)
                    Button(
                        enabled = r.errors.isEmpty() && r.rows.isNotEmpty() && !busy,
                        onClick = {
                            scope.launch {
                                val rep = c.repo.importQuestions(r.rows)
                                done = "Imported ${rep.imported} question(s)." +
                                    (if (rep.skipped > 0) " Skipped ${rep.skipped}: " + rep.messages.take(3).joinToString("; ") else "")
                                preview = null
                            }
                        }
                    ) { Text("Import") }
                }
            }
            else -> {}
        }
    }
}

@Composable
private fun Issues(errors: List<String>, warnings: List<String>) {
    if (errors.isNotEmpty()) {
        Text("Fix these first:", color = MaterialTheme.colorScheme.error)
        errors.take(8).forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        if (errors.size > 8) Text("... and ${errors.size - 8} more")
    }
    if (warnings.isNotEmpty()) {
        Text("Notes:")
        warnings.take(5).forEach { Text(it) }
    }
}
