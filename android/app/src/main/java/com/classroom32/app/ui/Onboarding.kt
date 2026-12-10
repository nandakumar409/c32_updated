package com.classroom32.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.classroom32.app.AppContainer
import com.classroom32.app.core.common.rememberLoader
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun WelcomeScreen(nav: NavController) {
    ScreenColumn("Welcome to Classroom 32") {
        Text("A private study coach for UPSC, NEET, SQL and Python. It plans your week, quizzes you, and brings topics back for review.")
        Text("It works fully offline. Your study data stays on this phone.")
        Button(onClick = { nav.navigate("pledge") }, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
    }
}

@Composable
fun PledgeScreen(nav: NavController) {
    ScreenColumn("Privacy pledge") {
        InfoCard {
            Text("This app does not read your contacts, messages, photos, location, microphone, camera or files.")
            Text("It has no ads, no analytics and no trackers.")
            Text("Your study data is kept in this app's private storage and is excluded from cloud backup.")
            Text("The app contacts the internet only if you turn on the optional AI feature and agree on its consent screen. With AI off, nothing leaves your phone.")
            Text("No app can promise perfect security. If your phone itself is compromised, this app cannot protect your data.")
        }
        Button(onClick = { nav.navigate("applock_setup") }, modifier = Modifier.fillMaxWidth()) { Text("I understand") }
    }
}

@Composable
fun AppLockSetupScreen(c: AppContainer, nav: NavController) {
    val ctx = LocalContext.current
    val activity = ctx.findFragmentActivity()
    var enabled by remember { mutableStateOf(c.settings.lockEnabled) }
    var message by remember { mutableStateOf("") }
    val available = c.lock.isAvailable(ctx)
    ScreenColumn("App lock (optional)") {
        Text("You can protect the app with your phone's fingerprint, face or screen lock. The app never sees your biometric data or PIN. This does not create an account.")
        if (!available) {
            Text("This phone has no supported screen lock or biometric set up, so the app lock is not available.")
        } else {
            SwitchRow("Lock the app when it goes to the background", enabled) { want ->
                if (activity == null) return@SwitchRow
                c.lock.authenticate(activity, "Confirm app lock setting") { ok ->
                    if (ok) {
                        c.settings.lockEnabled = want
                        enabled = want
                        message = if (want) "App lock is on." else "App lock is off."
                    } else {
                        message = "No change made."
                    }
                }
            }
        }
        if (message.isNotEmpty()) Text(message)
        Button(onClick = { nav.navigate("admission") }, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
    }
}

@Composable
fun AdmissionScreen(c: AppContainer, nav: NavController) {
    val scope = rememberCoroutineScope()
    val exams = rememberLoader(Unit) { c.repo.exams() }
    var code by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf("") }
    var hoursText by rememberSaveable { mutableStateOf("10") }
    var level by rememberSaveable { mutableStateOf(1) }
    var strict by rememberSaveable { mutableStateOf(3) }
    var error by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    ScreenColumn("Admission") {
        Text("Only what the planner needs. You can change all of this later.")
        Label("Exam")
        LoadView(exams) { list ->
            if (list.isEmpty()) EmptyState("No exams found in the bundled content.")
            list.forEach { e -> RadioRow(e.name, code == e.code) { code = e.code } }
        }
        OutlinedTextField(
            value = dateText, onValueChange = { dateText = it }, label = { Text("Exam date (yyyy-MM-dd), optional") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = hoursText, onValueChange = { hoursText = it.filter { ch -> ch.isDigit() }.take(3) },
            label = { Text("Study hours per week") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Label("Preparation level")
        listOf("Beginner", "Intermediate", "Advanced").forEachIndexed { i, name -> RadioRow(name, level == i) { level = i } }
        Label("Teacher strictness: $strict (1 gentle, 5 strict)")
        Slider(value = strict.toFloat(), onValueChange = { strict = it.roundToInt() }, valueRange = 1f..5f, steps = 3)
        if (error.isNotEmpty()) Text(error, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        Button(
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val hours = hoursText.toIntOrNull()
                val date = if (dateText.isBlank()) null else runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                when {
                    code.isEmpty() -> error = "Choose an exam."
                    hours == null || hours < 1 || hours > 100 -> error = "Enter study hours between 1 and 100."
                    dateText.isNotBlank() && date == null -> error = "Use the date format yyyy-MM-dd, for example 2027-05-20."
                    else -> {
                        error = ""
                        saving = true
                        scope.launch {
                            try {
                                c.repo.completeOnboarding(code, date, hours * 60, level, strict)
                                nav.navigate("diagnostic") { popUpTo("welcome") { inclusive = true } }
                            } catch (e: Exception) {
                                error = "Could not save (" + e.javaClass.simpleName + ")."
                                saving = false
                            }
                        }
                    }
                }
            }
        ) { Text("Create my plan") }
    }
}

@Composable
fun DiagnosticScreen(c: AppContainer, nav: NavController) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    ScreenColumn("Diagnostic quiz") {
        Text("A short quiz shows where you stand. It uses the questions in the bank. Sample questions are labelled and never count toward official scores.")
        if (message.isNotEmpty()) Text(message)
        Row {
            Button(onClick = {
                scope.launch {
                    val id = c.repo.startAssessment("DIAGNOSTIC", 10, false)
                    if (id == null) message = "No questions are available yet. You can add some in My Content." else nav.navigate("quiz/$id")
                }
            }) { Text("Start") }
            OutlinedButton(onClick = { nav.navigate("home") { popUpTo("diagnostic") { inclusive = true } } }) { Text("Skip") }
        }
    }
}
