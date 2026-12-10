package com.classroom32.app.core.common

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID

object Ids {
    fun random(): String = UUID.randomUUID().toString()

    /** Deterministic UUID so bundled content can be re-loaded without duplicates. */
    fun stable(vararg parts: String): String =
        UUID.nameUUIDFromBytes(parts.joinToString("\u001f").toByteArray(Charsets.UTF_8)).toString()
}

/** Removes secrets and personal-looking values from text before logging or sending. */
object Redactor {
    private val patterns = listOf(
        Regex("(?i)(api[_-]?key|token|secret|password|authorization)\\s*[:=]\\s*\\S+"),
        Regex("(?i)bearer\\s+\\S+"),
        Regex("sk-[A-Za-z0-9_-]{12,}"),
        Regex("AIza[0-9A-Za-z_-]{20,}"),
        Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),
        Regex("\\b\\d{10,}\\b")
    )

    fun redact(s: String): String = patterns.fold(s) { acc, r -> r.replace(acc, "[redacted]") }
}

/** The only place that writes to Logcat. It logs no user content and no exception messages. */
object SafeLog {
    fun e(tag: String, msg: String, t: Throwable? = null) {
        val suffix = if (t != null) " [" + t.javaClass.simpleName + "]" else ""
        Log.e(tag, Redactor.redact(msg) + suffix)
    }

    fun w(tag: String, msg: String) {
        Log.w(tag, Redactor.redact(msg))
    }
}

/** Small preference store. Holds settings only. API keys are stored as Keystore ciphertext. */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("c32_settings", Context.MODE_PRIVATE)

    private fun str(key: String, def: String) = p.getString(key, def) ?: def
    private fun put(key: String, v: String) = p.edit().putString(key, v).apply()
    private fun put(key: String, v: Boolean) = p.edit().putBoolean(key, v).apply()
    private fun put(key: String, v: Int) = p.edit().putInt(key, v).apply()

    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = put("onboarded", v)
    var activeExamCode: String
        get() = str("exam", "")
        set(v) = put("exam", v)
    var level: Int
        get() = p.getInt("level", 1)
        set(v) = put("level", v)
    var weeklyMinutes: Int
        get() = p.getInt("weekly_minutes", 600)
        set(v) = put("weekly_minutes", v)
    /** ISO day numbers 1 (Mon) to 7 (Sun), comma separated. */
    var studyDays: String
        get() = str("study_days", "1,2,3,4,5,6")
        set(v) = put("study_days", v)
    var strictness: Int
        get() = p.getInt("strictness", 3)
        set(v) = put("strictness", v)
    var reduceSarcasm: Boolean
        get() = p.getBoolean("reduce_sarcasm", false)
        set(v) = put("reduce_sarcasm", v)
    var lockEnabled: Boolean
        get() = p.getBoolean("lock", false)
        set(v) = put("lock", v)
    var lockTimeoutSec: Int
        get() = p.getInt("lock_timeout", 0)
        set(v) = put("lock_timeout", v)
    var hidePreviews: Boolean
        get() = p.getBoolean("hide_previews", true)
        set(v) = put("hide_previews", v)
    var negativeMarking: Boolean
        get() = p.getBoolean("negative_marking", false)
        set(v) = put("negative_marking", v)
    /** Comma separated ISO dates the user checked in at morning assembly. */
    var attendance: String
        get() = str("attendance", "")
        set(v) = put("attendance", v)
    /** Busy minutes per ISO weekday, for example "1:120,3:60". */
    var busyMinutes: String
        get() = str("busy", "")
        set(v) = put("busy", v)
    var reminderEnabled: Boolean
        get() = p.getBoolean("reminder_on", false)
        set(v) = put("reminder_on", v)
    /** Minutes after midnight, local time. 1080 is 18:00. */
    var reminderMinute: Int
        get() = p.getInt("reminder_min", 1080)
        set(v) = put("reminder_min", v)
    var contentHash: String
        get() = str("content_hash", "")
        set(v) = put("content_hash", v)

    var aiProviderName: String
        get() = str("ai_provider", "")
        set(v) = put("ai_provider", v)
    var aiBaseUrl: String
        get() = str("ai_base_url", "")
        set(v) = put("ai_base_url", v)
    var aiModel: String
        get() = str("ai_model", "")
        set(v) = put("ai_model", v)
    var aiKeyCipher: String
        get() = str("ai_key_enc", "")
        set(v) = put("ai_key_enc", v)

    fun clearAll() = p.edit().clear().apply()
}

sealed interface Load<out T> {
    object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Err(val message: String) : Load<Nothing>
}

/** Loads data once and exposes loading / ok / error state to Compose. */
class Loader<T>(private val scope: CoroutineScope, private val block: suspend () -> T) {
    var state: Load<T> by mutableStateOf<Load<T>>(Load.Loading)
        private set

    fun reload() {
        scope.launch {
            val next: Load<T> = try {
                Load.Ok(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.e("Loader", "load failed", e)
                Load.Err("Could not load data (" + e.javaClass.simpleName + ").")
            }
            state = next
        }
    }
}

@Composable
fun <T> rememberLoader(key: Any?, block: suspend () -> T): Loader<T> {
    val scope = rememberCoroutineScope()
    val loader = remember(key) { Loader(scope, block) }
    LaunchedEffect(loader) { loader.reload() }
    return loader
}
