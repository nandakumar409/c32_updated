package com.classroom32.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.classroom32.app.AppContainer
import com.classroom32.app.core.common.rememberLoader
import com.classroom32.app.data.QuizData
import com.classroom32.app.domain.assessment.Scoring
import com.classroom32.app.feature.teacher.ScriptedTeacher
import com.classroom32.app.feature.teacher.TeacherContext
import com.classroom32.app.integration.ai.TeacherAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ExamsScreen(c: AppContainer, nav: NavController) {
    val scope = rememberCoroutineScope()
    val loader = rememberLoader(Unit) { Triple(c.repo.activeExam(), c.repo.openAssessment(), c.repo.history()) }
    var negative by remember { mutableStateOf(c.settings.negativeMarking) }
    var message by remember { mutableStateOf("") }

    fun start(type: String, count: Int) {
        scope.launch {
            val id = c.repo.startAssessment(type, count, negative)
            if (id == null) message = "No questions are available. Add some in My Content." else nav.navigate("quiz/$id")
        }
    }

    ScreenColumn("Exams") {
        LoadView(loader) { (exam, open, history) ->
            InfoCard(exam?.name ?: "No exam chosen") {
                if (open != null) {
                    Text("You have an unfinished ${open.type.lowercase()} attempt. Your answers are saved.")
                    Button(onClick = { nav.navigate("quiz/${open.id}") }) { Text("Resume") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { start("DAILY", 10) }) { Text("Daily quiz") }
                        OutlinedButton(onClick = { start("WEEKLY", 25) }) { Text("Weekly exam") }
                        OutlinedButton(onClick = { start("MONTHLY", 50) }) { Text("Monthly mock") }
                    }
                    SwitchRow("Negative marking (0.25) in weekly and monthly exams", negative) {
                        negative = it
                        c.settings.negativeMarking = it
                    }
                }
                if (message.isNotEmpty()) Text(message)
                Text(
                    "Only verified questions count toward official scores. Sample and AI-generated questions are for practice.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { nav.navigate("recall") }) { Text("Recall") }
                OutlinedButton(onClick = { nav.navigate("syllabus") }) { Text("Syllabus") }
                OutlinedButton(onClick = { nav.navigate("mycontent") }) { Text("My Content") }
            }
            InfoCard("History") {
                if (history.isEmpty()) EmptyState("No attempts yet.")
                history.forEach { a ->
                    val official = a.actualScore?.let { "verified ${fmt(it)}/${fmt(a.maxScore)}" } ?: "verified N/A"
                    val whenText = DateFormat.getDateInstance().format(Date(a.submitAt ?: a.startAt))
                    TextButton(onClick = { nav.navigate("results/${a.id}") }) {
                        Text("$whenText  ${a.type.lowercase()}  $official  practice ${fmt(a.practiceScore)}/${fmt(a.practiceMax)}")
                    }
                }
            }
        }
    }
}

private fun fmt(d: Double): String = String.format(Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')

@Composable
fun QuizScreen(c: AppContainer, nav: NavController, id: String) {
    val loader = rememberLoader(id) { c.repo.loadQuiz(id) }
    ScreenColumn("Quiz") {
        LoadView(loader) { data ->
            if (data == null) EmptyState("This quiz was not found.") else QuizBody(c, nav, data)
        }
    }
}

@Composable
private fun QuizBody(c: AppContainer, nav: NavController, data: QuizData) {
    val scope = rememberCoroutineScope()
    val id = data.assessment.id
    val items = data.items

    if (data.assessment.status != "IN_PROGRESS") {
        LaunchedEffect(id) { nav.navigate("results/$id") { popUpTo("quiz/{id}") { inclusive = true } } }
        return
    }

    val answers = remember { mutableStateMapOf<String, String>().apply { items.forEach { i -> i.answer?.answer?.let { put(i.snapshot.questionId, it) } } } }
    val marked = remember { mutableStateMapOf<String, Boolean>().apply { items.forEach { i -> if (i.answer?.markedForReview == true) put(i.snapshot.questionId, true) } } }
    val spent = remember { mutableStateMapOf<String, Int>().apply { items.forEach { i -> put(i.snapshot.questionId, i.answer?.secondsSpent ?: 0) } } }
    var idx by remember { mutableIntStateOf(0) }
    var qStart by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirm by remember { mutableStateOf(false) }
    val endAt = data.assessment.startAt + data.assessment.durationSec * 1000L
    var remaining by remember { mutableLongStateOf((endAt - System.currentTimeMillis()) / 1000) }

    fun persist(qid: String) {
        scope.launch { c.repo.saveAnswer(id, qid, answers[qid], spent[qid] ?: 0, marked[qid] == true) }
    }

    fun addTime(qid: String) {
        val now = System.currentTimeMillis()
        spent[qid] = (spent[qid] ?: 0) + ((now - qStart) / 1000).toInt()
        qStart = now
    }

    fun finish() {
        scope.launch {
            c.repo.submitAssessment(id)
            nav.navigate("results/$id") { popUpTo("quiz/{id}") { inclusive = true } }
        }
    }

    LaunchedEffect(id) {
        while (true) {
            remaining = (endAt - System.currentTimeMillis()) / 1000
            if (remaining <= 0) {
                finish()
                break
            }
            delay(1000)
        }
    }

    if (items.isEmpty()) {
        EmptyState("This quiz has no questions.")
        return
    }

    val item = items[idx.coerceIn(0, items.size - 1)]
    val qid = item.snapshot.questionId
    val unanswered = items.count { answers[it.snapshot.questionId].isNullOrBlank() }

    Text("Time left: ${remaining.coerceAtLeast(0) / 60}:${String.format(Locale.US, "%02d", remaining.coerceAtLeast(0) % 60)}")
    Text("Question ${idx + 1} of ${items.size}")
    InfoCard(item.snapshot.label) {
        Text(item.snapshot.prompt, style = MaterialTheme.typography.titleMedium)
        item.options.forEach { (label, text) ->
            RadioRow("$label. $text", answers[qid] == label) {
                answers[qid] = label
                addTime(qid)
                persist(qid)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { answers.remove(qid); persist(qid) }) { Text("Clear answer") }
            OutlinedButton(onClick = { marked[qid] = marked[qid] != true; persist(qid) }) {
                Text(if (marked[qid] == true) "Unmark review" else "Mark for review")
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = idx > 0, onClick = { addTime(qid); persist(qid); idx -= 1 }) { Text("Previous") }
        OutlinedButton(enabled = idx < items.size - 1, onClick = { addTime(qid); persist(qid); idx += 1 }) { Text("Next") }
    }
    Text("Unanswered: $unanswered. Marked for review: ${marked.values.count { it }}.")
    Button(modifier = Modifier.fillMaxWidth(), onClick = { addTime(qid); persist(qid); confirm = true }) { Text("Submit") }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Submit now?") },
            text = { Text("You have $unanswered unanswered question(s). A submitted attempt cannot be changed.") },
            confirmButton = { TextButton(onClick = { confirm = false; finish() }) { Text("Submit") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep working") } }
        )
    }
}

@Composable
fun ResultsScreen(c: AppContainer, nav: NavController, id: String) {
    val loader = rememberLoader(id) { c.repo.loadQuiz(id) }
    ScreenColumn("Results") {
        LoadView(loader) { data ->
            if (data == null) {
                EmptyState("This attempt was not found.")
            } else {
                val a = data.assessment
                val attempted = data.items.count { !it.answer?.answer.isNullOrBlank() }
                val correct = data.items.count { it.answer?.answer.equals(it.snapshot.correctAnswer, true) && !it.answer?.answer.isNullOrBlank() }
                InfoCard("Score") {
                    if (a.status != "SUBMITTED") {
                        Text("This attempt is not submitted yet.")
                        Button(onClick = { nav.navigate("quiz/$id") }) { Text("Resume") }
                    } else {
                        val official = a.actualScore
                        if (official == null) Text("Official score: N/A. This attempt has no verified questions.")
                        else Text("Official score (verified questions only): ${fmt(official)} / ${fmt(a.maxScore)}")
                        Text("Practice score (all questions): ${fmt(a.practiceScore)} / ${fmt(a.practiceMax)}")
                        Text("Accuracy: ${Scoring.percentText(Scoring.accuracy(correct, attempted))} ($correct of $attempted attempted)")
                        val accuracy = Scoring.accuracy(correct, attempted)
                        Text(ScriptedTeacher.reply(TeacherAction.EVALUATE_PRACTICE, TeacherContext(null, 0, 0, 0, accuracy), c.settings.strictness, c.settings.reduceSarcasm))
                    }
                }
                data.items.forEachIndexed { i, item ->
                    val mine = item.answer?.answer
                    InfoCard("Q${i + 1} (${item.snapshot.label})") {
                        Text(item.snapshot.prompt)
                        Text("Your answer: ${mine ?: "not answered"}")
                        Text("Correct answer: ${item.snapshot.correctAnswer}")
                        if (item.snapshot.explanation.isNotBlank()) Text(item.snapshot.explanation, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedButton(onClick = { nav.navigate("exams") }, modifier = Modifier.fillMaxWidth()) { Text("Back to exams") }
            }
        }
    }
}
