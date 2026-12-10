package com.classroom32.app.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.classroom32.app.AppContainer
import com.classroom32.app.MainActivity
import com.classroom32.app.core.common.rememberLoader
import com.classroom32.app.integration.ai.AiOutcome
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(c: AppContainer, nav: NavController) {
    val ctx = LocalContext.current
    val activity = ctx.findFragmentActivity()
    val scope = rememberCoroutineScope()
    var lockOn by remember { mutableStateOf(c.settings.lockEnabled) }
    var hide by remember { mutableStateOf(c.settings.hidePreviews) }
    var timeout by remember { mutableIntStateOf(c.settings.lockTimeoutSec) }
    var message by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val lockAvailable = c.lock.isAvailable(ctx)

    ScreenColumn("Settings") {
        InfoCard("App lock") {
            if (!lockAvailable) {
                Text("No supported screen lock or biometric is set up on this phone.")
            } else {
                SwitchRow("Lock when the app goes to the background", lockOn) { want ->
                    if (activity == null) return@SwitchRow
                    c.lock.authenticate(activity, "Confirm app lock change") { ok ->
                        if (ok) {
                            c.settings.lockEnabled = want
                            lockOn = want
                        } else {
                            message = "No change made."
                        }
                    }
                }
                if (lockOn) {
                    Text("Lock after being away for:")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "At once", 30 to "30 s", 120 to "2 min").forEach { (sec, label) ->
                            if (timeout == sec) Button(onClick = {}) { Text(label) }
                            else OutlinedButton(onClick = { timeout = sec; c.settings.lockTimeoutSec = sec }) { Text(label) }
                        }
                    }
                }
            }
            Text("Biometric lock only protects the app on this phone. It is not an online account.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        InfoCard("Screen privacy") {
            SwitchRow("Hide app content in recent apps and block screenshots", hide) { want ->
                if (activity == null) return@SwitchRow
                c.lock.requireAuth(activity, "Confirm privacy change") {
                    c.settings.hidePreviews = want
                    hide = want
                    (activity as? MainActivity)?.applyPreviewSetting()
                }
            }
        }
        InfoCard("Content") {
            OutlinedButton(onClick = { nav.navigate("syllabus") }, modifier = Modifier.fillMaxWidth()) { Text("Syllabus and question bank") }
            OutlinedButton(onClick = { nav.navigate("mycontent") }, modifier = Modifier.fillMaxWidth()) { Text("My Content (import a file)") }
        }
        InfoCard("AI") {
            if (c.ai.available) {
                Text("AI is off until you choose a provider and agree on the next screen.")
                OutlinedButton(onClick = { nav.navigate("ai_settings") }, modifier = Modifier.fillMaxWidth()) { Text("AI settings") }
            } else {
                Text("AI is not available in this build.")
            }
        }
        InfoCard("School bell and data") {
            OutlinedButton(onClick = { nav.navigate("notice") }, modifier = Modifier.fillMaxWidth()) { Text("Notice board and daily reminder") }
            OutlinedButton(onClick = { nav.navigate("export") }, modifier = Modifier.fillMaxWidth()) { Text("Export my data (encrypted)") }
        }
        OutlinedButton(onClick = { nav.navigate("privacy") }, modifier = Modifier.fillMaxWidth()) { Text("Privacy and permissions") }
        InfoCard("Delete my data") {
            Text("Erases all study records, settings and the saved AI key on this phone. Data already sent to an AI provider or copied elsewhere cannot be recalled.")
            Button(onClick = { confirmDelete = true }) { Text("Delete everything") }
        }
        if (message.isNotEmpty()) Text(message)
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete everything?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (activity == null) return@TextButton
                    c.lock.requireAuth(activity, "Confirm deletion") {
                        scope.launch {
                            c.repo.deleteEverything()
                            c.keyVault.deleteKey()
                            activity.recreate()
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun PrivacyScreen(c: AppContainer, nav: NavController) {
    val ctx = LocalContext.current
    val perms = remember {
        try {
            @Suppress("DEPRECATION")
            val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
            (info.requestedPermissions ?: emptyArray()).toList().sorted()
        } catch (e: Exception) {
            emptyList<String>()
        }
    }
    val network = perms.contains("android.permission.INTERNET")
    ScreenColumn("Privacy and permissions") {
        InfoCard("What this app can reach") {
            Text("Internet access: " + if (network) "yes (used only for the AI provider you approve, and only after you agree)" else "no")
            Text("Contacts, messages, photos, location, microphone, camera, calendar, accounts: never requested.")
            Text("Files: only one file you pick yourself in My Content, read once, and then forgotten.")
            Text("Cloud backup and device transfer: excluded.")
        }
        InfoCard("Permissions declared in this install") {
            if (perms.isEmpty()) Text("None")
            perms.forEach { Text(it) }
        }
        InfoCard("Limits you should know") {
            Text("The phone's operating system enforces these limits. If the phone is rooted or compromised, no app can protect its data.")
            Text("Your study database is protected by the app sandbox, not by a separate database password. The AI key is encrypted with the Android Keystore.")
            Text("This app cannot hide or lock other apps. It only offers voluntary study tools.")
        }
    }
}

@Composable
fun AiSettingsScreen(c: AppContainer, nav: NavController) {
    val ctx = LocalContext.current
    val activity = ctx.findFragmentActivity()
    val scope = rememberCoroutineScope()
    val s = c.settings
    var name by remember { mutableStateOf(s.aiProviderName) }
    var baseUrl by remember { mutableStateOf(s.aiBaseUrl) }
    var model by remember { mutableStateOf(s.aiModel) }
    var key by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    val consent = rememberLoader(refresh) { c.ai.consentInfo() }

    ScreenColumn("AI settings") {
        if (!c.ai.available) {
            Text("AI is not available in this build.")
            return@ScreenColumn
        }
        InfoCard("Provider") {
            Text("Type a provider name, or tap one. Known names fill in the address and a default model. Any other name is treated as a custom OpenAI-compatible server and needs an https:// base URL.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                c.ai.providers().filter { !it.needsBaseUrl }.forEach { p ->
                    OutlinedButton(onClick = { name = p.displayName; baseUrl = ""; model = "" }) { Text(p.displayName) }
                }
            }
            OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text("Provider name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val resolved = c.ai.resolve(name)
            if (resolved != null) {
                OutlinedTextField(
                    value = baseUrl, onValueChange = { baseUrl = it.take(200) },
                    label = { Text(if (resolved.needsBaseUrl) "Base URL (required, https only)" else "Base URL (optional, default: ${resolved.defaultBaseUrl})") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model, onValueChange = { model = it.take(80) },
                    label = { Text(if (resolved.defaultModel.isBlank()) "Model name (required)" else "Model (default: ${resolved.defaultModel})") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text("Model names change over time. If a request fails, check the provider's current model list.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(
                value = key, onValueChange = { key = it.take(300) },
                label = { Text(if (c.ai.hasKey()) "API key (saved, enter a new one to replace)" else "API key") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
            )
            Text("Your key is encrypted with the Android Keystore and stays on this phone. Anyone with access to your unlocked phone could still use the app.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = {
                if (activity == null) return@Button
                c.lock.requireAuth(activity, "Confirm AI settings change") {
                    s.aiProviderName = name.trim()
                    s.aiBaseUrl = baseUrl.trim()
                    s.aiModel = model.trim()
                    if (key.isNotBlank()) c.ai.saveKey(key)
                    key = ""
                    message = "Saved."
                    refresh++
                }
            }) { Text("Save") }
        }
        LoadView(consent) { info ->
            InfoCard("Consent") {
                if (info == null) {
                    Text("Save a provider with an https address first.")
                } else {
                    Text("Provider: ${info.provider}. Host: ${info.host}.")
                    Text("What is sent: the topic name and the text you type for that request, with emails, long numbers and key-like text removed.")
                    Text("What is never sent: your database, scores, schedule, files, contacts, device details or your API key (except to authenticate with this provider).")
                    Text("Risks: the provider receives that text and may keep it under its own policy. Requests may cost money on your account. AI answers can be wrong. HTTPS protects the connection, but the provider can read the text, so this is not end-to-end encryption.")
                    if (info.granted) {
                        Text("Consent is active.")
                        OutlinedButton(onClick = {
                            scope.launch { c.repo.revokeConsent("AI:"); message = "Consent revoked. No further AI requests will be made."; refresh++ }
                        }) { Text("Revoke consent") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                message = when (val r = c.ai.ping()) {
                                    is AiOutcome.Ok -> "The provider answered. Setup works."
                                    is AiOutcome.NotReady -> r.reason
                                    is AiOutcome.Rejected -> r.reason
                                    is AiOutcome.Failed -> r.reason
                                }
                            }
                        }) { Text("Test connection (sends the word ping)") }
                    } else {
                        Button(onClick = {
                            if (activity == null) return@Button
                            c.lock.requireAuth(activity, "Confirm AI consent") {
                                scope.launch { c.repo.grantConsent(info.capability); message = "Consent recorded."; refresh++ }
                            }
                        }) { Text("I agree for ${info.provider} at ${info.host}") }
                    }
                }
            }
        }
        OutlinedButton(onClick = {
            c.ai.clearKey()
            message = "Saved key removed."
            refresh++
        }) { Text("Remove saved key") }
        if (message.isNotEmpty()) Text(message)
    }
}
