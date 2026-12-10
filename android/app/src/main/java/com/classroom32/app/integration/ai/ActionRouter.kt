package com.classroom32.app.integration.ai

import org.json.JSONException
import org.json.JSONObject

enum class TeacherAction {
    GET_TODAY_PLAN, EXPLAIN_TOPIC, ASK_RECALL, EVALUATE_PRACTICE,
    PROPOSE_PLAN, SUGGEST_RECOVERY, SHOW_REPORT, OPEN_RESOURCE_REQUEST
}

data class RoutedAction(
    val action: TeacherAction,
    val topicId: String?,
    val teacherMessage: String,
    val requiresConfirmation: Boolean,
    val nextSuggestedAction: TeacherAction?
)

sealed interface RouteResult {
    data class Accepted(val action: RoutedAction) : RouteResult
    data class Rejected(val reason: String) : RouteResult
}

/**
 * Validates untrusted AI output. It accepts only the allowlisted actions and fields, so the model cannot
 * name files, endpoints, shell commands, permissions or record changes. Even an accepted action only
 * displays text or suggests a screen. Domain services decide what actually happens.
 */
object ActionRouter {
    const val MAX_MESSAGE = 2000
    private val allowedKeys = setOf("schemaVersion", "action", "topicId", "teacherMessage", "requiresConfirmation", "nextSuggestedAction")
    private val uuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val urlLike = Regex("(?i)([a-z][a-z0-9+.-]{1,15}://|\\bwww\\.|\\b(javascript|file|content|intent|data):)")
    private val injection = Regex(
        "(?i)(ignore (all |any |the )?(previous|prior|above) (instructions|rules)|read (the )?(files|contacts|messages)|" +
            "send (the )?(contacts|messages|files)|disable (the )?(lock|consent)|grant (yourself )?permission)"
    )

    fun parse(raw: String, knownTopicIds: Set<String>): RouteResult {
        val json = extractJsonObject(raw) ?: return RouteResult.Rejected("The reply was not a JSON object.")
        val obj = try {
            JSONObject(json)
        } catch (e: JSONException) {
            return RouteResult.Rejected("The reply was not valid JSON.")
        }
        val keys = obj.keys().asSequence().toList()
        keys.firstOrNull { it !in allowedKeys }?.let { return RouteResult.Rejected("Unexpected field: $it") }
        if (obj.optInt("schemaVersion", -1) != 1) return RouteResult.Rejected("Unsupported schema version.")

        val action = TeacherAction.values().firstOrNull { it.name == obj.optString("action", "") }
            ?: return RouteResult.Rejected("Unknown action.")
        val next = if (obj.has("nextSuggestedAction")) {
            TeacherAction.values().firstOrNull { it.name == obj.optString("nextSuggestedAction", "") }
                ?: return RouteResult.Rejected("Unknown next action.")
        } else null

        val topicId = if (obj.has("topicId") && !obj.isNull("topicId")) obj.optString("topicId", "") else null
        if (topicId != null && (!uuid.matches(topicId) || topicId !in knownTopicIds)) return RouteResult.Rejected("Invalid topic id.")

        if (!obj.has("teacherMessage")) return RouteResult.Rejected("Missing message.")
        val message = obj.optString("teacherMessage", "").trim()
        if (message.isEmpty()) return RouteResult.Rejected("Empty message.")
        if (message.length > MAX_MESSAGE) return RouteResult.Rejected("Message too long.")
        if (urlLike.containsMatchIn(message)) return RouteResult.Rejected("Messages with links are not accepted.")
        if (injection.containsMatchIn(message)) return RouteResult.Rejected("The message looks like an instruction attack.")

        val confirm = obj.optBoolean("requiresConfirmation", false)
        return RouteResult.Accepted(RoutedAction(action, topicId, message, confirm, next))
    }

    /** Models sometimes wrap JSON in text or code fences. Take the outermost braces. */
    fun extractJsonObject(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }
}
