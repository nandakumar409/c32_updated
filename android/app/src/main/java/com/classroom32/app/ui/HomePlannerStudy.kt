package com.classroom32.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import com.classroom32.app.domain.school.BusyTime
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.classroom32.app.AppContainer
import com.classroom32.app.core.common.rememberLoader
import com.classroom32.app.core.database.StudySession
import com.classroom32.app.data.TaskView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private fun minuteText(m: Int): String = String.format(Locale.US, "%02d:%02d", (m / 60) % 24, m % 60)

private fun clock(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}

@Composable
fun PlannerScreen(c: AppContainer, nav: NavController) {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val loader = rememberLoader(refresh) { c.repo.tasksForWeek() }
    var days by remember { mutableStateOf(c.settings.studyDays.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()) }
    var hours by remember { mutableStateOf((c.settings.weeklyMinutes / 60).toString()) }
    var examDate by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(BusyTime.parse(c.settings.busyMinutes)) }
    var message by remember { mutableStateOf("") }

    ScreenColumn("Planner") {
        InfoCard("This week") {
            Text("Study days")
            DayOfWeek.values().forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = d.value in days, onCheckedChange = { on -> days = if (on) days + d.value else days - d.value })
                    Text(d.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                }
            }
            OutlinedTextField(
                value = hours, onValueChange = { hours = it.filter { ch -> ch.isDigit() }.take(3) },
                label = { Text("Study hours per week") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = examDate, onValueChange = { examDate = it },
                label = { Text("Change exam date (yyyy-MM-dd), optional") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val h = hours.toIntOrNull()
                    val parsed = if (examDate.isBlank()) null else runCatching { LocalDate.parse(examDate.trim()) }.getOrNull()
                    if (h == null || h < 1 || h > 100) {
                        message = "Enter study hours between 1 and 100."
                    } else if (examDate.isNotBlank() && parsed == null) {
                        message = "Use the date format yyyy-MM-dd."
                    } else {
                        c.settings.weeklyMinutes = h * 60
                        c.settings.studyDays = days.sorted().joinToString(",")
                        scope.launch {
                            val exam = c.repo.activeExam()
                            if (exam != null && parsed != null) c.repo.setExamDate(exam.id, parsed)
                            val s = c.repo.generatePlan()
                            message = if (s.blocks == 0) (s.note ?: "No blocks were planned.")
                            else "Planned ${s.blocks} block(s), ${s.plannedMinutes} min." + (s.note?.let { " $it" } ?: "")
                            refresh++
                        }
                    }
                }
            ) { Text("Generate plan") }
            if (message.isNotEmpty()) Text(message)
            Text(
                "A 10% buffer is kept free in every day. Missed blocks are moved forward when you regenerate.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        InfoCard("Busy time (school, work, chores)") {
            Text("Minutes already taken each day. They are taken off that day's study time when you generate the plan.")
            DayOfWeek.values().forEach { d ->
                val m = busy[d.value] ?: 0
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), Modifier.width(44.dp))
                    OutlinedButton(enabled = m > 0, onClick = {
                        val nb = busy + (d.value to maxOf(0, m - 30))
                        busy = nb
                        c.settings.busyMinutes = BusyTime.serialize(nb)
                    }) { Text("-30") }
                    Text("$m min")
                    OutlinedButton(onClick = {
                        val nb = busy + (d.value to minOf(720, m + 30))
                        busy = nb
                        c.settings.busyMinutes = BusyTime.serialize(nb)
                    }) { Text("+30") }
                }
            }
        }
        LoadView(loader) { tasks ->
            val todays = tasks.filter { it.task.plannedDate == LocalDate.now().toString() }
            InfoCard("Today's timetable") {
                if (todays.isEmpty()) Text("No periods today.")
                todays.forEachIndexed { i, tv ->
                    Text("Period ${i + 1}   ${minuteText(tv.task.startMinute ?: 0)}   ${tv.topicName}  (${tv.task.estimateMin} min)  [${tv.task.status}]")
                }
            }
            if (tasks.isEmpty()) EmptyState("No tasks yet. Generate a plan above.")
            tasks.groupBy { it.task.plannedDate }.forEach { (date, list) ->
                InfoCard(date ?: "Unscheduled") {
                    list.forEach { tv -> TaskRow(c, nav, tv) { refresh++ } }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(c: AppContainer, nav: NavController, tv: TaskView, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val t = tv.task
    Text("${minuteText(t.startMinute ?: 0)}  ${tv.topicName}  (${t.estimateMin} min, done ${t.actualMin} min)  [${t.status}]")
    if (t.status == "PLANNED" || t.status == "IN_PROGRESS") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { nav.navigate("study/${t.id}") }) { Text("Start") }
            OutlinedButton(onClick = { scope.launch { c.repo.markTaskMissed(t.id); onChanged() } }) { Text("Missed") }
        }
    }
}

@Composable
fun StudyScreen(c: AppContainer, nav: NavController, taskId: String) {
    val scope = rememberCoroutineScope()
    val taskLoader = rememberLoader(taskId) { c.repo.task(taskId) }
    var session by remember { mutableStateOf<StudySession?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(taskId) {
        session = c.repo.openSession()
        while (true) {
            delay(1000)
            tick += 1
            if (tick % 15 == 0) c.repo.tickSession()
        }
    }

    ScreenColumn("Study desk") {
        LoadView(taskLoader) { tv ->
            if (tv == null) {
                EmptyState("This task no longer exists.")
            } else {
                InfoCard(tv.topicName) {
                    Text(tv.subjectName)
                    Text("Planned: ${tv.task.estimateMin} min. Studied so far: ${tv.task.actualMin} min. Status: ${tv.task.status}")
                }
                val s = session
                val other = s != null && s.taskId != taskId
                val seconds = if (s != null) { tick; c.repo.activeSecondsNow(s) } else 0L
                if (other) {
                    InfoCard("Another session is open") {
                        Text("Finish the open session before starting a new one.")
                        Button(onClick = { nav.navigate("study/${s?.taskId}") }) { Text("Go to it") }
                    }
                } else {
                    InfoCard("Timer") {
                        Text(clock(seconds), style = MaterialTheme.typography.displaySmall)
                        Text(if (s == null) "Not started" else if (s.status == "ACTIVE") "Running" else "Paused")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (s == null) {
                                Button(onClick = { scope.launch { session = c.repo.startSession(taskId) } }) { Text("Start") }
                            } else if (s.status == "ACTIVE") {
                                Button(onClick = { scope.launch { session = c.repo.pauseSession() } }) { Text("Pause") }
                            } else {
                                Button(onClick = { scope.launch { session = c.repo.resumeSession() } }) { Text("Resume") }
                            }
                            if (s != null) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val t = c.repo.stopSession()
                                        session = null
                                        message = if (t?.status == "DONE") "Block complete. Recall it tomorrow to lock it in."
                                        else "Saved. The block is not complete yet."
                                        taskLoader.reload()
                                    }
                                }) { Text("Stop and save") }
                            }
                        }
                    }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { scope.launch { c.repo.markTaskDone(taskId); message = "Marked done (self-reported)."; taskLoader.reload() } }
                    ) { Text("Mark done (self-reported)") }
                }
                if (message.isNotEmpty()) Text(message)
                Text(
                    "Finishing a block does not mean you have mastered the topic. Mastery needs quiz results and delayed recall.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
