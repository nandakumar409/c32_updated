package com.classroom32.app.integration.ai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Works for OpenAI, Groq and any server that offers the same /chat/completions API over HTTPS. */
class OpenAiCompatibleProvider(
    override val id: String,
    override val displayName: String,
    override val defaultBaseUrl: String,
    override val defaultModel: String,
    override val aliases: List<String> = emptyList(),
    override val needsBaseUrl: Boolean = false
) : AiProvider {
    override suspend fun complete(request: AiRequest, config: AiConfig): AiResult {
        val base = config.baseUrl.trimEnd('/')
        if (base.isBlank() || config.model.isBlank()) return AiResult.Fail("Set the base URL and model in AI settings.")
        val body = JSONObject()
            .put("model", config.model)
            .put("max_tokens", request.maxTokens)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", request.system))
                    .put(JSONObject().put("role", "user").put("content", request.user))
            ).toString()
        val r = HttpJson.post("$base/chat/completions", mapOf("Authorization" to "Bearer " + config.apiKey), body, HttpJson.allowedHosts(base))
        if (r !is AiResult.Ok) return r
        return try {
            val text = JSONObject(r.text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            AiResult.Ok(text)
        } catch (e: JSONException) {
            AiResult.Fail("The provider reply had an unexpected format.")
        }
    }
}

class ClaudeProvider : AiProvider {
    override val id = "claude"
    override val displayName = "Claude"
    override val aliases = listOf("anthropic")
    override val defaultBaseUrl = "https://api.anthropic.com/v1"
    override val defaultModel = "claude-3-5-haiku-latest"

    override suspend fun complete(request: AiRequest, config: AiConfig): AiResult {
        val base = config.baseUrl.trimEnd('/')
        if (config.model.isBlank()) return AiResult.Fail("Set the model in AI settings.")
        val body = JSONObject()
            .put("model", config.model)
            .put("max_tokens", request.maxTokens)
            .put("system", request.system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", request.user)))
            .toString()
        val headers = mapOf("x-api-key" to config.apiKey, "anthropic-version" to "2023-06-01")
        val r = HttpJson.post("$base/messages", headers, body, HttpJson.allowedHosts(base))
        if (r !is AiResult.Ok) return r
        return try {
            AiResult.Ok(JSONObject(r.text).getJSONArray("content").getJSONObject(0).getString("text"))
        } catch (e: JSONException) {
            AiResult.Fail("The provider reply had an unexpected format.")
        }
    }
}

class GeminiProvider : AiProvider {
    override val id = "gemini"
    override val displayName = "Gemini"
    override val aliases = listOf("google", "google gemini")
    override val defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta"
    override val defaultModel = "gemini-1.5-flash"

    override suspend fun complete(request: AiRequest, config: AiConfig): AiResult {
        val base = config.baseUrl.trimEnd('/')
        if (!Regex("[A-Za-z0-9._-]{1,80}").matches(config.model)) return AiResult.Fail("The model name is not valid.")
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", request.system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", request.user)))))
            .put("generationConfig", JSONObject().put("maxOutputTokens", request.maxTokens))
            .toString()
        // The key goes in a header, not the URL, so it cannot end up in logs or history.
        val r = HttpJson.post(
            "$base/models/${config.model}:generateContent",
            mapOf("x-goog-api-key" to config.apiKey), body, HttpJson.allowedHosts(base)
        )
        if (r !is AiResult.Ok) return r
        return try {
            val parts = JSONObject(r.text).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            AiResult.Ok(parts.getJSONObject(0).getString("text"))
        } catch (e: JSONException) {
            AiResult.Fail("The provider reply had an unexpected format.")
        }
    }
}
