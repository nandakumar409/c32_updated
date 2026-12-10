package com.classroom32.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.classroom32.app.AppContainer
import com.classroom32.app.PendingLink
import com.classroom32.app.core.common.rememberLoader
import com.classroom32.app.core.security.ExportCrypto
import com.classroom32.app.domain.assessment.Scoring
import com.classroom32.app.reminder.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class Place(val glyph: String, val name: String, val note: String, val route: String)

private val places = listOf(
    Place("\uD83D\uDCDA", "Classroom", "Your desk and classmates", "classroom"),
    Place("\uD83D\uDDD3", "Timetable", "Today's periods", "planner"),
    Place("\uD83D\uDCDD", "Exam hall", "Quizzes and mock exams", "exams"),
    Place("\uD83D\uDD01", "Revision room", "Recall what is due", "recall"),
    Place("\uD83D\uDCD6", "Library", "Syllabus, links, my files", "library"),
    Place("\uD83C\uDF93", "Staff room", "Ask your teacher", "teacher"),
    Place("\uD83D\uDCCC", "Notice board", "The bell and reminders", "notice"),
    Place("\uD83C\uDFC6", "Merit list", "Class rank", "leaderboard"),
    Place("\uD83E\uDDD8", "Study hall", "Focus timer", "focus"),
    Place("\uD83E\uDDFE", "Report card", "Daily and weekly", "reports"),
    Place("\uD83C\uDFE2", "Office", "Settings and privacy", "settings")
)

@Composable
private fun PlaceCard(p: Place, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClickLabel = "Open " + p.name, role = Role.Button, onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text(p.glyph, fontSize = 28.sp)
            Text(p.name, fontWeight = FontWeight.Bold)
            Text(p.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun HomeScreen(c: AppContainer, nav: NavController) {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val loader = rememberLoader(refresh) { Pair(c.repo.home(), c.repo.attendanceInfo()) }
    ScreenColumn("Classroom 32 School") {
        LoadView(loader) { (h, att) ->
            InfoCard("Morning assembly") {
                Text(h.examName ?: "No exam chosen")
                if (h.daysLeft != null) Text(if (h.daysLeft >= 0) "${h.daysLeft} day(s) until the exam" else "The exam date has passed")
                if (att.presentToday) {
                    Text("You are marked present. Streak: ${att.streak} day(s). Attendance: ${Scoring.percentText(att.percent)}")
                } else {
                    Text("Roll call. Tap to mark yourself present for today.")
                    Button(onClick = { scope.launch { c.repo.markPresent(); refresh++ } }) { Text("I am present") }
                }
            }
            if (h.openSession != null) {
                InfoCard("Lesson in progress") {
                    Button(onClick = { nav.navigate("study/${h.openSession.taskId}") }) { Text("Back to my desk") }
                }
            }
            InfoCard("Next period") {
                val next = h.next
                if (next == null) {
                    EmptyState("Nothing is scheduled. Open the Timetable and generate a plan.")
                } else {
                    Text("${next.topicName} (${next.subjectName})")
                    Text("${next.task.plannedDate}, ${next.task.estimateMin} min")
                    Button(onClick = { nav.navigate("study/${next.task.id}") }) { Text("Go to desk") }
                }
            }
            if (h.openAssessmentId != null) {
                InfoCard("Unfinished exam") {
                    Text("Your answers were saved.")
                    Button(onClick = { nav.navigate("quiz/${h.openAssessmentId}") }) { Text("Resume") }
                }
            }
            Text("Recall due: ${h.dueRecall}.  Missed periods: ${h.missed}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("School map", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { contentDescription = "School map" })
            places.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { p -> PlaceCard(p, Modifier.weight(1f)) { nav.navigate(p.route) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Classroom
// ---------------------------------------------------------------------------------------------

private val avatarColors = listOf(
    Color(0xFF0E8F6B), Color(0xFF3B6FB6), Color(0xFFB8860B), Color(0xFF8E44AD),
    Color(0xFFC0392B), Color(0xFF16A085), Color(0xFFD35400), Color(0xFF5D6D7E)
)

@Composable
private fun DeskTile(initials: String, shortName: String, color: Color, dim: Boolean, description: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }.padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(36.dp).background(if (dim) color.copy(alpha = 0.3f) else color, CircleShape), contentAlignment = Alignment.Center) {
            Text(initials, color = Color.White, fontSize = 12.sp)
        }
        Text(shortName, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
fun ClassroomScreen(c: AppContainer, nav: NavController) {
    val loader = rememberLoader(Unit) { Triple(c.repo.classmates(), c.repo.home(), c.repo.attendanceInfo()) }
    var clock by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            clock = LocalTime.now()
        }
    }
    ScreenColumn("Classroom") {
        LoadView(loader) { (mates, home, att) ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1F4D3A))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("On the board today", color = Color(0xFFBFE8D2), style = MaterialTheme.typography.labelMedium)
                    Text(home.next?.topicName ?: "No lesson scheduled", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    val next = home.next
                    Text(
                        if (next != null) next.subjectName + ", " + next.task.estimateMin + " min" else "Open the Timetable to plan your week.",
                        color = Color(0xFFBFE8D2)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Teacher at the board")
                Text("Clock " + clock.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US)))
            }
            Text("Roll call: ${mates.count { it.presentToday }} of ${mates.size} classmates present today. You: " + if (att.presentToday) "present" else "not marked yet")
            Label("Desks. Tap a classmate. These 32 students are fictional.")
            val desks = listOf<Int>(-1) + mates.map { it.student.index }
            desks.chunked(6).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { idx ->
                        if (idx < 0) {
                            DeskTile("You", "You", MaterialTheme.colorScheme.primary, false, "Your desk", Modifier.weight(1f)) { nav.navigate("planner") }
                        } else {
                            val m = mates[idx]
                            val parts = m.student.name.split(' ')
                            DeskTile(
                                parts[0].take(1) + parts.getOrElse(1) { "" }.take(1), parts[0],
                                avatarColors[m.student.avatarId % avatarColors.size], !m.presentToday,
                                m.student.name + (if (m.presentToday) ", present" else ", absent"), Modifier.weight(1f)
                            ) { nav.navigate("classmate/$idx") }
                        }
                    }
                    repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            OutlinedButton(onClick = { nav.navigate("leaderboard") }, modifier = Modifier.fillMaxWidth()) { Text("Merit list") }
            Text(
                "Classmates, their attendance and their marks are simulated from fixed seeds. They are not real people.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ClassmateScreen(c: AppContainer, nav: NavController, index: Int) {
    val loader = rememberLoader(index) { c.repo.classmates() }
    ScreenColumn("Classmate") {
        LoadView(loader) { mates ->
            val m = mates.getOrNull(index)
            if (m == null) {
                EmptyState("This classmate was not found.")
            } else {
                InfoCard(m.student.name) {
                    Text("Fictional classmate. Everything below is simulated.")
                    Text("Today: " + if (m.presentToday) "present" else "absent")
                    Text("Study time in the last 7 days: ${m.weekMinutes} min")
                    Text("Preparation level: ${Scoring.percentText(m.student.preparation)}")
                    Text("Consistency: ${Scoring.percentText(m.student.consistency)}")
                    Text("Usually studies about ${m.student.availability} min a day")
                    Text("Latest exam: " + (m.latestExamFraction?.let { Scoring.percentText(it) } ?: "none yet"))
                }
                OutlinedButton(onClick = { nav.popBackStack() }) { Text("Back to classroom") }
            }
        }
    }
}

@Composable
fun LeaderboardScreen(c: AppContainer, nav: NavController) {
    val loader = rememberLoader(Unit) { c.repo.leaderboard() }
    ScreenColumn("Merit list") {
        LoadView(loader) { lb ->
            if (lb == null) {
                EmptyState("The merit list appears after you submit a quiz or exam. The diagnostic does not count.")
            } else {
                InfoCard("Latest attempt: ${lb.assessment.type.lowercase()}") {
                    Text(if (lb.rank == null) "No rank yet. Answer at least one question." else "Your rank: ${lb.rank} of ${lb.rows.size}")
                    Text(
                        "Simulated rank among 32 fictional classmates, based on practice marks. It is separate from your real progress and has no official meaning.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                lb.rows.forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${i + 1}.  ${r.name}", fontWeight = if (r.isUser) FontWeight.Bold else FontWeight.Normal)
                        Text(Scoring.percentText(r.fraction), fontWeight = if (r.isUser) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Library and learning links
// ---------------------------------------------------------------------------------------------

@Composable
fun LibraryScreen(nav: NavController) {
    ScreenColumn("Library") {
        InfoCard {
            OutlinedButton(onClick = { nav.navigate("syllabus") }, modifier = Modifier.fillMaxWidth()) { Text("Syllabus and question bank") }
            OutlinedButton(onClick = { nav.navigate("links") }, modifier = Modifier.fillMaxWidth()) { Text("My lesson links (PW, GUVI and others)") }
            OutlinedButton(onClick = { nav.navigate("mycontent") }, modifier = Modifier.fillMaxWidth()) { Text("My Content (import a file)") }
        }
    }
}

@Composable
fun LinksScreen(c: AppContainer) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val loader = rememberLoader(refresh) { c.repo.links() }
    var provider by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    ScreenColumn("My lesson links") {
        InfoCard("Add a link") {
            Text("Paste the link to your course page or lesson. The app only opens it in your browser or the provider's app. It never reads, scrapes or monitors that app.")
            OutlinedTextField(value = provider, onValueChange = { provider = it.take(60) }, label = { Text("Provider (PW, GUVI, ...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = title, onValueChange = { title = it.take(120) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = url, onValueChange = { url = it.take(400) }, label = { Text("https:// link") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                scope.launch {
                    val err = c.repo.addLink(provider, title, url)
                    message = err ?: "Saved."
                    if (err == null) {
                        provider = ""
                        title = ""
                        url = ""
                        refresh++
                    }
                }
            }) { Text("Save link") }
            if (message.isNotEmpty()) Text(message)
        }
        LoadView(loader) { list ->
            if (list.isEmpty()) EmptyState("No links yet.")
            list.forEach { l ->
                InfoCard(l.title) {
                    Text(l.provider)
                    Text(l.httpsUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.httpsUrl)))
                                c.pendingLink = PendingLink(l.title, System.currentTimeMillis(), c.resumeCount)
                            } catch (e: ActivityNotFoundException) {
                                message = "No app can open this link."
                            }
                        }) { Text("Attend class") }
                        OutlinedButton(onClick = { scope.launch { c.repo.deleteLink(l.id); refresh++ } }) { Text("Remove") }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Study hall (focus)
// ---------------------------------------------------------------------------------------------

@Composable
fun FocusScreen(c: AppContainer) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var minutes by remember { mutableIntStateOf(25) }
    var activeUntil by remember { mutableLongStateOf(0L) }
    var remaining by remember { mutableLongStateOf(0L) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val f = c.repo.openFocus()
        if (f != null) activeUntil = f.startedAt + (f.mode.removePrefix("FOCUS_").toLongOrNull() ?: 25L) * 60_000L
    }
    LaunchedEffect(activeUntil) {
        while (activeUntil > 0L) {
            remaining = (activeUntil - System.currentTimeMillis()) / 1000
            if (remaining <= 0L) {
                c.repo.endFocus(false)
                activeUntil = 0L
                message = "Focus session complete. Take a 5 minute break."
                break
            }
            delay(1000)
        }
    }
    DisposableEffect(activeUntil > 0L) {
        view.keepScreenOn = activeUntil > 0L
        onDispose { view.keepScreenOn = false }
    }

    ScreenColumn("Study hall") {
        InfoCard("Focus timer") {
            if (activeUntil > 0L) {
                Text(String.format(Locale.US, "%02d:%02d", remaining.coerceAtLeast(0) / 60, remaining.coerceAtLeast(0) % 60), style = MaterialTheme.typography.displayMedium)
                Text("The screen stays on while you focus. You can stop at any time.")
                OutlinedButton(onClick = {
                    scope.launch {
                        c.repo.endFocus(remaining > 0L)
                        activeUntil = 0L
                        message = "Focus session ended."
                    }
                }) { Text("End now") }
            } else {
                listOf(15, 25, 45).forEach { m -> RadioRow("$m minutes", minutes == m) { minutes = m } }
                Button(onClick = {
                    scope.launch {
                        val f = c.repo.startFocus("FOCUS_$minutes")
                        activeUntil = f.startedAt + minutes * 60_000L
                        message = ""
                    }
                }) { Text("Start focus") }
            }
            if (message.isNotEmpty()) Text(message)
        }
        InfoCard("Do Not Disturb") {
            Text("This app cannot switch Do Not Disturb on for you. Open the sound settings and turn it on yourself if you want it.")
            OutlinedButton(onClick = {
                try {
                    ctx.startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    message = "Sound settings could not be opened."
                }
            }) { Text("Open sound settings") }
        }
        InfoCard("Hiding or locking other apps") {
            Text("Not supported on this device. Android only allows it for apps with special device-owner rights, and this app never asks for them. The focus timer and Do Not Disturb are the supported ways to avoid distractions.")
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Notice board (the school bell)
// ---------------------------------------------------------------------------------------------

@Composable
fun NoticeScreen(c: AppContainer, nav: NavController) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(c.settings.reminderEnabled) }
    var minute by remember { mutableIntStateOf(c.settings.reminderMinute) }
    var message by remember { mutableStateOf("") }
    val loader = rememberLoader(Unit) { c.repo.home() }

    fun timeText(m: Int) = String.format(Locale.US, "%02d:%02d", m / 60, m % 60)

    fun enable() {
        c.settings.reminderEnabled = true
        on = true
        Reminders.schedule(ctx, c.settings)
        message = "The bell will ring every day at " + timeText(minute) + "."
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            enable()
        } else {
            on = false
            message = "Notifications are off for this app, so the bell cannot ring. You can allow them in Android settings."
        }
    }

    ScreenColumn("Notice board") {
        InfoCard("School bell") {
            Text("One optional daily reminder. The message never shows your scores, topics or schedule.")
            SwitchRow("Ring the bell every day", on) { want ->
                if (!want) {
                    c.settings.reminderEnabled = false
                    on = false
                    Reminders.cancel(ctx)
                    message = "The bell is off."
                } else if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    enable()
                }
            }
            Text("Bell time: " + timeText(minute))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = minute >= 15, onClick = {
                    minute -= 15
                    c.settings.reminderMinute = minute
                    if (on) Reminders.schedule(ctx, c.settings)
                }) { Text("Earlier") }
                OutlinedButton(enabled = minute <= 1425, onClick = {
                    minute += 15
                    c.settings.reminderMinute = minute
                    if (on) Reminders.schedule(ctx, c.settings)
                }) { Text("Later") }
            }
            Text("The time can drift by a few minutes, because Android batches background alarms to save battery.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (message.isNotEmpty()) Text(message)
        }
        LoadView(loader) { h ->
            InfoCard("Notices") {
                if (h.missed == 0 && h.dueRecall == 0 && h.openAssessmentId == null) Text("Nothing pending.")
                if (h.missed > 0) Text("${h.missed} missed period(s). Open the Timetable to catch up.")
                if (h.dueRecall > 0) Text("${h.dueRecall} recall item(s) are due in the Revision room.")
                if (h.openAssessmentId != null) Text("An exam is unfinished in the Exam hall.")
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Export
// ---------------------------------------------------------------------------------------------

@Composable
fun ExportScreen(c: AppContainer) {
    val ctx = LocalContext.current
    val activity = ctx.findFragmentActivity()
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) {
            message = "Export cancelled."
        } else {
            scope.launch {
                busy = true
                val chars = pass.toCharArray()
                message = try {
                    val plain = c.repo.exportJson().toByteArray(Charsets.UTF_8)
                    val bytes = withContext(Dispatchers.IO) { ExportCrypto.encrypt(plain, chars) }
                    withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
                    "Encrypted export saved."
                } catch (e: Exception) {
                    "The export failed (" + e.javaClass.simpleName + ")."
                }
                pass = ""
                again = ""
                chars.fill('\u0000')
                busy = false
            }
        }
    }

    ScreenColumn("Export my data") {
        InfoCard("What is exported") {
            Text("Your study periods, quiz and exam results, recall history, saved report snapshots, attendance days and lesson links. It does not include your API key, consent records or the question bank.")
            Text("The file is encrypted with the passphrase you choose (AES-256-GCM, key derived with PBKDF2). If you lose the passphrase, nobody can open the file, including me.")
            Text("You choose where it is saved. Nothing is sent anywhere. There is no restore feature in this version.")
        }
        OutlinedTextField(
            value = pass, onValueChange = { pass = it.take(100) }, label = { Text("Passphrase (at least 8 characters)") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = again, onValueChange = { again = it.take(100) }, label = { Text("Type the passphrase again") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (pass.length < 8) {
                    message = "Use at least 8 characters."
                } else if (pass != again) {
                    message = "The two passphrases do not match."
                } else if (activity != null) {
                    c.lock.requireAuth(activity, "Confirm export") { launcher.launch("classroom32-backup.c32") }
                }
            }
        ) { Text("Choose where to save") }
        if (message.isNotEmpty()) Text(message)
    }
}
