package com.classroom32.app.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.classroom32.app.AppContainer
import com.classroom32.app.core.common.SafeLog
import kotlinx.coroutines.launch

fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

private val mainRoutes = listOf("home", "planner", "classroom", "exams", "reports")
private val mainTitles = mapOf("home" to "School", "planner" to "Timetable", "classroom" to "Classroom", "exams" to "Exam hall", "reports" to "Report card")
private val mainGlyphs = mapOf("home" to "\uD83C\uDFEB", "planner" to "\uD83D\uDDD3", "classroom" to "\uD83D\uDCDA", "exams" to "\uD83D\uDCDD", "reports" to "\uD83E\uDDFE")

@Composable
fun AppRoot(c: AppContainer, activity: FragmentActivity) {
    val nav = rememberNavController()
    var ready by remember { mutableStateOf(false) }
    var fatal by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            c.repo.seedBundled()
            c.repo.recoverSessions()
            c.repo.ensureSimulation()
            ready = true
        } catch (e: Exception) {
            // Never erase data on a failure. Show the problem and stop.
            SafeLog.e("Startup", "database or content failure", e)
            fatal = "The study database could not be opened (" + e.javaClass.simpleName + "). Your data was not changed."
        }
    }

    if (c.lock.locked) {
        LockScreen(c, activity)
    } else if (fatal != null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            ErrorState(fatal ?: "") { activity.recreate() }
        }
    } else if (!ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading" })
        }
    } else {
        Shell(c, nav)
    }
}

@Composable
fun LockScreen(c: AppContainer, activity: FragmentActivity) {
    var message by remember { mutableStateOf("") }
    val available = c.lock.isAvailable(activity)

    fun attempt() {
        c.lock.authenticate(activity, "Unlock Classroom 32") { ok ->
            if (ok) c.lock.unlock() else message = "Authentication was cancelled or failed."
        }
    }

    LaunchedEffect(Unit) {
        if (available) {
            attempt()
        } else {
            // No usable screen lock on this device. Never lock the user out of their own data.
            c.settings.lockEnabled = false
            c.lock.unlock()
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Classroom 32 is locked")
        if (message.isNotEmpty()) Text(message)
        Button(onClick = { attempt() }) { Text("Unlock") }
        Button(onClick = {
            // Emergency path that never traps the user: turning the lock off needs authentication too.
            c.lock.authenticate(activity, "Turn off app lock") { ok ->
                if (ok) {
                    c.settings.lockEnabled = false
                    c.lock.unlock()
                }
            }
        }) { Text("Turn off app lock") }
    }
}

@Composable
private fun Shell(c: AppContainer, navHost: NavHostController) {
    val entry by navHost.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    Scaffold(
        bottomBar = {
            if (route in mainRoutes) {
                NavigationBar {
                    mainRoutes.forEach { r ->
                        NavigationBarItem(
                            selected = route == r,
                            onClick = {
                                navHost.navigate(r) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Text(mainGlyphs[r] ?: "") },
                            label = { Text(mainTitles[r] ?: r) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        ReturnPrompt(c, navHost)
        Box(Modifier.padding(pad)) {
            NavHost(navHost, startDestination = if (c.settings.onboarded) "home" else "welcome") {
                composable("welcome") { WelcomeScreen(navHost) }
                composable("pledge") { PledgeScreen(navHost) }
                composable("applock_setup") { AppLockSetupScreen(c, navHost) }
                composable("admission") { AdmissionScreen(c, navHost) }
                composable("diagnostic") { DiagnosticScreen(c, navHost) }
                composable("home") { HomeScreen(c, navHost) }
                composable("planner") { PlannerScreen(c, navHost) }
                composable("classroom") { ClassroomScreen(c, navHost) }
                composable("exams") { ExamsScreen(c, navHost) }
                composable("reports") { ReportsScreen(c) }
                composable("quiz/{id}") { QuizScreen(c, navHost, it.arguments?.getString("id") ?: "") }
                composable("results/{id}") { ResultsScreen(c, navHost, it.arguments?.getString("id") ?: "") }
                composable("study/{id}") { StudyScreen(c, navHost, it.arguments?.getString("id") ?: "") }
                composable("recall") { RecallScreen(c, navHost) }
                composable("teacher") { TeacherScreen(c) }
                composable("syllabus") { SyllabusScreen(c, navHost) }
                composable("mycontent") { MyContentScreen(c, navHost) }
                composable("settings") { SettingsScreen(c, navHost) }
                composable("privacy") { PrivacyScreen(c, navHost) }
                composable("ai_settings") { AiSettingsScreen(c, navHost) }
                composable("classmate/{i}") { ClassmateScreen(c, navHost, it.arguments?.getString("i")?.toIntOrNull() ?: -1) }
                composable("leaderboard") { LeaderboardScreen(c, navHost) }
                composable("library") { LibraryScreen(navHost) }
                composable("links") { LinksScreen(c) }
                composable("focus") { FocusScreen(c) }
                composable("notice") { NoticeScreen(c, navHost) }
                composable("export") { ExportScreen(c) }
            }
        }
    }
}

/**
 * When the user comes back from a lesson link, ask whether they attended and offer a short recall quiz.
 * The app never looks inside the other app. It only notices that it was left and re-opened.
 */
@Composable
private fun ReturnPrompt(c: AppContainer, nav: NavHostController) {
    val pending = c.pendingLink
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    if (pending != null && c.resumeCount > pending.resumeAtOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { c.pendingLink = null },
            title = { Text("Back from class") },
            text = { Text("Did you attend or finish \"" + pending.title + "\"? If yes, a short recall quiz helps it stick.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    c.pendingLink = null
                    scope.launch {
                        c.repo.audit("LESSON_ATTENDED", "link")
                        val id = c.repo.startAssessment("RECALL_QUIZ", 5, false)
                        if (id != null) nav.navigate("quiz/$id") else nav.navigate("recall")
                    }
                }) { Text("Yes, quiz me") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { c.pendingLink = null }) { Text("Not yet") }
            }
        )
    }
}