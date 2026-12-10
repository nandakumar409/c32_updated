package com.classroom32.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.classroom32.app.AppContainer
import com.classroom32.app.core.common.rememberLoader
import com.classroom32.app.core.database.Topic
import com.classroom32.app.domain.assessment.Scoring
import com.classroom32.app.feature.teacher.ScriptedTeacher
import com.classroom32.app.feature.teacher.TeacherContext
import com.classroom32.app.integration.ai.AiOutcome
import com.classroom32.app.integration.ai.TeacherAction
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Recall
// ---------------------------------------------------------------------------------------------

private val qualityLabels = listOf(
    "0  Blank", "1  Wrong, but familiar", "2  Wrong, felt close", "3  Right with effort", "4  Right, small hesitation", "5  Instant and complete"
)

@Composable
fun RecallScreen(c: AppContainer, nav: NavController) {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val loader = rememberLoader(refresh) { c.repo.recallQueue() }
    ScreenColumn("Recall") {
        LoadView(loader) { queue ->
            if (queue.isEmpty()) {
                EmptyState("Nothing is due. Topics appear here after you study or quiz them, and return on a spaced schedule.")
            } else {
                Text("${queue.size} topic(s) due")
                val item = queue.first()
                InfoCard(item.topic.name) {
                    Text(item.subjectName)
                    Text("Close your notes. Say or write the key points from memory, then rate how it went honestly.")
                    if (item.hint != null) Text("Cue question: ${item.hint}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (item.provisional) Text("Provisionally mastered (successful delayed recall).")
                }
                qualityLabels.forEachIndexed { q, label ->
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { scope.launch { c.repo.rateRecall(item.topic.id, q); refresh++ } }
                    ) { Text(label) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Reports
// ---------------------------------------------------------------------------------------------

@Composable
fun ReportsScreen(c: AppContainer) {
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("DAILY") }
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    val loader = rememberLoader(kind + refresh) { c.repo.report(kind) }
    val snaps = rememberLoader(refresh) { c.repo.snapshots() }
    val rank = rememberLoader(refresh) { c.repo.leaderboard() }

    ScreenColumn("Reports") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (kind == "DAILY") Button(onClick = {}) { Text("Daily") } else OutlinedButton(onClick = { kind = "DAILY" }) { Text("Daily") }
            if (kind == "WEEKLY") Button(onClick = {}) { Text("Weekly") } else OutlinedButton(onClick = { kind = "WEEKLY" }) { Text("Weekly") }
        }
        LoadView(loader) { r ->
            InfoCard("${r.kind.lowercase().replaceFirstChar { it.uppercase() }} report  ${r.from} to ${r.to}") {
                Text("Planned: ${r.plannedMinutes} min. Studied: ${r.completedMinutes} min.")
                Text("Completion: ${Scoring.percentText(r.completion)}")
                Text("Questions attempted: ${r.attempted}. Correct: ${r.correct}.")
                Text("Accuracy: ${Scoring.percentText(r.accuracy)}")
                val vs = r.verifiedScore
                Text(if (vs == null) "Verified assessment score: N/A (no verified questions attempted)" else "Verified assessment score: ${String.format(Locale.US, "%.1f", vs.total)} / ${String.format(Locale.US, "%.1f", vs.possible)}")
                Text("Recall reviewed: ${r.recallReviewed}. Recall due now: ${r.recallDue}.")
                Text("Study blocks done: ${r.doneTasks}. Missed: ${r.missedTasks}. Backlog before this period: ${r.backlog}.")
                if (r.kind == "WEEKLY") {
                    if (r.weakTopics.isEmpty()) Text("Weak topics: insufficient evidence yet.")
                    else Text("Weakest topics: " + r.weakTopics.joinToString { it.first + " (" + Scoring.percentText(it.second) + ")" })
                }
                Text(
                    "Sample and AI-generated questions are practice only. This build has no simulated classmates, so there is no class rank.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = {
                    scope.launch {
                        message = if (c.repo.saveSnapshot(r)) "Snapshot saved. Saved snapshots never change." else "A snapshot for this period already exists."
                        refresh++
                    }
                }) { Text("Save snapshot") }
                if (message.isNotEmpty()) Text(message)
            }
        }
        LoadView(rank) { lb ->
            InfoCard("Merit list (simulated)") {
                if (lb == null || lb.rank == null) {
                    Text("No class rank yet. Submit a quiz or exam first. The diagnostic does not count.")
                } else {
                    Text("Latest ${lb.assessment.type.lowercase()}: rank ${lb.rank} of ${lb.rows.size} among you and 32 fictional classmates.")
                    Text("This rank is simulated and separate from your real progress above.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        LoadView(snaps) { list ->
            InfoCard("Saved snapshots") {
                if (list.isEmpty()) EmptyState("None yet.")
                list.forEach { s -> Text("${s.kind.lowercase()}  ${s.periodStart}  saved ${DateFormat.getDateInstance().format(Date(s.createdAt))}") }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Teacher
// ---------------------------------------------------------------------------------------------

@Composable
fun TeacherScreen(c: AppContainer) {
    val scope = rememberCoroutineScope()
    val topicsLoader = rememberLoader(Unit) { c.repo.topicsForActiveExam() }
    var topic by remember { mutableStateOf<Topic?>(null) }
    var menu by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var useAi by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var strictness by remember { mutableIntStateOf(c.settings.strictness) }
    var calm by remember { mutableStateOf(c.settings.reduceSarcasm) }
    var historyTick by remember { mutableIntStateOf(0) }
    val history = rememberLoader(historyTick) { c.repo.recentTeacher(5) }

    fun askTeacher(action: TeacherAction) {
        scope.launch {
            busy = true
            val (today, missed, due) = c.repo.counts()
            val report = c.repo.report("DAILY")
            val ctx = TeacherContext(topic?.name, today, missed, due, report.accuracy)
            val offline = ScriptedTeacher.reply(action, ctx, strictness, calm)
            if (useAi && c.ai.available) {
                when (val r = c.ai.ask(action, topic, text)) {
                    is AiOutcome.Ok -> { output = r.text; source = "AI answer. It can be wrong. Check important facts." }
                    is AiOutcome.NotReady -> { output = offline; source = "Offline teacher. ${r.reason}" }
                    is AiOutcome.Rejected -> { output = offline; source = "Offline teacher. The AI reply was rejected: ${r.reason}" }
                    is AiOutcome.Failed -> { output = offline; source = "Offline teacher. ${r.reason}" }
                }
            } else {
                output = offline
                source = "Offline teacher"
            }
            c.repo.logTeacher(action.name, output, if (source.startsWith("AI")) c.settings.aiProviderName else null)
            historyTick++
            busy = false
        }
    }

    fun specialMode(accountability: Boolean) {
        scope.launch {
            val (today, missed, due) = c.repo.counts()
            val ctx = TeacherContext(topic?.name, today, missed, due, c.repo.report("DAILY").accuracy)
            output = if (accountability) ScriptedTeacher.accountability(ctx, strictness, calm) else ScriptedTeacher.encouragement(ctx)
            source = "Offline teacher"
            c.repo.logTeacher(if (accountability) "ACCOUNTABILITY" else "ENCOURAGEMENT", output, null)
            historyTick++
        }
    }

    ScreenColumn("Teacher") {
        InfoCard("Style") {
            Text("Strictness: $strictness (1 gentle, 5 strict)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = strictness > 1, onClick = { strictness -= 1; c.settings.strictness = strictness }) { Text("Less") }
                OutlinedButton(enabled = strictness < 5, onClick = { strictness += 1; c.settings.strictness = strictness }) { Text("More") }
            }
            SwitchRow("Reduce sarcasm", calm) { calm = it; c.settings.reduceSarcasm = it }
        }
        InfoCard("Topic and your text") {
            LoadView(topicsLoader) { topics ->
                OutlinedButton(onClick = { menu = true }) { Text(topic?.name ?: "Choose a topic (optional)") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("No topic") }, onClick = { topic = null; menu = false })
                    topics.forEach { t -> DropdownMenuItem(text = { Text(t.name) }, onClick = { topic = t; menu = false }) }
                }
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(1500) }, label = { Text("Your question or answer (optional)") },
                modifier = Modifier.fillMaxWidth(), minLines = 2
            )
            if (c.ai.available) {
                SwitchRow("Use my AI provider for this request", useAi) { useAi = it }
                if (useAi) Text("Only the topic name and the text above are sent, with emails, long numbers and key-like text removed.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        InfoCard("Ask the teacher") {
            val actions = listOf(
                TeacherAction.GET_TODAY_PLAN to "Today's plan", TeacherAction.EXPLAIN_TOPIC to "Explain topic",
                TeacherAction.ASK_RECALL to "Ask me to recall", TeacherAction.EVALUATE_PRACTICE to "Evaluate my practice",
                TeacherAction.PROPOSE_PLAN to "Propose a plan", TeacherAction.SUGGEST_RECOVERY to "Recovery",
                TeacherAction.SHOW_REPORT to "My report"
            )
            actions.forEach { (a, label) -> OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { askTeacher(a) }) { Text(label) } }
            OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { specialMode(true) }) { Text("Accountability check") }
            OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { specialMode(false) }) { Text("Encourage me") }
        }
        if (output.isNotEmpty()) {
            InfoCard(source) { Text(output) }
        }
        LoadView(history) { list ->
            if (list.isNotEmpty()) {
                InfoCard("Recent replies (kept on this phone)") {
                    list.forEach { Text(it.type.lowercase().replace('_', ' ') + ": " + (it.reply ?: "").take(120), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (c.ai.available) AiQuestionTools(c, topic)
    }
}

@Composable
private fun AiQuestionTools(c: AppContainer, topic: Topic?) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    InfoCard("AI practice questions") {
        Text("Creates up to 3 questions for the chosen topic. They are saved as AI-generated and unverified, and never count toward official scores.")
        Button(
            enabled = topic != null && !busy,
            onClick = {
                val t = topic ?: return@Button
                scope.launch {
                    busy = true
                    val exam = c.repo.examOfTopic(t.id)
                    val subject = c.repo.subjectOf(t)
                    message = if (exam == null || subject == null) "Topic not found." else when (val r = c.ai.generateQuestions(exam, subject.name, t, 3)) {
                        is AiOutcome.Ok -> r.text
                        is AiOutcome.NotReady -> r.reason
                        is AiOutcome.Rejected -> "The AI reply was rejected: ${r.reason}"
                        is AiOutcome.Failed -> r.reason
                    }
                    busy = false
                }
            }
        ) { Text("Generate 3 questions") }
        if (topic == null) Text("Choose a topic above first.")
        if (message.isNotEmpty()) Text(message)
    }
}
