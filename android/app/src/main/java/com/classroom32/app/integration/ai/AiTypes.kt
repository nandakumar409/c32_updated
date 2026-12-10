package com.classroom32.app.integration.ai

data class AiRequest(val system: String, val user: String, val maxTokens: Int = 700)

data class AiConfig(val baseUrl: String, val model: String, val apiKey: String)

sealed interface AiResult {
    data class Ok(val text: String) : AiResult
    data class Fail(val reason: String) : AiResult
}

/**
 * One adapter per AI service. To add a provider, write a class that implements this interface
 * and add it to aiProviders() in AiBackend.kt. Nothing else needs to change.
 */
interface AiProvider {
    /** Lowercase id used for matching what the user types, for example "claude". */
    val id: String
    val displayName: String
    val aliases: List<String> get() = emptyList()
    val defaultBaseUrl: String
    val defaultModel: String
    /** True when the user must type a base URL (custom OpenAI-compatible servers). */
    val needsBaseUrl: Boolean get() = false

    suspend fun complete(request: AiRequest, config: AiConfig): AiResult
}

object AiMatcher {
    /** Finds a provider by what the user typed. Unknown names return null. */
    fun find(providers: List<AiProvider>, typed: String): AiProvider? {
        val q = typed.trim().lowercase()
        if (q.isEmpty()) return null
        return providers.firstOrNull { p ->
            p.id == q || p.displayName.lowercase() == q || p.aliases.any { it.lowercase() == q }
        }
    }
}
